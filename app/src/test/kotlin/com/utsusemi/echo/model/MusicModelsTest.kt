package com.utsusemi.echo.model

import com.utsusemi.echo.data.remote.normalizeHttpsUrl
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicModelsTest {

  private val json = Json { ignoreUnknownKeys = true }

  @Test
  fun songRoundTrips() {
    val song = Song(
      id = "1861560266",
      title = "晴る",
      artist = "ヨルシカ",
      album = "晴る",
      coverUrl = "https://example.com/cover.jpg",
      durationMs = 215_000L,
      source = "netease",
      audioUrl = "https://example.com/preview.m4a",
      albumId = "123",
      mvId = "456",
    )

    assertEquals(song, json.decodeFromString<Song>(json.encodeToString(song)))
  }

  @Test
  fun songFillsDefaultsForMissingOptionalFields() {
    val song = json.decodeFromString<Song>(
      """{"id":"1","title":"t","artist":"a","album":"al","coverUrl":"","durationMs":1000}""",
    )

    assertEquals("netease", song.source)
    assertNull(song.audioUrl)
    assertEquals("", song.albumId)
    assertEquals("", song.mvId)
  }

  @Test
  fun onlinePlaylistRoundTrips() {
    val playlist = OnlinePlaylist(
      id = "3778678",
      name = "热歌榜",
      coverUrl = "https://example.com/cover.jpg",
      playCount = 2_570_000L,
      trackCount = 200,
      description = "每日更新",
      updateFrequency = "每天更新",
    )

    assertEquals(playlist, json.decodeFromString<OnlinePlaylist>(json.encodeToString(playlist)))
  }

  @Test
  fun userPlaylistRoundTripsWithNestedSongs() {
    val playlist = UserPlaylist(
      id = "local_1",
      name = "深夜循环",
      coverUrl = "https://example.com/cover.jpg",
      songs = listOf(
        Song("1", "First", "Artist A", "Album A", "https://example.com/1.jpg", 100L),
        Song("2", "Second", "Artist B", "Album B", "https://example.com/2.jpg", 200L, source = "itunes"),
      ),
      isCollectedOnline = true,
      sourceLabel = "在线歌单",
    )

    assertEquals(playlist, json.decodeFromString<UserPlaylist>(json.encodeToString(playlist)))
  }

  @Test
  fun customAudioSourceRoundTrips() {
    val source = CustomAudioSource(
      id = "custom_1",
      name = "我的音源",
      urlTemplate = "https://api.example.com/song?id={id}",
      urlJsonPath = "data.url",
      headers = mapOf("X-Key" to "value", "Authorization" to "Bearer token"),
      quality = "128",
      enabled = false,
    )

    assertEquals(source, json.decodeFromString<CustomAudioSource>(json.encodeToString(source)))
  }

  @Test
  fun customAudioSourceFillsDefaultsForMissingOptionalFields() {
    val source = json.decodeFromString<CustomAudioSource>(
      """{"id":"custom_1","name":"Minimal","urlTemplate":"https://api.example.com/{id}"}""",
    )

    assertEquals("", source.urlJsonPath)
    assertTrue(source.headers.isEmpty())
    assertEquals("320", source.quality)
    assertTrue(source.enabled)
    assertEquals(CustomSourceType.HTTP_TEMPLATE, source.sourceType)
    assertEquals("", source.scriptContent)
    assertEquals("", source.version)
    assertEquals("", source.author)
    assertEquals("", source.description)
  }

  @Test
  fun lxScriptSourceRoundTrips() {
    val source = CustomAudioSource(
      id = "lx_1",
      name = "星海音乐源",
      urlTemplate = "lx://script",
      quality = "320k",
      sourceType = CustomSourceType.LX_JS_SCRIPT,
      scriptContent = "globalThis.lx.on('request', () => {})",
      version = "1.2.0",
      author = "echo",
      description = "支持网易云",
    )

    assertEquals(source, json.decodeFromString<CustomAudioSource>(json.encodeToString(source)))
  }

  @Test
  fun netEaseAccountRoundTrips() {
    val account = NetEaseAccount(
      userId = 12345L,
      nickname = "听歌的人",
      avatarUrl = "https://example.com/avatar.jpg",
      cookie = "MUSIC_U=abc123; __csrf=xyz",
      vipType = 2,
    )

    assertEquals(account, json.decodeFromString<NetEaseAccount>(json.encodeToString(account)))
  }

  @Test
  fun netEaseAccountIsLoggedIn() {
    // A cookie containing MUSIC_U= means logged in.
    assertTrue(NetEaseAccount(cookie = "MUSIC_U=abc123; __csrf=xyz").isLoggedIn)

    // A non-blank cookie plus a positive userId also means logged in,
    // even when the cookie does not contain MUSIC_U=.
    assertTrue(NetEaseAccount(cookie = "__csrf=xyz", userId = 12345L).isLoggedIn)

    // Empty / blank account is not logged in.
    assertFalse(NetEaseAccount().isLoggedIn)
    assertFalse(NetEaseAccount(cookie = "   ", userId = 12345L).isLoggedIn)
    assertFalse(NetEaseAccount(cookie = "__csrf=xyz").isLoggedIn)
  }

  @Test
  fun appSettingsRoundTrips() {
    val settings = AppSettings(
      audioSourceMode = AudioSourceMode.ITUNES_FALLBACK,
      showBilingualLyrics = false,
      lyricFontScale = 1.25f,
    )

    assertEquals(settings, json.decodeFromString<AppSettings>(json.encodeToString(settings)))
  }

  @Test
  fun legacySettingsDefaultToOfficialFirstRegardlessOfAudioSourceMode() {
    val settings = json.decodeFromString<AppSettings>("""{"audioSourceMode":"CUSTOM_FIRST"}""")
    assertEquals(AudioSourceMode.CUSTOM_FIRST, settings.audioSourceMode)
    assertEquals(PlaybackSourcePriority.OFFICIAL_FIRST, settings.playbackSourcePriority)
  }

  @Test
  fun playbackSourcePrioritiesRoundTripInSettings() {
    PlaybackSourcePriority.entries.forEach { priority ->
      val settings = AppSettings(playbackSourcePriority = priority)
      assertEquals(settings, json.decodeFromString<AppSettings>(json.encodeToString(settings)))
    }
  }

  @Test
  fun appSettingsDynamicColorDefaultsToTrue() {
    assertTrue(AppSettings().dynamicColorEnabled)

    val settings = AppSettings(
      audioSourceMode = AudioSourceMode.CUSTOM_FIRST,
      showBilingualLyrics = false,
      lyricFontScale = 1.5f,
      dynamicColorEnabled = false,
    )
    assertFalse(settings.dynamicColorEnabled)
    assertEquals(settings, json.decodeFromString<AppSettings>(json.encodeToString(settings)))
  }

  @Test
  fun appSettingsDecodesOldJsonWithoutDynamicColorEnabled() {
    val oldJson =
      """{"audioSourceMode":"NETEASE_ACCOUNT","showBilingualLyrics":false,"lyricFontScale":1.1}"""
    val settings = json.decodeFromString<AppSettings>(oldJson)

    assertEquals(AudioSourceMode.NETEASE_ACCOUNT, settings.audioSourceMode)
    assertFalse(settings.showBilingualLyrics)
    assertEquals(1.1f, settings.lyricFontScale, 0.0001f)
    assertTrue(settings.dynamicColorEnabled)
  }

  @Test
  fun audioSourceModeRoundTripsForEveryEntry() {
    AudioSourceMode.entries.forEach { mode ->
      val encoded = json.encodeToString(mode)
      assertEquals("\"${mode.name}\"", encoded)
      assertEquals(mode, json.decodeFromString<AudioSourceMode>(encoded))
    }
  }

  @Test
  fun normalizeHttpsUrlUpgradesHttpAndPreservesOtherSchemes() {
    assertEquals("https://example.com/a", normalizeHttpsUrl("http://example.com/a"))
    assertEquals("https://example.com/a", normalizeHttpsUrl("https://example.com/a"))
    assertEquals("ftp://example.com/a", normalizeHttpsUrl("ftp://example.com/a"))
  }

  @Test
  fun normalizeHttpsUrlHandlesNullOrBlankSafely() {
    assertEquals("", normalizeHttpsUrl(null))
    assertEquals("", normalizeHttpsUrl(""))
    assertEquals("", normalizeHttpsUrl("   "))
  }

  @Test
  fun modelDefaultsAreSane() {
    val settings = AppSettings()
    assertEquals(AudioSourceMode.METING_PRIMARY, settings.audioSourceMode)
    assertTrue(settings.showBilingualLyrics)
    assertEquals(1.0f, settings.lyricFontScale, 0.0001f)

    val playlist = OnlinePlaylist(id = "id", name = "name", coverUrl = "")
    assertEquals(0L, playlist.playCount)
    assertEquals(0, playlist.trackCount)
    assertEquals("", playlist.description)
    assertEquals("", playlist.updateFrequency)

    val userPlaylist = UserPlaylist(id = "id", name = "name")
    assertEquals("", userPlaylist.coverUrl)
    assertTrue(userPlaylist.songs.isEmpty())
    assertFalse(userPlaylist.isCollectedOnline)
    assertEquals("自建歌单", userPlaylist.sourceLabel)

    val song = Song(id = "id", title = "t", artist = "a", album = "al", coverUrl = "", durationMs = 0L)
    assertEquals("netease", song.source)
    assertNull(song.audioUrl)
  }

  @Test
  fun resolvedArtistsPrefersExplicitArtistListOverArtistString() {
    val explicit = listOf(
      ArtistRef(id = "100", name = "ヨルシカ"),
      ArtistRef(id = "200", name = "Guest Artist"),
    )
    val song = Song(
      id = "1",
      title = "t",
      artist = "Should Be Ignored / Also Ignored",
      album = "al",
      coverUrl = "",
      durationMs = 1_000L,
      artists = explicit,
    )

    assertEquals(explicit, song.resolvedArtists())
  }

  @Test
  fun resolvedArtistsSplitsArtistStringOnAllSeparatorsAndTrims() {
    val song = Song(
      id = "1",
      title = "t",
      artist = "  Artist A / Artist B、Artist C, Artist D & Artist E  ",
      album = "al",
      coverUrl = "",
      durationMs = 1_000L,
    )

    assertEquals(
      listOf(
        ArtistRef(name = "Artist A"),
        ArtistRef(name = "Artist B"),
        ArtistRef(name = "Artist C"),
        ArtistRef(name = "Artist D"),
        ArtistRef(name = "Artist E"),
      ),
      song.resolvedArtists(),
    )
  }

  @Test
  fun resolvedArtistsReturnsEmptyForBlankArtistWithNoExplicitList() {
    val song = Song(
      id = "1",
      title = "t",
      artist = "   ",
      album = "al",
      coverUrl = "",
      durationMs = 1_000L,
    )

    assertTrue(song.resolvedArtists().isEmpty())
  }

  @Test
  fun effectiveCoverUrlPrefersSongSpecificKeyOverAlbumAndOriginal() {
    val song = Song(
      id = "42",
      title = "t",
      artist = "a",
      album = "Album Name",
      coverUrl = "https://example.com/original.jpg",
      durationMs = 1_000L,
      source = "netease",
    )
    val covers = mapOf(
      songCoverKey(song) to "https://example.com/song-specific.jpg",
      albumCoverKey(song.album) to "https://example.com/album.jpg",
    )

    assertEquals("https://example.com/song-specific.jpg", song.effectiveCoverUrl(covers))
  }

  @Test
  fun effectiveCoverUrlMatchesAlbumKeyCaseInsensitivelyAndTrimmed() {
    val song = Song(
      id = "42",
      title = "t",
      artist = "a",
      album = "  MiXeD  Album  ",
      coverUrl = "https://example.com/original.jpg",
      durationMs = 1_000L,
    )

    // albumCoverKey normalizes case and surrounding whitespace, so differently
    // cased / padded spellings of the album resolve to the same lookup key.
    assertEquals(albumCoverKey("mixed  album"), albumCoverKey(song.album))
    val covers = mapOf(albumCoverKey("MIXED  ALBUM") to "https://example.com/album.jpg")

    assertEquals("https://example.com/album.jpg", song.effectiveCoverUrl(covers))
  }

  @Test
  fun effectiveCoverUrlFallsBackToOriginalWhenNoCustomKeyExists() {
    val song = Song(
      id = "42",
      title = "t",
      artist = "a",
      album = "Album Name",
      coverUrl = "https://example.com/original.jpg",
      durationMs = 1_000L,
    )

    assertEquals("https://example.com/original.jpg", song.effectiveCoverUrl(emptyMap()))
    assertEquals(
      "https://example.com/original.jpg",
      song.effectiveCoverUrl(mapOf("unrelated-key" to "https://example.com/other.jpg")),
    )
  }

  @Test
  fun appSettingsLyricIslandFieldsRoundTrip() {
    val settings = AppSettings(
      audioSourceMode = AudioSourceMode.CUSTOM_FIRST,
      showBilingualLyrics = false,
      lyricFontScale = 1.4f,
      dynamicColorEnabled = false,
      lyricIslandEnabled = true,
      lyricIslandOffsetYDp = 24,
    )

    val decoded = json.decodeFromString<AppSettings>(json.encodeToString(settings))
    assertEquals(settings, decoded)
    assertTrue(decoded.lyricIslandEnabled)
    assertEquals(24, decoded.lyricIslandOffsetYDp)
  }

  @Test
  fun appSettingsDecodesOldJsonWithoutLyricIslandFieldsUsingDefaults() {
    val oldJson =
      """{"audioSourceMode":"NETEASE_ACCOUNT","showBilingualLyrics":false,"lyricFontScale":1.1,"dynamicColorEnabled":false}"""
    val settings = json.decodeFromString<AppSettings>(oldJson)

    assertFalse(settings.lyricIslandEnabled)
    assertEquals(6, settings.lyricIslandOffsetYDp)
    assertEquals(AudioSourceMode.NETEASE_ACCOUNT, settings.audioSourceMode)
    assertFalse(settings.dynamicColorEnabled)
  }

  @Test
  fun appSettingsDecodesOldJsonWithoutUpdateFieldsUsingDefaults() {
    val oldJson =
      """{"audioSourceMode":"NETEASE_ACCOUNT","showBilingualLyrics":false,"lyricFontScale":1.1,"dynamicColorEnabled":false,"lyricIslandEnabled":true,"lyricIslandOffsetYDp":12}"""
    val settings = json.decodeFromString<AppSettings>(oldJson)

    assertEquals("jackeylove0721/KongchanYuxiang", settings.updateRepo)
    assertTrue(settings.autoCheckUpdates)
    assertEquals("", settings.updateMirrorPrefix)
    assertEquals("", settings.ignoredUpdateTag)
    assertEquals(AudioSourceMode.NETEASE_ACCOUNT, settings.audioSourceMode)
    assertTrue(settings.lyricIslandEnabled)
    assertEquals(12, settings.lyricIslandOffsetYDp)
  }

  @Test
  fun playModeHeartbeatSerializesByName() {
    assertEquals("\"HEARTBEAT\"", json.encodeToString(PlayMode.HEARTBEAT))
    assertEquals(PlayMode.HEARTBEAT, json.decodeFromString<PlayMode>("\"HEARTBEAT\""))
    assertEquals(4, PlayMode.entries.size)
  }

  @Test
  fun onlinePlaylistSpecialTypeDefaultsToZero() {
    val playlist = json.decodeFromString<OnlinePlaylist>(
      """{"id":"1","name":"n","coverUrl":""}""",
    )

    assertEquals(0, playlist.specialType)
    assertEquals(0, OnlinePlaylist(id = "1", name = "n", coverUrl = "").specialType)
  }

  @Test
  fun artistAlbumRoundTrips() {
    val album = ArtistAlbum(
      id = "album_1",
      name = "Album",
      coverUrl = "https://example.com/album.jpg",
      publishTime = 1_700_000_000_000L,
      trackCount = 12,
      subType = "EP",
    )

    assertEquals(album, json.decodeFromString<ArtistAlbum>(json.encodeToString(album)))
  }
}
