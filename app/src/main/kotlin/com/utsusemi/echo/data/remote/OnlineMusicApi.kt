package com.utsusemi.echo.data.remote

import com.utsusemi.echo.data.CustomSourceParser
import com.utsusemi.echo.data.LrcParser
import com.utsusemi.echo.model.ArtistAlbum
import com.utsusemi.echo.model.ArtistProfile
import com.utsusemi.echo.model.ArtistRef
import com.utsusemi.echo.model.AudioSourceMode
import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.NetEaseQrStatus
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.SongMvInfo
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import java.util.concurrent.TimeUnit

private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36"
private const val NETEASE_REFERER = "https://music.163.com/"
private const val MAX_JSON_BODY_BYTES = 512L * 1024L
private const val QR_CODE_INVALID = -1
private const val QR_CODE_AUTHORIZED = 803

private fun ResponseBody.readAtMost(maxBytes: Long): String {
  val buffer = Buffer()
  var total = 0L
  source().use { source ->
    while (total < maxBytes) {
      val read = source.read(buffer, maxBytes - total)
      if (read == -1L) break
      total += read
    }
  }
  return buffer.readUtf8()
}

fun normalizeHttpsUrl(url: String?): String {
  if (url.isNullOrBlank()) return ""
  return if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url
}

private val JsonElement?.jsonObjectOrNull: JsonObject? get() = this as? JsonObject
private val JsonElement?.jsonArrayOrNull: JsonArray? get() = this as? JsonArray

private fun JsonObject.stringOrEmpty(key: String): String =
  (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()

private fun JsonObject.longOrZero(key: String): Long {
  val el = this[key] as? JsonPrimitive ?: return 0L
  return el.longOrNull ?: el.doubleOrNull?.toLong() ?: 0L
}

private fun JsonObject.intOrZero(key: String): Int {
  val el = this[key] as? JsonPrimitive ?: return 0
  return el.longOrNull?.toInt() ?: el.doubleOrNull?.toInt() ?: 0
}

private fun JsonObject.optString(key: String): String? =
  (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

private fun JsonObject.toArtistRef(): ArtistRef = ArtistRef(
  id = longOrZero("id").takeIf { it != 0L }?.toString().orEmpty(),
  name = stringOrEmpty("name"),
)

private fun JsonObject?.albumId(): String =
  this?.longOrZero("id")?.takeIf { it > 0L }?.toString().orEmpty()

private fun JsonObject.mvId(): String =
  longOrZero("mv").ifZero { longOrZero("mvid") }.takeIf { it > 0L }?.toString().orEmpty()

private fun JsonObject.httpUrl(key: String): String? =
  stringOrEmpty(key).takeIf { it.startsWith("http://") || it.startsWith("https://") }

internal fun parseMvUrlJson(root: JsonObject?): String? =
  root?.get("data").jsonObjectOrNull?.httpUrl("url")

private fun JsonObject.toSong(): Song? {
  val id = longOrZero("id")
  if (id == 0L) return null
  val artists = (this["ar"].jsonArrayOrNull ?: this["artists"].jsonArrayOrNull)
    ?.mapNotNull { it.jsonObjectOrNull?.toArtistRef() }
    ?.filter { it.name.isNotBlank() }
    ?: emptyList()
  val albumObj = this["al"].jsonObjectOrNull ?: this["album"].jsonObjectOrNull
  val duration = longOrZero("dt").ifZero { longOrZero("duration") }
  return Song(
    id = id.toString(),
    title = stringOrEmpty("name"),
    artist = artists.joinToString("/") { it.name },
    album = albumObj?.stringOrEmpty("name").orEmpty(),
    coverUrl = normalizeHttpsUrl(albumObj?.optString("picUrl")),
    durationMs = duration,
    source = "netease",
    artists = artists,
    albumId = albumObj.albumId(),
    mvId = mvId(),
  )
}

private fun Long.ifZero(block: () -> Long): Long = if (this == 0L) block() else this

data class HeartbeatApiResult(
  val recommended: List<Song> = emptyList(),
  val familiar: List<Song> = emptyList(),
  val fromNetEaseIntelligence: Boolean = false,
)

internal fun parseHeartbeatIntelligenceResponse(root: JsonObject?): Pair<List<Song>, List<Song>> {
  val recommended = mutableListOf<Song>()
  val familiar = mutableListOf<Song>()
  for (entry in root?.get("data").jsonArrayOrNull.orEmpty()) {
    val item = entry.jsonObjectOrNull ?: continue
    val flag = item["recommended"] as? JsonPrimitive ?: continue
    if (flag.isString) continue
    val isRecommendation = flag.booleanOrNull ?: continue
    val song = item["songInfo"].jsonObjectOrNull?.toSong() ?: continue
    if (isRecommendation) recommended.add(song) else familiar.add(song)
  }
  return recommended.distinctBy { it.source to it.id } to familiar.distinctBy { it.source to it.id }
}

internal fun rankCollaborativePlaylistSongs(
  seedSongId: String,
  playlistTrackLists: List<List<Song>>,
  limit: Int = 30,
): List<Song> {
  if (limit <= 0) return emptyList()
  val playlists = playlistTrackLists.map { tracks ->
    tracks.filterNot { it.id == seedSongId }.distinctBy { it.source to it.id }
  }
  val counts = playlists.flatten().groupingBy { it.source to it.id }.eachCount()
  val ranked = mutableListOf<Song>()
  val seen = mutableSetOf<Pair<String, String>>()
  for (count in counts.values.distinct().sortedDescending()) {
    val rounds = playlists.map { tracks ->
      tracks.filter { counts[it.source to it.id] == count }.iterator()
    }
    // A shared track already selected by another playlist doesn't consume this turn.
    while (rounds.any { it.hasNext() }) {
      for (tracks in rounds) {
        for (song in tracks) {
          if (!seen.add(song.source to song.id)) continue
          ranked.add(song)
          if (ranked.size == limit) return ranked
          break
        }
      }
    }
  }
  return ranked
}

class OnlineMusicApi(
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(12, TimeUnit.SECONDS)
    .followRedirects(true)
    .build(),
) {

  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }

  private val neteaseHeaders = mapOf(
    "User-Agent" to USER_AGENT,
    "Referer" to NETEASE_REFERER,
  ).toHeaders()

  private val plainHeaders = mapOf("User-Agent" to USER_AGENT).toHeaders()

  private fun neteaseHeadersWith(cookie: String?): Headers =
    if (cookie.isNullOrBlank()) {
      neteaseHeaders
    } else {
      neteaseHeaders.newBuilder().add("Cookie", cookie.trim()).build()
    }

  // ---------- internal helpers ----------

  private suspend fun getJson(url: String, headers: Headers = plainHeaders): JsonElement =
    executeJson(Request.Builder().url(url).headers(headers).get().build())

  private suspend fun postFormJson(
    url: String,
    params: Map<String, String>,
    headers: Headers = neteaseHeaders,
  ): JsonElement {
    val form = FormBody.Builder()
    for ((key, value) in params) form.add(key, value)
    return executeJson(Request.Builder().url(url).headers(headers).post(form.build()).build())
  }

  private suspend fun executeJson(request: Request): JsonElement = withContext(Dispatchers.IO) {
    client.newCall(request).execute().use { response ->
      val body = response.body?.string()
      if (!response.isSuccessful || body.isNullOrBlank()) {
        throw OnlineMusicException("HTTP ${response.code} for ${request.url}")
      }
      json.parseToJsonElement(body)
    }
  }

  private suspend fun getText(url: String, headers: okhttp3.Headers = plainHeaders): String {
    return withContext(Dispatchers.IO) {
      val request = Request.Builder().url(url).headers(headers).get().build()
      client.newCall(request).execute().use { response ->
        val body = response.body?.string()
        if (!response.isSuccessful) throw OnlineMusicException("HTTP ${response.code} for $url")
        body.orEmpty()
      }
    }
  }

  private suspend fun headInfo(url: String): Triple<Int, String?, String> {
    return withContext(Dispatchers.IO) {
      val request = Request.Builder().url(url).headers(plainHeaders).head().build()
      client.newCall(request).execute().use { response ->
        Triple(response.code, response.header("Content-Type"), response.request.url.toString())
      }
    }
  }

  private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

  // ---------- playlists ----------

  suspend fun fetchRecommendedPlaylists(limit: Int = 12, neteaseCookie: String? = null): List<OnlinePlaylist> {
    val root = getJson(
      "https://music.163.com/api/personalized/playlist?limit=$limit",
      neteaseHeadersWith(neteaseCookie),
    ).jsonObjectOrNull
    val result = root?.get("result").jsonArrayOrNull ?: return emptyList()
    return result.mapNotNull { el ->
      val item = el.jsonObjectOrNull ?: return@mapNotNull null
      val id = item.longOrZero("id")
      if (id == 0L) null
      else OnlinePlaylist(
        id = id.toString(),
        name = item.stringOrEmpty("name"),
        coverUrl = normalizeHttpsUrl(item.optString("picUrl") ?: item.optString("coverImgUrl")),
        playCount = item.longOrZero("playCount"),
        trackCount = item.intOrZero("trackCount"),
      )
    }
  }

  suspend fun fetchToplists(neteaseCookie: String? = null): List<OnlinePlaylist> {
    val root = getJson("https://music.163.com/api/toplist", neteaseHeadersWith(neteaseCookie)).jsonObjectOrNull
    val list = root?.get("list").jsonArrayOrNull ?: return emptyList()
    return list.mapNotNull { el ->
      val item = el.jsonObjectOrNull ?: return@mapNotNull null
      val id = item.longOrZero("id")
      if (id == 0L) null
      else OnlinePlaylist(
        id = id.toString(),
        name = item.stringOrEmpty("name"),
        coverUrl = normalizeHttpsUrl(item.optString("coverImgUrl")),
        playCount = item.longOrZero("playCount"),
        trackCount = item.intOrZero("trackCount"),
        description = item.optString("description").orEmpty(),
        updateFrequency = item.optString("updateFrequency").orEmpty(),
      )
    }
  }

  suspend fun fetchPlaylistDetail(
    playlistId: String,
    limit: Int = 60,
    neteaseCookie: String? = null,
  ): Pair<OnlinePlaylist, List<Song>> {
    val root = getJson(
      "https://music.163.com/api/v6/playlist/detail?id=$playlistId&n=$limit",
      neteaseHeadersWith(neteaseCookie),
    ).jsonObjectOrNull
    val playlist = root?.get("playlist").jsonObjectOrNull
      ?: throw OnlineMusicException("No playlist in response for id=$playlistId")
    val songs = playlist["tracks"].jsonArrayOrNull.orEmpty()
      .mapNotNull { it.jsonObjectOrNull?.toSong() }
      .distinctBy { it.source to it.id }
    val online = OnlinePlaylist(
      id = playlist.longOrZero("id").takeUnless { it == 0L }?.toString() ?: playlistId,
      name = playlist.stringOrEmpty("name"),
      coverUrl = normalizeHttpsUrl(playlist.optString("coverImgUrl")),
      playCount = playlist.longOrZero("playCount"),
      trackCount = playlist.intOrZero("trackCount"),
      description = playlist.optString("description").orEmpty(),
    )
    return online to enrichCovers(songs)
  }

  // ---------- search ----------

  suspend fun searchSongs(query: String, limit: Int = 30, neteaseCookie: String? = null): List<Song> {
    val encoded = encode(query)
    val songs = withNetworkFallback(emptyList()) {
      val root = getJson(
        "https://music.163.com/api/search/get/web?s=$encoded&type=1&limit=$limit&offset=0",
        neteaseHeadersWith(neteaseCookie),
      ).jsonObjectOrNull
      val result = root?.get("result").jsonObjectOrNull
      result?.get("songs").jsonArrayOrNull.orEmpty()
        .mapNotNull { it.jsonObjectOrNull?.toSearchSong() }
        .distinctBy { it.source to it.id }
    }

    if (songs.isNotEmpty()) {
      val enriched = enrichCovers(songs)
      if (enriched.isNotEmpty()) return enriched
      return songs
    }
    return searchItunes(query)
  }

  private fun JsonObject.toSearchSong(): Song? {
    val id = longOrZero("id")
    if (id == 0L) return null
    val artists = this["artists"].jsonArrayOrNull
      ?.mapNotNull { it.jsonObjectOrNull?.toArtistRef() }
      ?.filter { it.name.isNotBlank() }
      ?: emptyList()
    val albumObj = this["album"].jsonObjectOrNull
    return Song(
      id = id.toString(),
      title = stringOrEmpty("name"),
      artist = artists.joinToString("/") { it.name },
      album = albumObj?.stringOrEmpty("name").orEmpty(),
      coverUrl = normalizeHttpsUrl(albumObj?.optString("picUrl")),
      durationMs = longOrZero("duration"),
      source = "netease",
      artists = artists,
      albumId = albumObj.albumId(),
      mvId = mvId(),
    )
  }

  private fun songDetailUrls(songIds: List<String>): List<String> {
    val ids = encode(songIds.joinToString(",", "[", "]"))
    val c = encode(songIds.joinToString(",", "[", "]") { "{\"id\":$it}" })
    return listOf(
      "https://music.163.com/api/v3/song/detail?c=$c",
      "https://music.163.com/api/song/detail/?ids=$ids",
    )
  }

  suspend fun fetchSongMetadata(songId: String, neteaseCookie: String? = null): Pair<String, String> {
    if (songId.isEmpty() || songId.any { it !in '0'..'9' }) return "" to ""
    for (url in songDetailUrls(listOf(songId))) {
      val song = withNetworkFallback(null) {
        val root = getJson(url, neteaseHeadersWith(neteaseCookie)).jsonObjectOrNull
        root?.get("songs").jsonArrayOrNull?.firstOrNull().jsonObjectOrNull
      } ?: continue
      val album = song["al"].jsonObjectOrNull ?: song["album"].jsonObjectOrNull
      val albumId = album.albumId()
      val mvId = song.mvId()
      if (albumId.isNotEmpty() || mvId.isNotEmpty()) return albumId to mvId
    }
    return "" to ""
  }

  suspend fun fetchMvInfo(
    mvId: String,
    fallbackTitle: String,
    fallbackArtist: String,
    fallbackCoverUrl: String = "",
    neteaseCookie: String? = null,
  ): SongMvInfo? {
    if (mvId.isBlank() || mvId == "0") return null
    val id = encode(mvId)
    suspend fun fetch(path: String) = withNetworkFallback(null) {
      getJson("https://music.163.com/api/$path", neteaseHeadersWith(neteaseCookie)).jsonObjectOrNull
    }
    val url = listOf(720, 480).firstNotNullOfOrNull { resolution ->
      parseMvUrlJson(fetch("song/enhance/play/mv/url?id=$id&r=$resolution"))
    } ?: run {
      val detail = fetch("mv/detail?id=$id&type=mp4")
      val brs = detail?.get("data").jsonObjectOrNull?.get("brs").jsonObjectOrNull ?: return null
      listOf("720", "480", "240").firstNotNullOfOrNull { brs.httpUrl(it) }
    } ?: return null
    return SongMvInfo(
      mvId = mvId,
      title = fallbackTitle,
      artist = fallbackArtist,
      coverUrl = fallbackCoverUrl,
      videoUrl = url,
    )
  }

  internal suspend fun enrichCovers(songs: List<Song>): List<Song> {
    val missing = songs.filter { it.source == "netease" && it.coverUrl.isBlank() && it.id.matches(Regex("[0-9]+")) }
    if (missing.isEmpty()) return songs
    val coverById = mutableMapOf<String, String>()
    missing.map { it.id }.distinct().chunked(20).forEach { chunk ->
      for (url in songDetailUrls(chunk)) {
        withNetworkFallback(Unit) {
          val root = getJson(url, neteaseHeaders).jsonObjectOrNull
          for (el in root?.get("songs").jsonArrayOrNull.orEmpty()) {
            val song = el.jsonObjectOrNull ?: continue
            val id = song.longOrZero("id").toString()
            val album = song["al"].jsonObjectOrNull ?: song["album"].jsonObjectOrNull
            val pic = normalizeHttpsUrl(album?.optString("picUrl"))
            if (id in chunk && pic.startsWith("https://")) coverById[id] = pic
          }
        }
        if (chunk.all { it in coverById }) break
      }
    }
    return songs.map { song ->
      if (song.source == "netease" && song.coverUrl.isBlank()) {
        coverById[song.id]?.let { song.copy(coverUrl = it) } ?: song
      } else song
    }
  }

  private suspend fun searchItunes(query: String, limit: Int = 20): List<Song> {
    val root = getJson(
      "https://itunes.apple.com/search?term=${encode(query)}&media=music&limit=$limit",
    ).jsonObjectOrNull
    val results = root?.get("results").jsonArrayOrNull ?: return emptyList()
    return results.mapNotNull { el ->
      val item = el.jsonObjectOrNull ?: return@mapNotNull null
      val trackId = item.longOrZero("trackId")
      if (trackId == 0L) null
      else {
        val artwork = item.optString("artworkUrl100")?.replace("100x100bb", "600x600bb")
        Song(
          id = trackId.toString(),
          title = item.stringOrEmpty("trackName"),
          artist = item.stringOrEmpty("artistName"),
          album = item.stringOrEmpty("collectionName"),
          coverUrl = normalizeHttpsUrl(artwork),
          durationMs = item.longOrZero("trackTimeMillis"),
          source = "itunes",
          audioUrl = item.optString("previewUrl"),
        )
      }
    }.distinctBy { it.source to it.id }
  }

  // ---------- audio url resolution ----------

  suspend fun resolveAudioUrl(
    song: Song,
    mode: AudioSourceMode,
    customSources: List<CustomAudioSource> = emptyList(),
    neteaseCookie: String? = null,
    allowItunesFallback: Boolean = true,
    accountFirst: Boolean = false,
  ): String? {
    if (song.audioUrl != null && song.source == "itunes") return song.audioUrl

    // Playback prefers the signed-in account even in modes that omit it.
    // Connectivity checks retain their original mode-specific order.
    if (accountFirst) resolveViaNeteaseAccount(song, neteaseCookie)?.let { return it }
    for (step in resolveOrder(mode)) {
      if (customSources.isEmpty() && step == ResolveStep.CUSTOM_SOURCE) continue
      if (accountFirst && step == ResolveStep.NETEASE_ACCOUNT) continue
      if (!allowItunesFallback && step == ResolveStep.ITUNES_FALLBACK) continue
      val url = when (step) {
        ResolveStep.CUSTOM_SOURCE -> resolveViaCustomSources(song, customSources)
        ResolveStep.NETEASE_ACCOUNT -> resolveViaNeteaseAccount(song, neteaseCookie)
        ResolveStep.METING_PRIMARY -> withNetworkFallback(null) { resolveViaMeting(song) }
        ResolveStep.NETEASE_OUTER -> withNetworkFallback(null) { resolveViaOuter(song) }
        ResolveStep.ITUNES_FALLBACK -> resolveItunesFallback(song)
      }
      if (!url.isNullOrBlank()) return url
    }
    return null
  }

  private fun resolveOrder(mode: AudioSourceMode): List<ResolveStep> = when (mode) {
    AudioSourceMode.CUSTOM_FIRST -> listOf(
      ResolveStep.CUSTOM_SOURCE,
      ResolveStep.NETEASE_ACCOUNT,
      ResolveStep.METING_PRIMARY,
      ResolveStep.NETEASE_OUTER,
      ResolveStep.ITUNES_FALLBACK,
    )
    AudioSourceMode.NETEASE_ACCOUNT -> listOf(
      ResolveStep.NETEASE_ACCOUNT,
      ResolveStep.CUSTOM_SOURCE,
      ResolveStep.METING_PRIMARY,
      ResolveStep.NETEASE_OUTER,
      ResolveStep.ITUNES_FALLBACK,
    )
    AudioSourceMode.METING_PRIMARY -> listOf(
      ResolveStep.METING_PRIMARY,
      ResolveStep.NETEASE_OUTER,
      ResolveStep.ITUNES_FALLBACK,
    )
    AudioSourceMode.NETEASE_OUTER -> listOf(
      ResolveStep.NETEASE_OUTER,
      ResolveStep.METING_PRIMARY,
      ResolveStep.ITUNES_FALLBACK,
    )
    AudioSourceMode.ITUNES_FALLBACK -> listOf(
      ResolveStep.ITUNES_FALLBACK,
      ResolveStep.METING_PRIMARY,
      ResolveStep.NETEASE_OUTER,
    )
  }

  private suspend fun resolveViaCustomSources(song: Song, customSources: List<CustomAudioSource>): String? {
    for (source in customSources) {
      if (!source.enabled) continue
      val url = withNetworkFallback(null) { resolveCustomSourceUrl(source, song) }
      if (!url.isNullOrBlank()) return url
    }
    return null
  }

  private suspend fun resolveViaNeteaseAccount(song: Song, cookie: String?): String? {
    if (cookie.isNullOrBlank()) return null
    return withNetworkFallback(null) { resolveNetEaseEnhanceUrl(song.id, cookie) }
  }

  private suspend fun resolveViaMeting(song: Song): String? {
    val body = getText("https://api.injahow.cn/meting/?server=netease&type=url&id=${song.id}")
    val url = extractMetingUrl(body) ?: return null
    if (!verifyAudioUrl(url, allow404InPath = true)) return null
    return url
  }

  private fun extractMetingUrl(body: String): String? {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("[")) {
      return try {
        json.parseToJsonElement(trimmed).jsonArrayOrNull
          ?.firstNotNullOfOrNull { it.jsonObjectOrNull?.optString("url") }
      } catch (_: IllegalArgumentException) {
        null
      }
    }
    return trimmed.takeIf { it.startsWith("http") }
  }

  private suspend fun resolveViaOuter(song: Song): String? {
    val url = "https://music.163.com/song/media/outer/url?id=${song.id}.mp3"
    if (!verifyAudioUrl(url, allow404InPath = false)) return null
    return url
  }

  private suspend fun verifyAudioUrl(url: String, allow404InPath: Boolean): Boolean {
    val (code, contentType, finalUrl) = headInfo(url)
    if (code != 200) return false
    if (contentType == null || !contentType.contains("audio/", ignoreCase = true)) return false
    return if (allow404InPath) !finalUrl.contains("/404") else !finalUrl.substringBefore('?').endsWith("/404")
  }

  internal suspend fun resolveItunesFallback(song: Song): String? = withNetworkFallback(null) {
    val results = searchItunes("${song.title} ${song.artist}", limit = 1)
    results.firstOrNull()?.audioUrl?.takeIf { it.isNotBlank() }
  }

  // ---------- netease account ----------

  suspend fun fetchNetEaseAccount(cookie: String): NetEaseAccount? {
    val trimmed = cookie.trim()
    if (trimmed.isEmpty()) return null
    val root = withNetworkFallback(null) {
      getJson("https://music.163.com/api/nuser/account/get", neteaseHeadersWith(trimmed)).jsonObjectOrNull
    } ?: return null
    val profile = root["profile"].jsonObjectOrNull
    val account = root["account"].jsonObjectOrNull
    val userId = profile?.longOrZero("userId") ?: account?.longOrZero("id") ?: 0L
    val nickname = profile?.optString("nickname") ?: account?.optString("userName")
    if (userId == 0L && nickname.isNullOrBlank()) return null
    return NetEaseAccount(
      userId = userId,
      nickname = nickname.orEmpty(),
      avatarUrl = normalizeHttpsUrl(profile?.optString("avatarUrl")),
      cookie = trimmed,
      vipType = profile?.intOrZero("vipType") ?: 0,
    )
  }

  /**
   * Requests a QR login key. The returned key is rendered into a QR code by the
   * UI and then polled with [pollNetEaseQrStatus].
   */
  suspend fun createNetEaseQrKey(): Result<String> {
    return try {
      val root = getJson(
        "https://music.163.com/api/login/qrcode/unikey?type=1",
        neteaseHeaders,
      ).jsonObjectOrNull
      val unikey = root?.optString("unikey")
      if (unikey.isNullOrBlank()) {
        Result.failure(OnlineMusicException("二维码 key 获取失败"))
      } else {
        Result.success(unikey)
      }
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  /**
   * Polls a QR login key. Codes follow the NetEase contract: 800 expired,
   * 801 waiting for scan, 802 scanned and awaiting confirmation, 803 authorised.
   * On 803 the `Set-Cookie` headers of the response are folded into
   * [NetEaseQrStatus.cookie] so the caller can persist the session.
   */
  suspend fun pollNetEaseQrStatus(unikey: String): NetEaseQrStatus {
    val key = unikey.trim()
    if (key.isEmpty()) return NetEaseQrStatus(code = QR_CODE_INVALID, message = "二维码 key 不能为空")
    return withNetworkFallback(NetEaseQrStatus(code = QR_CODE_INVALID, message = "网络异常，请稍后重试")) {
      withContext(Dispatchers.IO) {
        val request = Request.Builder()
          .url("https://music.163.com/api/login/qrcode/client/login?key=${encode(key)}&type=1")
          .headers(neteaseHeaders)
          .get()
          .build()
        client.newCall(request).execute().use { response ->
          val body = response.body?.readAtMost(MAX_JSON_BODY_BYTES).orEmpty()
          val root = try {
            json.parseToJsonElement(body).jsonObjectOrNull
          } catch (_: IllegalArgumentException) {
            null
          }
          val status = root?.intOrZero("code") ?: if (response.isSuccessful) 0 else response.code
          val cookie = if (status == QR_CODE_AUTHORIZED) response.qrSessionCookie() else ""
          NetEaseQrStatus(
            code = status,
            message = root?.optString("message") ?: root?.optString("msg").orEmpty(),
            cookie = cookie,
            nickname = root?.optString("nickname").orEmpty(),
            avatarUrl = normalizeHttpsUrl(root?.optString("avatarUrl")),
          )
        }
      }
    }
  }

  private fun Response.qrSessionCookie(): String =
    headers("Set-Cookie")
      .map { it.substringBefore(';').trim() }
      .filter { it.contains('=') }
      .distinct()
      .joinToString("; ")

  suspend fun fetchNetEaseUserPlaylists(userId: Long, cookie: String): List<OnlinePlaylist> {
    if (userId <= 0L || cookie.isBlank()) return emptyList()
    val root = getJson(
      "https://music.163.com/api/user/playlist?uid=$userId&limit=50",
      neteaseHeadersWith(cookie),
    ).jsonObjectOrNull
    val list = root?.get("playlist").jsonArrayOrNull ?: return emptyList()
    return list.mapNotNull { el ->
      val item = el.jsonObjectOrNull ?: return@mapNotNull null
      val id = item.longOrZero("id")
      if (id == 0L) null
      else OnlinePlaylist(
        id = id.toString(),
        name = item.stringOrEmpty("name"),
        coverUrl = normalizeHttpsUrl(item.optString("coverImgUrl")),
        playCount = item.longOrZero("playCount"),
        trackCount = item.intOrZero("trackCount"),
        description = item.optString("description").orEmpty(),
        specialType = item.intOrZero("specialType"),
      )
    }.distinctBy { it.id }
  }

  suspend fun resolveNetEaseEnhanceUrl(songId: String, cookie: String?): String? {
    if (songId.isBlank()) return null
    val root = getJson(
      "https://music.163.com/api/song/enhance/player/url?ids=[$songId]&br=320000",
      neteaseHeadersWith(cookie),
    ).jsonObjectOrNull ?: return null
    val first = root["data"].jsonArrayOrNull?.firstOrNull()?.jsonObjectOrNull ?: return null
    val url = first.stringOrEmpty("url")
    return url.takeIf { it.startsWith("http://") || it.startsWith("https://") }
  }

  // ---------- heartbeat mode ----------

  suspend fun fetchHeartbeatRecommendations(
    songId: String,
    playlistId: String?,
    neteaseCookie: String?,
  ): HeartbeatApiResult {
    val (official, familiar) = if (!playlistId.isNullOrBlank() && !neteaseCookie.isNullOrBlank()) {
      withNetworkFallback(emptyList<Song>() to emptyList<Song>()) {
        val root = postFormJson(
          "https://music.163.com/api/playmode/intelligence/list",
          mapOf(
            "songId" to songId,
            "type" to "fromPlayOne",
            "playlistId" to playlistId,
            "startMusicId" to songId,
            "count" to "30",
          ),
          neteaseHeadersWith(neteaseCookie),
        ).jsonObjectOrNull
        parseHeartbeatIntelligenceResponse(root)
      }
    } else {
      emptyList<Song>() to emptyList<Song>()
    }

    val recommended = enrichCovers(official).associateByTo(linkedMapOf()) { it.source to it.id }
    if (recommended.size < 12) {
      for (song in fetchSimilarSongs(songId, neteaseCookie)) {
        recommended.putIfAbsent(song.source to song.id, song)
      }
    }
    if (recommended.size < 12) {
      for (song in fetchSimilarPlaylistSongs(songId, neteaseCookie)) {
        recommended.putIfAbsent(song.source to song.id, song)
      }
    }
    return HeartbeatApiResult(
      recommended = recommended.values.toList(),
      familiar = enrichCovers(familiar),
      fromNetEaseIntelligence = official.isNotEmpty(),
    )
  }

  suspend fun fetchSimilarSongs(
    songId: String,
    neteaseCookie: String? = null,
    limit: Int = 25,
  ): List<Song> = withNetworkFallback(emptyList()) {
    val root = postFormJson(
      "https://music.163.com/api/v1/discovery/simiSong",
      mapOf("songid" to songId, "limit" to limit.toString(), "offset" to "0"),
      neteaseHeadersWith(neteaseCookie),
    ).jsonObjectOrNull
    val songs = root?.get("songs").jsonArrayOrNull.orEmpty()
      .mapNotNull { it.jsonObjectOrNull?.toSong() }
      .distinctBy { it.source to it.id }
    enrichCovers(songs)
  }

  suspend fun fetchSimilarPlaylistSongs(
    songId: String,
    neteaseCookie: String? = null,
    maxPlaylists: Int = 3,
    limit: Int = 30,
  ): List<Song> = withNetworkFallback(emptyList()) {
    if (maxPlaylists <= 0 || limit <= 0) return@withNetworkFallback emptyList()
    val root = getJson(
      "https://music.163.com/api/discovery/simiPlaylist?songid=${encode(songId)}&limit=5",
      neteaseHeadersWith(neteaseCookie),
    ).jsonObjectOrNull
    val ids = root?.get("playlists").jsonArrayOrNull.orEmpty()
      .mapNotNull { it.jsonObjectOrNull?.longOrZero("id")?.takeIf { id -> id > 0 }?.toString() }
      .distinct()
      .take(maxPlaylists)
    val playlists = ids.mapNotNull { id ->
      withNetworkFallback(null) {
        fetchPlaylistDetail(id, limit = 40, neteaseCookie = neteaseCookie).second
      }
    }
    rankCollaborativePlaylistSongs(songId, playlists, limit)
  }

  suspend fun fetchHeartbeatPlaylist(
    songId: String,
    playlistId: String?,
    neteaseCookie: String?,
  ): Pair<List<Song>, Boolean> {
    val result = fetchHeartbeatRecommendations(songId, playlistId, neteaseCookie)
    val songs = (result.recommended + result.familiar).distinctBy { it.source to it.id }
    return songs to result.fromNetEaseIntelligence
  }

  // ---------- artists & albums ----------

  suspend fun searchArtistIdByName(artistName: String, neteaseCookie: String? = null): String? {
    val query = artistName.trim()
    if (query.isEmpty()) return null
    return withNetworkFallback(null) {
      val root = getJson(
        "https://music.163.com/api/search/get/web?s=${encode(query)}&type=100&limit=5",
        neteaseHeadersWith(neteaseCookie),
      ).jsonObjectOrNull
      val artists = root?.get("result").jsonObjectOrNull?.get("artists").jsonArrayOrNull.orEmpty()
        .mapNotNull { it.jsonObjectOrNull }
      if (artists.isEmpty()) return@withNetworkFallback null
      val exact = artists.firstOrNull { it.stringOrEmpty("name").equals(query, ignoreCase = true) }
      (exact ?: artists.first()).longOrZero("id").takeIf { it != 0L }?.toString()
    }
  }

  suspend fun fetchArtistDetail(
    artistId: String,
    artistName: String,
    neteaseCookie: String? = null,
  ): ArtistProfile {
    val resolvedId = artistId.ifBlank { searchArtistIdByName(artistName, neteaseCookie).orEmpty() }
    if (resolvedId.isNotBlank()) {
      val profile = withNetworkFallback<ArtistProfile?>(null) {
        val root = getJson(
          "https://music.163.com/api/v1/artist/$resolvedId",
          neteaseHeadersWith(neteaseCookie),
        ).jsonObjectOrNull
        val artist = root?.get("artist").jsonObjectOrNull ?: return@withNetworkFallback null
        val hotSongs = root?.get("hotSongs").jsonArrayOrNull.orEmpty()
          .mapNotNull { it.jsonObjectOrNull?.toSong() }
          .distinctBy { it.source to it.id }
        ArtistProfile(
          id = resolvedId,
          name = artist.stringOrEmpty("name").ifBlank { artistName },
          alias = artist["alias"].jsonArrayOrNull.orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.content?.trim() }
            .filter { it.isNotBlank() },
          avatarUrl = normalizeHttpsUrl(artist.optString("picUrl") ?: artist.optString("img1v1Url")),
          briefDesc = artist.optString("briefDesc").orEmpty(),
          musicCount = artist.intOrZero("musicSize"),
          albumCount = artist.intOrZero("albumSize"),
          hotSongs = hotSongs,
          albums = fetchArtistAlbums(resolvedId, neteaseCookie),
        )
      }
      if (profile != null && (profile.hotSongs.isNotEmpty() || profile.name.isNotBlank())) return profile
    }

    val songs = withNetworkFallback(emptyList()) { searchSongs(artistName, limit = 30, neteaseCookie) }
    return ArtistProfile(
      id = resolvedId,
      name = artistName,
      avatarUrl = songs.firstOrNull()?.coverUrl.orEmpty(),
      hotSongs = songs,
      musicCount = songs.size,
    )
  }

  private suspend fun fetchArtistAlbums(artistId: String, neteaseCookie: String?): List<ArtistAlbum> =
    withNetworkFallback(emptyList()) {
      val root = getJson(
        "https://music.163.com/api/artist/albums/$artistId?offset=0&limit=24",
        neteaseHeadersWith(neteaseCookie),
      ).jsonObjectOrNull
      root?.get("hotAlbums").jsonArrayOrNull.orEmpty().mapNotNull { el ->
        val item = el.jsonObjectOrNull ?: return@mapNotNull null
        val id = item.longOrZero("id")
        if (id == 0L) null
        else ArtistAlbum(
          id = id.toString(),
          name = item.stringOrEmpty("name"),
          coverUrl = normalizeHttpsUrl(item.optString("picUrl")),
          publishTime = item.longOrZero("publishTime"),
          trackCount = item.intOrZero("size"),
          subType = item.optString("subType").orEmpty(),
        )
      }
    }

  suspend fun fetchAlbumDetail(albumId: String, neteaseCookie: String? = null): Pair<OnlinePlaylist, List<Song>> {
    val root = getJson(
      "https://music.163.com/api/v1/album/$albumId",
      neteaseHeadersWith(neteaseCookie),
    ).jsonObjectOrNull
    val album = root?.get("album").jsonObjectOrNull
      ?: throw OnlineMusicException("No album in response for id=$albumId")
    val songs = root?.get("songs").jsonArrayOrNull.orEmpty()
      .mapNotNull { it.jsonObjectOrNull?.toSong() }
      .distinctBy { it.source to it.id }
    val online = OnlinePlaylist(
      id = album.longOrZero("id").takeUnless { it == 0L }?.toString() ?: albumId,
      name = album.stringOrEmpty("name"),
      coverUrl = normalizeHttpsUrl(album.optString("picUrl")),
      trackCount = album.intOrZero("size"),
      description = album.optString("description").orEmpty(),
    )
    return online to enrichCovers(songs)
  }

  // ---------- custom audio sources ----------

  suspend fun resolveCustomSourceUrl(source: CustomAudioSource, song: Song): String? {
    val requestUrl = CustomSourceParser.buildRequestUrl(source, song)
    if (requestUrl.isBlank()) return null
    return withContext(Dispatchers.IO) {
      val headers = Headers.Builder()
      source.headers.forEach { (key, value) ->
        if (key.isNotBlank() && value.isNotBlank()) headers.add(key.trim(), value.trim())
      }
      if (source.headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        headers.add("User-Agent", USER_AGENT)
      }
      val request = Request.Builder().url(requestUrl).headers(headers.build()).get().build()
      client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          null
        } else {
          val contentType = response.header("Content-Type").orEmpty().lowercase()
          if (contentType.startsWith("audio/") || contentType.startsWith("application/octet-stream")) {
            response.request.url.toString()
          } else {
            val body = response.body?.readAtMost(MAX_JSON_BODY_BYTES).orEmpty()
            CustomSourceParser.extractAudioUrlFromJson(body, source.urlJsonPath)
          }
        }
      }
    }
  }

  suspend fun fetchCustomSourcesFromUrl(configUrl: String): List<CustomAudioSource> {
    val trimmedUrl = configUrl.trim()
    if (trimmedUrl.isBlank()) return emptyList()
    val body = getText(trimmedUrl)
    // The file name decides between an LX `.js` script and a `.json` config.
    val fileName = trimmedUrl.substringBefore('?').substringAfterLast('/')
    return CustomSourceParser.parseImportContent(body, fileName)
  }

  suspend fun testCustomSource(source: CustomAudioSource): Pair<Boolean, String> {
    val testSong = Song(
      id = "1973665667",
      title = "海屿你",
      artist = "马也_Crabbit",
      album = "海屿你",
      coverUrl = "",
      durationMs = 295940L,
    )
    val url = withNetworkFallback(null) { resolveCustomSourceUrl(source, testSong) }
    return if (!url.isNullOrBlank()) {
      true to "OK: $url"
    } else {
      false to "Failed to resolve playable URL from ${source.name} (${source.urlTemplate})"
    }
  }

  // ---------- lyrics ----------

  suspend fun fetchLyrics(song: Song, neteaseCookie: String? = null): List<LyricLine> {
    if (song.source != "itunes") {
      val lines = withNetworkFallback(emptyList()) {
        val root = getJson(
          "https://music.163.com/api/song/lyric?id=${song.id}&lv=1&kv=1&tv=-1&rv=1&yv=1",
          neteaseHeadersWith(neteaseCookie),
        ).jsonObjectOrNull
        val lrc = root?.get("lrc").jsonObjectOrNull?.stringOrEmpty("lyric")
        val tlyric = root?.get("tlyric").jsonObjectOrNull?.stringOrEmpty("lyric")
        val romalrc = root?.get("romalrc").jsonObjectOrNull?.stringOrEmpty("lyric")
        val yrc = root?.get("yrc").jsonObjectOrNull?.stringOrEmpty("lyric")
        LrcParser.parse(lrc, tlyric, romalrc, yrc)
      }
      if (lines.isNotEmpty()) return lines
    }
    return fetchLyricsFromLrclib(song)
  }

  private suspend fun fetchLyricsFromLrclib(song: Song): List<LyricLine> {
    val q = encode("${song.title} ${song.artist}")
    val arr = withNetworkFallback(emptyList()) {
      getJson("https://lrclib.net/api/search?q=$q").jsonArrayOrNull.orEmpty()
    }
    for (el in arr) {
      val item = el.jsonObjectOrNull ?: continue
      val synced = item.optString("syncedLyrics")
      if (!synced.isNullOrBlank()) {
        val parsed = LrcParser.parse(synced)
        if (parsed.isNotEmpty()) return parsed
      }
      val plain = item.optString("plainLyrics")
      if (!plain.isNullOrBlank()) {
        return listOf(LyricLine(timeMs = 0L, text = plain.trim()))
      }
    }
    return emptyList()
  }

  // ---------- connectivity test ----------

  suspend fun testSourceConnectivity(
    mode: AudioSourceMode,
    customSources: List<CustomAudioSource> = emptyList(),
    neteaseCookie: String? = null,
  ): Pair<Boolean, String> {
    val testSong = Song(
      id = "1973665667",
      title = "海屿你",
      artist = "马也_Crabbit",
      album = "海屿你",
      coverUrl = "",
      durationMs = 295940L,
    )
    val url = withNetworkFallback(null) {
      resolveAudioUrl(testSong, mode, customSources, neteaseCookie)
    }
    return if (url != null) {
      true to "OK: $url"
    } else {
      false to "Failed to resolve playable URL for test song (${testSong.title} - ${testSong.artist})"
    }
  }
}

private enum class ResolveStep {
  CUSTOM_SOURCE,
  NETEASE_ACCOUNT,
  METING_PRIMARY,
  NETEASE_OUTER,
  ITUNES_FALLBACK,
}

class OnlineMusicException(message: String) : Exception(message)

internal suspend inline fun <T> withNetworkFallback(fallback: T, block: () -> T): T {
  return try {
    block()
  } catch (exception: CancellationException) {
    throw exception
  } catch (_: Exception) {
    currentCoroutineContext().ensureActive()
    fallback
  }
}
