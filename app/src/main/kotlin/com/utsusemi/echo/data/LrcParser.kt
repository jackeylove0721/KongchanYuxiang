package com.utsusemi.echo.data

import com.utsusemi.echo.model.LyricLine

object LrcParser {

  private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
  private val metadataTagRegex = Regex("""\[[a-zA-Z]+:.*?]""")

  private const val TRANSLATION_MERGE_WINDOW_MS = 350L

  fun parse(lrcText: String?, tlyricText: String? = null): List<LyricLine> {
    val mainLines = parseSingle(lrcText).sortedBy { it.timeMs }
    val translationLines = parseSingle(tlyricText)
    if (mainLines.isEmpty()) return emptyList()
    if (translationLines.isEmpty()) return mainLines

    val translationsByTime = translationLines.filter { it.text.isNotBlank() }.sortedBy { it.timeMs }
    return mainLines.map { line ->
      val translation = findNearestTranslation(line.timeMs, translationsByTime)
      if (line.text.isBlank() && translation == null) line else line.copy(translation = translation)
    }
  }

  private fun findNearestTranslation(timeMs: Long, translations: List<LyricLine>): String? {
    if (translations.isEmpty()) return null
    var best: LyricLine? = null
    var bestDelta = Long.MAX_VALUE
    for (t in translations) {
      val delta = kotlin.math.abs(t.timeMs - timeMs)
      if (delta < bestDelta) {
        bestDelta = delta
        best = t
      }
      if (t.timeMs - timeMs > TRANSLATION_MERGE_WINDOW_MS) break
    }
    return if (bestDelta <= TRANSLATION_MERGE_WINDOW_MS) best?.text?.takeIf { it.isNotBlank() } else null
  }

  private fun parseSingle(lrcText: String?): List<LyricLine> {
    if (lrcText.isNullOrBlank()) return emptyList()
    val result = mutableListOf<LyricLine>()
    for (rawLine in lrcText.lineSequence()) {
      val line = rawLine.trimEnd()
      if (line.isBlank()) continue

      val matches = timeTagRegex.findAll(line).toList()
      if (matches.isEmpty()) continue // metadata tags like [ti:], [ar:], [by:] etc.

      // Text after the last timestamp; strip any residual metadata tags.
      val textStart = matches.last().range.last + 1
      var text = line.substring(textStart).trim()
      text = metadataTagRegex.replace(text, "").trim()

      for (m in matches) {
        val minutes = m.groupValues[1].toLong()
        val seconds = m.groupValues[2].toLong()
        val fracRaw = m.groupValues[3]
        val fraction = if (fracRaw.isEmpty()) 0L else parseFraction(fracRaw)
        val timeMs = (minutes * 60 + seconds) * 1000 + fraction
        result.add(LyricLine(timeMs = timeMs, text = text))
      }
    }
    return result
  }

  private fun parseFraction(frac: String): Long {
    // .xx -> centiseconds (x10), .xxx -> milliseconds, longer -> truncated to ms
    val padded = when (frac.length) {
      1 -> frac + "00"
      2 -> frac + "0"
      else -> frac.take(3).padEnd(3, '0')
    }
    return padded.toLongOrDefault(0L)
  }

  private fun String.toLongOrDefault(default: Long): Long = toLongOrNull() ?: default
}
