package com.utsusemi.echo.connect

import android.content.Context
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import com.utsusemi.echo.model.ECHO_CONNECT_HTTP_PORT
import com.utsusemi.echo.model.ECHO_CONNECT_PROTO
import com.utsusemi.echo.model.ECHO_CONNECT_UDP_PORT
import com.utsusemi.echo.model.EchoConnectBeacon
import com.utsusemi.echo.model.EchoConnectCommand
import com.utsusemi.echo.model.EchoConnectPeer
import com.utsusemi.echo.model.EchoConnectStatus
import com.utsusemi.echo.model.EchoConnectUiState
import com.utsusemi.echo.player.PlayerController
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal val connectJson = Json {
  encodeDefaults = true
  ignoreUnknownKeys = true
}

private const val STATUS_PATH = "/api/echo-connect/status"
private const val COMMAND_PATH = "/api/echo-connect/command"
private const val MAX_BODY_BYTES = 1024 * 1024
private const val MAX_HEADER_BYTES = 16 * 1024
private const val BEACON_INTERVAL_MS = 2_500L

internal fun parseManualPeerAddress(address: String): Pair<String, Int>? {
  val input = address.trim()
  val uri = runCatching {
    URI(if ("://" in input) input else "http://$input")
  }.getOrNull() ?: return null
  val host = uri.host ?: return null
  if (!uri.scheme.equals("http", ignoreCase = true) || uri.userInfo != null ||
    uri.path !in listOf("", "/") || uri.query != null || uri.fragment != null ||
    uri.rawAuthority.endsWith(':')
  ) return null
  val port = if (uri.port == -1) ECHO_CONNECT_HTTP_PORT else uri.port
  return if (port in 1..65535) host to port else null
}

internal fun mergePeerFromBeacon(
  peers: List<EchoConnectPeer>,
  beacon: EchoConnectBeacon,
  host: String,
  localDeviceId: String,
  nowMs: Long,
): List<EchoConnectPeer> {
  if (beacon.proto != ECHO_CONNECT_PROTO || beacon.deviceId == localDeviceId ||
    beacon.deviceId.isBlank() || beacon.httpPort !in 1..65535
  ) return peers
  val index = peers.indexOfFirst { it.deviceId == beacon.deviceId }
  val peer = EchoConnectPeer(
    deviceId = beacon.deviceId,
    deviceName = beacon.deviceName,
    deviceType = beacon.deviceType,
    host = host,
    httpPort = beacon.httpPort,
    isPlaying = beacon.isPlaying,
    nowPlayingTitle = beacon.nowPlayingTitle,
    nowPlayingArtist = beacon.nowPlayingArtist,
    lastSeenMs = nowMs,
    isManual = peers.getOrNull(index)?.isManual == true,
  )
  return if (index < 0) peers + peer else peers.toMutableList().apply { this[index] = peer }
}

internal fun pruneExpiredPeers(peers: List<EchoConnectPeer>, nowMs: Long): List<EchoConnectPeer> =
  peers.filter { it.isManual || nowMs - it.lastSeenMs <= 10_000L }

internal data class HttpRequest(val method: String, val path: String, val body: String)

private class BodyTooLarge : IllegalArgumentException()

// Keep framing byte-based. Content-Length counts UTF-8 bytes, not Kotlin characters.
internal fun parseHttpRequest(input: InputStream): HttpRequest {
  val header = StringBuilder()
  while (!header.endsWith("\r\n\r\n")) {
    val byte = input.read()
    require(byte >= 0 && header.length < MAX_HEADER_BYTES)
    header.append(byte.toChar())
  }
  val lines = header.toString().dropLast(4).split("\r\n")
  val parts = lines.first().split(' ')
  require(parts.size == 3 && parts[2].startsWith("HTTP/1."))
  var contentLength: Int? = null
  for (line in lines.drop(1)) {
    require(':' in line)
    when (line.substringBefore(':').trim().lowercase()) {
      "transfer-encoding" -> throw IllegalArgumentException()
      "content-length" -> {
        val value = line.substringAfter(':').trim()
        require(contentLength == null && value.isNotEmpty() && value.all { it in '0'..'9' })
        val length = value.toIntOrNull() ?: throw BodyTooLarge()
        if (length > MAX_BODY_BYTES) throw BodyTooLarge()
        contentLength = length
      }
    }
  }
  val bytes = ByteArray(contentLength ?: 0)
  var offset = 0
  while (offset < bytes.size) {
    val count = input.read(bytes, offset, bytes.size - offset)
    require(count > 0)
    offset += count
  }
  return HttpRequest(parts[0], parts[1].substringBefore('?'), bytes.decodeToString())
}

internal fun formatHttpResponse(code: Int, body: String = ""): ByteArray {
  val reason = when (code) {
    200 -> "OK"
    204 -> "No Content"
    400 -> "Bad Request"
    404 -> "Not Found"
    413 -> "Payload Too Large"
    else -> "Internal Server Error"
  }
  val bytes = body.encodeToByteArray()
  val header = buildString {
    append("HTTP/1.1 $code $reason\r\n")
    append("Access-Control-Allow-Origin: *\r\n")
    append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
    append("Access-Control-Allow-Headers: Content-Type\r\n")
    append("Cache-Control: no-store\r\n")
    if (code != 204) {
      append("Content-Type: application/json; charset=utf-8\r\n")
      append("Content-Length: ${bytes.size}\r\n")
    }
    append("Connection: close\r\n\r\n")
  }
  return header.encodeToByteArray() + bytes
}

private fun bindServer(port: Int): ServerSocket {
  val ports = if (port == ECHO_CONNECT_HTTP_PORT) port..38930 else port..port
  for (candidate in ports) {
    val socket = ServerSocket()
    try {
      socket.reuseAddress = true
      socket.bind(InetSocketAddress("0.0.0.0", candidate))
      return socket
    } catch (error: IOException) {
      socket.close()
      if (candidate == ports.last) throw error
    }
  }
  error("No HTTP ports configured")
}

/** One bounded HTTP/1.x request per connection. Bind synchronously on an IO thread. */
internal class EchoConnectHttpServer(
  port: Int = ECHO_CONNECT_HTTP_PORT,
  private val onStatus: suspend () -> EchoConnectStatus,
  private val onCommand: suspend (EchoConnectCommand) -> EchoConnectStatus,
) : Closeable {
  private val listener = bindServer(port)
  val localPort: Int get() = listener.localPort
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val clients = mutableSetOf<Socket>()

  init {
    scope.launch {
      while (isActive) {
        val client = try {
          listener.accept()
        } catch (_: IOException) {
          break
        }
        synchronized(clients) {
          if (!isActive || clients.size >= 8) {
            client.close()
          } else {
            clients.add(client)
            launch {
              try {
                client.use {
                  it.soTimeout = 5_000
                  val response = respond(it.getInputStream().buffered())
                  it.getOutputStream().write(response)
                }
              } catch (_: IOException) {
                // Client disconnected or timed out.
              } finally {
                synchronized(clients) { clients.remove(client) }
              }
            }
          }
        }
      }
    }
  }

  private suspend fun respond(input: InputStream): ByteArray = try {
    val request = parseHttpRequest(input)
    when {
      request.path != STATUS_PATH && request.path != COMMAND_PATH -> formatHttpResponse(404)
      request.method == "OPTIONS" -> formatHttpResponse(204)
      request.method == "GET" && request.path == STATUS_PATH ->
        formatHttpResponse(200, connectJson.encodeToString(onStatus()))
      request.method == "POST" && request.path == COMMAND_PATH -> {
        val command = connectJson.decodeFromString<EchoConnectCommand>(request.body)
        require(command.proto == ECHO_CONNECT_PROTO)
        formatHttpResponse(200, connectJson.encodeToString(onCommand(command)))
      }
      else -> formatHttpResponse(404)
    }
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: BodyTooLarge) {
    formatHttpResponse(413)
  } catch (_: IllegalArgumentException) {
    formatHttpResponse(400)
  } catch (_: Exception) {
    formatHttpResponse(500)
  }

  override fun close() {
    scope.cancel()
    listener.close()
    synchronized(clients) {
      clients.forEach { runCatching { it.close() } }
      clients.clear()
    }
  }
}

// Re-evaluate the interfaces on every announcement so a Wi-Fi change needs no restart.
private fun ipv4Interfaces() = runCatching {
  NetworkInterface.getNetworkInterfaces().toList()
    .filter { it.isUp && !it.isLoopback }
    .flatMap { it.interfaceAddresses }
    .filter { it.address is Inet4Address && !it.address.isLoopbackAddress }
}.getOrDefault(emptyList())

class EchoConnectManager(context: Context, private val playerController: PlayerController) {
  private val app = context.applicationContext
  private val audio = app.getSystemService(AudioManager::class.java)
  private val deviceName = Build.MODEL.trim().ifBlank { "Android" }
  private val localDeviceId = app.getSharedPreferences("echo_connect", Context.MODE_PRIVATE).let { prefs ->
    prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
      prefs.edit().putString("device_id", it).apply()
    }
  }
  private val client = OkHttpClient.Builder()
    .callTimeout(5, TimeUnit.SECONDS)
    .connectTimeout(2, TimeUnit.SECONDS)
    .followRedirects(false)
    .retryOnConnectionFailure(false)
    .build()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val state = MutableStateFlow(EchoConnectUiState(localDeviceName = deviceName))
  val uiState: StateFlow<EchoConnectUiState> = state.asStateFlow()
  private val refresh = Channel<Unit>(Channel.CONFLATED)
  private var networkJob: Job? = null
  private var pollJob: Job? = null

  init {
    startNetwork()
  }

  fun setEnabled(enabled: Boolean) {
    scope.launch {
      if (enabled == state.value.enabled) return@launch
      if (enabled) {
        state.update { it.copy(enabled = true) }
        startNetwork()
      } else {
        stopNetwork()
      }
    }
  }

  private fun stopNetwork() {
    scope.coroutineContext.cancelChildren()
    client.dispatcher.cancelAll()
    pollJob = null
    state.value = EchoConnectUiState(enabled = false, localDeviceName = deviceName)
  }

  fun release() {
    scope.launch {
      stopNetwork()
      refresh.close()
      scope.cancel()
    }
  }

  fun refreshPeers() {
    if (state.value.enabled) refresh.trySend(Unit)
  }

  fun clearStatusMessage() {
    state.update { it.copy(statusMessage = null) }
  }

  private fun startNetwork() {
    val previous = networkJob
    networkJob = scope.launch(Dispatchers.IO) {
      previous?.join()
      val session = currentCoroutineContext()
      val server = runCatching {
        EchoConnectHttpServer(
          onStatus = {
            withContext(Dispatchers.Main.immediate) {
              session.ensureActive()
              localStatus()
            }
          },
          onCommand = { cmd ->
            withContext(Dispatchers.Main.immediate) {
              session.ensureActive()
              applyCommand(cmd)
              localStatus()
            }
          },
        )
      }.getOrNull()
      var socket: DatagramSocket? = null
      var lock: WifiManager.MulticastLock? = null
      try {
        socket = openDiscoverySocket()
        if (socket != null) {
          lock = runCatching {
            app.getSystemService(WifiManager::class.java)?.createMulticastLock("EchoConnect")?.apply {
              setReferenceCounted(false)
              acquire()
            }
          }.getOrNull()
          launch { receiveBeacons(socket) }
        }
        val port = server?.localPort ?: 0
        withContext(Dispatchers.Main.immediate) {
          val warning = when {
            server == null -> "本机控制端口不可用，仍可连接其他设备"
            socket == null -> "自动发现不可用，请手动输入设备地址"
            else -> null
          }
          state.update { it.copy(localHttpPort = port, statusMessage = warning ?: it.statusMessage) }
        }
        while (isActive) {
          val interfaces = ipv4Interfaces()
          val ip = interfaces.firstOrNull { it.address.isSiteLocalAddress }?.address?.hostAddress.orEmpty()
          withContext(Dispatchers.Main.immediate) {
            val peers = pruneExpiredPeers(state.value.peers, System.currentTimeMillis())
            state.update { it.copy(peers = peers, localIpAddress = ip) }
            if (peers.none { it.deviceId == state.value.activePeerId }) activate(null)
          }
          if (socket != null && port > 0) {
            val targets = interfaces.mapNotNull { it.broadcast }.toMutableSet()
            targets.add(InetAddress.getByName("255.255.255.255"))
            broadcast(socket, targets, port)
          }
          withTimeoutOrNull(BEACON_INTERVAL_MS) { refresh.receive() }
        }
      } finally {
        socket?.close() // Unblock receive() before waiting for the listener coroutine to finish.
        runCatching { lock?.release() }
        server?.close()
      }
    }
  }

  private fun openDiscoverySocket(): DatagramSocket? {
    val socket = runCatching { DatagramSocket(null) }.getOrNull() ?: return null
    return try {
      socket.reuseAddress = true
      socket.broadcast = true
      socket.bind(InetSocketAddress("0.0.0.0", ECHO_CONNECT_UDP_PORT))
      socket
    } catch (_: Exception) {
      socket.close()
      null
    }
  }

  private fun broadcast(socket: DatagramSocket, targets: Set<InetAddress>, port: Int) {
    val playback = playerController.state.value
    val beacon = EchoConnectBeacon(
      deviceId = localDeviceId,
      deviceName = deviceName,
      httpPort = port,
      isPlaying = playback.isPlaying,
      nowPlayingTitle = playback.currentSong?.title.orEmpty(),
      nowPlayingArtist = playback.currentSong?.artist.orEmpty(),
      updatedAtMs = System.currentTimeMillis(),
    )
    val bytes = connectJson.encodeToString(beacon).encodeToByteArray()
    for (target in targets) {
      runCatching { socket.send(DatagramPacket(bytes, bytes.size, target, ECHO_CONNECT_UDP_PORT)) }
    }
  }

  private suspend fun receiveBeacons(socket: DatagramSocket) {
    val bytes = ByteArray(65535)
    while (currentCoroutineContext().isActive) {
      val packet = DatagramPacket(bytes, bytes.size)
      try {
        socket.receive(packet)
      } catch (_: IOException) {
        return
      }
      if (packet.address !is Inet4Address) continue
      val host = packet.address.hostAddress ?: continue
      val beacon = runCatching {
        connectJson.decodeFromString<EchoConnectBeacon>(bytes.decodeToString(0, packet.length))
      }.getOrNull() ?: continue
      withContext(Dispatchers.Main.immediate) {
        val now = System.currentTimeMillis()
        state.update { it.copy(peers = mergePeerFromBeacon(it.peers, beacon, host, localDeviceId, now)) }
      }
    }
  }

  private fun localMediaVolume(): Float = runCatching {
    val manager = audio ?: return 1f
    val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    (manager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max).coerceIn(0f, 1f)
  }.getOrDefault(1f)

  private fun setLocalMediaVolume(volume: Float) {
    val manager = audio ?: return
    if (!volume.isFinite()) return
    runCatching {
      if (!manager.isVolumeFixed) {
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, (volume.coerceIn(0f, 1f) * max).roundToInt(), 0)
      }
    }
  }

  private fun localStatus(): EchoConnectStatus {
    val playback = playerController.state.value
    return EchoConnectStatus(
      deviceId = localDeviceId,
      deviceName = deviceName,
      httpPort = state.value.localHttpPort,
      isPlaying = playback.isPlaying,
      positionMs = playback.positionMs,
      durationMs = playback.durationMs,
      volume = localMediaVolume(),
      playMode = playback.playMode.name,
      currentIndex = playback.currentIndex,
      currentSong = playback.currentSong,
      queue = playback.queue,
    )
  }

  private fun applyCommand(cmd: EchoConnectCommand) {
    when (cmd.action) {
      "toggle_play" -> playerController.togglePlayPause()
      "play" -> playerController.play()
      "pause" -> playerController.pause()
      "next" -> playerController.skipNext()
      "previous" -> playerController.skipPrevious()
      "seek" -> cmd.positionMs?.let { playerController.seekTo(it) }
      "set_volume" -> cmd.volume?.let { setLocalMediaVolume(it) }
      "handoff" -> if (cmd.queue.isNotEmpty()) {
        playerController.handoffQueue(cmd.queue, cmd.startIndex, cmd.positionMs ?: 0L, cmd.autoPlay)
      }
      else -> throw IllegalArgumentException("Unknown action")
    }
  }

  // All peer selection, callbacks and playback changes are serialized on Main.immediate.
  private suspend fun request(
    baseUrl: String,
    expectedId: String? = null,
    command: EchoConnectCommand? = null,
  ): EchoConnectStatus = withContext(Dispatchers.IO) {
    val builder = Request.Builder()
    if (command == null) {
      builder.url(baseUrl + STATUS_PATH)
    } else {
      val body = connectJson.encodeToString(command).toRequestBody("application/json; charset=utf-8".toMediaType())
      builder.url(baseUrl + COMMAND_PATH).post(body)
    }
    client.newCall(builder.build()).execute().use { response ->
      check(response.isSuccessful) { "设备返回 HTTP ${response.code}" }
      val body = checkNotNull(response.body)
      check(!body.source().request(2L * MAX_BODY_BYTES + 1)) { "设备返回的数据过大" }
      val status = connectJson.decodeFromString<EchoConnectStatus>(body.string())
      check(status.proto == ECHO_CONNECT_PROTO && status.deviceId.isNotBlank()) { "设备协议不兼容" }
      check(status.deviceId != localDeviceId) { "不能连接本机" }
      check(expectedId == null || expectedId == status.deviceId) { "设备地址已变更，请重新连接" }
      status
    }
  }

  private fun remember(peer: EchoConnectPeer, status: EchoConnectStatus) {
    state.update { current ->
      val peers = current.peers.toMutableList()
      val index = peers.indexOfFirst { it.deviceId == peer.deviceId }
      val updated = peer.copy(
        deviceName = status.deviceName,
        deviceType = status.deviceType,
        isPlaying = status.isPlaying,
        nowPlayingTitle = status.currentSong?.title.orEmpty(),
        nowPlayingArtist = status.currentSong?.artist.orEmpty(),
        lastSeenMs = System.currentTimeMillis(),
        isManual = peer.isManual || peers.getOrNull(index)?.isManual == true,
      )
      if (index < 0) peers.add(updated) else peers[index] = updated
      current.copy(
        peers = peers,
        activePeerStatus = if (current.activePeerId == peer.deviceId) status else current.activePeerStatus,
      )
    }
  }

  fun selectPeer(peerId: String?) {
    scope.launch {
      if (state.value.enabled) activate(peerId)
    }
  }

  private fun activate(peerId: String?, initial: EchoConnectStatus? = null) {
    pollJob?.cancel()
    state.update { it.copy(activePeerId = peerId, activePeerStatus = initial) }
    if (peerId == null) return
    pollJob = scope.launch {
      if (initial != null) delay(1_200L)
      while (isActive) {
        val peer = state.value.peers.firstOrNull { it.deviceId == peerId } ?: break
        val before = state.value.activePeerStatus
        try {
          val status = request(peer.baseUrl, peerId)
          // A command response that arrived during this poll takes precedence.
          if (state.value.activePeerStatus === before) remember(peer, status)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          if (state.value.activePeerStatus === before) state.update { it.copy(activePeerStatus = null) }
        }
        delay(1_200L)
      }
    }
  }

  private fun operation(onResult: (Boolean, String) -> Unit, block: suspend () -> String) {
    scope.launch {
      if (!state.value.enabled || state.value.isBusy) {
        onResult(false, if (!state.value.enabled) "设备互联已关闭" else "正在操作，请稍后再试")
        return@launch
      }
      state.update { it.copy(isBusy = true, statusMessage = null) }
      val message = try {
        block()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        val reason = if (error is IllegalStateException) error.message else null
        val failure = reason ?: "无法连接设备，请检查地址和网络"
        state.update { it.copy(isBusy = false, statusMessage = failure) }
        onResult(false, failure)
        return@launch
      }
      state.update { it.copy(isBusy = false, statusMessage = message) }
      onResult(true, message)
    }
  }

  fun connectManualPeer(address: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
    operation(onResult) {
      val (host, port) = checkNotNull(parseManualPeerAddress(address)) { "请输入有效的设备地址和端口" }
      val status = request("http://$host:$port")
      val peer = EchoConnectPeer(status.deviceId, status.deviceName, status.deviceType, host, port, isManual = true)
      remember(peer, status)
      activate(peer.deviceId, status)
      "已连接 ${status.deviceName}"
    }
  }

  fun transferPlaybackToPeer(peer: EchoConnectPeer, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
    operation(onResult) {
      val playback = playerController.state.value
      check(playback.queue.isNotEmpty()) { "当前播放队列为空" }
      val command = EchoConnectCommand(
        action = "handoff",
        queue = playback.queue,
        startIndex = playback.currentIndex,
        positionMs = playback.positionMs,
        autoPlay = playback.isPlaying,
      )
      val status = request(peer.baseUrl, peer.deviceId, command)
      playerController.pause()
      remember(peer, status)
      activate(peer.deviceId, status)
      "已将播放转移到 ${status.deviceName}"
    }
  }

  fun pullPlaybackFromPeer(peer: EchoConnectPeer, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
    operation(onResult) {
      val status = request(peer.baseUrl, peer.deviceId)
      val queue = status.queue.ifEmpty { listOfNotNull(status.currentSong) }
      check(queue.isNotEmpty()) { "对方播放队列为空" }
      playerController.handoffQueue(queue, status.currentIndex, status.positionMs, status.isPlaying)
      activate(null)
      val paused = try {
        request(peer.baseUrl, peer.deviceId, EchoConnectCommand(action = "pause"))
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        error("已在本机接收播放，但未能确认对方已暂停")
      }
      remember(peer, paused)
      "已将播放转移到本机"
    }
  }

  fun sendRemoteCommand(
    peer: EchoConnectPeer,
    action: String,
    positionMs: Long? = null,
    volume: Float? = null,
    onResult: (Boolean, String) -> Unit = { _, _ -> },
  ) {
    operation(onResult) {
      val command = EchoConnectCommand(action = action, positionMs = positionMs, volume = volume)
      val status = request(peer.baseUrl, peer.deviceId, command)
      remember(peer, status)
      "已发送控制指令"
    }
  }
}
