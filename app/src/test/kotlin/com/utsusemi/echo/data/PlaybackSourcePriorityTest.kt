package com.utsusemi.echo.data

import com.utsusemi.echo.data.remote.OnlineMusicApi
import com.utsusemi.echo.data.remote.OpenMusicSourcesApi
import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.AudioSourceMode
import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.PlaybackSourcePriority
import com.utsusemi.echo.model.Song
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSourcePriorityTest {
  private val song = Song("42", "Track", "Artist", "Album", "", 120_000L)
  private val audius = song.copy(source = "audius")
  private val catalogSongs = listOf("qq", "kugou", "kuwo").map { song.copy(source = it) }
  private val source = CustomAudioSource("custom", "Custom", "https://example.org/custom/{id}")
  private val account = "/api/song/enhance/player/url"
  private val meting = "/meting/"
  private val outer = "/song/media/outer/url"
  private val custom = "/custom/42"
  private val stream = "/v1/tracks/42/stream"
  private val preview = "/search"
  private val officialUrl = "https://example.org/full.mp3"
  private val customUrl = "https://example.org/custom.mp3"
  private val previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
  private val calls = mutableListOf<String>()
  private val clicks = mutableListOf<String>()
  private var settingsReads = 0
  private var cookieReads = 0
  private var download: String? = null

  // Intercept every request, including HEAD probes. Unconfigured endpoints fail offline.
  private val replies = mutableMapOf(
    custom to """{"url":"$customUrl"}""",
    preview to """{"results":[{"trackId":42,"previewUrl":"$previewUrl"}]}""",
  )
  private val client = OkHttpClient.Builder().addInterceptor { chain ->
    val request = chain.request()
    val path = request.url.encodedPath
    calls.add(path)
    if (path == account) assertEquals("MUSIC_U=test", request.header("Cookie"))
    else assertNull(request.header("Cookie"))
    val reply = replies[path]
    Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
      .code(if (reply == null) 404 else 200).message("test")
      .header("Content-Type", if (request.method == "HEAD") "audio/mpeg" else "application/json")
      .body(reply.orEmpty().toResponseBody()).build()
  }.build()

  private fun resolver(
    priority: PlaybackSourcePriority = PlaybackSourcePriority.OFFICIAL_FIRST,
    mode: AudioSourceMode = AudioSourceMode.METING_PRIMARY,
    cookie: String = "MUSIC_U=test",
    sources: List<CustomAudioSource> = listOf(source),
  ) = PlaybackUrlResolver(
    api = OnlineMusicApi(client),
    openSourcesApi = OpenMusicSourcesApi(client),
    lxScriptEngine = null,
    downloadedUrl = { download },
    notifyRadioClick = { clicks.add(it) },
    currentSettings = {
      settingsReads++
      AppSettings(audioSourceMode = mode, playbackSourcePriority = priority)
    },
    currentCustomSources = { sources },
    currentCookie = { cookieReads++; cookie },
  )

  @Test fun officialFirstReturnsAccountStreamEvenWithLegacyCustomMode() = runTest {
    replies[account] = """{"data":[{"url":"$officialUrl"}]}"""
    assertEquals(officialUrl, resolver(mode = AudioSourceMode.CUSTOM_FIRST).resolve(song))
    assertEquals(listOf(account), calls)
  }

  @Test fun officialFirstTriesFullStreamsThenCustomBeforeLegacyPreview() = runTest {
    assertEquals(customUrl, resolver(mode = AudioSourceMode.ITUNES_FALLBACK).resolve(song))
    assertEquals(listOf(account, meting, outer, custom), calls)
  }

  @Test fun directApiCallsRetainLegacyPreviewOrderByDefault() = runTest {
    assertEquals(previewUrl, OnlineMusicApi(client).resolveAudioUrl(song, AudioSourceMode.ITUNES_FALLBACK))
    assertEquals(listOf(preview), calls)
  }

  @Test fun previewIsLastAndNoFailedSourceIsRetried() = runTest {
    replies.remove(custom)
    assertEquals(previewUrl, resolver(mode = AudioSourceMode.NETEASE_ACCOUNT).resolve(song))
    assertEquals(listOf(account, meting, outer, custom, preview), calls)
  }

  @Test fun disabledSourcesAndBlankCookiesAreSkippedAndModeOverrideIsHonored() = runTest {
    val resolver = resolver(cookie = " ", sources = listOf(source.copy(enabled = false)))
    assertEquals(previewUrl, resolver.resolve(song, AudioSourceMode.NETEASE_OUTER))
    assertEquals(listOf(outer, meting, preview), calls)
  }

  @Test fun officialFirstReturnsMetingStreamAfterSuccessfulProbe() = runTest {
    replies[meting] = officialUrl
    replies["/full.mp3"] = ""
    assertEquals(officialUrl, resolver(cookie = "").resolve(song))
    assertEquals(listOf(meting, "/full.mp3"), calls)
  }

  @Test fun officialFirstUsesAudiusAndArchiveDirectlyAndFallsBackOnMiss() = runTest {
    val resolver = resolver()
    val archive = song.copy(source = "archive")
    replies[stream] = """{"data":"$officialUrl"}"""
    replies["/metadata/42"] = """{"metadata":{"licenseurl":"https://creativecommons.org/licenses/by/4.0/"},
      "files":[{"name":"track.mp3"}]}"""
    assertEquals(officialUrl, resolver.resolve(audius))
    assertEquals("https://archive.org/download/42/track.mp3", resolver.resolve(archive))
    replies.remove(stream)
    replies.remove("/metadata/42")
    assertEquals(customUrl, resolver.resolve(audius))
    assertEquals(customUrl, resolver.resolve(archive))
    assertEquals(listOf(stream, "/metadata/42", stream, custom, "/metadata/42", custom), calls)
  }

  @Test fun catalogTracksTryCustomDirectlyAndUseOnlyPreviewOnMiss() = runTest {
    for (priority in listOf(PlaybackSourcePriority.OFFICIAL_FIRST, PlaybackSourcePriority.CUSTOM_FIRST)) {
      val resolver = resolver(priority)
      for (track in catalogSongs) {
        calls.clear()
        replies[custom] = """{"url":"$customUrl"}"""
        assertEquals(customUrl, resolver.resolve(track))
        assertEquals(listOf(custom), calls)

        calls.clear()
        replies.remove(custom)
        assertEquals(previewUrl, resolver.resolve(track))
        assertEquals(listOf(custom, preview), calls)
      }
    }
    assertEquals(0, cookieReads)
  }

  @Test fun catalogTracksSkipCustomAndNetEaseInOfficialOnlyMode() = runTest {
    val resolver = resolver(PlaybackSourcePriority.OFFICIAL_ONLY)
    for (track in catalogSongs) {
      calls.clear()
      assertEquals(previewUrl, resolver.resolve(track))
      assertEquals(listOf(preview), calls)
    }
    assertEquals(0, cookieReads)
  }

  @Test fun itunesUsesItsOwnUrlAndTreatsBlankAsMissing() = runTest {
    val itunes = song.copy(source = "itunes", audioUrl = previewUrl)
    assertEquals(previewUrl, resolver().resolve(itunes))
    assertTrue(calls.isEmpty())
    assertEquals(customUrl, resolver().resolve(itunes.copy(audioUrl = " ")))
    assertEquals(customUrl, resolver(PlaybackSourcePriority.CUSTOM_FIRST).resolve(itunes))
    assertEquals(listOf(custom, custom), calls)
  }

  @Test fun customFirstShortCircuitsBeforeAccountOrAudius() = runTest {
    val resolver = resolver(PlaybackSourcePriority.CUSTOM_FIRST)
    assertEquals(customUrl, resolver.resolve(song))
    assertEquals(customUrl, resolver.resolve(audius))
    assertEquals(listOf(custom, custom), calls)
  }

  @Test fun customFailureFallsBackToAccountAndAudius() = runTest {
    replies.remove(custom)
    replies[account] = """{"data":[{"url":"$officialUrl"}]}"""
    replies[stream] = """{"data":"$officialUrl"}"""
    val resolver = resolver(PlaybackSourcePriority.CUSTOM_FIRST)
    assertEquals(officialUrl, resolver.resolve(song))
    assertEquals(officialUrl, resolver.resolve(audius))
    assertEquals(listOf(custom, account, custom, stream), calls)
  }

  @Test fun customFirstDoesNotRetryFailedCustomSourceInsideLegacyMode() = runTest {
    replies.remove(custom)
    val resolver = resolver(PlaybackSourcePriority.CUSTOM_FIRST, AudioSourceMode.CUSTOM_FIRST)
    assertEquals(previewUrl, resolver.resolve(song))
    assertEquals(listOf(custom, account, meting, outer, preview), calls)
  }

  @Test fun officialOnlyNeverCallsEnabledCustomSourceEvenWhenBuiltInsFail() = runTest {
    val resolver = resolver(PlaybackSourcePriority.OFFICIAL_ONLY, AudioSourceMode.CUSTOM_FIRST)
    assertEquals(previewUrl, resolver.resolve(song))
    assertNull(resolver.resolve(audius))
    assertNull(resolver.resolve(song.copy(source = "archive")))
    assertNull(resolver.resolve(song.copy(source = "itunes")))
    assertEquals(listOf(account, meting, outer, preview, stream, "/metadata/42"), calls)
  }

  @Test fun localDownloadsAndRadioBypassSettingsAndRemoteRequestsForEveryPriority() = runTest {
    val local = song.copy(source = "local", audioUrl = "content://music/42")
    val radio = song.copy(source = "radio", audioUrl = "https://example.org/live")
    for (priority in PlaybackSourcePriority.entries) {
      val resolver = resolver(priority)
      download = "file:///downloads/track.mp3"
      assertEquals(local.audioUrl, resolver.resolve(local))
      assertNull(resolver.resolve(local.copy(audioUrl = " ")))
      assertEquals(download, resolver.resolve(song))
      for (track in catalogSongs) assertEquals(download, resolver.resolve(track))
      assertEquals(download, resolver.resolve(radio))
      download = null
      assertEquals(radio.audioUrl, resolver.resolve(radio))
    }
    assertEquals(PlaybackSourcePriority.entries.map { radio.id }, clicks)
    assertEquals(0, settingsReads)
    assertTrue(calls.isEmpty())
  }
}
