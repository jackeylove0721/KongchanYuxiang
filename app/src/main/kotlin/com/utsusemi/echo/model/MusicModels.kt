package com.utsusemi.echo.model

import kotlinx.serialization.Serializable

@Serializable
data class ArtistRef(
  val id: String = "",
  val name: String,
)

@Serializable
data class Song(
  val id: String,
  val title: String,
  val artist: String,
  val album: String,
  val coverUrl: String,
  val durationMs: Long,
  val source: String = "netease",
  val audioUrl: String? = null,
  val artists: List<ArtistRef> = emptyList(),
  val albumId: String = "",
  val mvId: String = "",
)

fun songStorageKey(song: Song): String = "${song.source}:${song.id}"
fun Song.isLiveRadio(): Boolean = source == "radio"
fun Song.isLocalFile(): Boolean = source == "local"

@Serializable
enum class SearchCategory {
  ALL,
  INSTRUMENTAL,
  RADIO,
}

@Serializable
data class DownloadedTrack(
  val song: Song,
  val filePath: String,
  val fileSizeBytes: Long = 0L,
  val downloadedAtMs: Long = 0L,
  val localCoverPath: String = "",
  val lyricsJson: String = "",
)

data class DownloadProgress(
  val songKey: String,
  val song: Song,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = 0L,
  val isFailed: Boolean = false,
  val errorMessage: String = "",
) {
  val fraction: Float
    get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class SongMvInfo(
  val mvId: String,
  val title: String,
  val artist: String,
  val coverUrl: String = "",
  val videoUrl: String,
)

@Serializable
data class OnlinePlaylist(
  val id: String,
  val name: String,
  val coverUrl: String,
  val playCount: Long = 0L,
  val trackCount: Int = 0,
  val description: String = "",
  val updateFrequency: String = "",
  val specialType: Int = 0,
)

@Serializable
data class UserPlaylist(
  val id: String,
  val name: String,
  val coverUrl: String = "",
  val songs: List<Song> = emptyList(),
  val isCollectedOnline: Boolean = false,
  val sourceLabel: String = "自建歌单",
)

@Serializable
enum class CustomSourceType {
  HTTP_TEMPLATE,
  LX_JS_SCRIPT,
}

@Serializable
data class CustomAudioSource(
  val id: String,
  val name: String,
  val urlTemplate: String,
  val urlJsonPath: String = "",
  val headers: Map<String, String> = emptyMap(),
  val quality: String = "320",
  val enabled: Boolean = true,
  val sourceType: CustomSourceType = CustomSourceType.HTTP_TEMPLATE,
  val scriptContent: String = "",
  val version: String = "",
  val author: String = "",
  val description: String = "",
)

data class NetEaseQrStatus(
  val code: Int,
  val message: String,
  val cookie: String = "",
  val nickname: String = "",
  val avatarUrl: String = "",
)

@Serializable
data class NetEaseAccount(
  val userId: Long = 0L,
  val nickname: String = "",
  val avatarUrl: String = "",
  val cookie: String = "",
  val vipType: Int = 0,
) {
  val isLoggedIn: Boolean get() = cookie.isNotBlank() && (cookie.contains("MUSIC_U=") || userId > 0L)
}

@Serializable
enum class AudioSourceMode {
  CUSTOM_FIRST,
  NETEASE_ACCOUNT,
  METING_PRIMARY,
  NETEASE_OUTER,
  ITUNES_FALLBACK,
}

@Serializable
enum class PlaybackSourcePriority {
  OFFICIAL_FIRST,
  CUSTOM_FIRST,
  OFFICIAL_ONLY,
}

@Serializable
data class AppSettings(
  val audioSourceMode: AudioSourceMode = AudioSourceMode.METING_PRIMARY,
  val showBilingualLyrics: Boolean = true,
  val lyricFontScale: Float = 1.0f,
  val dynamicColorEnabled: Boolean = true,
  val lyricIslandEnabled: Boolean = false,
  val lyricIslandOffsetYDp: Int = 6,
  val updateRepo: String = "jackeylove0721/KongchanYuxiang",
  val updateMirrorPrefix: String = "",
  val autoCheckUpdates: Boolean = true,
  val ignoredUpdateTag: String = "",
  val receiveBetaUpdates: Boolean = false,
  val playbackSourcePriority: PlaybackSourcePriority = PlaybackSourcePriority.OFFICIAL_FIRST,
)

data class AppReleaseInfo(
  val tagName: String,
  val title: String,
  val releaseNotes: String,
  val htmlUrl: String,
  val apkDownloadUrl: String = "",
  val apkName: String = "",
  val apkSizeBytes: Long = 0L,
  val publishedAt: String = "",
  val isPrerelease: Boolean = false,
)

enum class PlayMode {
  ORDER,
  REPEAT_ONE,
  SHUFFLE,
  HEARTBEAT,
}

@Serializable
data class LyricWord(
  val startMs: Long,
  val durationMs: Long,
  val text: String,
)

@Serializable
data class LyricLine(
  val timeMs: Long,
  val text: String,
  val translation: String? = null,
  val romaji: String? = null,
  val words: List<LyricWord> = emptyList(),
)

data class HomeFeed(
  val dailyPicks: List<Song>,
  val featuredPlaylists: List<OnlinePlaylist>,
  val quickListenSongs: List<Song>,
  val openRadioStations: List<Song> = emptyList(),
)

@Serializable
data class ArtistAlbum(
  val id: String,
  val name: String,
  val coverUrl: String = "",
  val publishTime: Long = 0L,
  val trackCount: Int = 0,
  val subType: String = "",
)

data class ArtistProfile(
  val id: String,
  val name: String,
  val alias: List<String> = emptyList(),
  val avatarUrl: String = "",
  val briefDesc: String = "",
  val musicCount: Int = 0,
  val albumCount: Int = 0,
  val hotSongs: List<Song> = emptyList(),
  val albums: List<ArtistAlbum> = emptyList(),
)

private val ARTIST_SPLIT_REGEX = Regex("[/、,&]")

fun Song.resolvedArtists(): List<ArtistRef> {
  if (artists.isNotEmpty()) return artists
  return artist.split(ARTIST_SPLIT_REGEX)
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .map { ArtistRef(id = "", name = it) }
}

fun songCoverKey(song: Song): String = "song:${song.source}:${song.id}"

fun albumCoverKey(album: String): String = "album:${album.trim().lowercase()}"

fun Song.effectiveCoverUrl(customCovers: Map<String, String>): String {
  customCovers[songCoverKey(this)]?.takeIf { it.isNotBlank() }?.let { return it }
  if (album.isNotBlank()) {
    customCovers[albumCoverKey(album)]?.takeIf { it.isNotBlank() }?.let { return it }
  }
  return coverUrl
}
