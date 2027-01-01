package com.utsusemi.echo.data

import com.utsusemi.echo.data.local.SongFileDownload
import com.utsusemi.echo.data.remote.OpenMusicSourcesApi
import com.utsusemi.echo.data.remote.parseArchiveSearchJson
import com.utsusemi.echo.data.remote.parseAudiusTracksJson
import com.utsusemi.echo.data.remote.parseRadioStationsJson
import com.utsusemi.echo.data.remote.selectBestArchiveAudioUrl
import com.utsusemi.echo.model.DownloadProgress
import com.utsusemi.echo.model.DownloadedTrack
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.LyricWord
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.songStorageKey
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OpenMusicSourcesTest {
  @get:Rule val temp = TemporaryFolder()

  private fun song(source: String) = Song("42", "Track", "Artist", "Album", "", 10_000L, source)

  private fun api(reply: (HttpUrl) -> Pair<Int, String>): OpenMusicSourcesApi {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      val (code, body) = reply(request.url)
      Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code)
        .message("test").body(body.toResponseBody()).build()
    }.build()
    return OpenMusicSourcesApi(client)
  }

  @Test fun audiusUsesLargeArtworkAndNeverStoresAStreamUrl() {
    val root = Json.parseToJsonElement(
      """{"data":[null,{},{"id":"AX","title":"Track","duration":63,"genre":"Rock",
        "user":{"name":"Artist"},"artwork":{"480x480":"large","150x150":"small"},
        "stream_url":"https://example.org/transient"},{"id":"AY","artwork":{"150x150":"small"}}]}""",
    ).jsonObject
    val tracks = parseAudiusTracksJson(root)
    assertEquals(Song("AX", "Track", "Artist", "Rock", "large", 63_000L, "audius"), tracks.first())
    assertEquals("small", tracks.last().coverUrl)
    assertEquals("独立音乐", tracks.last().album)
    assertNull(tracks.first().audioUrl)
  }

  @Test fun audiusRetriesOneServerFailureAndResolvesFreshEachTime() = runTest {
    var calls = 0
    val api = api { url ->
      assertEquals("/v1/tracks/AX/stream", url.encodedPath)
      assertEquals("true", url.queryParameter("no_redirect"))
      assertEquals("UtsusemiEcho", url.queryParameter("app_name"))
      calls++
      if (calls == 1) 503 to "" else 200 to """{"data":"https://example.org/audio?token=$calls"}"""
    }
    assertEquals("https://example.org/audio?token=2", api.resolveAudiusStreamUrl("AX"))
    assertEquals("https://example.org/audio?token=3", api.resolveAudiusStreamUrl("AX"))
    val unavailable = api { calls++; 500 to "" }
    assertNull(unavailable.resolveAudiusStreamUrl("AX"))
    assertEquals(5, calls)
  }

  @Test fun archiveHandlesArrayFieldsAndEncodesEachPathSegment() {
    val search = Json.parseToJsonElement(
      """{"response":{"docs":[{"identifier":"mix","title":["Piano","B"],"creator":"Artist"},
        {"identifier":"two","title":"Track","creator":["Composer","Artist"]}]}}""",
    ).jsonObject
    val songs = parseArchiveSearchJson(search)
    assertEquals(
      Song("mix", "Piano", "Artist", "纯音乐", "https://archive.org/services/img/mix", 0L, "archive"),
      songs.first(),
    )
    assertEquals("Composer", songs.last().artist)
    assertEquals("Track", songs.last().title)
    val metadata = Json.parseToJsonElement(
      """{"files":[{"name":"mix_meta.xml"},{"name":"teaser_64kb.mp3"},{"name":"track.flac"},
        {"name":"track.m4a"},{"name":"../other.mp3"},{"name":"Disc 1/Part #2.mp3","format":"VBR MP3"}]}""",
    ).jsonObject
    assertEquals(
      "https://archive.org/download/mix/Disc%201/Part%20%232.mp3",
      selectBestArchiveAudioUrl("mix", metadata),
    )
    assertNull(selectBestArchiveAudioUrl("mix", search))
  }

  @Test fun archiveUsesLicensedSearchAndChecksMetadataBeforeResolution() = runTest {
    val api = api { url ->
      if (url.encodedPath == "/advancedsearch.php") {
        assertEquals("mediatype:audio AND licenseurl:* AND (piano live)", url.queryParameter("q"))
        assertEquals(listOf("identifier", "title", "creator"), url.queryParameterValues("fl[]"))
        200 to """{"response":{"docs":[]}}"""
      } else {
        val host = if (url.encodedPath == "/metadata/cc") "creativecommons.org" else "example.org"
        200 to """{"metadata":{"licenseurl":"https://$host/licenses/by/4.0/"},
          "files":[{"name":"a_64kb.mp3"},{"name":"b.ogg"},{"name":"c.m4a"}]}"""
      }
    }
    api.searchArchiveInstrumental("piano) OR (live")
    assertEquals("https://archive.org/download/cc/c.m4a", api.resolveArchiveStreamUrl("cc"))
    assertNull(api.resolveArchiveStreamUrl("other"))
  }

  @Test fun radioFiltersInvalidStreamsAndNormalizesOnlyTheFavicon() {
    val stations = Json.parseToJsonElement(
      """[{"stationuuid":"0","url_resolved":""},{"stationuuid":"1","url_resolved":"file:///test"},
        {"stationuuid":"2","url_resolved":"http://example.org/live.m3u8","name":" Jazz ",
        "country":"Japan","tags":"jazz,music,live","favicon":"http://example.org/icon.png"}]""",
    ).jsonArray
    assertEquals(
      Song("2", "Jazz", "Japan · jazz · music", "音乐电台", "https://example.org/icon.png", 0L,
        "radio", "http://example.org/live.m3u8"),
      parseRadioStationsJson(stations).single(),
    )
  }

  @Test fun curatedRadioFallsBackToAnotherMirrorAndDeduplicatesByUuid() = runTest {
    val api = api { url ->
      val country = url.queryParameter("countrycode")
      assertEquals(if (country == "CN") "6" else "4", url.queryParameter("limit"))
      assertEquals("music", url.queryParameter("tag"))
      if (url.host.startsWith("de1.")) 502 to "" else {
        assertEquals("fi1.api.radio-browser.info", url.host)
        200 to """[{"stationuuid":"shared","url_resolved":"https://example.org/shared"},
          {"stationuuid":"$country","url_resolved":"https://example.org/live"}]"""
      }
    }
    assertEquals(listOf("shared", "CN", "JP"), api.fetchCuratedMusicRadios().map { it.id })
  }

  @Test fun emptyQueryOrdersSourcesAndDeduplicatesOnlyWithinEachSource() {
    val full = song("netease")
    val preview = song("itunes")
    val audius = song("audius")
    val archive = song("archive")
    fun merge(vararg primary: Song) =
      mergeUnifiedSearchResults(primary.toList(), listOf(audius, audius.copy(title = "duplicate")), listOf(archive))
    assertEquals(listOf(audius, archive, full), merge(full, full))
    assertEquals(listOf(audius, archive), merge())
    assertEquals(listOf(audius, archive, preview), merge(preview))
    assertEquals(listOf(audius, archive, full, preview), merge(full, preview))
  }

  @Test fun cjkSearchDropsSingleCharacterNoiseAndRanksBothScriptsBeforeOtherSources() {
    val simplified = song("audius").copy(title = "周杰伦-七里香")
    val traditional = simplified.copy(id = "2", title = "髮如雪 Hair Like Snow", artist = "周杰倫 Jay Chou")
    val scattered = simplified.copy(id = "3", title = "倫與杰", artist = "周")
    val noise = simplified.copy(id = "4", title = "栃税協の歌（60周年記念ソング）")
    val partial = simplified.copy(id = "5", title = "我们是神的杰作 2025", album = "周杰伦")
    val primary = (1..30).map { song("netease").copy(id = it.toString()) }
    val matchingArchive = song("archive").copy(id = "a1", title = "周杰伦钢琴版")
    val noisyArchive = song("archive").copy(id = "a2", title = "211106 XZSavoy 23", artist = "Timothy Kao 高阿丹")
    val candidates = listOf(noise, scattered, simplified, partial, traditional, simplified)
    for (query in listOf("周杰伦", "周・傑 倫")) {
      assertEquals(
        listOf(simplified, traditional, scattered, matchingArchive) + primary,
        mergeUnifiedSearchResults(primary, candidates, listOf(noisyArchive, matchingArchive), query),
      )
    }
    assertEquals(listOf(traditional), mergeUnifiedSearchResults(emptyList(), candidates, emptyList(), "发如雪"))
    // Regression: searching 高橋優 must drop unrelated single-char Archive hits like Timothy Kao 高阿丹.
    val takahashiPrimary = listOf(song("netease").copy(id = "t1", title = "ヤキモチ", artist = "高橋優"))
    assertEquals(
      takahashiPrimary,
      mergeUnifiedSearchResults(takahashiPrimary, emptyList(), listOf(noisyArchive), "高橋優"),
    )
  }

  @Test fun latinSearchRanksPhrasesAboveSplitTokensAndRejectsSingleTokenNoise() {
    val split = song("audius").copy(title = "Chou live", album = "Jay")
    val exact = split.copy(id = "2", title = "JAY–Chou")
    val artist = split.copy(id = "3", title = "Track", artist = "Jay Chou")
    val partial = split.copy(id = "4", title = "Jay only")
    val unrelated = song("audius").copy(id = "5")
    val candidates = listOf(split, partial, exact, unrelated, artist)
    assertEquals(
      listOf(exact, artist, split),
      mergeUnifiedSearchResults(emptyList(), candidates, emptyList(), "Jay Chou"),
    )
    assertEquals(
      listOf(split, exact, artist),
      mergeUnifiedSearchResults(emptyList(), candidates, emptyList(), "chou"),
    )
    assertEquals(candidates, mergeUnifiedSearchResults(emptyList(), candidates, emptyList(), "  "))
  }

  @Test fun latinSearchRequiresSeventyPercentAndRanksCompleteMatchesFirst() {
    val partial = song("audius").copy(title = "lofi piano live")
    val complete = partial.copy(id = "2", album = "studio")
    val rejected = partial.copy(id = "3", title = "piano live")
    assertEquals(
      listOf(complete, partial),
      mergeUnifiedSearchResults(emptyList(), listOf(partial, rejected, complete), emptyList(), "lofi piano studio live"),
    )
    assertEquals(
      listOf(partial),
      mergeUnifiedSearchResults(emptyList(), listOf(rejected, partial), emptyList(), "lofi piano live"),
    )
  }

  @Test fun shortQueryTokensAreUsedWhenThereAreNoLongerWords() {
    val both = song("audius").copy(title = "X / Y")
    val onlyX = both.copy(id = "2", title = "X")
    assertEquals(listOf(both), mergeUnifiedSearchResults(emptyList(), listOf(onlyX, both), emptyList(), "x y"))
  }

  @Test fun downloadedTrackRoundTripsLyricsIncludingRomajiAndWordTiming() {
    val lyrics = listOf(LyricLine(100L, "音", "声音", "oto", listOf(LyricWord(100L, 240L, "音"))))
    val track = DownloadedTrack(song("audius"), "/downloads/a.mp3", 400L, 1000L, "/cover", Json.encodeToString(lyrics))
    val restored = Json.decodeFromString<DownloadedTrack>(Json.encodeToString(track))
    assertEquals(track, restored)
    assertEquals(lyrics, Json.decodeFromString<List<LyricLine>>(restored.lyricsJson))
    val key = songStorageKey(track.song)
    assertEquals("audius:42", key)
    val progress = DownloadProgress(key, track.song, 200L)
    assertEquals(0f, progress.fraction, 0f)
    assertEquals(0.5f, progress.copy(totalBytes = 400L).fraction, 0f)
    assertEquals(1f, progress.copy(totalBytes = 100L).fraction, 0f)
  }

  private fun downloadFixture(dir: File, publish: (DownloadProgress) -> Unit = {}): SongFileDownload {
    val song = song("audius").copy(audioUrl = "https://example.org/signed")
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body(ByteArray(131_075).toResponseBody("audio/flac".toMediaType())).build()
    }.build()
    return SongFileDownload(client, dir, DownloadProgress(songStorageKey(song), song), publish)
  }

  @Test fun downloadPublishes64KiBStepsAndCommitsWithoutLyricsOrSignedUrl() = runTest {
    val dir = temp.newFolder()
    val updates = mutableListOf<DownloadProgress>()
    val download = downloadFixture(dir) { updates.add(it) }
    val saved = mutableListOf<DownloadedTrack>()
    download.save("https://example.org/track", { throw IOException("offline lyrics") }) { saved.add(it) }
    val track = saved.single()
    assertNull(track.song.audioUrl)
    assertEquals("", track.lyricsJson)
    assertEquals(131_075L, track.fileSizeBytes)
    assertEquals(listOf(65_536L, 131_072L, 131_075L), updates.map { it.downloadedBytes })
    assertEquals(1f, updates.last().fraction, 0f)
    val file = dir.listFiles()!!.single()
    assertEquals("flac", file.extension)
    assertEquals(File(track.filePath), file)
    assertEquals(track.fileSizeBytes, file.length())
  }

  @Test fun cancellationAndFailedIndexWriteLeaveNoPartialOrUnindexedAudio() = runTest {
    val dir = temp.newFolder()
    val download = downloadFixture(dir)
    val ready = CompletableDeferred<Unit>()
    val job = launch {
      download.save("https://example.org/track", {
        ready.complete(Unit)
        awaitCancellation()
      }) { throw AssertionError("Unexpected commit") }
    }
    ready.await()
    assertEquals("part", dir.listFiles()!!.single().extension)
    job.cancelAndJoin()
    assertTrue(dir.listFiles()!!.isEmpty())
    val failure = runCatching {
      download.save("https://example.org/track", { emptyList() }) {
        assertTrue(File(it.filePath).exists())
        throw IOException("index unavailable")
      }
    }.exceptionOrNull()
    assertEquals("index unavailable", failure?.message)
    assertTrue(dir.listFiles()!!.isEmpty())
  }
}
