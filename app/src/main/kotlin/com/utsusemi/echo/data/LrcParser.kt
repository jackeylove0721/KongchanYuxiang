package com.utsusemi.echo.data

import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.LyricWord
import kotlin.math.abs

object LrcParser {

  private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
  private val metadataTagRegex = Regex("""\[[a-zA-Z]+:.*?]""")
  private val yrcLineRegex = Regex("""^\[(\d+),\d+]""")
  private val yrcWordRegex = Regex("""\((\d+),(\d+),\d+\)""")

  private const val TRANSLATION_MERGE_WINDOW_MS = 350L

  fun parse(
    lrcText: String?,
    tlyricText: String? = null,
    romalrcText: String? = null,
    yrcText: String? = null,
  ): List<LyricLine> {
    val yrcLines = parseYrc(yrcText)
    val mainLines = parseSingle(lrcText).sortedBy { it.timeMs }.ifEmpty { yrcLines }
    if (mainLines.isEmpty()) return emptyList()
    val translations = parseSingle(tlyricText).filter { it.text.isNotBlank() }.sortedBy { it.timeMs }
    val romaji = parseSingle(romalrcText).filter { it.text.isNotBlank() }.sortedBy { it.timeMs }
    if (translations.isEmpty() && romaji.isEmpty() && yrcLines.isEmpty()) return mainLines

    return mainLines.map { line ->
      line.copy(
        translation = translations.nearest(line.timeMs)?.text,
        romaji = romaji.nearest(line.timeMs)?.text,
        words = line.words.ifEmpty { yrcLines.nearest(line.timeMs)?.words.orEmpty() },
      )
    }
  }

  private fun List<LyricLine>.nearest(timeMs: Long): LyricLine? {
    val index = binarySearchBy(timeMs) { it.timeMs }
    if (index >= 0) return this[index]
    val insertion = -index - 1
    val before = getOrNull(insertion - 1)
    val after = getOrNull(insertion)
    val closest = when {
      before == null -> after
      after == null -> before
      timeMs - before.timeMs <= after.timeMs - timeMs -> before
      else -> after
    }
    return closest?.takeIf { abs(it.timeMs - timeMs) <= TRANSLATION_MERGE_WINDOW_MS }
  }

  private fun parseYrc(yrcText: String?): List<LyricLine> {
    if (yrcText.isNullOrBlank()) return emptyList()
    val lines = mutableListOf<LyricLine>()
    for (rawLine in yrcText.lineSequence()) {
      val line = rawLine.trim()
      val header = yrcLineRegex.find(line) ?: continue
      val timeMs = header.groupValues[1].toLongOrNull() ?: continue
      // Word times are absolute. Slice between timing tags to keep spaces and literal parentheses.
      val tags = yrcWordRegex.findAll(line, header.range.last + 1).toList()
      val words = tags.mapIndexedNotNull { index, tag ->
        val start = tag.groupValues[1].toLongOrNull() ?: return@mapIndexedNotNull null
        val duration = tag.groupValues[2].toLongOrNull() ?: return@mapIndexedNotNull null
        val end = tags.getOrNull(index + 1)?.range?.first ?: line.length
        val text = line.substring(tag.range.last + 1, end)
        if (text.isEmpty()) null else LyricWord(start, duration, text)
      }
      val text = words.joinToString("") { it.text }.trim()
      if (text.isNotEmpty()) lines.add(LyricLine(timeMs, text, words = words))
    }
    return lines.sortedBy { it.timeMs }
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
