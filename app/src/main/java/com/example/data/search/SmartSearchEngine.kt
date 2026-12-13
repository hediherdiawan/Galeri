package com.example.data.search

import com.example.data.local.MediaItemEntity
import java.util.Calendar

data class SmartSearchResult(
  val analysis: DictionaryAnalysis,
  val matches: List<MediaItemEntity>,
)

class SmartSearchEngine(private val dictionary: IndonesianSearchDictionary) {

  private val monthMap =
    mapOf(
      "januari" to Calendar.JANUARY,
      "februari" to Calendar.FEBRUARY,
      "maret" to Calendar.MARCH,
      "april" to Calendar.APRIL,
      "mei" to Calendar.MAY,
      "juni" to Calendar.JUNE,
      "juli" to Calendar.JULY,
      "agustus" to Calendar.AUGUST,
      "september" to Calendar.SEPTEMBER,
      "oktober" to Calendar.OCTOBER,
      "november" to Calendar.NOVEMBER,
      "desember" to Calendar.DECEMBER,
    )

  fun search(
    rawQuery: String,
    candidates: List<MediaItemEntity>,
    nowMillis: Long = System.currentTimeMillis(),
  ): SmartSearchResult {
    val analysis = dictionary.analyze(rawQuery)
    if (analysis.normalizedQuery.isBlank()) {
      return SmartSearchResult(analysis = analysis, matches = emptyList())
    }

    val tokens =
      analysis.normalizedQuery
        .split(" ")
        .filter { it.length >= 2 && it !in setOf("di", "yang", "dan", "atau", "lalu") }

    val timeRange = resolveTimeRange(analysis.detectedTimePhrase, analysis.normalizedQuery, nowMillis)

    val scored =
      candidates.mapNotNull { item ->
        // Hard filter on media type if user asked specifically for foto/video/screenshot
        when (analysis.detectedMediaType) {
          "IMAGE" -> if (item.isVideo) return@mapNotNull null
          "VIDEO" -> if (!item.isVideo) return@mapNotNull null
          "SCREENSHOT" ->
            if (!item.relativePath.contains("screenshot", ignoreCase = true) &&
              !item.bucketDisplayName.contains("screenshot", ignoreCase = true)
            ) {
              return@mapNotNull null
            }
        }

        // Hard filter on time window if detected
        if (timeRange != null && item.dateTakenMillis !in timeRange) {
          return@mapNotNull null
        }

        // Location filter if user typed "di <city>"
        val locHint = analysis.detectedLocationHint
        if (!locHint.isNullOrBlank()) {
          val matchesLoc =
            item.locationName.contains(locHint, ignoreCase = true) ||
              item.relativePath.contains(locHint, ignoreCase = true) ||
              item.bucketDisplayName.contains(locHint, ignoreCase = true) ||
              item.ocrText.contains(locHint, ignoreCase = true)
          if (!matchesLoc) return@mapNotNull null
        }

        // If query was purely type + time/location (e.g. "foto bulan lalu", "video di Bandung"), accept!
        val semanticTokens =
          tokens.filterNot { tok ->
            tok in dictionary.mediaTypes.keys ||
              tok in setOf("hari", "ini", "kemarin", "minggu", "bulan", "tahun") ||
              tok == locHint?.lowercase() ||
              monthMap.containsKey(tok) ||
              tok.matches(Regex("\\d{4}"))
          }

        if (semanticTokens.isEmpty() && analysis.matchedConcepts.isEmpty()) {
          return@mapNotNull item to 10
        }

        var score = 0
        val haystackId = item.aiLabelsId.lowercase()
        val haystackEn = item.aiLabelsEn.lowercase()
        val haystackOcr = item.ocrText.lowercase()
        val haystackName = "${item.displayName} ${item.bucketDisplayName} ${item.locationName}".lowercase()

        for (concept in analysis.matchedConcepts) {
          if (haystackId.contains(concept.labelId.lowercase())) score += 25
          if (concept.englishLabels.any { haystackEn.contains(it.lowercase()) }) score += 20
          if (concept.keywords.any { haystackOcr.contains(it) || haystackName.contains(it) }) {
            score += 18
          }
        }

        for (tok in semanticTokens) {
          if (haystackOcr.contains(tok)) score += 22
          if (haystackId.contains(tok)) score += 15
          if (haystackEn.contains(tok)) score += 12
          if (haystackName.contains(tok)) score += 10
        }

        if (score > 0) item to score else null
      }

    return SmartSearchResult(
      analysis = analysis,
      matches = scored.sortedByDescending { it.second }.map { it.first },
    )
  }

  private fun resolveTimeRange(
    phrase: String?,
    normalizedQuery: String,
    nowMillis: Long,
  ): LongRange? {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    when (phrase) {
      "TODAY" -> {
        setStartOfDay(cal)
        return cal.timeInMillis..nowMillis
      }
      "YESTERDAY" -> {
        cal.add(Calendar.DAY_OF_YEAR, -1)
        setStartOfDay(cal)
        val start = cal.timeInMillis
        setEndOfDay(cal)
        return start..cal.timeInMillis
      }
      "LAST_WEEK" -> {
        cal.add(Calendar.DAY_OF_YEAR, -7)
        setStartOfDay(cal)
        return cal.timeInMillis..nowMillis
      }
      "LAST_MONTH" -> {
        cal.add(Calendar.MONTH, -1)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        setStartOfDay(cal)
        val start = cal.timeInMillis
        cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
        setEndOfDay(cal)
        return start..cal.timeInMillis
      }
      "LAST_YEAR" -> {
        cal.add(Calendar.YEAR, -1)
        cal.set(Calendar.DAY_OF_YEAR, 1)
        setStartOfDay(cal)
        val start = cal.timeInMillis
        cal.set(Calendar.MONTH, Calendar.DECEMBER)
        cal.set(Calendar.DAY_OF_MONTH, 31)
        setEndOfDay(cal)
        return start..cal.timeInMillis
      }
    }

    // Check Indonesian month name or 4-digit year
    val tokens = normalizedQuery.split(" ")
    val year = tokens.firstOrNull { it.matches(Regex("(19|20)\\d{2}")) }?.toIntOrNull()
    val monthEntry = tokens.firstNotNullOfOrNull { tok -> monthMap[tok]?.let { tok to it } }
    if (monthEntry != null) {
      val targetYear = year ?: cal.get(Calendar.YEAR)
      cal.set(Calendar.YEAR, targetYear)
      cal.set(Calendar.MONTH, monthEntry.second)
      cal.set(Calendar.DAY_OF_MONTH, 1)
      setStartOfDay(cal)
      val start = cal.timeInMillis
      cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
      setEndOfDay(cal)
      return start..cal.timeInMillis
    }
    if (year != null) {
      cal.set(Calendar.YEAR, year)
      cal.set(Calendar.DAY_OF_YEAR, 1)
      setStartOfDay(cal)
      val start = cal.timeInMillis
      cal.set(Calendar.MONTH, Calendar.DECEMBER)
      cal.set(Calendar.DAY_OF_MONTH, 31)
      setEndOfDay(cal)
      return start..cal.timeInMillis
    }
    return null
  }

  private fun setStartOfDay(cal: Calendar) {
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
  }

  private fun setEndOfDay(cal: Calendar) {
    cal.set(Calendar.HOUR_OF_DAY, 23)
    cal.set(Calendar.MINUTE, 59)
    cal.set(Calendar.SECOND, 59)
    cal.set(Calendar.MILLISECOND, 999)
  }
}
