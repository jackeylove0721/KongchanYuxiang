package com.utsusemi.echo.data

import com.utsusemi.echo.data.remote.OnlineMusicApi
import com.utsusemi.echo.data.remote.parseHeartbeatIntelligenceResponse
import com.utsusemi.echo.data.remote.rankCollaborativePlaylistSongs
import com.utsusemi.echo.model.Song
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartbeatRecommendationTest {
  private fun song(id: String, source: String = "netease") =
    Song(id, "Track $id", "Artist", "Album", "", 1000, source)

  private fun tracks(vararg ids: String) = ids.map { song(it) }

  @Test fun intelligenceSplitsBooleanFlagsAndSkipsMalformedEntriesAndDuplicates() {
    val root = Json.parseToJsonElement(
      """{"data":[
        {"recommended":true,"songInfo":{"id":1,"name":"First","ar":[{"name":"Artist"}]}},
        {"recommended":false,"songInfo":{"id":2,"name":"Favorite"}},
        {"recommended":true,"songInfo":{"id":1,"name":"Duplicate"}},
        {"recommended":false,"songInfo":{"id":2}},
        null, 42, {}, {"recommended":true,"songInfo":[]},
        {"recommended":false,"songInfo":{"name":"No ID"}},
        {"songInfo":{"id":3}}, {"recommended":"false","songInfo":{"id":4}},
        {"recommended":null,"songInfo":{"id":5}}
      ]}""",
    ).jsonObject
    val (recommended, familiar) = parseHeartbeatIntelligenceResponse(root)
    assertEquals(listOf("1"), recommended.map { it.id })
    assertEquals("First", recommended.single().title)
    assertEquals("Artist", recommended.single().artist)
    assertEquals(listOf("2"), familiar.map { it.id })
    assertEquals("Favorite", familiar.single().title)
    assertEquals(emptyList<Song>() to emptyList<Song>(), parseHeartbeatIntelligenceResponse(null))
  }

  @Test fun collaborativeRankingCountsDistinctPlaylistsThenRotatesTies() {
    val lists = listOf(
      tracks("seed", "a", "a", "a", "b", "pair", "all"),
      tracks("c", "seed", "pair", "other", "d", "all"),
      tracks("e", "all", "other", "f"),
    )
    val expected = tracks("all", "pair", "other", "a", "c", "e", "b", "d", "f")
    assertEquals(expected, rankCollaborativePlaylistSongs("seed", lists))
    assertEquals(expected.take(4), rankCollaborativePlaylistSongs("seed", lists, limit = 4))
    assertTrue(rankCollaborativePlaylistSongs("seed", lists, limit = 0).isEmpty())
  }

  @Test fun collaborativeRankingDistinguishesMatchingIdsFromDifferentSources() {
    val sameId = listOf(song("1"), song("1", "itunes"))
    assertEquals(sameId, rankCollaborativePlaylistSongs("seed", listOf(sameId)))
  }

  @Test fun blendPinsSeedOnceAndInsertsOneFavoritePerThreeSimilarSongs() {
    val queue = blendHeartbeatQueue(
      seed = song("seed"),
      keepSeedFirst = true,
      similarSongs = tracks("a", "seed", "b", "b", "c", "d", "e", "f"),
      familiarSongs = tracks("seed", "x", "x", "y", "z"),
    )
    assertEquals(tracks("seed", "a", "b", "c", "x", "d", "e", "f", "y"), queue)
  }

  @Test fun blendPrioritizesDiscoveryAndDeduplicatesAcrossPoolsBySourceAndId() {
    val queue = blendHeartbeatQueue(
      seed = song("seed"),
      keepSeedFirst = false,
      similarSongs = tracks("x", "a", "y", "b", "c") + song("x", "itunes"),
      familiarSongs = tracks("x", "y", "x"),
    )
    assertEquals(tracks("a", "b", "c", "x") + song("x", "itunes") + song("y"), queue)
  }

  @Test fun blendHandlesEitherPoolMissingAndAnEmptyQueue() {
    val duplicates = tracks("a", "b", "a")
    assertEquals(tracks("a", "b"), blendHeartbeatQueue(null, false, duplicates, emptyList()))
    assertEquals(tracks("a", "b"), blendHeartbeatQueue(null, false, emptyList(), duplicates))
    assertEquals(tracks("b", "a"), blendHeartbeatQueue(song("b"), true, emptyList(), duplicates))
    assertTrue(blendHeartbeatQueue(null, true, emptyList(), emptyList()).isEmpty())
  }

  private fun apiWithResponses(body: (Request) -> String): OnlineMusicApi {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body(body(request).toResponseBody()).build()
    }.build()
    return OnlineMusicApi(client)
  }

  private fun assertForm(request: Request, expected: Map<String, String>) {
    assertEquals("POST", request.method)
    assertNull(request.url.query)
    assertTrue(request.body is FormBody)
    val form = request.body as FormBody
    assertEquals(expected, (0 until form.size).associate { form.name(it) to form.value(it) })
  }

  private fun trackJson(id: Int) = """{"id":$id,"al":{"picUrl":"https://example.com/$id.jpg"}}"""

  @Test fun officialAndSimilarFormsPreservePriorityAndStopAtTwelveUniqueSongs() = runTest {
    val api = apiWithResponses { request ->
      assertEquals("MUSIC_U=test", request.header("Cookie"))
      when (request.url.encodedPath) {
        "/api/playmode/intelligence/list" -> {
          assertForm(request, mapOf(
            "songId" to "42", "type" to "fromPlayOne", "playlistId" to "99",
            "startMusicId" to "42", "count" to "30",
          ))
          """{"data":[{"recommended":true,"songInfo":${trackJson(12)}},
             {"recommended":false,"songInfo":${trackJson(13)}}]}"""
        }
        "/api/v1/discovery/simiSong" -> {
          assertForm(request, mapOf("songid" to "42", "limit" to "25", "offset" to "0"))
          """{"songs":[${(1..12).joinToString { trackJson(it) }}]}"""
        }
        else -> throw AssertionError("Unexpected request: ${request.url}")
      }
    }
    val result = api.fetchHeartbeatRecommendations("42", "99", "MUSIC_U=test")
    assertTrue(result.fromNetEaseIntelligence)
    assertEquals(listOf("12") + (1..11).map { it.toString() }, result.recommended.map { it.id })
    assertEquals(listOf("13"), result.familiar.map { it.id })
  }

  @Test fun twelveOfficialRecommendationsSkipBothPublicFeeds() = runTest {
    val api = apiWithResponses { request ->
      assertEquals("/api/playmode/intelligence/list", request.url.encodedPath)
      val entries = (1..12).joinToString { """{"recommended":true,"songInfo":${trackJson(it)}}""" }
      """{"data":[$entries]}"""
    }
    val result = api.fetchHeartbeatRecommendations("42", "99", "MUSIC_U=test")
    assertTrue(result.fromNetEaseIntelligence)
    assertEquals(12, result.recommended.size)
  }

  @Test fun familiarOnlyIntelligenceDoesNotSuppressPublicRecommendations() = runTest {
    val api = apiWithResponses { request ->
      when (request.url.encodedPath) {
        "/api/playmode/intelligence/list" -> """{"data":[{"recommended":false,"songInfo":${trackJson(7)}}]}"""
        "/api/v1/discovery/simiSong" -> """{"songs":[${(1..12).joinToString { trackJson(it) }}]}"""
        else -> throw AssertionError("Unexpected request: ${request.url}")
      }
    }
    val result = api.fetchHeartbeatRecommendations("42", "99", "MUSIC_U=test")
    assertFalse(result.fromNetEaseIntelligence)
    assertEquals(12, result.recommended.size)
    assertEquals("7", result.familiar.single().id)
  }

  @Test fun loggedOutPlaylistFallbackSkipsFailedAndRepeatedPlaylists() = runTest {
    val ids = mutableListOf<String>()
    val api = apiWithResponses { request ->
      assertNull(request.header("Cookie"))
      when (request.url.encodedPath) {
        "/api/v1/discovery/simiSong" -> """{"songs":[${trackJson(1)}]}"""
        "/api/discovery/simiPlaylist" -> {
          assertEquals("GET", request.method)
          assertEquals("songid=42&limit=5", request.url.query)
          """{"playlists":[{"id":7},{"id":7},{"id":8},{"id":9},{"id":10}]}"""
        }
        "/api/v6/playlist/detail" -> {
          assertEquals("40", request.url.queryParameter("n"))
          val id = request.url.queryParameter("id").orEmpty()
          ids.add(id)
          when (id) {
            "7" -> """{"playlist":{"tracks":[${trackJson(42)},${trackJson(2)},${trackJson(3)}]}}"""
            "8" -> """{"code":500}"""
            "9" -> """{"playlist":{"tracks":[${trackJson(1)},${trackJson(3)}]}}"""
            else -> throw AssertionError("Unexpected playlist $id")
          }
        }
        else -> throw AssertionError("Unexpected request: ${request.url}")
      }
    }
    val result = api.fetchHeartbeatRecommendations("42", "99", null)
    assertFalse(result.fromNetEaseIntelligence)
    assertEquals(listOf("7", "8", "9"), ids)
    assertEquals(listOf("1", "3", "2"), result.recommended.map { it.id })
  }
}
