package com.utsusemi.echo.player

import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.Song
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidCloudLyricHelperTest {

  private val song = Song(
    id = "song-1",
    title = "Song Title",
    artist = "Artist Name",
    album = "Album Name",
    coverUrl = "",
    durationMs = 180_000L,
  )

  private fun parseJson(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

  private fun JsonObject.stringField(name: String): String = getValue(name).jsonPrimitive.content

  @Test
  fun detectIslandPlatformRecognizesManufacturersAndBrands() {
    val cases = mapOf(
      IslandPlatform.HYPEROS to listOf("Xiaomi", "Redmi", "POCO"),
      IslandPlatform.COLOROS to listOf("OPPO", "OnePlus", "Realme"),
      IslandPlatform.ORIGINOS to listOf("vivo", "iQOO"),
      IslandPlatform.FLYME to listOf("Meizu"),
      IslandPlatform.MAGIC_HARMONY to listOf("Honor", "Huawei"),
      IslandPlatform.UNIVERSAL to listOf("Google", "Samsung", "Sony", "Nothing", ""),
    )
    for ((expected, brands) in cases) {
      for (brand in brands) {
        assertEquals(brand, expected, FluidCloudLyricHelper.detectIslandPlatform(brand, ""))
        assertEquals(brand, expected, FluidCloudLyricHelper.detectIslandPlatform("", brand))
      }
    }
  }

  @Test
  fun detectIslandPlatformRecognizesRomInDisplay() {
    val cases = mapOf(
      "HyperOS" to IslandPlatform.HYPEROS,
      "MIUI" to IslandPlatform.HYPEROS,
      "ColorOS" to IslandPlatform.COLOROS,
      "OriginOS" to IslandPlatform.ORIGINOS,
      "Flyme" to IslandPlatform.FLYME,
      "MagicOS" to IslandPlatform.MAGIC_HARMONY,
      "HarmonyOS" to IslandPlatform.MAGIC_HARMONY,
    )
    for ((rom, expected) in cases) {
      assertEquals(rom, expected, FluidCloudLyricHelper.detectIslandPlatform("", "", "Build $rom 1.0"))
    }
  }

  @Test
  fun platformDisplayNameIsNonBlankForEveryPlatform() {
    for (platform in IslandPlatform.entries) {
      assertTrue(platform.name, FluidCloudLyricHelper.platformDisplayName(platform).isNotBlank())
    }
  }

  @Test
  fun buildHyperOsFocusMediaJsonSharesSongAndShowsTrimmedLyric() {
    val lyric = LyricLine(timeMs = 0L, text = "  Hello  ", translation = "你好")
    val params = parseJson(
      FluidCloudLyricHelper.buildHyperOsFocusMediaJson(song, lyric, enabled = true, showBilingual = true),
    ).getValue("param_v2").jsonObject
    val share = params.getValue("param_island").jsonObject.getValue("shareData").jsonObject

    assertEquals("Song Title", share.stringField("title"))
    assertEquals("Artist Name", share.stringField("content"))
    assertEquals("https://music.163.com/song?id=song-1", share.stringField("shareContent"))
    assertEquals("Hello", params.stringField("aodTitle"))
    assertEquals("Hello", params.stringField("ticker"))
  }

  @Test
  fun buildHyperOsFocusMediaJsonUsesSongDetailsWithoutActiveLyric() {
    val localSong = song.copy(source = "local")
    val params = parseJson(
      FluidCloudLyricHelper.buildHyperOsFocusMediaJson(localSong, null, enabled = true, showBilingual = false),
    ).getValue("param_v2").jsonObject
    val share = params.getValue("param_island").jsonObject.getValue("shareData").jsonObject

    assertEquals("Song Title", share.stringField("title"))
    assertEquals("Artist Name", share.stringField("content"))
    assertEquals("Song Title - Artist Name", share.stringField("shareContent"))
    assertEquals("Song Title", params.stringField("aodTitle"))
    assertEquals("Song Title - Artist Name", params.stringField("ticker"))
  }

  @Test
  fun buildHyperOsFocusMediaJsonHandlesDisabledLyricsAndMissingArtistOrId() {
    val track = song.copy(id = " ", artist = "")
    val lyric = LyricLine(timeMs = 0L, text = "Hidden")
    val params = parseJson(
      FluidCloudLyricHelper.buildHyperOsFocusMediaJson(track, lyric, enabled = false, showBilingual = true),
    ).getValue("param_v2").jsonObject
    val share = params.getValue("param_island").jsonObject.getValue("shareData").jsonObject

    assertEquals("空蝉余响", share.stringField("content"))
    assertEquals("Song Title", share.stringField("shareContent"))
    assertEquals("Song Title", params.stringField("aodTitle"))
    assertEquals("Song Title", params.stringField("ticker"))
  }

  @Test
  fun formatLrcTimestampFormatsZeroAndMilliseconds() {
    assertEquals("[00:00.000]", FluidCloudLyricHelper.formatLrcTimestamp(0L))
    assertEquals("[01:05.432]", FluidCloudLyricHelper.formatLrcTimestamp(65_432L))
  }

  @Test
  fun formatLrcTimestampClampsNegativeToZero() {
    assertEquals("[00:00.000]", FluidCloudLyricHelper.formatLrcTimestamp(-500L))
  }

  @Test
  fun buildColorOsLyricInfoJsonWritesMetadataAndPlainLyrics() {
    val lyrics = listOf(
      LyricLine(timeMs = 10_000L, text = "Hello", translation = "你好"),
      LyricLine(timeMs = 20_000L, text = "World", translation = "世界"),
    )

    val json = parseJson(
      FluidCloudLyricHelper.buildColorOsLyricInfoJson(song, lyrics, includeTranslation = false),
    )

    assertEquals("Song Title", json.stringField("songName"))
    assertEquals("Artist Name", json.stringField("artist"))
    assertEquals("song-1", json.stringField("songId"))
    assertEquals("Album Name", json.stringField("album"))
    assertEquals(0, json.stringField("lyricType").toInt())
    assertFalse(json.stringField("noLyric").toBoolean())
    assertEquals("com.utsusemi.echo", json.stringField("provider"))

    val lyric = json.stringField("lyric")
    assertTrue(Regex("\\[\\d{2}:\\d{2}\\.\\d{3}\\]").containsMatchIn(lyric))
    assertEquals("[00:10.000]Hello\n[00:20.000]World", lyric)
    assertFalse(lyric.contains("你好"))
    assertFalse(lyric.contains("世界"))
  }

  @Test
  fun buildColorOsLyricInfoJsonIncludesTranslationWhenRequested() {
    val lyrics = listOf(
      LyricLine(timeMs = 10_000L, text = "Hello", translation = "你好"),
      LyricLine(timeMs = 20_000L, text = "World", translation = "世界"),
    )

    val json = parseJson(
      FluidCloudLyricHelper.buildColorOsLyricInfoJson(song, lyrics, includeTranslation = true),
    )

    assertTrue(json.containsKey("translation"))
    assertTrue(json.containsKey("translationLyric"))
    assertEquals("[00:10.000]你好\n[00:20.000]世界", json.stringField("translation"))
    assertEquals(json.stringField("translation"), json.stringField("translationLyric"))
    assertEquals("[00:10.000]Hello\n[00:20.000]World", json.stringField("lyric"))
  }

  @Test
  fun buildColorOsLyricInfoJsonOmitsTranslationWhenNotRequested() {
    val lyrics = listOf(LyricLine(timeMs = 10_000L, text = "Hello", translation = "你好"))

    val json = parseJson(
      FluidCloudLyricHelper.buildColorOsLyricInfoJson(song, lyrics, includeTranslation = false),
    )

    assertFalse(json.containsKey("translation"))
    assertFalse(json.containsKey("translationLyric"))
  }

  @Test
  fun buildColorOsLyricInfoJsonMarksEmptyLyricsAsNoLyric() {
    val json = parseJson(
      FluidCloudLyricHelper.buildColorOsLyricInfoJson(song, emptyList(), includeTranslation = true),
    )

    assertTrue(json.stringField("noLyric").toBoolean())
    assertEquals("", json.stringField("lyric"))
  }

  @Test
  fun resolveFluidCloudDisplayTextUsesBilingualLyricWhenEnabled() {
    val lyric = LyricLine(timeMs = 10_000L, text = "Hello", translation = "你好")

    val (title, subtitle) = FluidCloudLyricHelper.resolveFluidCloudDisplayText(
      song = song,
      activeLyric = lyric,
      enabled = true,
      showBilingual = true,
    )

    assertEquals("Hello", title)
    assertEquals("你好 · Song Title", subtitle)
  }

  @Test
  fun resolveFluidCloudDisplayTextFallsBackToSongLabelWhenBilingualDisabled() {
    val lyric = LyricLine(timeMs = 10_000L, text = "Hello", translation = "你好")

    val (title, subtitle) = FluidCloudLyricHelper.resolveFluidCloudDisplayText(
      song = song,
      activeLyric = lyric,
      enabled = true,
      showBilingual = false,
    )

    assertEquals("Hello", title)
    assertEquals("Song Title · Artist Name", subtitle)
  }

  @Test
  fun resolveFluidCloudDisplayTextFallsBackToSongLabelWhenTranslationMissing() {
    val lyric = LyricLine(timeMs = 10_000L, text = "Hello", translation = null)

    val (title, subtitle) = FluidCloudLyricHelper.resolveFluidCloudDisplayText(
      song = song,
      activeLyric = lyric,
      enabled = true,
      showBilingual = true,
    )

    assertEquals("Hello", title)
    assertEquals("Song Title · Artist Name", subtitle)
  }

  @Test
  fun resolveFluidCloudDisplayTextFallsBackToSongWhenDisabled() {
    val lyric = LyricLine(timeMs = 10_000L, text = "Hello", translation = "你好")

    val (title, subtitle) = FluidCloudLyricHelper.resolveFluidCloudDisplayText(
      song = song,
      activeLyric = lyric,
      enabled = false,
      showBilingual = true,
    )

    assertEquals("Song Title", title)
    assertEquals("Artist Name", subtitle)
  }

  @Test
  fun resolveFluidCloudDisplayTextFallsBackToSongWhenNoActiveLyric() {
    val (title, subtitle) = FluidCloudLyricHelper.resolveFluidCloudDisplayText(
      song = song,
      activeLyric = null,
      enabled = true,
      showBilingual = true,
    )

    assertEquals("Song Title", title)
    assertEquals("Artist Name", subtitle)
  }
}
