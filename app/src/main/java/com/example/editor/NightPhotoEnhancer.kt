package com.example.editor

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class AiEnhanceMode {
  NONE,
  AUTO_ENHANCE,
  NIGHT_PHOTO,
  REDUCE_NOISE,
  SHARPEN,
  BRIGHTEN_FACE,
}

data class NightEnhanceMetrics(
  val skyPixelCount: Int,
  val originalSkyMeanLuma: Double,
  val editedSkyMeanLuma: Double,
  val skyBrightnessDelta: Double,
)

/**
 * Deterministic, zero-hallucination on-device computational photography engine.
 * All operations work on raw ARGB IntArrays so they are fast on device and 100% unit-testable on JVM.
 */
object NightPhotoEnhancer {

  fun applyAiMode(
    source: Bitmap,
    mode: AiEnhanceMode,
    strengthFraction: Float,
    faceRectsNormalized: List<RectF> = emptyList(),
  ): Bitmap {
    val strength = strengthFraction.coerceIn(0f, 1f)
    if (mode == AiEnhanceMode.NONE || strength <= 0.001f) return source

    val w = source.width
    val h = source.height
    val pixels = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)

    val out =
      when (mode) {
        AiEnhanceMode.NONE -> pixels
        AiEnhanceMode.NIGHT_PHOTO -> enhanceNightPixels(pixels, w, h, strength).first
        AiEnhanceMode.REDUCE_NOISE -> reduceNoisePixels(pixels, w, h, strength)
        AiEnhanceMode.SHARPEN -> sharpenPixels(pixels, w, h, strength)
        AiEnhanceMode.BRIGHTEN_FACE -> brightenFacePixels(pixels, w, h, faceRectsNormalized, strength)
        AiEnhanceMode.AUTO_ENHANCE -> autoEnhancePixels(pixels, w, h, faceRectsNormalized, strength)
      }

    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
  }

  fun enhanceNightPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    strength: Float,
  ): Pair<IntArray, NightEnhanceMetrics> {
    val s = strength.coerceIn(0f, 1f)
    val n = width * height
    val luma = FloatArray(n)
    val rArr = FloatArray(n)
    val gArr = FloatArray(n)
    val bArr = FloatArray(n)

    for (i in 0 until n) {
      val c = pixels[i]
      val r = ((c ushr 16) and 0xFF).toFloat()
      val g = ((c ushr 8) and 0xFF).toFloat()
      val b = (c and 0xFF).toFloat()
      rArr[i] = r
      gArr[i] = g
      bArr[i] = b
      luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
    }

    // 1. Sky Segmentation via connected top-border dark/low-gradient region growing + point-star tolerance
    val rawSkyMask = segmentNightSky(luma, rArr, gArr, bArr, width, height)

    // 2. Edge-aware guided feathering (prevents bright halos at sky-building/mountain boundary)
    val skyMask = guidedFeatherMask(rawSkyMask, luma, width, height, radius = 3)

    // 3. Light foreground denoise only in dark non-sky areas so shadow lift stays clean
    val denoisedR = FloatArray(n)
    val denoisedG = FloatArray(n)
    val denoisedB = FloatArray(n)
    edgeAwareDenoise3x3(rArr, gArr, bArr, luma, width, height, denoisedR, denoisedG, denoisedB)

    val out = IntArray(n)
    var skyCount = 0
    var origSkySum = 0.0
    var editSkySum = 0.0

    for (i in 0 until n) {
      val origL = luma[i]
      val skyW = skyMask[i].coerceIn(0f, 1f)

      if (rawSkyMask[i] > 0.5f) {
        skyCount++
        origSkySum += origL
      }

      // If strongly inside sky, anchor pitch-black / dark sky & preserve moon/stars strictly
      if (skyW >= 0.85f) {
        out[i] = pixels[i]
        if (rawSkyMask[i] > 0.5f) editSkySum += origL
        continue
      }

      // Highlight protection roll-off: prevents lamps, moon, stars, neon signs from clipping
      val highlightProtect = smoothStep(155f, 235f, origL)
      val subjectWeight = (1f - skyW) * (1f - highlightProtect) * s

      // Blend slightly denoised foreground pixel in very dark shadows
      val shadowBlend = smoothStep(70f, 10f, origL) * subjectWeight * 0.65f
      val baseR = rArr[i] * (1f - shadowBlend) + denoisedR[i] * shadowBlend
      val baseG = gArr[i] * (1f - shadowBlend) + denoisedG[i] * shadowBlend
      val baseB = bArr[i] * (1f - shadowBlend) + denoisedB[i] * shadowBlend

      // Natural shadow/midtone Retinex-inspired lift (gamma + soft shoulder, no hallucination)
      val normL = (origL / 255f).coerceIn(0.001f, 1f)
      val gamma = 1f - 0.48f * subjectWeight // down to ~0.52 gamma in dark foreground
      val targetNormL = normL.pow(gamma)
      val targetL = (targetNormL * 255f).coerceIn(0f, 255f)

      // Filmic highlight compression when lifting bright areas
      val gain =
        if (origL > 1f) {
          val rawGain = targetL / origL
          1f + (rawGain - 1f) * (1f - highlightProtect * 0.9f)
        } else {
          1f + subjectWeight * 1.4f
        }

      // Preserve color ratios naturally with gentle saturation guard in lifted shadows
      var newR = if (origL > 1f) baseR * gain else baseR + subjectWeight * 14f
      var newG = if (origL > 1f) baseG * gain else baseG + subjectWeight * 14f
      var newB = if (origL > 1f) baseB * gain else baseB + subjectWeight * 14f

      // Subtle roll-off near 255 so lamps stay crisp and never burn out
      newR = softClip(newR)
      newG = softClip(newG)
      newB = softClip(newB)

      // Hard safety clamp near sky transition so sky brightness NEVER rises above +2 points
      if (skyW > 0.25f) {
        val maxAllowedGain = 1f + (1f - skyW) * 0.08f
        newR = min(newR, rArr[i] * maxAllowedGain + 1.5f)
        newG = min(newG, gArr[i] * maxAllowedGain + 1.5f)
        newB = min(newB, bArr[i] * maxAllowedGain + 1.5f)
      }

      val ri = newR.roundToInt().coerceIn(0, 255)
      val gi = newG.roundToInt().coerceIn(0, 255)
      val bi = newB.roundToInt().coerceIn(0, 255)
      val a = pixels[i] and 0xFF000000.toInt()
      out[i] = a or (ri shl 16) or (gi shl 8) or bi

      if (rawSkyMask[i] > 0.5f) {
        editSkySum += (0.299f * ri + 0.587f * gi + 0.114f * bi)
      }
    }

    val origMean = if (skyCount > 0) origSkySum / skyCount else 0.0
    val editMean = if (skyCount > 0) editSkySum / skyCount else 0.0
    val metrics =
      NightEnhanceMetrics(
        skyPixelCount = skyCount,
        originalSkyMeanLuma = origMean,
        editedSkyMeanLuma = editMean,
        skyBrightnessDelta = editMean - origMean,
      )
    return out to metrics
  }

  private fun segmentNightSky(
    luma: FloatArray,
    rArr: FloatArray,
    gArr: FloatArray,
    bArr: FloatArray,
    width: Int,
    height: Int,
  ): FloatArray {
    val n = width * height
    val mask = FloatArray(n)
    val visited = BooleanArray(n)
    val queue = IntArray(n)
    var head = 0
    var tail = 0

    // Local gradient magnitude to distinguish smooth night sky from textured foreground buildings/trees
    fun isSkyCandidate(idx: Int, x: Int, y: Int): Boolean {
      if (y > (height * 0.72f).toInt()) return false
      val l = luma[idx]
      val b = bArr[idx]
      val r = rArr[idx]
      val g = gArr[idx]
      val isDarkSky = l < 52f && abs(r - g) < 28f && abs(g - b) < 35f
      val isDeepBlueNightSky = l < 110f && b >= r - 4f && b >= g - 6f

      if (!isDarkSky && !isDeepBlueNightSky) {
        // Check if it is an isolated pinpoint star or small moon inside dark upper sky
        if (y < (height * 0.55f).toInt() && x in 2 until (width - 2) && y in 2 until (height - 2)) {
          val surroundDark =
            listOf(
              luma[(y - 2) * width + x],
              luma[(y + 2) * width + x],
              luma[y * width + (x - 2)],
              luma[y * width + (x + 2)],
            ).count { it < 42f }
          if (surroundDark >= 3) return true
        }
        return false
      }

      // Check local smoothness so dark textured foreground coats/hair/walls aren't mislabeled
      var maxDiff = 0f
      if (x > 0) maxDiff = max(maxDiff, abs(l - luma[idx - 1]))
      if (x + 1 < width) maxDiff = max(maxDiff, abs(l - luma[idx + 1]))
      if (y > 0) maxDiff = max(maxDiff, abs(l - luma[idx - width]))
      if (y + 1 < height) maxDiff = max(maxDiff, abs(l - luma[idx + width]))
      return maxDiff < 22f
    }

    // Seed from top 2 rows where sky normally begins
    for (y in 0 until min(2, height)) {
      for (x in 0 until width) {
        val idx = y * width + x
        if (!visited[idx] && isSkyCandidate(idx, x, y)) {
          visited[idx] = true
          mask[idx] = 1f
          queue[tail++] = idx
        }
      }
    }

    while (head < tail) {
      val curr = queue[head++]
      val cx = curr % width
      val cy = curr / width

      val neighbors =
        intArrayOf(
          if (cx > 0) curr - 1 else -1,
          if (cx + 1 < width) curr + 1 else -1,
          if (cy > 0) curr - width else -1,
          if (cy + 1 < height) curr + width else -1,
        )
      for (nb in neighbors) {
        if (nb >= 0 && !visited[nb]) {
          val nx = nb % width
          val ny = nb / width
          if (isSkyCandidate(nb, nx, ny)) {
            visited[nb] = true
            mask[nb] = 1f
            queue[tail++] = nb
          }
        }
      }
    }
    return mask
  }

  /**
   * Edge-aware guided mask smoothing: blends sky weights ONLY across pixels of similar luminance,
   * eliminating bright halos along sharp building/tree/mountain skylines.
   */
  private fun guidedFeatherMask(
    rawMask: FloatArray,
    luma: FloatArray,
    width: Int,
    height: Int,
    radius: Int,
  ): FloatArray {
    val out = FloatArray(rawMask.size)
    val sigmaL2 = 2f * 14f * 14f
    for (y in 0 until height) {
      for (x in 0 until width) {
        val idx = y * width + x
        val centerL = luma[idx]
        var wSum = 0f
        var vSum = 0f
        val y0 = max(0, y - radius)
        val y1 = min(height - 1, y + radius)
        val x0 = max(0, x - radius)
        val x1 = min(width - 1, x + radius)
        for (ny in y0..y1) {
          val rowOff = ny * width
          for (nx in x0..x1) {
            val nIdx = rowOff + nx
            val dL = luma[nIdx] - centerL
            val w = exp(-(dL * dL) / sigmaL2)
            wSum += w
            vSum += w * rawMask[nIdx]
          }
        }
        val guided = if (wSum > 0f) vSum / wSum else rawMask[idx]
        // Keep true sky pixels strictly >= original rawMask so sky never brightens
        out[idx] = if (rawMask[idx] > 0.5f) max(rawMask[idx], guided) else guided
      }
    }
    return out
  }

  private fun edgeAwareDenoise3x3(
    rArr: FloatArray,
    gArr: FloatArray,
    bArr: FloatArray,
    luma: FloatArray,
    width: Int,
    height: Int,
    outR: FloatArray,
    outG: FloatArray,
    outB: FloatArray,
  ) {
    val sigma2 = 2f * 20f * 20f
    for (y in 0 until height) {
      for (x in 0 until width) {
        val idx = y * width + x
        val cL = luma[idx]
        var wSum = 0f
        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        for (dy in -1..1) {
          val ny = (y + dy).coerceIn(0, height - 1)
          val rowOff = ny * width
          for (dx in -1..1) {
            val nx = (x + dx).coerceIn(0, width - 1)
            val nIdx = rowOff + nx
            val dL = luma[nIdx] - cL
            val w = exp(-(dL * dL) / sigma2)
            wSum += w
            rSum += w * rArr[nIdx]
            gSum += w * gArr[nIdx]
            bSum += w * bArr[nIdx]
          }
        }
        outR[idx] = rSum / wSum
        outG[idx] = gSum / wSum
        outB[idx] = bSum / wSum
      }
    }
  }

  fun reduceNoisePixels(pixels: IntArray, width: Int, height: Int, strength: Float): IntArray {
    val s = strength.coerceIn(0f, 1f)
    val n = width * height
    val rArr = FloatArray(n)
    val gArr = FloatArray(n)
    val bArr = FloatArray(n)
    val luma = FloatArray(n)
    for (i in 0 until n) {
      val c = pixels[i]
      rArr[i] = ((c ushr 16) and 0xFF).toFloat()
      gArr[i] = ((c ushr 8) and 0xFF).toFloat()
      bArr[i] = (c and 0xFF).toFloat()
      luma[i] = 0.299f * rArr[i] + 0.587f * gArr[i] + 0.114f * bArr[i]
    }
    val dR = FloatArray(n)
    val dG = FloatArray(n)
    val dB = FloatArray(n)
    edgeAwareDenoise3x3(rArr, gArr, bArr, luma, width, height, dR, dG, dB)

    val out = IntArray(n)
    for (i in 0 until n) {
      val ri = (rArr[i] * (1f - s) + dR[i] * s).roundToInt().coerceIn(0, 255)
      val gi = (gArr[i] * (1f - s) + dG[i] * s).roundToInt().coerceIn(0, 255)
      val bi = (bArr[i] * (1f - s) + dB[i] * s).roundToInt().coerceIn(0, 255)
      out[i] = (pixels[i] and 0xFF000000.toInt()) or (ri shl 16) or (gi shl 8) or bi
    }
    return out
  }

  fun sharpenPixels(pixels: IntArray, width: Int, height: Int, strength: Float): IntArray {
    val amount = strength.coerceIn(0f, 1f) * 1.15f
    val n = width * height
    val out = IntArray(n)
    for (y in 0 until height) {
      for (x in 0 until width) {
        val idx = y * width + x
        val c = pixels[idx]
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF

        var blurR = 0
        var blurG = 0
        var blurB = 0
        for (dy in -1..1) {
          val ny = (y + dy).coerceIn(0, height - 1)
          for (dx in -1..1) {
            val nx = (x + dx).coerceIn(0, width - 1)
            val nc = pixels[ny * width + nx]
            blurR += (nc ushr 16) and 0xFF
            blurG += (nc ushr 8) and 0xFF
            blurB += nc and 0xFF
          }
        }
        val avgR = blurR / 9f
        val avgG = blurG / 9f
        val avgB = blurB / 9f

        // Edge threshold avoids sharpening flat sensor noise
        val diffR = r - avgR
        val diffG = g - avgG
        val diffB = b - avgB
        val gate = if (abs(diffR) + abs(diffG) + abs(diffB) > 10f) 1f else 0.25f

        val nr = (r + diffR * amount * gate).roundToInt().coerceIn(0, 255)
        val ng = (g + diffG * amount * gate).roundToInt().coerceIn(0, 255)
        val nb = (b + diffB * amount * gate).roundToInt().coerceIn(0, 255)
        out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
      }
    }
    return out
  }

  fun brightenFacePixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    faceRectsNormalized: List<RectF>,
    strength: Float,
  ): IntArray {
    val s = strength.coerceIn(0f, 1f)
    val rects =
      faceRectsNormalized.ifEmpty {
        // Gentle upper-center portrait fallback if no ML Kit face box was found
        listOf(RectF(0.28f, 0.16f, 0.72f, 0.62f))
      }

    val out = IntArray(pixels.size)
    for (y in 0 until height) {
      val ny = y.toFloat() / height.coerceAtLeast(1)
      for (x in 0 until width) {
        val nx = x.toFloat() / width.coerceAtLeast(1)
        val idx = y * width + x
        val c = pixels[idx]
        var faceWeight = 0f
        for (rect in rects) {
          val cx = rect.centerX()
          val cy = rect.centerY()
          val rx = (rect.width() * 0.75f).coerceAtLeast(0.08f)
          val ry = (rect.height() * 0.80f).coerceAtLeast(0.08f)
          val dx = (nx - cx) / rx
          val dy = (ny - cy) / ry
          val dist = kotlin.math.sqrt(dx * dx + dy * dy)
          if (dist < 1f) {
            faceWeight = max(faceWeight, (1f - dist).pow(1.4f))
          }
        }
        if (faceWeight <= 0.01f) {
          out[idx] = c
          continue
        }

        val r = ((c ushr 16) and 0xFF).toFloat()
        val g = ((c ushr 8) and 0xFF).toFloat()
        val b = (c and 0xFF).toFloat()
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        val highlightGuard = 1f - smoothStep(185f, 245f, luma)
        val boost = 1f + 0.34f * faceWeight * s * highlightGuard
        val nr = softClip(r * boost + 2f * faceWeight * s).roundToInt().coerceIn(0, 255)
        val ng = softClip(g * boost + 1.5f * faceWeight * s).roundToInt().coerceIn(0, 255)
        val nb = softClip(b * boost).roundToInt().coerceIn(0, 255)
        out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
      }
    }
    return out
  }

  fun autoEnhancePixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    faceRectsNormalized: List<RectF>,
    strength: Float,
  ): IntArray {
    // Check average luminance & dark-pixel ratio to choose balanced auto-enhance pipeline
    var darkCount = 0
    val step = max(1, pixels.size / 4096)
    var sampled = 0
    for (i in pixels.indices step step) {
      val c = pixels[i]
      val l = 0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)
      if (l < 55f) darkCount++
      sampled++
    }
    val darkRatio = if (sampled > 0) darkCount.toFloat() / sampled else 0f

    var working =
      if (darkRatio > 0.45f) {
        enhanceNightPixels(pixels, width, height, strength * 0.85f).first
      } else {
        // Gentle S-curve contrast + exposure balance
        val out = IntArray(pixels.size)
        val s = strength.coerceIn(0f, 1f)
        for (i in pixels.indices) {
          val c = pixels[i]
          val r = ((c ushr 16) and 0xFF) / 255f
          val g = ((c ushr 8) and 0xFF) / 255f
          val b = (c and 0xFF) / 255f
          val nr = (lerp(r, sCurve(r), s * 0.7f) * 255f).roundToInt().coerceIn(0, 255)
          val ng = (lerp(g, sCurve(g), s * 0.7f) * 255f).roundToInt().coerceIn(0, 255)
          val nb = (lerp(b, sCurve(b), s * 0.7f) * 255f).roundToInt().coerceIn(0, 255)
          out[i] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
        }
        out
      }

    if (faceRectsNormalized.isNotEmpty()) {
      working = brightenFacePixels(working, width, height, faceRectsNormalized, strength * 0.5f)
    }
    return sharpenPixels(working, width, height, strength * 0.35f)
  }

  private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }

  private fun softClip(v: Float): Float {
    return if (v <= 235f) v else 235f + 20f * ((v - 235f) / (v - 235f + 20f))
  }

  private fun sCurve(x: Float): Float = x * x * (3f - 2f * x)

  private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
