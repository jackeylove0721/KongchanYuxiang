package com.utsusemi.echo.data

import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.LyricWord
import com.utsusemi.echo.ui.player.activeLyricIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

  @Test
  fun parsesStandardTimestampFormats() {
    val lines = LrcParser.parse(
      """
        [00:12.34]Centiseconds
        [01:23.456]Milliseconds
        [00:05]NoFraction
      """.trimIndent(),
    )

    assertEquals(
      listOf(
        LyricLine(timeMs = 5_000L, text = "NoFraction"),
        LyricLine(timeMs = 12_340L, text = "Centiseconds"),
        LyricLine(timeMs = 83_456L, text = "Milliseconds"),
      ),
      lines,
    )
  }

  @Test
  fun parsesMultipleTimestampsOnOneLine() {
    val lines = LrcParser.parse("[00:10.00][01:20.50]Repeated")

    assertEquals(
      listOf(
        LyricLine(timeMs = 10_000L, text = "Repeated"),
        LyricLine(timeMs = 80_500L, text = "Repeated"),
      ),
      lines,
    )
  }

  @Test
  fun skipsMetadataTags() {
    val lines = LrcParser.parse(
      """
        [ti:Song Title]
        [ar:Artist Name]
        [al:Album Name]
        [by:Some Body]
        [00:08.00]Real lyric[ti:residual]
      """.trimIndent(),
    )

    assertEquals(listOf(LyricLine(timeMs = 8_000L, text = "Real lyric")), lines)
  }

  @Test
  fun sortsLinesByTimeMs() {
    val lines = LrcParser.parse(
      """
        [01:00.00]Third
        [00:35.00]Second
        [00:10.00]First
      """.trimIndent(),
    )

    assertEquals(listOf(10_000L, 35_000L, 60_000L), lines.map { it.timeMs })
    assertEquals(listOf("First", "Second", "Third"), lines.map { it.text })
  }

  @Test
  fun sortsMultipleTimestampsFromSingleLine() {
    val lines = LrcParser.parse("[00:30.00][00:05.00]Same lyric")

    assertEquals(listOf(5_000L, 30_000L), lines.map { it.timeMs })
    assertTrue(lines.all { it.text == "Same lyric" })
  }

  @Test
  fun mergesNearestTranslationWithinWindow() {
    val lines = LrcParser.parse(
      lrcText = "[00:10.00]Hello\n[00:20.00]World",
      tlyricText = "[00:10.20]你好\n[00:19.80]世界",
    )

    assertEquals(2, lines.size)
    assertEquals("你好", lines[0].translation)
    assertEquals("世界", lines[1].translation)
  }

  @Test
  fun mergesTranslationAtExactly350msButNotBeyond() {
    val lines = LrcParser.parse(
      lrcText = "[00:10.00]Inside\n[00:20.00]Outside",
      tlyricText = "[00:10.35]边界内\n[00:20.36]边界外",
    )

    assertEquals("边界内", lines[0].translation)
    assertNull(lines[1].translation)
  }

  @Test
  fun doesNotMergeTranslationOutsideWindow() {
    val lines = LrcParser.parse(
      lrcText = "[00:05.00]Near\n[00:30.00]Far",
      tlyricText = "[00:05.10]近\n[00:31.00]远",
    )

    assertEquals("近", lines[0].translation)
    assertNull(lines[1].translation)
  }

  @Test
  fun leavesTranslationsNullWhenTranslationTrackIsBlankOrMissing() {
    val withoutTranslation = LrcParser.parse("[00:10.00]Only main")
    assertEquals(1, withoutTranslation.size)
    assertNull(withoutTranslation[0].translation)

    val withBlankTranslation = LrcParser.parse("[00:10.00]Only main", "[00:10.00]   ")
    assertNull(withBlankTranslation[0].translation)
  }

  @Test
  fun mergesNearestNonBlankRomajiIndependentlyOfTranslation() {
    val lines = LrcParser.parse(
      lrcText = "[00:01.000]夢\n[00:02.000]空\n[00:03.000]雨",
      tlyricText = "[00:01.100]梦",
      romalrcText = "[00:01.200]other\n[00:01.000]  \n[00:00.851]yu me\n[00:02.350]so ra\n[00:03.351]a me",
    )

    assertEquals("梦", lines[0].translation)
    assertEquals("yu me", lines[0].romaji)
    assertEquals("so ra", lines[1].romaji)
    assertNull(lines[1].translation)
    assertNull(lines[2].romaji)
  }

  @Test
  fun attachesAbsoluteYrcWordTimesWithoutReplacingMainTextOrTime() {
    val lines = LrcParser.parse(
      lrcText = "[00:01.000]Hello world!\n[00:02.000]Other",
      yrcText = "[1050,800](1050,300,0)Hello (1350,500,0)world\n[2400,100](2400,100,0)Far",
    )

    assertEquals(1_000L, lines[0].timeMs)
    assertEquals("Hello world!", lines[0].text)
    assertEquals(listOf(LyricWord(1050, 300, "Hello "), LyricWord(1350, 500, "world")), lines[0].words)
    assertTrue(lines[1].words.isEmpty())
  }

  @Test
  fun usesSortedYrcWhenLrcIsBlankAndSkipsMetadataAndMalformedLines() {
    val lines = LrcParser.parse(
      lrcText = " ",
      tlyricText = "[00:01.080]天空",
      romalrcText = "[00:01.000]so ra",
      yrcText = """
        {"t":0,"c":[{"tx":"Credits"}]}
        [2200,300](2200,300,0)雨
        [1000,500](1000,200,0)そ(1200,300,0)ら
        [1500,300]no timing
        [1900,200](9999999999999999999999,200,0)bad
      """.trimIndent(),
    )

    assertEquals(listOf(1000L, 2200L), lines.map { it.timeMs })
    assertEquals("そら", lines[0].text)
    assertEquals("天空", lines[0].translation)
    assertEquals("so ra", lines[0].romaji)
    assertEquals(LyricWord(1200, 300, "ら"), lines[0].words.last())
  }

  @Test
  fun returnsEmptyForNullInput() {
    assertTrue(LrcParser.parse(null).isEmpty())
    assertTrue(LrcParser.parse(null, "[00:01.00]Translation only").isEmpty())
  }

  @Test
  fun returnsEmptyForBlankInput() {
    assertTrue(LrcParser.parse("").isEmpty())
    assertTrue(LrcParser.parse("   \n\t\n").isEmpty())
  }

  @Test
  fun returnsEmptyForMalformedInput() {
    assertTrue(LrcParser.parse("[ti:Metadata only]").isEmpty())
    assertTrue(LrcParser.parse("plain text without tags").isEmpty())
    assertTrue(LrcParser.parse("[00:xx.00]Bad timestamp").isEmpty())
  }

  @Test
  fun ignoresMalformedLinesButKeepsValidOnes() {
    val lines = LrcParser.parse(
      """
        [ar:Artist]
        [00:xx.00]Broken
        [00:01.00]Good
      """.trimIndent(),
    )

    assertEquals(listOf(LyricLine(timeMs = 1_000L, text = "Good")), lines)
  }

  @Test
  fun activeLyricIndexReturnsMinusOneForEmptyLyrics() {
    assertEquals(-1, activeLyricIndex(emptyList(), 0L))
    assertEquals(-1, activeLyricIndex(emptyList(), 10_000L))
  }

  @Test
  fun activeLyricIndexReturnsMinusOneBeforeFirstTimestamp() {
    val lyrics = listOf(LyricLine(1_000L, "First"), LyricLine(2_000L, "Second"))

    assertEquals(-1, activeLyricIndex(lyrics, 0L))
    assertEquals(-1, activeLyricIndex(lyrics, 999L))
  }

  @Test
  fun activeLyricIndexReturnsLineIndexAtExactTimestamp() {
    val lyrics = listOf(
      LyricLine(1_000L, "First"),
      LyricLine(2_000L, "Second"),
      LyricLine(3_000L, "Third"),
    )

    assertEquals(0, activeLyricIndex(lyrics, 1_000L))
    assertEquals(1, activeLyricIndex(lyrics, 2_000L))
    assertEquals(2, activeLyricIndex(lyrics, 3_000L))
  }

  @Test
  fun activeLyricIndexReturnsEarlierLineBetweenTimestamps() {
    val lyrics = listOf(
      LyricLine(1_000L, "First"),
      LyricLine(2_000L, "Second"),
      LyricLine(3_000L, "Third"),
    )

    assertEquals(0, activeLyricIndex(lyrics, 1_500L))
    assertEquals(1, activeLyricIndex(lyrics, 2_999L))
  }

  @Test
  fun activeLyricIndexReturnsLastIndexPastFinalLine() {
    val lyrics = listOf(
      LyricLine(1_000L, "First"),
      LyricLine(2_000L, "Second"),
      LyricLine(3_000L, "Third"),
    )

    assertEquals(lyrics.lastIndex, activeLyricIndex(lyrics, 10_000L))
  }
}
