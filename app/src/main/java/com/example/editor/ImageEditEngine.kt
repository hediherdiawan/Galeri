package com.example.editor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

enum class PhotoFilterPreset(val label: String) {
  ORIGINAL("Original"),
  VIVID("Vivid"),
  WARM("Warm"),
  COOL("Cool"),
  BW("B&W"),
  FILM("Film"),
}

enum class CropAspectRatio(val label: String, val ratio: Float?) {
  FREE("Free", null),
  SQUARE("1:1", 1f),
  FOUR_THREE("4:3", 4f / 3f),
  SIXTEEN_NINE("16:9", 16f / 9f),
}

data class EditParams(
  val rotationDegrees: Int = 0,
  val straightenDegrees: Float = 0f,
  val cropRect: RectF = RectF(0f, 0f, 1f, 1f),
  val brightness: Float = 0f, // -1f..1f
  val contrast: Float = 1f, // 0.5f..1.8f
  val saturation: Float = 1f, // 0f..2f
  val sharpness: Float = 0f, // 0f..1f
  val filter: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
  val aiMode: AiEnhanceMode = AiEnhanceMode.NONE,
  val aiStrength: Float = 0.75f, // 0f..1f
)

object ImageEditEngine {

  suspend fun loadEditableBitmap(context: Context, uri: Uri, maxDimension: Int = 1440): Bitmap? =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      val orientation =
        runCatching {
          resolver.openInputStream(uri)?.use { input ->
            ExifInterface(input).getAttributeInt(
              ExifInterface.TAG_ORIENTATION,
              ExifInterface.ORIENTATION_NORMAL,
            )
          } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

      var sample = 1
      while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
        sample *= 2
      }
      val opts = BitmapFactory.Options().apply { inSampleSize = sample }
      val decoded =
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
          ?: return@withContext null

      applyExifRotation(decoded, orientation)
    }

  suspend fun detectNormalizedFaceRects(bitmap: Bitmap): List<RectF> =
    suspendCancellableCoroutine { cont ->
      val opts =
        FaceDetectorOptions.Builder()
          .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
          .build()
      val detector = FaceDetection.getClient(opts)
      val image = InputImage.fromBitmap(bitmap, 0)
      detector
        .process(image)
        .addOnSuccessListener { faces ->
          val w = bitmap.width.coerceAtLeast(1).toFloat()
          val h = bitmap.height.coerceAtLeast(1).toFloat()
          val rects =
            faces.map { face ->
              RectF(
                (face.boundingBox.left / w).coerceIn(0f, 1f),
                (face.boundingBox.top / h).coerceIn(0f, 1f),
                (face.boundingBox.right / w).coerceIn(0f, 1f),
                (face.boundingBox.bottom / h).coerceIn(0f, 1f),
              )
            }
          detector.close()
          if (cont.isActive) cont.resume(rects)
        }
        .addOnFailureListener {
          detector.close()
          if (cont.isActive) cont.resume(emptyList())
        }
    }

  suspend fun renderEditedBitmap(
    source: Bitmap,
    params: EditParams,
    faceRects: List<RectF> = emptyList(),
  ): Bitmap =
    withContext(Dispatchers.Default) {
      // 1. Apply geometric transforms: rotate + straighten + crop
      val geoMatrix =
        Matrix().apply {
          postRotate((params.rotationDegrees + params.straightenDegrees))
        }
      val rotated =
        if (params.rotationDegrees != 0 || params.straightenDegrees != 0f) {
          Bitmap.createBitmap(source, 0, 0, source.width, source.height, geoMatrix, true)
        } else {
          source
        }

      val cropLeft = (params.cropRect.left * rotated.width).roundToInt().coerceIn(0, rotated.width - 1)
      val cropTop = (params.cropRect.top * rotated.height).roundToInt().coerceIn(0, rotated.height - 1)
      val cropW =
        ((params.cropRect.width() * rotated.width).roundToInt()).coerceIn(1, rotated.width - cropLeft)
      val cropH =
        ((params.cropRect.height() * rotated.height).roundToInt()).coerceIn(1, rotated.height - cropTop)

      val cropped =
        if (cropLeft > 0 || cropTop > 0 || cropW < rotated.width || cropH < rotated.height) {
          Bitmap.createBitmap(rotated, cropLeft, cropTop, cropW, cropH)
        } else {
          rotated
        }

      // 2. Apply ColorMatrix (brightness, contrast, saturation, filter)
      val colored = applyColorAdjustments(cropped, params)

      // 3. Apply manual sharpness if set
      val sharpened =
        if (params.sharpness > 0.02f) {
          val px = IntArray(colored.width * colored.height)
          colored.getPixels(px, 0, colored.width, 0, 0, colored.width, colored.height)
          val out = NightPhotoEnhancer.sharpenPixels(px, colored.width, colored.height, params.sharpness)
          Bitmap.createBitmap(out, colored.width, colored.height, Bitmap.Config.ARGB_8888)
        } else {
          colored
        }

      // 4. Apply on-device AI enhancement mode
      NightPhotoEnhancer.applyAiMode(
        source = sharpened,
        mode = params.aiMode,
        strengthFraction = params.aiStrength,
        faceRectsNormalized = faceRects,
      )
    }

  private fun applyColorAdjustments(source: Bitmap, params: EditParams): Bitmap {
    val cm = ColorMatrix()

    // Filter preset
    when (params.filter) {
      PhotoFilterPreset.ORIGINAL -> Unit
      PhotoFilterPreset.VIVID -> {
        val sat = ColorMatrix().apply { setSaturation(1.35f) }
        cm.postConcat(sat)
      }
      PhotoFilterPreset.WARM -> {
        cm.postConcat(
          ColorMatrix(
            floatArrayOf(
              1.08f, 0f, 0f, 0f, 8f,
              0f, 1.02f, 0f, 0f, 2f,
              0f, 0f, 0.90f, 0f, -4f,
              0f, 0f, 0f, 1f, 0f,
            )
          )
        )
      }
      PhotoFilterPreset.COOL -> {
        cm.postConcat(
          ColorMatrix(
            floatArrayOf(
              0.92f, 0f, 0f, 0f, -4f,
              0f, 1.00f, 0f, 0f, 2f,
              0f, 0f, 1.12f, 0f, 8f,
              0f, 0f, 0f, 1f, 0f,
            )
          )
        )
      }
      PhotoFilterPreset.BW -> {
        val sat = ColorMatrix().apply { setSaturation(0f) }
        cm.postConcat(sat)
      }
      PhotoFilterPreset.FILM -> {
        cm.postConcat(
          ColorMatrix(
            floatArrayOf(
              1.05f, 0.03f, 0f, 0f, 6f,
              0f, 1.01f, 0.02f, 0f, 4f,
              0f, 0.03f, 0.94f, 0f, 10f,
              0f, 0f, 0f, 1f, 0f,
            )
          )
        )
      }
    }

    // Saturation
    if (params.filter != PhotoFilterPreset.BW && params.saturation != 1f) {
      val sat = ColorMatrix().apply { setSaturation(params.saturation) }
      cm.postConcat(sat)
    }

    // Contrast & Brightness
    val c = params.contrast
    val t = 128f * (1f - c) + params.brightness * 110f
    cm.postConcat(
      ColorMatrix(
        floatArrayOf(
          c, 0f, 0f, 0f, t,
          0f, c, 0f, 0f, t,
          0f, 0f, c, 0f, t,
          0f, 0f, 0f, 1f, 0f,
        )
      )
    )

    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
      colorFilter = ColorMatrixColorFilter(cm)
    }
    canvas.drawBitmap(source, 0f, 0f, paint)
    return out
  }

  suspend fun saveBitmapAsCopy(context: Context, bitmap: Bitmap): Result<Uri> =
    withContext(Dispatchers.IO) {
      runCatching {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "Lumina_Edit_$stamp.jpg"
        val values =
          ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Lumina")
              put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
          }
        val resolver = context.contentResolver
        val destUri =
          resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create copy in MediaStore")
        resolver.openOutputStream(destUri)?.use { out ->
          check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)) { "Failed encoding JPEG" }
        } ?: error("Unable to open output stream")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          resolver.update(
            destUri,
            ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
            null,
            null,
          )
        }
        destUri
      }
    }

  private fun applyExifRotation(bitmap: Bitmap, orientation: Int): Bitmap {
    val degrees =
      when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
      }
    if (degrees == 0f) return bitmap
    val matrix = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
  }
}
