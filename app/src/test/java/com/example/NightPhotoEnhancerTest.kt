package com.example

import com.example.editor.NightPhotoEnhancer
import org.junit.Assert.assertTrue
import org.junit.Test

class NightPhotoEnhancerTest {

  @Test
  fun nightEnhanceKeepsSkyDarkWithinFivePointsAndBrightensForeground() {
    val w = 80
    val h = 80
    val pixels = IntArray(w * h)

    for (y in 0 until h) {
      for (x in 0 until w) {
        val idx = y * w + x
        pixels[idx] =
          when {
            // Top half: pitch-black night sky with a star at (20, 12) and moon at (60, 14)
            y < 40 -> {
              if (x == 20 && y == 12) argb(245, 245, 250)
              else if ((x - 60) * (x - 60) + (y - 14) * (y - 14) <= 4) argb(240, 236, 210)
              else argb(6, 7, 12)
            }
            // Streetlamp highlight inside foreground
            x in 58..61 && y in 48..51 -> argb(250, 235, 170)
            // Dark foreground building/subject
            else -> argb(24, 22, 28)
          }
      }
    }

    val (edited, metrics) = NightPhotoEnhancer.enhanceNightPixels(pixels, w, h, strength = 1.0f)

    // Mandatory rule: average sky brightness delta MUST NOT exceed +5.0 points (0-255 scale)
    assertTrue(
      "Expected sky brightness delta <= 5.0, got ${metrics.skyBrightnessDelta}",
      metrics.skyBrightnessDelta <= 5.0,
    )
    assertTrue("Expected sky pixels detected > 0", metrics.skyPixelCount > 1000)

    // Foreground building should brighten significantly
    var origFgSum = 0.0
    var editFgSum = 0.0
    var fgCount = 0
    for (y in 45 until 75) {
      for (x in 10 until 45) {
        val idx = y * w + x
        origFgSum += luma(pixels[idx])
        editFgSum += luma(edited[idx])
        fgCount++
      }
    }
    val fgDelta = (editFgSum - origFgSum) / fgCount
    assertTrue("Expected foreground brightness lift > 15 points, got $fgDelta", fgDelta > 15.0)

    // Star remains bright & preserved
    val starLuma = luma(edited[12 * w + 20])
    assertTrue("Expected star to stay preserved (>200), got $starLuma", starLuma > 200.0)
  }

  private fun argb(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or (r shl 16) or (g shl 8) or b

  private fun luma(c: Int): Double {
    val r = (c ushr 16) and 0xFF
    val g = (c ushr 8) and 0xFF
    val b = c and 0xFF
    return 0.299 * r + 0.587 * g + 0.114 * b
  }
}
