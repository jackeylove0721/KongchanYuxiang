package com.utsusemi.echo.data

import com.utsusemi.echo.data.remote.OnlineMusicApi
import com.utsusemi.echo.data.remote.PlatformSearchApi
import com.utsusemi.echo.data.remote.normalizeKuwoJson
import com.utsusemi.echo.data.remote.parseKugouSearchJson
import com.utsusemi.echo.data.remote.parseKuwoSearchJson
import com.utsusemi.echo.data.remote.parseQqMusicSearchJson
import com.utsusemi.echo.model.ArtistRef
import com.utsusemi.echo.model.Song
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformSearchTest {
  @Test fun qqMapsSingersAlbumAndVideo() {
    val song = parseQqMusicSearchJson(
      """{"data":{"song":{"list":[{
        "mid":"abc","id":42,"title":"Track","name":"Other","interval":213,
        "singer":[{"name":"甲","mid":"s1","id":1},{"name":"乙","id":2},{"name":"丙"}],
        "album":{"name":"Album","mid":"a1","pmid":"cover"},"mv":{"vid":"video"}
      }]}}}""",
    ).single()
    assertEquals(
      Song(
        "abc", "Track", "甲/乙/丙", "Album",
        "https://y.gtimg.cn/music/photo_new/T002R300x300M000cover.jpg", 213_000L, "qq",
        artists = listOf(ArtistRef("s1", "甲"), ArtistRef("2", "乙"), ArtistRef("", "丙")),
        albumId = "a1", mvId = "video",
      ),
      song,
    )
  }

  @Test fun qqUsesFallbacksAndSkipsInvalidIds() {
    val songs = parseQqMusicSearchJson(
      """{"data":{"song":{"list":[null,{"mid":" ","id":null},
        {"mid":"","id":77,"title":" ","name":"Fallback","singer":[{},null],"album":{"pmid":"","mid":"a"}},
        {"mid":"xyz","album":null}
      ]}}}""",
    )
    assertEquals(listOf("77", "xyz"), songs.map { it.id })
    assertEquals("Fallback", songs.first().title)
    assertTrue(songs.first().artists.isEmpty())
    assertEquals("https://y.gtimg.cn/music/photo_new/T002R300x300M000a.jpg", songs.first().coverUrl)
    assertEquals("", songs.last().coverUrl)
  }

  @Test fun kugouCleansHighlightsAndUsesFileHash() {
    val song = parseKugouSearchJson(
      """{"data":{"lists":[{
        "FileHash":"hash","HQFileHash":"hq","SongName":"<em>It&#39;s</em>&nbsp;&quot;A&amp;B&quot;",
        "SingerName":"<em>甲</em>、乙","AlbumName":"<em>Live</em> &amp; Studio","AlbumID":345,
        "Duration":183,"Image":"http://example.org/{size}/cover.jpg"
      }]}}""",
    ).single()
    assertEquals(
      Song("hash", "It's \"A&B\"", "甲/乙", "Live & Studio", "https://example.org/400/cover.jpg",
        183_000L, "kugou", albumId = "345"),
      song,
    )
  }

  @Test fun kugouFallsBackThroughQualityHashes() {
    val songs = parseKugouSearchJson(
      """{"data":{"lists":[{},null,{"FileHash":" ","HQFileHash":"hq","SQFileHash":"sq"},
        {"FileHash":null,"SQFileHash":"sq","Duration":"invalid"}]}}""",
    )
    assertEquals(listOf("hq", "sq"), songs.map { it.id })
    assertEquals(0L, songs.last().durationMs)
  }

  @Test fun kuwoNormalizerPreservesMixedDelimitersEscapesAndBackslashParity() {
    val raw = """{'key\'s':'It\'s "live" \"now\" \\end\\',"standard":"don't \"change\"",'next':'\u0026\\u0026'}"""
    val normalized = normalizeKuwoJson(raw)
    val obj = Json.parseToJsonElement(normalized).jsonObject
    assertEquals("It's \"live\" \"now\" \\end\\", obj.getValue("key's").jsonPrimitive.content)
    assertEquals("don't \"change\"", obj.getValue("standard").jsonPrimitive.content)
    assertEquals("&\\u0026", obj.getValue("next").jsonPrimitive.content)
    assertEquals(normalized, normalizeKuwoJson(normalized))
  }

  @Test fun kuwoDecodesSingleQuotedMetadataAndCover() {
    val song = parseKuwoSearchJson(
      """{'abslist':[{
        'DC_TARGETID':'991','MUSICRID':'MUSIC_55','NAME':'"Live"&nbsp;A&amp;B',
        'ARTIST':'周杰伦\\u0026Hosea\u0026甲&amp;乙','ALBUM':'It\'s &quot;A\\u0026B&quot;',
        'ALBUMID':'318','DURATION':'204','web_albumpic_short':'120/s4s99/70/2144229049.jpg'
      }]}""",
    ).single()
    assertEquals(
      Song("991", "\"Live\" A&B", "周杰伦/Hosea/甲/乙", "It's \"A&B\"",
        "https://img4.kuwo.cn/star/albumcover/300/s4s99/70/2144229049.jpg", 204_000L, "kuwo", albumId = "318"),
      song,
    )
  }

  @Test fun kuwoAcceptsStandardJsonAndAbsoluteUrlsAndRejectsMissingIds() {
    val songs = parseKuwoSearchJson(
      """{"abslist":[{"MUSICRID":"MUSIC_"},null,{"DC_TARGETID":" ","MUSICRID":"MUSIC_42",
        "DURATION":"unknown","web_albumpic_short":"http://example.org/120/a.jpg"},
        {"DC_TARGETID":43,"web_albumpic_short":"https://example.org/b.jpg"},{"DC_TARGETID":"44"}]}""",
    )
    assertEquals(listOf("42", "43", "44"), songs.map { it.id })
    assertEquals(0L, songs.first().durationMs)
    assertEquals(listOf("https://example.org/120/a.jpg", "https://example.org/b.jpg", ""), songs.map { it.coverUrl })
  }

  @Test fun missingOrMalformedListsAreEmpty() {
    assertTrue(parseQqMusicSearchJson("""{"data":null}""").isEmpty())
    assertTrue(parseKugouSearchJson("""{"data":{"lists":{}}}""").isEmpty())
    assertTrue(parseKuwoSearchJson("{'abslist':false}").isEmpty())
  }

  private fun client(reply: (Request) -> String) = OkHttpClient.Builder().addInterceptor { chain ->
    val request = chain.request()
    Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
      .body(reply(request).toResponseBody()).build()
  }.build()

  @Test fun requestsEncodeQueryAndKeepCookiesSeparate() = runTest {
    val requests = mutableListOf<Request>()
    val api = PlatformSearchApi(client { requests.add(it); "{}" })
    val query = "甲 & B+C"
    api.searchQqMusic(query, cookie = "qq=test")
    api.searchKugou(query, limit = 9, cookie = "kg=test")
    api.searchKuwo(query, cookie = "  ")
    assertEquals(3, requests.size)
    val (qq, kg, kw) = requests
    for (request in requests) assertEquals("Mozilla/5.0", request.header("User-Agent"))
    assertEquals("https://y.qq.com/", qq.header("Referer"))
    assertEquals("qq=test", qq.header("Cookie"))
    assertEquals("25", qq.url.queryParameter("n"))
    assertEquals(query, qq.url.queryParameter("w"))
    assertEquals("https://www.kugou.com/", kg.header("Referer"))
    assertEquals("kg=test", kg.header("Cookie"))
    assertEquals("9", kg.url.queryParameter("pagesize"))
    assertEquals(query, kg.url.queryParameter("keyword"))
    assertEquals("https://www.kuwo.cn/", kw.header("Referer"))
    assertNull(kw.header("Cookie"))
    assertEquals("25", kw.url.queryParameter("rn"))
    assertEquals(query, kw.url.queryParameter("all"))
  }

  @Test fun lyricsUseTheNetEaseSearchIdForAllThreeCatalogs() = runTest {
    val api = OnlineMusicApi(client { request ->
      assertEquals("MUSIC_U=test", request.header("Cookie"))
      when (request.url.encodedPath) {
        "/api/search/get/web" -> {
          assertEquals("Track Artist", request.url.queryParameter("s"))
          """{"result":{"songs":[{"id":123,"name":"Track","artists":[{"name":"Artist"}],
            "album":{"picUrl":"https://example.org/cover.jpg"}}]}}"""
        }
        "/api/song/lyric" -> {
          assertEquals("123", request.url.queryParameter("id"))
          """{"lrc":{"lyric":"[00:01.00]Test"}}"""
        }
        else -> throw AssertionError(request.url)
      }
    })
    for (source in listOf("qq", "kugou", "kuwo")) {
      val song = Song("999", "Track", "Artist", "", "", 0L, source)
      assertEquals("Test", api.fetchCatalogLyrics(song, "MUSIC_U=test").single().text)
    }
  }

  @Test fun lyricsUseOriginalMetadataWithoutSendingForeignIdsOnSearchMiss() = runTest {
    val api = OnlineMusicApi(client { request ->
      when (request.url.host) {
        "music.163.com" -> {
          assertEquals("/api/search/get/web", request.url.encodedPath)
          """{"result":{"songs":[]}}"""
        }
        "itunes.apple.com" -> """{"results":[{"trackId":123,"trackName":"Unrelated"}]}"""
        "lrclib.net" -> {
          assertEquals("Track Artist", request.url.queryParameter("q"))
          assertNull(request.header("Cookie"))
          """[{"plainLyrics":"Fallback"}]"""
        }
        else -> throw AssertionError(request.url)
      }
    })
    val song = Song("foreign", "Track", "Artist", "", "", 0L, "qq")
    assertEquals("Fallback", api.fetchCatalogLyrics(song, "MUSIC_U=test").single().text)
  }
}
