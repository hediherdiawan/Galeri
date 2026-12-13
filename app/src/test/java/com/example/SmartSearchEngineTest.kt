package com.example

import com.example.data.local.MediaItemEntity
import com.example.data.search.IndonesianSearchDictionary
import com.example.data.search.SmartSearchEngine
import java.io.File
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSearchEngineTest {

  private fun loadEngine(): SmartSearchEngine {
    val file =
      listOf(
          File("src/main/res/raw/indonesian_search_dictionary.json"),
          File("app/src/main/res/raw/indonesian_search_dictionary.json"),
        )
        .first { it.exists() }
    return SmartSearchEngine(IndonesianSearchDictionary.fromJsonString(file.readText()))
  }

  @Test
  fun smartSearchMatchesIndonesianQueriesOcrLocationAndTime() {
    val engine = loadEngine()
    val now = System.currentTimeMillis()
    val lastMonthMillis =
      Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.MONTH, -1)
      }.timeInMillis

    val items =
      listOf(
        MediaItemEntity(
          id = 1L,
          contentUri = "content://media/1",
          displayName = "IMG_CAT.jpg",
          mimeType = "image/jpeg",
          isVideo = false,
          durationMs = 0L,
          sizeBytes = 1000L,
          width = 100,
          height = 100,
          dateAddedSeconds = now / 1000L,
          dateTakenMillis = lastMonthMillis,
          dayBucket = "2026-11-10",
          bucketId = "1",
          bucketDisplayName = "Camera",
          relativePath = "DCIM/Camera/",
          aiLabelsId = "Kucing",
          aiLabelsEn = "cat, kitten",
        ),
        MediaItemEntity(
          id = 2L,
          contentUri = "content://media/2",
          displayName = "VID_BDG.mp4",
          mimeType = "video/mp4",
          isVideo = true,
          durationMs = 15_000L,
          sizeBytes = 5000L,
          width = 1920,
          height = 1080,
          dateAddedSeconds = now / 1000L,
          dateTakenMillis = now,
          dayBucket = "2026-12-13",
          bucketId = "2",
          bucketDisplayName = "Camera",
          relativePath = "DCIM/Camera/",
          locationName = "Bandung",
        ),
        MediaItemEntity(
          id = 3L,
          contentUri = "content://media/3",
          displayName = "IMG_RECEIPT.jpg",
          mimeType = "image/jpeg",
          isVideo = false,
          durationMs = 0L,
          sizeBytes = 1200L,
          width = 800,
          height = 1200,
          dateAddedSeconds = now / 1000L,
          dateTakenMillis = now,
          dayBucket = "2026-12-13",
          bucketId = "3",
          bucketDisplayName = "WhatsApp Images",
          relativePath = "Pictures/WhatsApp/",
          ocrText = "STRUK BELANJA MINIMARKET TOTAL RP 45000",
        ),
      )

    val catMatches = engine.search("kucing", items, now).matches
    assertEquals(listOf(1L), catMatches.map { it.id })

    val bandungVideo = engine.search("video di Bandung", items, now).matches
    assertEquals(listOf(2L), bandungVideo.map { it.id })

    val receiptMatches = engine.search("struk belanja", items, now).matches
    assertEquals(listOf(3L), receiptMatches.map { it.id })

    val lastMonthPhotos = engine.search("foto bulan lalu", items, now).matches
    assertTrue(lastMonthPhotos.any { it.id == 1L })
  }
}
