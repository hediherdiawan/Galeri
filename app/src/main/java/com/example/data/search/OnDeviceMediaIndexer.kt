package com.example.data.search

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.data.local.MediaDao
import com.example.data.local.MediaItemEntity
import com.example.data.repository.OfflineGeocoder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

class OnDeviceMediaIndexer(
  private val context: Context,
  private val mediaDao: MediaDao,
  private val dictionary: IndonesianSearchDictionary,
) {

  suspend fun indexNextBatch(
    batchSize: Int = 20,
    includeFaceGrouping: Boolean = false,
  ): Int =
    withContext(Dispatchers.IO) {
      val batch = mediaDao.getUnindexedBatch(batchSize)
      if (batch.isEmpty()) return@withContext 0

      var processed = 0
      for (item in batch) {
        val bitmap = decodeThumbnailForAi(item)
        if (bitmap == null) {
          mediaDao.updateAiIndex(
            id = item.id,
            labelsId = "",
            labelsEn = "",
            ocrText = "",
            locationName = item.locationName,
            faceCount = 0,
            faceSignature = "",
          )
          processed++
          continue
        }

        try {
          val enLabels = runImageLabeling(bitmap)
          val idLabels = mapEnglishLabelsToIndonesian(enLabels, item)
          val ocrText = if (!item.isVideo) runOcr(bitmap) else ""
          val location = extractLocationName(item)
          val (faceCount, faceSig) =
            if (includeFaceGrouping && !item.isVideo) runFaceSignature(bitmap) else (0 to "")

          mediaDao.updateAiIndex(
            id = item.id,
            labelsId = idLabels.joinToString(", "),
            labelsEn = enLabels.joinToString(", "),
            ocrText = ocrText.take(1000),
            locationName = location,
            faceCount = faceCount,
            faceSignature = faceSig,
          )
          processed++
        } finally {
          bitmap.recycle()
        }
      }
      processed
    }

  private fun decodeThumbnailForAi(item: MediaItemEntity): Bitmap? {
    val uri = Uri.parse(item.contentUri)
    return runCatching {
      if (item.isVideo) {
        val mmr = MediaMetadataRetriever()
        try {
          mmr.setDataSource(context, uri)
          mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } finally {
          mmr.release()
        }
      } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
          BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 640) {
          sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use {
          BitmapFactory.decodeStream(it, null, opts)
        }
      }
    }.getOrNull()
  }

  private suspend fun runImageLabeling(bitmap: Bitmap): List<String> =
    suspendCancellableCoroutine { cont ->
      val opts = ImageLabelerOptions.Builder().setConfidenceThreshold(0.55f).build()
      val labeler = ImageLabeling.getClient(opts)
      val image = InputImage.fromBitmap(bitmap, 0)
      labeler
        .process(image)
        .addOnSuccessListener { labels ->
          val list = labels.map { it.text.lowercase() }.distinct()
          labeler.close()
          if (cont.isActive) cont.resume(list)
        }
        .addOnFailureListener {
          labeler.close()
          if (cont.isActive) cont.resume(emptyList())
        }
    }

  private suspend fun runOcr(bitmap: Bitmap): String =
    suspendCancellableCoroutine { cont ->
      val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
      val image = InputImage.fromBitmap(bitmap, 0)
      recognizer
        .process(image)
        .addOnSuccessListener { visionText ->
          val text = visionText.text.replace(Regex("\\s+"), " ").trim()
          recognizer.close()
          if (cont.isActive) cont.resume(text)
        }
        .addOnFailureListener {
          recognizer.close()
          if (cont.isActive) cont.resume("")
        }
    }

  private suspend fun runFaceSignature(bitmap: Bitmap): Pair<Int, String> =
    suspendCancellableCoroutine { cont ->
      val opts =
        FaceDetectorOptions.Builder()
          .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
          .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
          .build()
      val detector = FaceDetection.getClient(opts)
      val image = InputImage.fromBitmap(bitmap, 0)
      detector
        .process(image)
        .addOnSuccessListener { faces ->
          val primary = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
          val sig =
            if (primary != null) {
              val w = primary.boundingBox.width().coerceAtLeast(1).toFloat()
              val h = primary.boundingBox.height().coerceAtLeast(1).toFloat()
              val leftEye = primary.getLandmark(FaceLandmark.LEFT_EYE)?.position
              val rightEye = primary.getLandmark(FaceLandmark.RIGHT_EYE)?.position
              val nose = primary.getLandmark(FaceLandmark.NOSE_BASE)?.position
              val mouth = primary.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position
              if (leftEye != null && rightEye != null && nose != null && mouth != null) {
                val eyeDist = hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y) / w
                val eyeToNose = hypot(nose.x - (leftEye.x + rightEye.x) / 2f, nose.y - (leftEye.y + rightEye.y) / 2f) / h
                val noseToMouth = hypot(mouth.x - nose.x, mouth.y - nose.y) / h
                // Bucketed geometric ratio cluster key (stays 100% local, non-biometric template)
                val b1 = (eyeDist * 10).toInt()
                val b2 = (eyeToNose * 10).toInt()
                val b3 = (noseToMouth * 10).toInt()
                "F_${b1}_${b2}_${b3}"
              } else {
                "F_GEN_${(w / h * 10).toInt()}"
              }
            } else {
              ""
            }
          detector.close()
          if (cont.isActive) cont.resume(faces.size to sig)
        }
        .addOnFailureListener {
          detector.close()
          if (cont.isActive) cont.resume(0 to "")
        }
    }

  private fun mapEnglishLabelsToIndonesian(
    englishLabels: List<String>,
    item: MediaItemEntity,
  ): List<String> {
    val result = linkedSetOf<String>()
    for (eng in englishLabels) {
      for (concept in dictionary.concepts) {
        if (concept.englishLabels.any { eng.contains(it, ignoreCase = true) }) {
          result.add(concept.labelId)
        }
      }
    }
    if (item.relativePath.contains("screenshot", ignoreCase = true)) {
      result.add("Tangkapan Layar")
    }
    return result.toList()
  }

  private fun extractLocationName(item: MediaItemEntity): String {
    if (item.locationName.isNotBlank()) return item.locationName
    if (item.isVideo) return ""
    val uri = Uri.parse(item.contentUri)
    return runCatching {
      val origUri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
        } else {
          uri
        }
      context.contentResolver.openInputStream(origUri)?.use { input ->
        val exif = ExifInterface(input)
        val latLong = exif.latLong ?: return@use ""
        OfflineGeocoder.resolveRegion(latLong[0], latLong[1])
      } ?: ""
    }.getOrDefault("")
  }
}
