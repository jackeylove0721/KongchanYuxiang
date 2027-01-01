package com.utsusemi.echo.connect

import com.utsusemi.echo.model.ECHO_CONNECT_HTTP_PORT
import com.utsusemi.echo.model.ECHO_CONNECT_PROTO
import com.utsusemi.echo.model.EchoConnectBeacon
import com.utsusemi.echo.model.EchoConnectCommand
import com.utsusemi.echo.model.EchoConnectStatus
import com.utsusemi.echo.model.Song
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EchoConnectProtocolTest {
  private val song = Song("42", "海上月 🌙", "歌手", "专辑", "", 190_000L)
  private val beacon = EchoConnectBeacon(
    deviceId = "other", deviceName = "客厅", nowPlayingTitle = song.title, updatedAtMs = 123L,
  )
  private val status = EchoConnectStatus(
    deviceId = "other", deviceName = "客厅", currentIndex = 0, currentSong = song, queue = listOf(song),
  )

  @Test
  fun wireModelsRoundTripIncludingDefaultsAndUnicode() {
    val announcement = connectJson.encodeToString(beacon)
    assertTrue(announcement.contains("\"proto\":\"$ECHO_CONNECT_PROTO\""))
    assertEquals(beacon, connectJson.decodeFromString<EchoConnectBeacon>(announcement))
    assertEquals(status, connectJson.decodeFromString<EchoConnectStatus>(connectJson.encodeToString(status)))
    val command = EchoConnectCommand("echo-connect-v1", "handoff", 987L, 0.25f, listOf(song), 0, false)
    assertEquals(command, connectJson.decodeFromString<EchoConnectCommand>(connectJson.encodeToString(command)))
  }

  @Test
  fun parsesManualHostAndOptionalPort() {
    assertEquals("192.168.1.5" to ECHO_CONNECT_HTTP_PORT, parseManualPeerAddress("192.168.1.5"))
    assertEquals("192.168.1.5" to 38925, parseManualPeerAddress("192.168.1.5:38925"))
    assertEquals("10.0.0.2" to 38922, parseManualPeerAddress("http://10.0.0.2:38922/"))
    for (invalid in listOf("", "  ", "host:", "host:bad", "host:0", "host:65536", "http://a/b")) {
      assertNull(invalid, parseManualPeerAddress(invalid))
    }
  }

  @Test
  fun discoveryUsesReceiptTimeAndPreservesManualPeers() {
    val host = "192.168.1.5"
    val peers = mergePeerFromBeacon(emptyList(), beacon, host, "me", 1_000L)
    assertEquals(1_000L, peers.single().lastSeenMs)
    assertFalse(peers.single().isManual)
    assertEquals(peers, mergePeerFromBeacon(peers, beacon.copy(deviceId = "me"), host, "me", 2_000L))
    assertEquals(peers, mergePeerFromBeacon(peers, beacon.copy(proto = "bad"), host, "me", 2_000L))
    assertEquals(peers, pruneExpiredPeers(peers, 11_000L))
    assertTrue(pruneExpiredPeers(peers, 11_001L).isEmpty())

    val manual = peers.single().copy(isManual = true)
    val updated = mergePeerFromBeacon(
      listOf(manual), beacon.copy(httpPort = 38925, isPlaying = true), "10.0.0.2", "me", 2_000L,
    )
    assertEquals("http://10.0.0.2:38925", updated.single().baseUrl)
    assertTrue(updated.single().isPlaying)
    assertTrue(updated.single().isManual)
    val mixed = updated + peers.single().copy(deviceId = "stale")
    assertEquals(updated, pruneExpiredPeers(mixed, 20_000L))
  }

  @Test
  fun rejectsAmbiguousOversizedAndTruncatedHttpBodies() {
    fun parse(headers: String, body: String = "") =
      parseHttpRequest("POST / HTTP/1.1\r\n$headers\r\n\r\n$body".byteInputStream())
    assertThrows(IllegalArgumentException::class.java) { parse("Content-Length: 1048577") }
    assertThrows(IllegalArgumentException::class.java) { parse("Content-Length: 2", "a") }
    assertThrows(IllegalArgumentException::class.java) { parse("Content-Length: 0\r\ncontent-length: 1") }
    assertThrows(IllegalArgumentException::class.java) { parse("Transfer-Encoding: chunked") }
  }

  @Test
  fun loopbackHttpStatusCommandsErrorsAndPreflight() {
    val client = OkHttpClient()
    val received = CopyOnWriteArrayList<EchoConnectCommand>()
    val playback = AtomicReference(status)
    EchoConnectHttpServer(
      port = 0,
      onStatus = { playback.get() },
      onCommand = { cmd ->
        received.add(cmd)
        val old = playback.get()
        val next = when (cmd.action) {
          "toggle_play" -> old.copy(isPlaying = !old.isPlaying)
          "next" -> old.copy(currentIndex = old.currentIndex + 1)
          "seek" -> old.copy(positionMs = checkNotNull(cmd.positionMs))
          "set_volume" -> old.copy(volume = checkNotNull(cmd.volume))
          "handoff" -> old.copy(
            queue = cmd.queue,
            currentIndex = cmd.startIndex,
            currentSong = cmd.queue[cmd.startIndex],
            positionMs = checkNotNull(cmd.positionMs),
            isPlaying = cmd.autoPlay,
          )
          else -> error("Unexpected action")
        }
        playback.set(next)
        next
      },
    ).use { server ->
      val base = "http://127.0.0.1:${server.localPort}/api/echo-connect"
      fun get(path: String) = Request.Builder().url("$base/$path")
      fun execute(request: Request.Builder) = client.newCall(request.build()).execute()
      fun post(json: String) = execute(get("command").post(json.toRequestBody("application/json".toMediaType())))
      fun send(cmd: EchoConnectCommand): EchoConnectStatus = post(connectJson.encodeToString(cmd)).use {
        assertEquals(200, it.code)
        assertEquals("*", it.header("Access-Control-Allow-Origin"))
        assertEquals(cmd, received.last())
        connectJson.decodeFromString<EchoConnectStatus>(checkNotNull(it.body).string())
      }

      execute(get("status")).use {
        assertEquals(200, it.code)
        assertEquals(status, connectJson.decodeFromString<EchoConnectStatus>(checkNotNull(it.body).string()))
      }
      assertTrue(send(EchoConnectCommand(action = "toggle_play")).isPlaying)
      assertEquals(1, send(EchoConnectCommand(action = "next")).currentIndex)
      assertEquals(12_345L, send(EchoConnectCommand(action = "seek", positionMs = 12_345L)).positionMs)
      assertEquals(0.4f, send(EchoConnectCommand(action = "set_volume", volume = 0.4f)).volume, 0f)
      val queue = listOf(song, song.copy(id = "43", title = "下一首"))
      val handed = send(EchoConnectCommand(
        action = "handoff", queue = queue, startIndex = 1, positionMs = 555L, autoPlay = false,
      ))
      assertEquals(queue, handed.queue)
      assertEquals(queue.last(), handed.currentSong)
      assertEquals(555L, handed.positionMs)
      assertFalse(handed.isPlaying)

      post("""{"proto":"bad","action":"next"}""").use { assertEquals(400, it.code) }
      post("{").use { assertEquals(400, it.code) }
      assertEquals(5, received.size)
      execute(get("missing")).use { assertEquals(404, it.code) }
      execute(get("command").method("OPTIONS", null).header("Origin", "http://localhost")).use {
        assertEquals(204, it.code)
        assertEquals("*", it.header("Access-Control-Allow-Origin"))
        assertTrue("POST" in it.header("Access-Control-Allow-Methods").orEmpty())
        assertTrue("Content-Type" in it.header("Access-Control-Allow-Headers").orEmpty())
      }
    }
  }
}
