package com.utsusemi.echo.data.remote

import com.utsusemi.echo.model.Song
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class OnlineMusicCoverTest {
  private fun song(id: String = "123", source: String = "netease", cover: String = "") =
    Song(id, "Track", "Artist", "Album", cover, 1000, source)

  @Test fun publicDetailRestoresMissingCoverWithoutLogin() = runTest {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val req = chain.request()
      assertNull(req.header("Cookie"))
      assertEquals("[{\"id\":123}]", req.url.queryParameter("c"))
      Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body("""{"songs":[{"id":123,"al":{"picUrl":"http://example.com/cover.jpg"}}]}""".toResponseBody()).build()
    }.build()
    val result = OnlineMusicApi(client).enrichCovers(listOf(song(), song(source = "itunes"), song("456", cover = "https://example.com/existing.jpg")))
    assertEquals("https://example.com/cover.jpg", result[0].coverUrl)
    assertEquals("", result[1].coverUrl)
    assertEquals("https://example.com/existing.jpg", result[2].coverUrl)
  }

  @Test fun fallbackUsesJsonArrayAndIgnoresUnrelatedSong() = runTest {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val req = chain.request()
      val body = if (req.url.encodedPath.contains("/v3/")) """{"songs":[]}""" else {
        assertEquals("[123]", req.url.queryParameter("ids"))
        """{"songs":[{"id":999,"album":{"picUrl":"https://example.com/wrong.jpg"}},{"id":123,"album":{"picUrl":"https://example.com/right.jpg"}}]}"""
      }
      Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
    }.build()
    assertEquals("https://example.com/right.jpg", OnlineMusicApi(client).enrichCovers(listOf(song())).single().coverUrl)
  }

  @Test fun missingOrInvalidCoverDoesNotBreakSong() = runTest {
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(503).message("Unavailable").body("".toResponseBody()).build()
    }.build()
    assertEquals(song(), OnlineMusicApi(client).enrichCovers(listOf(song())).single())
  }
}