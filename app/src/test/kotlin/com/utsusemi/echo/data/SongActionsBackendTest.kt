package com.utsusemi.echo.data

import com.utsusemi.echo.data.remote.OnlineMusicApi
import com.utsusemi.echo.data.remote.parseMvUrlJson
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.SongMvInfo
import com.utsusemi.echo.player.computeInsertNextQueue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SongActionsBackendTest {
  private fun song(id: String) = Song(id, "Song $id", "Artist", "Album", "", 1000L)

  private fun apiWithResponses(body: (Request) -> String): OnlineMusicApi {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body(body(request).toResponseBody()).build()
    }.build()
    return OnlineMusicApi(client)
  }

  @Test fun mvUrlsPreserveHttpAndHttpsIncludingSignedQuery() {
    for (url in listOf("http://example.com/movie.mp4", "https://example.com/m.mp4?t=1&sig=a%2Fb")) {
      val root = Json.parseToJsonElement("""{"data":{"url":"$url"}}""").jsonObject
      assertEquals(url, parseMvUrlJson(root))
    }
  }

  @Test fun mvUrlsRejectMissingMalformedAndNonHttpValues() {
    assertNull(parseMvUrlJson(null))
    for (data in listOf("null", "[]", "{}", """{"url":null}""", """{"url":""}""", """{"url":"file:///movie"}""")) {
      assertNull(parseMvUrlJson(Json.parseToJsonElement("""{"data":$data}""").jsonObject))
    }
  }

  @Test fun songDetailsReadV3AndFallBackToLegacyIds() = runTest {
    val api = apiWithResponses { request ->
      assertEquals("MUSIC_U=test", request.header("Cookie"))
      when (request.url.encodedPath) {
        "/api/v3/song/detail" -> when (request.url.queryParameter("c")) {
          """[{"id":1}]""" -> """{"songs":[{"id":1,"al":{"id":12},"mv":34}]}"""
          """[{"id":2}]""" -> """{"songs":[]}"""
          else -> throw AssertionError(request.url)
        }
        "/api/song/detail/" -> {
          assertEquals("[2]", request.url.queryParameter("ids"))
          """{"songs":[{"id":2,"album":{"id":56},"mv":0,"mvid":78}]}"""
        }
        else -> throw AssertionError(request.url)
      }
    }
    assertEquals("12" to "34", api.fetchSongMetadata("1", "MUSIC_U=test"))
    assertEquals("56" to "78", api.fetchSongMetadata("2", "MUSIC_U=test"))
  }

  @Test fun searchAndPlaylistExposePositiveAlbumAndMvIds() = runTest {
    val api = apiWithResponses { request ->
      when (request.url.encodedPath) {
        "/api/search/get/web" ->
          """{"result":{"songs":[{"id":1,"album":{"id":2,"picUrl":"https://example.com/a"},"mvid":3}]}}"""
        "/api/v6/playlist/detail" ->
          """{"playlist":{"tracks":[{"id":4,"al":{"id":5,"picUrl":"https://example.com/b"},"mv":6}]}}"""
        else -> throw AssertionError(request.url)
      }
    }
    val search = api.searchSongs("song").single()
    val playlist = api.fetchPlaylistDetail("1").second.single()
    assertEquals("2" to "3", search.albumId to search.mvId)
    assertEquals("5" to "6", playlist.albumId to playlist.mvId)
  }

  @Test fun playable720StreamSkipsFallbackRequests() = runTest {
    val api = apiWithResponses { request ->
      assertEquals("/api/song/enhance/play/mv/url", request.url.encodedPath)
      assertEquals("id=42&r=720", request.url.query)
      """{"data":{"url":"http://example.com/720.mp4"}}"""
    }
    assertEquals("http://example.com/720.mp4", api.fetchMvInfo("42", "Title", "Artist")?.videoUrl)
  }

  @Test fun mvUsesFirstPlayableResolutionAndKeepsSongMetadata() = runTest {
    val resolutions = mutableListOf<String?>()
    val api = apiWithResponses { request ->
      assertNull(request.header("Cookie"))
      assertEquals("/api/song/enhance/play/mv/url", request.url.encodedPath)
      assertEquals("42", request.url.queryParameter("id"))
      val resolution = request.url.queryParameter("r")
      resolutions.add(resolution)
      if (resolution == "720") """{"data":null}""" else """{"data":{"url":"http://example.com/m.mp4"}}"""
    }
    assertNull(api.fetchMvInfo("0", "Title", "Artist"))
    assertNull(api.fetchMvInfo(" ", "Title", "Artist"))
    val mv = api.fetchMvInfo("42", "Title", "Artist", "Cover")
    assertEquals(listOf("720", "480"), resolutions)
    assertEquals(SongMvInfo("42", "Title", "Artist", "Cover", "http://example.com/m.mp4"), mv)
  }

  @Test fun mvFallsBackToBestHttpDetailStreamAfterRequestFailures() = runTest {
    val queries = mutableListOf<String?>()
    val api = apiWithResponses { request ->
      assertEquals("MUSIC_U=test", request.header("Cookie"))
      queries.add(request.url.query)
      when (request.url.encodedPath) {
        "/api/song/enhance/play/mv/url" -> throw java.io.IOException("offline")
        "/api/mv/detail" -> """{"data":{"brs":{"720":"ftp://invalid","480":"https://example.com/m","240":"http://example.com/l"}}}"""
        else -> throw AssertionError(request.url)
      }
    }
    val mv = api.fetchMvInfo("42", "Title", "Artist", neteaseCookie = "MUSIC_U=test")
    assertEquals(listOf("id=42&r=720", "id=42&r=480", "id=42&type=mp4"), queries)
    assertEquals("https://example.com/m", mv?.videoUrl)
  }

  @Test fun insertsImmediatelyAfterCurrentAndPreservesIncomingOrder() {
    val queue = listOf(song("a"), song("b"), song("c"))
    val result = computeInsertNextQueue(queue, 1, listOf(song("y"), song("x"), song("y")))
    assertEquals(listOf(song("a"), song("b"), song("y"), song("x"), song("c")) to 1, result)
  }

  @Test fun movesAllOccurrencesFromBothSidesAndKeepsCurrentSongAtAdjustedIndex() {
    val current = song("now")
    val queue = listOf(song("a"), song("b"), song("a"), current, song("c"), song("a"), song("d"))
    val moved = song("a").copy(albumId = "123")
    val incoming = listOf(song("d"), moved, current.copy(coverUrl = "new"), song("a"))
    val (updated, index) = computeInsertNextQueue(queue, 3, incoming)
    assertEquals(listOf(song("b"), current, song("d"), moved, song("c")), updated)
    assertEquals(1, index)
    assertSame(current, updated[index])
  }

  @Test fun currentSongIsExcludedBySourceAndIdEvenWhenMetadataDiffers() {
    val current = song("42")
    val other = current.copy(source = "itunes")
    val incoming = listOf(current.copy(mvId = "99"), other, current)
    assertEquals(listOf(current, other) to 0, computeInsertNextQueue(listOf(current), 0, incoming))
  }
}
