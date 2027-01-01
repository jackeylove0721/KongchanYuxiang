package com.utsusemi.echo.data.remote

import com.utsusemi.echo.model.Song
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

private const val AUDIUS = "https://api.audius.co/v1/tracks"
private const val ARCHIVE = "https://archive.org"
private val radioMirrors = listOf(
  "https://de1.api.radio-browser.info",
  "https://fi1.api.radio-browser.info",
  "https://at1.api.radio-browser.info",
)

private fun JsonObject?.text(key: String): String {
  val value = this?.get(key)
  val first = if (value is JsonArray) value.firstOrNull() else value
  return (first as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
}

private fun String.isHttpUrl(): Boolean =
  (startsWith("http://", true) || startsWith("https://", true)) && toHttpUrlOrNull() != null

internal fun parseAudiusTracksJson(root: JsonObject?): List<Song> =
  (root?.get("data") as? JsonArray).orEmpty().mapNotNull { element ->
    val track = element as? JsonObject ?: return@mapNotNull null
    val id = track.text("id").ifBlank { return@mapNotNull null }
    val artwork = track["artwork"] as? JsonObject
    Song(
      id = id,
      title = track.text("title"),
      artist = (track["user"] as? JsonObject).text("name"),
      album = track.text("genre").ifBlank { "独立音乐" },
      coverUrl = artwork.text("480x480").ifBlank { artwork.text("150x150") },
      durationMs = ((track["duration"] as? JsonPrimitive)?.longOrNull ?: 0L) * 1000L,
      source = "audius",
    )
  }

internal fun parseArchiveSearchJson(root: JsonObject?): List<Song> {
  val response = root?.get("response") as? JsonObject
  return (response?.get("docs") as? JsonArray).orEmpty().mapNotNull { element ->
    val doc = element as? JsonObject ?: return@mapNotNull null
    val id = doc.text("identifier").ifBlank { return@mapNotNull null }
    Song(
      id = id,
      title = doc.text("title"),
      artist = doc.text("creator"),
      album = "纯音乐",
      coverUrl = "$ARCHIVE/services/img/$id",
      durationMs = 0L,
      source = "archive",
    )
  }
}

internal fun selectBestArchiveAudioUrl(identifier: String, root: JsonObject?): String? {
  if (identifier.isBlank() || identifier == "." || identifier == "..") return null
  val files = root?.get("files") as? JsonArray ?: return null
  val name = files.mapNotNull { element ->
    val file = element as? JsonObject ?: return@mapNotNull null
    val path = file.text("name")
    if (file.text("private") == "true" || path.split('/').any { it.isBlank() || it == "." || it == ".." }) {
      return@mapNotNull null
    }
    val rank = when (path.substringAfterLast('.').lowercase()) {
      "mp3" -> if (path.endsWith("_64kb.mp3", ignoreCase = true)) 4 else 0
      "m4a" -> 1
      "ogg" -> 2
      "flac" -> 3
      else -> return@mapNotNull null
    }
    path to rank
  }.minByOrNull { it.second }?.first ?: return null
  return "$ARCHIVE/download/".toHttpUrl().newBuilder()
    .addPathSegment(identifier)
    .apply { name.split('/').forEach { addPathSegment(it) } }
    .build().toString()
}

internal fun parseRadioStationsJson(arr: JsonArray?): List<Song> =
  arr.orEmpty().mapNotNull { element ->
    val station = element as? JsonObject ?: return@mapNotNull null
    val url = station.text("url_resolved").takeIf { it.isHttpUrl() } ?: return@mapNotNull null
    val tags = station.text("tags").split(',').take(2).joinToString(" · ") { it.trim() }
    Song(
      id = station.text("stationuuid").ifBlank { return@mapNotNull null },
      title = station.text("name"),
      artist = listOf(station.text("country"), tags).filter { it.isNotBlank() }.joinToString(" · "),
      album = "音乐电台",
      coverUrl = normalizeHttpsUrl(station.text("favicon")),
      durationMs = 0L,
      source = "radio",
      audioUrl = url,
    )
  }

class OpenMusicSourcesApi(
  private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build(),
) {
  private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

  private suspend fun getJson(url: String, retryServerError: Boolean = false): JsonElement =
    withContext(Dispatchers.IO) {
      val request = Request.Builder().url(url).header("User-Agent", "UtsusemiEcho/1.1").build()
      val first = client.newCall(request).execute()
      val response = if (retryServerError && first.code in 500..599) {
        first.close()
        ensureActive()
        client.newCall(request).execute()
      } else first
      response.use {
        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
        Json.parseToJsonElement(it.body?.string() ?: throw IOException("Empty response"))
      }
    }

  suspend fun searchAudius(query: String, limit: Int = 20): List<Song> {
    val url = "$AUDIUS/search?query=${encode(query)}&app_name=UtsusemiEcho&limit=$limit"
    return parseAudiusTracksJson(getJson(url) as? JsonObject)
  }

  suspend fun fetchAudiusTrending(limit: Int = 12): List<Song> {
    val url = "$AUDIUS/trending?time=week&limit=$limit&app_name=UtsusemiEcho"
    return parseAudiusTracksJson(getJson(url) as? JsonObject)
  }

  suspend fun resolveAudiusStreamUrl(trackId: String): String? = withNetworkFallback(null) {
    val url = "$AUDIUS/${encode(trackId)}/stream?app_name=UtsusemiEcho&no_redirect=true"
    val root = getJson(url, retryServerError = true) as? JsonObject
    root.text("data").takeIf { it.isHttpUrl() }
  }

  suspend fun searchArchiveInstrumental(query: String, limit: Int = 20): List<Song> {
    // Only pass search terms through. User input must never change the license or media filters.
    val terms = Regex("[\\p{L}\\p{M}\\p{N}]+").findAll(query).map { it.value }
      .filterNot { it.uppercase() in setOf("AND", "OR", "NOT") }.joinToString(" ")
    if (terms.isBlank()) return emptyList()
    val q = encode("mediatype:audio AND licenseurl:* AND ($terms)")
    val url = "$ARCHIVE/advancedsearch.php?q=$q&fl[]=identifier&fl[]=title&fl[]=creator&rows=$limit&output=json"
    return parseArchiveSearchJson(getJson(url) as? JsonObject)
  }

  suspend fun resolveArchiveStreamUrl(identifier: String): String? = withNetworkFallback(null) {
    val root = getJson("$ARCHIVE/metadata/${encode(identifier)}") as? JsonObject
    // licenseurl:* checks presence only. Require a CC license or public-domain declaration before playback.
    val license = (root?.get("metadata") as? JsonObject).text("licenseurl").toHttpUrlOrNull()
    if (license?.host !in setOf("creativecommons.org", "www.creativecommons.org") ||
      license?.pathSegments?.firstOrNull() !in setOf("licenses", "publicdomain")
    ) return@withNetworkFallback null
    selectBestArchiveAudioUrl(identifier, root)
  }

  private suspend fun <T : Any> radioRequest(path: String, parse: (JsonElement) -> T?): T? {
    for (mirror in radioMirrors) {
      withNetworkFallback(null) { parse(getJson("$mirror/json/$path")) }?.let { return it }
    }
    return null
  }

  private suspend fun stations(filter: String, limit: Int): List<Song> {
    val path = "stations/search?$filter&hidebroken=true&order=clickcount&reverse=true&limit=$limit"
    return radioRequest(path) { (it as? JsonArray)?.let(::parseRadioStationsJson) }.orEmpty()
  }

  suspend fun searchRadioStations(query: String, limit: Int = 20): List<Song> =
    stations("name=${encode(query)}", limit)

  suspend fun fetchCuratedMusicRadios(limit: Int = 10): List<Song> = coroutineScope {
    val cn = async { stations("countrycode=CN&tag=music", 6) }
    val jp = async { stations("countrycode=JP&tag=music", 4) }
    (cn.await() + jp.await()).distinctBy { it.id }.take(limit.coerceAtLeast(0))
  }

  suspend fun notifyRadioClick(stationUuid: String) {
    withNetworkFallback(Unit) { radioRequest("url/${encode(stationUuid)}") { Unit } }
  }
}
