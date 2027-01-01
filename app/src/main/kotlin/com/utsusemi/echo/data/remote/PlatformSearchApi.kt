package com.utsusemi.echo.data.remote

import com.utsusemi.echo.model.ArtistRef
import com.utsusemi.echo.model.Song
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

class PlatformSearchApi(
  private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build(),
) {
  suspend fun searchQqMusic(query: String, limit: Int = 25, cookie: String = ""): List<Song> =
    search(
      "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=$limit&w=${encode(query)}&format=json&new_json=1",
      "https://y.qq.com/", cookie, ::parseQqMusicSearchJson,
    )

  suspend fun searchKugou(query: String, limit: Int = 25, cookie: String = ""): List<Song> =
    search(
      "https://songsearch.kugou.com/song_search_v2?keyword=${encode(query)}&page=1&pagesize=$limit&platform=WebFilter",
      "https://www.kugou.com/", cookie, ::parseKugouSearchJson,
    )

  suspend fun searchKuwo(query: String, limit: Int = 25, cookie: String = ""): List<Song> =
    search(
      "https://search.kuwo.cn/r.s?all=${encode(query)}&ft=music&itemset=web_2013&client=kt" +
        "&pn=0&rn=$limit&rformat=json&encoding=utf8&vipver=1",
      "https://www.kuwo.cn/", cookie, ::parseKuwoSearchJson,
    )

  private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

  private suspend fun search(
    url: String,
    referer: String,
    cookie: String,
    parse: (String) -> List<Song>,
  ): List<Song> = withContext(Dispatchers.IO) {
    val request = Request.Builder().url(url)
      .header("User-Agent", "Mozilla/5.0")
      .header("Referer", referer)
      .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
      .build()
    // A manually supplied Cookie header must not follow a redirect to a different host.
    val http = if (cookie.isBlank()) client else client.newBuilder().followRedirects(false).build()
    http.newCall(request).execute().use { response ->
      if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
      parse(response.body?.string() ?: throw IOException("Empty response"))
    }
  }
}

private fun JsonObject?.field(vararg keys: String): String {
  for (key in keys) {
    val value = (this?.get(key) as? JsonPrimitive)?.contentOrNull?.trim()
    if (!value.isNullOrEmpty()) return value
  }
  return ""
}

private fun JsonObject?.objects(key: String): List<JsonObject> =
  (this?.get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun JsonObject.durationMs(key: String): Long = (field(key).toLongOrNull() ?: 0L) * 1000L

internal fun parseQqMusicSearchJson(raw: String): List<Song> {
  val root = Json.parseToJsonElement(raw) as? JsonObject
  val data = root?.get("data") as? JsonObject
  val songs = data?.get("song") as? JsonObject
  return songs.objects("list").mapNotNull { track ->
    val id = track.field("mid", "id").ifBlank { return@mapNotNull null }
    val singers = track.objects("singer").map { ArtistRef(it.field("mid", "id"), it.field("name")) }
      .filter { it.name.isNotBlank() }
    val album = track["album"] as? JsonObject
    val coverId = album.field("pmid", "mid")
    Song(
      id = id,
      title = track.field("title", "name"),
      artist = singers.joinToString("/") { it.name },
      artists = singers,
      album = album.field("name"),
      albumId = album.field("mid"),
      coverUrl = if (coverId.isEmpty()) "" else "https://y.gtimg.cn/music/photo_new/T002R300x300M000$coverId.jpg",
      durationMs = track.durationMs("interval"),
      mvId = (track["mv"] as? JsonObject).field("vid"),
      source = "qq",
    )
  }
}

private val htmlTag = Regex("<[^>]+>")

private fun String.decodeEntities(): String =
  replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

private fun String.cleanKugou(): String = replace(htmlTag, "").decodeEntities().trim()

internal fun parseKugouSearchJson(raw: String): List<Song> {
  val root = Json.parseToJsonElement(raw) as? JsonObject
  val data = root?.get("data") as? JsonObject
  return data.objects("lists").mapNotNull { track ->
    val id = track.field("FileHash", "HQFileHash", "SQFileHash").ifBlank { return@mapNotNull null }
    Song(
      id = id,
      title = track.field("SongName").cleanKugou(),
      artist = track.field("SingerName").cleanKugou().replace('、', '/'),
      album = track.field("AlbumName").cleanKugou(),
      albumId = track.field("AlbumID"),
      coverUrl = normalizeHttpsUrl(track.field("Image").replace("{size}", "400")),
      durationMs = track.durationMs("Duration"),
      source = "kugou",
    )
  }
}

// Track the opening delimiter so apostrophes in standard JSON and quotes in Kuwo strings stay literal.
internal fun normalizeKuwoJson(raw: String): String = buildString(raw.length) {
  var quote: Char? = null
  var escaped = false
  for (ch in raw) {
    when {
      quote == null -> if (ch == '\'' || ch == '"') {
        quote = ch
        append('"')
      } else {
        append(ch)
      }
      escaped -> {
        // JSON has no \' escape. All other JSON escapes, including \\ and \uXXXX, pass through.
        if (ch != '\'') append('\\')
        append(ch)
        escaped = false
      }
      ch == '\\' -> escaped = true
      ch == quote -> {
        append('"')
        quote = null
      }
      ch == '"' -> append("\\\"")
      ch < ' ' -> append("\\u").append(ch.code.toString(16).padStart(4, '0'))
      else -> append(ch)
    }
  }
}

private val escapedAmpersand = Regex("""\\+u0026""")

private fun String.cleanKuwo(): String = replace(escapedAmpersand, "&").decodeEntities().trim()

private fun kuwoCover(short: String): String = when {
  short.isEmpty() -> ""
  short.startsWith("http://") || short.startsWith("https://") -> normalizeHttpsUrl(short)
  else -> "https://img4.kuwo.cn/star/albumcover/" + short.replaceFirst("120/", "300/")
}

internal fun parseKuwoSearchJson(raw: String): List<Song> {
  val root = Json.parseToJsonElement(normalizeKuwoJson(raw)) as? JsonObject
  return root.objects("abslist").mapNotNull { track ->
    val id = track.field("DC_TARGETID").ifBlank { track.field("MUSICRID").removePrefix("MUSIC_") }
    if (id.isBlank()) return@mapNotNull null
    Song(
      id = id,
      title = track.field("NAME").cleanKuwo(),
      artist = track.field("ARTIST").cleanKuwo().replace('&', '/'),
      album = track.field("ALBUM").cleanKuwo(),
      albumId = track.field("ALBUMID"),
      coverUrl = kuwoCover(track.field("web_albumpic_short")),
      durationMs = track.durationMs("DURATION"),
      source = "kuwo",
    )
  }
}
