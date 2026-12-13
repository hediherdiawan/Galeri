package com.example.data.search

import android.content.Context
import com.example.R

data class SearchConcept(
  val id: String,
  val labelId: String,
  val englishLabels: List<String>,
  val keywords: List<String>,
)

data class DictionaryAnalysis(
  val normalizedQuery: String,
  val correctedTokens: Map<String, String>,
  val matchedConcepts: List<SearchConcept>,
  val detectedMediaType: String?,
  val detectedTimePhrase: String?,
  val detectedLocationHint: String?,
)

class IndonesianSearchDictionary(
  val typos: Map<String, String>,
  val concepts: List<SearchConcept>,
  val mediaTypes: Map<String, String>,
  val timePhrases: Map<String, String>,
) {

  fun analyze(rawQuery: String): DictionaryAnalysis {
    val cleaned = rawQuery.trim().lowercase().replace(Regex("\\s+"), " ")
    if (cleaned.isEmpty()) {
      return DictionaryAnalysis(
        normalizedQuery = "",
        correctedTokens = emptyMap(),
        matchedConcepts = emptyList(),
        detectedMediaType = null,
        detectedTimePhrase = null,
        detectedLocationHint = null,
      )
    }

    val rawTokens = cleaned.split(" ")
    val corrected = linkedMapOf<String, String>()
    val normalizedTokens =
      rawTokens.map { token ->
        val directTypo = typos[token]
        if (directTypo != null) {
          corrected[token] = directTypo
          directTypo
        } else {
          val fuzzy = findFuzzyKeywordMatch(token)
          if (fuzzy != null && fuzzy != token) {
            corrected[token] = fuzzy
            fuzzy
          } else {
            token
          }
        }
      }

    val normalizedQuery = normalizedTokens.joinToString(" ")

    val matchedMediaEntry =
      mediaTypes.entries.firstOrNull { (key, _) -> containsPhraseOrToken(normalizedQuery, key) }
    val detectedMediaType = matchedMediaEntry?.value

    val matchedTimeEntry =
      timePhrases.entries.firstOrNull { (key, _) -> containsPhraseOrToken(normalizedQuery, key) }
    val detectedTimePhrase = matchedTimeEntry?.value

    val locationMatch = Regex("\\bdi\\s+([a-z]+(?:\\s+[a-z]+)?)").find(normalizedQuery)
    val detectedLocationHint =
      locationMatch?.groupValues?.getOrNull(1)?.replaceFirstChar { it.uppercase() }

    // Strip resolved temporal phrases, location clauses, and media-type tokens before object/concept matching
    // so phrases like "bulan lalu" do not falsely trigger the "night" ("bulan" = moon) concept.
    var conceptQuery = normalizedQuery
    if (matchedTimeEntry != null) {
      conceptQuery = removePhrase(conceptQuery, matchedTimeEntry.key)
    }
    if (locationMatch != null) {
      conceptQuery = removePhrase(conceptQuery, locationMatch.value)
    }
    if (matchedMediaEntry != null) {
      conceptQuery = removePhrase(conceptQuery, matchedMediaEntry.key)
    }
    val conceptTokens = conceptQuery.split(" ").filter { it.isNotBlank() }

    val matchedConcepts =
      if (conceptTokens.isEmpty()) {
        emptyList()
      } else {
        concepts.filter { concept ->
          concept.keywords.any { kw -> containsPhraseOrToken(conceptQuery, kw) } ||
            concept.englishLabels.any { eng -> containsPhraseOrToken(conceptQuery, eng) }
        }
      }

    return DictionaryAnalysis(
      normalizedQuery = normalizedQuery,
      correctedTokens = corrected,
      matchedConcepts = matchedConcepts,
      detectedMediaType = detectedMediaType,
      detectedTimePhrase = detectedTimePhrase,
      detectedLocationHint = detectedLocationHint,
    )
  }

  private fun containsPhraseOrToken(text: String, phrase: String): Boolean {
    if (text.isBlank() || phrase.isBlank()) return false
    val pattern = Regex("(^|\\s)${Regex.escape(phrase)}(\$|\\s)")
    return pattern.containsMatchIn(text)
  }

  private fun removePhrase(text: String, phrase: String): String {
    if (text.isBlank() || phrase.isBlank()) return text
    return text
      .replace(Regex("(^|\\s)${Regex.escape(phrase)}(\$|\\s)"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  private fun findFuzzyKeywordMatch(token: String): String? {
    if (token.length < 4) return null
    val allKnown =
      buildList {
        concepts.forEach { addAll(it.keywords) }
        addAll(mediaTypes.keys)
        timePhrases.keys.forEach { phrase ->
          phrase.split(" ").filter { it.length >= 4 }.forEach(::add)
        }
      }.filter { !it.contains(" ") && it.length >= 4 }

    if (token in allKnown) return null
    return allKnown.firstOrNull { candidate -> levenshteinDistance(token, candidate) == 1 }
  }

  private fun levenshteinDistance(a: String, b: String): Int {
    if (kotlin.math.abs(a.length - b.length) > 1) return 2
    val dp = Array(a.length + 1) { IntArray(b.length + 1) }
    for (i in 0..a.length) dp[i][0] = i
    for (j in 0..b.length) dp[0][j] = j
    for (i in 1..a.length) {
      for (j in 1..b.length) {
        val cost = if (a[i - 1] == b[j - 1]) 0 else 1
        dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
      }
    }
    return dp[a.length][b.length]
  }

  companion object {
    fun fromContext(context: Context): IndonesianSearchDictionary {
      val jsonText =
        context.resources.openRawResource(R.raw.indonesian_search_dictionary).bufferedReader().use {
          it.readText()
        }
      return fromJsonString(jsonText)
    }

    @Suppress("UNCHECKED_CAST")
    fun fromJsonString(jsonText: String): IndonesianSearchDictionary {
      val root = SimpleJsonReader(jsonText).parseValue() as? Map<String, Any?> ?: emptyMap()

      val typos =
        (root["typos"] as? Map<String, Any?>)
          ?.mapValues { it.value?.toString().orEmpty() }
          ?: emptyMap()

      val concepts =
        (root["concepts"] as? List<*>)
          ?.mapNotNull { entry ->
            val obj = entry as? Map<String, Any?> ?: return@mapNotNull null
            SearchConcept(
              id = obj["id"]?.toString().orEmpty(),
              labelId = obj["labelId"]?.toString().orEmpty(),
              englishLabels =
                (obj["englishLabels"] as? List<*>)?.map { it.toString() }.orEmpty(),
              keywords = (obj["keywords"] as? List<*>)?.map { it.toString() }.orEmpty(),
            )
          }
          ?: emptyList()

      val mediaTypes =
        (root["mediaTypes"] as? Map<String, Any?>)
          ?.mapValues { it.value?.toString().orEmpty() }
          ?: emptyMap()

      val timePhrases =
        (root["timePhrases"] as? Map<String, Any?>)
          ?.mapValues { it.value?.toString().orEmpty() }
          ?: emptyMap()

      return IndonesianSearchDictionary(
        typos = typos,
        concepts = concepts,
        mediaTypes = mediaTypes,
        timePhrases = timePhrases,
      )
    }
  }
}

private class SimpleJsonReader(private val input: String) {
  private var pos = 0

  fun parseValue(): Any? {
    skipWhitespace()
    if (pos >= input.length) return null
    return when (input[pos]) {
      '{' -> parseObject()
      '[' -> parseArray()
      '"' -> parseString()
      't', 'f' -> parseBoolean()
      'n' -> parseNull()
      else -> parseNumber()
    }
  }

  private fun parseObject(): Map<String, Any?> {
    pos++ // '{'
    val map = linkedMapOf<String, Any?>()
    skipWhitespace()
    if (pos < input.length && input[pos] == '}') {
      pos++
      return map
    }
    while (pos < input.length) {
      skipWhitespace()
      val key = parseString()
      skipWhitespace()
      if (pos < input.length && input[pos] == ':') pos++
      val value = parseValue()
      map[key] = value
      skipWhitespace()
      if (pos < input.length && input[pos] == ',') {
        pos++
      } else {
        if (pos < input.length && input[pos] == '}') pos++
        break
      }
    }
    return map
  }

  private fun parseArray(): List<Any?> {
    pos++ // '['
    val list = mutableListOf<Any?>()
    skipWhitespace()
    if (pos < input.length && input[pos] == ']') {
      pos++
      return list
    }
    while (pos < input.length) {
      list.add(parseValue())
      skipWhitespace()
      if (pos < input.length && input[pos] == ',') {
        pos++
      } else {
        if (pos < input.length && input[pos] == ']') pos++
        break
      }
    }
    return list
  }

  private fun parseString(): String {
    if (pos < input.length && input[pos] == '"') pos++
    val sb = StringBuilder()
    while (pos < input.length) {
      val ch = input[pos++]
      when (ch) {
        '"' -> return sb.toString()
        '\\' -> {
          if (pos < input.length) {
            val esc = input[pos++]
            when (esc) {
              '"', '\\', '/' -> sb.append(esc)
              'b' -> sb.append('\b')
              'f' -> sb.append('\u000C')
              'n' -> sb.append('\n')
              'r' -> sb.append('\r')
              't' -> sb.append('\t')
              'u' -> {
                if (pos + 4 <= input.length) {
                  sb.append(input.substring(pos, pos + 4).toInt(16).toChar())
                  pos += 4
                }
              }
            }
          }
        }
        else -> sb.append(ch)
      }
    }
    return sb.toString()
  }

  private fun parseBoolean(): Boolean {
    return if (input.startsWith("true", pos)) {
      pos += 4
      true
    } else {
      pos += 5
      false
    }
  }

  private fun parseNull(): Any? {
    pos += 4
    return null
  }

  private fun parseNumber(): Number {
    val start = pos
    while (pos < input.length && input[pos] in "-0123456789.eE+") pos++
    val raw = input.substring(start, pos)
    return raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: 0
  }

  private fun skipWhitespace() {
    while (pos < input.length && input[pos].isWhitespace()) pos++
  }
}
