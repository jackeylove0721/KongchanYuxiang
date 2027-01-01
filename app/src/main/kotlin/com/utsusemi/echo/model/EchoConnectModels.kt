package com.utsusemi.echo.model

import kotlinx.serialization.Serializable

const val ECHO_CONNECT_PROTO = "echo-connect-v1"
const val ECHO_CONNECT_UDP_PORT = 38921
const val ECHO_CONNECT_HTTP_PORT = 38922

@Serializable
data class EchoConnectBeacon(
  val proto: String = ECHO_CONNECT_PROTO,
  val deviceId: String,
  val deviceName: String,
  val deviceType: String = "android",
  val httpPort: Int = ECHO_CONNECT_HTTP_PORT,
  val isPlaying: Boolean = false,
  val nowPlayingTitle: String = "",
  val nowPlayingArtist: String = "",
  val updatedAtMs: Long = 0L,
)

@Serializable
data class EchoConnectStatus(
  val proto: String = ECHO_CONNECT_PROTO,
  val deviceId: String,
  val deviceName: String,
  val deviceType: String = "android",
  val httpPort: Int = ECHO_CONNECT_HTTP_PORT,
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val volume: Float = 1f,
  val playMode: String = "ORDER",
  val currentIndex: Int = -1,
  val currentSong: Song? = null,
  val queue: List<Song> = emptyList(),
)

@Serializable
data class EchoConnectCommand(
  val proto: String = ECHO_CONNECT_PROTO,
  val action: String,
  val positionMs: Long? = null,
  val volume: Float? = null,
  val queue: List<Song> = emptyList(),
  val startIndex: Int = 0,
  val autoPlay: Boolean = true,
)

data class EchoConnectPeer(
  val deviceId: String,
  val deviceName: String,
  val deviceType: String,
  val host: String,
  val httpPort: Int,
  val isPlaying: Boolean = false,
  val nowPlayingTitle: String = "",
  val nowPlayingArtist: String = "",
  val lastSeenMs: Long = 0L,
  val isManual: Boolean = false,
) {
  val baseUrl: String get() = "http://$host:$httpPort"
}

data class EchoConnectUiState(
  val enabled: Boolean = true,
  val localDeviceName: String = "",
  val localIpAddress: String = "",
  val localHttpPort: Int = ECHO_CONNECT_HTTP_PORT,
  val peers: List<EchoConnectPeer> = emptyList(),
  val activePeerId: String? = null,
  val activePeerStatus: EchoConnectStatus? = null,
  val isBusy: Boolean = false,
  val statusMessage: String? = null,
)
