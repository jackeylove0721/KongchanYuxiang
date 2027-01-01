package com.utsusemi.echo.model

import java.net.URLDecoder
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
  NETEASE,
  QQ,
  KUGOU,
  KUWO,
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
enum class MusicPlatform {
  NETEASE,
  QQ,
  KUWO,
  KUGOU,
  KUGOU_CONCEPT,
  QISHUI,
}

@Serializable
data class PlatformAccount(
  val platform: MusicPlatform,
  val accountId: String = "",
  val nickname: String = "",
  val avatarUrl: String = "",
  val cookie: String = "",
  val updatedAtMs: Long = 0L,
  val statusNote: String = "",
) {
  val isLoggedIn: Boolean get() = cookie.isNotBlank()
}

data class MusicPlatformSpec(
  val platform: MusicPlatform,
  val displayName: String,
  val shortTag: String,
  val webLoginUrl: String,
  val desktopLoginUrl: String,
  val cookieDomains: List<String>,
  val requiredCookieKeys: List<String>,
  val cookieHint: String,
  val capabilitySummary: String,
  val supportsNativeQr: Boolean = false,
)

object MusicPlatformCatalog {
  val allSpecs: List<MusicPlatformSpec> = listOf(
    MusicPlatformSpec(
      platform = MusicPlatform.NETEASE,
      displayName = "网易云音乐",
      shortTag = "网易云",
      webLoginUrl = "https://music.163.com/m/login",
      desktopLoginUrl = "https://music.163.com/#/login",
      cookieDomains = listOf("https://music.163.com"),
      requiredCookieKeys = listOf("MUSIC_U"),
      cookieHint = "MUSIC_U=xxxx; __csrf=xxxx",
      capabilitySummary = "支持扫码 / 网页 / Cookie 登录，自动同步个人歌单、心动模式与账号音质",
      supportsNativeQr = true,
    ),
    MusicPlatformSpec(
      platform = MusicPlatform.QQ,
      displayName = "QQ 音乐",
      shortTag = "QQ",
      webLoginUrl = "https://y.qq.com/",
      desktopLoginUrl = "https://y.qq.com/",
      cookieDomains = listOf("https://y.qq.com", "https://qq.com"),
      requiredCookieKeys = listOf("qm_keyst", "qqmusic_key", "p_skey"),
      cookieHint = "uin=xxxx; qm_keyst=xxxx; qqmusic_key=xxxx",
      capabilitySummary = "支持官方网页登录与手动 Cookie，保存 QQ / 微信账号会话并识别账号信息",
    ),
    MusicPlatformSpec(
      platform = MusicPlatform.KUWO,
      displayName = "酷我音乐",
      shortTag = "酷我",
      webLoginUrl = "https://www.kuwo.cn/",
      desktopLoginUrl = "https://www.kuwo.cn/",
      cookieDomains = listOf("https://www.kuwo.cn", "https://kuwo.cn"),
      requiredCookieKeys = listOf("userid", "websid", "sid", "token"),
      cookieHint = "userid=xxxx; websid=xxxx",
      capabilitySummary = "支持官方网页登录与手动 Cookie，保存酷我账号会话与登录态",
    ),
    MusicPlatformSpec(
      platform = MusicPlatform.KUGOU,
      displayName = "酷狗音乐",
      shortTag = "酷狗",
      webLoginUrl = "https://www.kugou.com/",
      desktopLoginUrl = "https://www.kugou.com/",
      cookieDomains = listOf("https://www.kugou.com", "https://kugou.com"),
      requiredCookieKeys = listOf("KuGoo", "userid", "token", "t"),
      cookieHint = "KuGoo=KugooID=xxxx&t=xxxx; userid=xxxx; token=xxxx",
      capabilitySummary = "支持官方网页登录与手动 Cookie，自动解析酷狗账号 ID 与昵称",
    ),
    MusicPlatformSpec(
      platform = MusicPlatform.KUGOU_CONCEPT,
      displayName = "酷狗音乐概念版",
      shortTag = "酷狗概念",
      webLoginUrl = "https://www.kugou.com/",
      desktopLoginUrl = "https://www.kugou.com/",
      cookieDomains = listOf("https://www.kugou.com", "https://kugou.com"),
      requiredCookieKeys = listOf("KuGoo", "userid", "token", "t"),
      cookieHint = "userid=xxxx; token=xxxx; dfid=xxxx",
      capabilitySummary = "与酷狗同账号体系，可独立保存概念版 Cookie/Token（免费听权益仅官方 App 内有效）",
    ),
    MusicPlatformSpec(
      platform = MusicPlatform.QISHUI,
      displayName = "汽水音乐",
      shortTag = "汽水",
      webLoginUrl = "https://creator.douyin.com/",
      desktopLoginUrl = "https://creator.douyin.com/",
      cookieDomains = listOf(
        "https://creator.douyin.com",
        "https://www.douyin.com",
        "https://music.douyin.com",
        "https://douyin.com",
      ),
      requiredCookieKeys = listOf("sessionid", "sessionid_ss", "sid_tt", "passport_auth_status"),
      cookieHint = "sessionid=xxxx; sid_tt=xxxx; ttwid=xxxx",
      capabilitySummary = "汽水音乐共用抖音账号，通过抖音官方网页登录并保存会话（票据过期后需重登）",
    ),
  )

  fun specOf(platform: MusicPlatform): MusicPlatformSpec = allSpecs.first { it.platform == platform }

  fun hasValidAuthCookie(platform: MusicPlatform, rawCookie: String): Boolean {
    val cookies = PlatformCookieParser.cookieMap(rawCookie)
    return specOf(platform).requiredCookieKeys.any { key ->
      val value = cookies[key] ?: return@any false
      if (key == "KuGoo") {
        val params = PlatformCookieParser.kugouParams(value)
        !params["KugooID"].isNullOrBlank() || !params["t"].isNullOrBlank()
      } else {
        value.isNotBlank()
      }
    }
  }
}

// Share the same parsing rules between catalog validation and profile extraction.
internal object PlatformCookieParser {
  private val header = Regex("^Cookie\\s*:", RegexOption.IGNORE_CASE)
  private val cookieName = Regex("[a-zA-Z0-9!#$%&'*+.^_`|~-]+")

  fun pairs(rawCookie: String): Sequence<Pair<String, String>> = rawCookie.lineSequence()
    .flatMap { it.trim().replaceFirst(header, "").splitToSequence(';') }
    .mapNotNull(::parsePair)

  private fun parsePair(part: String): Pair<String, String>? {
    val separator = part.indexOf('=')
    if (separator <= 0) return null
    val name = part.substring(0, separator).trim()
    val value = part.substring(separator + 1).trim()
    if (!cookieName.matches(name) || value.any { it.isISOControl() }) return null
    return name to value
  }

  fun cookieMap(rawCookie: String): Map<String, String> =
    pairs(rawCookie).associateTo(sortedMapOf(String.CASE_INSENSITIVE_ORDER)) { (key, value) ->
      key to value.removeSurrounding("\"").trim()
    }

  fun kugouParams(value: String): Map<String, String> {
    // Split before decoding so an escaped '&' inside a nickname stays part of the name.
    val query = if ('=' in value) value else decode(value)
    return query.splitToSequence('&').mapNotNull(::parsePair)
      .associateTo(sortedMapOf(String.CASE_INSENSITIVE_ORDER)) { (key, part) ->
        key to decode(part).removeSurrounding("\"").trim()
      }
  }

  fun decode(value: String): String = try {
    URLDecoder.decode(value, "UTF-8")
  } catch (_: IllegalArgumentException) {
    value
  }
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
  val allowConcurrentPlayback: Boolean = false,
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
