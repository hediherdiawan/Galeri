package com.example

import com.example.data.search.IndonesianSearchDictionary
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IndonesianSearchDictionaryTest {

  private fun loadDictionary(): IndonesianSearchDictionary {
    val candidates =
      listOf(
        File("src/main/res/raw/indonesian_search_dictionary.json"),
        File("app/src/main/res/raw/indonesian_search_dictionary.json"),
      )
    val file = candidates.firstOrNull { it.exists() }
      ?: error("Dictionary JSON not found in ${candidates.map { it.absolutePath }}")
    return IndonesianSearchDictionary.fromJsonString(file.readText())
  }

  @Test
  fun dictionaryResolvesIndonesianObjectsTyposTimeAndLocation() {
    val dictionary = loadDictionary()

    val catResult = dictionary.analyze("kucing")
    assertTrue(catResult.matchedConcepts.any { it.id == "cat" })

    val beachNightResult = dictionary.analyze("pantai malam")
    assertTrue(beachNightResult.matchedConcepts.any { it.id == "beach" })
    assertTrue(beachNightResult.matchedConcepts.any { it.id == "night" })

    val typoMoto = dictionary.analyze("poto motor")
    assertEquals("foto", typoMoto.correctedTokens["poto"])
    assertEquals("IMAGE", typoMoto.detectedMediaType)
    assertTrue(typoMoto.matchedConcepts.any { it.id == "motorcycle" })

    val timeResult = dictionary.analyze("foto bulan lalu")
    assertEquals("IMAGE", timeResult.detectedMediaType)
    assertEquals("LAST_MONTH", timeResult.detectedTimePhrase)
    assertTrue(timeResult.matchedConcepts.isEmpty())

    val bandungVideo = dictionary.analyze("video di Bandung")
    assertEquals("VIDEO", bandungVideo.detectedMediaType)
    assertEquals("Bandung", bandungVideo.detectedLocationHint)

    val yesterdayTypo = dictionary.analyze("kemaren")
    assertEquals("kemarin", yesterdayTypo.correctedTokens["kemaren"])
    assertEquals("YESTERDAY", yesterdayTypo.detectedTimePhrase)
  }
}
