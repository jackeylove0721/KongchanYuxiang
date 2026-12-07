package com.utsusemi.echo.data

import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.CustomSourceType
import com.utsusemi.echo.model.Song
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

object CustomSourceParser {

  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
  }

  private val AUTO_PROBE_PATHS = listOf(
    "url",
    "music_url",
    "playUrl",
    "play_url",
    "src",
    "data.url",
    "data[0].url",
    "data.playUrl",
    "result.url",
  )

  private val CONTAINER_KEYS = listOf("sources", "data", "list", "items")

  private const val LX_SCRIPT_URL_TEMPLATE = "lx://script"
  private const val DEFAULT_LX_NAME = "洛雪脚本音源"
  private const val LX_METADATA_SCAN_LINES = 80
  private val LX_METADATA_TAGS = setOf("name", "version", "author", "description")

  /**
   * Fills the template placeholders of [source] with [song] fields.
   * Text values are URL-encoded; the numeric quality value is inserted verbatim.
   */
  fun buildRequestUrl(source: CustomAudioSource, song: Song): String {
    val quality = source.quality.trim().ifEmpty { "320" }
    return source.urlTemplate
      .replace("{id}", encode(song.id))
      .replace("{title}", encode(song.title))
      .replace("{artist}", encode(song.artist))
      .replace("{album}", encode(song.album))
      .replace("{source}", encode(song.source))
      .replace("{quality}", quality)
      .trim()
  }

  private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

  /**
   * Extracts a playable http(s) URL from a custom source response body.
   * When [jsonPath] is blank a set of common keys/paths is probed.
   */
  fun extractAudioUrlFromJson(rawJson: String, jsonPath: String = ""): String? {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty()) return null
    val root = try {
      json.parseToJsonElement(trimmed)
    } catch (_: IllegalArgumentException) {
      return trimmed.asHttpUrl()
    }
    val explicitPath = jsonPath.trim()
    if (explicitPath.isNotEmpty()) {
      return navigate(root, splitPath(explicitPath))?.asHttpUrl()
    }
    return AUTO_PROBE_PATHS.firstNotNullOfOrNull { path ->
      navigate(root, splitPath(path))?.asHttpUrl()
    }
  }

  /**
   * Parses an import payload: a single source object, an array of objects, or a
   * wrapper object such as `{ "sources": [ ... ] }`. Entries without a usable
   * URL template are dropped; ids are generated when omitted.
   */
  fun parseSourcesJson(rawJson: String): List<CustomAudioSource> {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty()) return emptyList()
    val root = try {
      json.parseToJsonElement(trimmed)
    } catch (_: IllegalArgumentException) {
      return emptyList()
    }
    val objects = when (root) {
      is JsonArray -> root.mapNotNull { it as? JsonObject }
      is JsonObject -> {
        val nested = CONTAINER_KEYS.firstNotNullOfOrNull { key -> root[key] }
        when (nested) {
          is JsonArray -> nested.mapNotNull { it as? JsonObject }
          is JsonObject -> listOf(nested)
          else -> listOf(root)
        }
      }
      else -> emptyList()
    }
    return objects.mapNotNull { it.toCustomSource() }.distinctBy { it.id }
  }

  /**
   * True when [rawText] looks like a LX Music user-API script: it wires into the
   * `lx` runtime directly (`globalThis.lx`), registers handlers through
   * `lx.on(...)`, declares `EVENT_NAMES`, or carries an `@name` JSDoc header
   * next to request handlers.
   */
  fun isLxJsScript(rawText: String): Boolean {
    if (rawText.isBlank()) return false
    if (rawText.contains("globalThis.lx")) return true
    if (rawText.contains("EVENT_NAMES")) return true
    if (rawText.contains("lx.on(")) return true
    return rawText.contains("@name") && rawText.contains("request")
  }

  /**
   * Wraps a LX Music script into a [CustomAudioSource] of type
   * [CustomSourceType.LX_JS_SCRIPT]. Metadata is read from the leading JSDoc
   * comment block; the id is derived from the resulting name so re-importing an
   * updated script replaces the previous entry instead of duplicating it.
   */
  fun parseLxScript(rawJs: String, fallbackName: String = DEFAULT_LX_NAME): CustomAudioSource? {
    if (rawJs.isBlank()) return null
    val metadata = lxMetadata(rawJs)
    val name = metadata["name"].orEmpty().ifBlank { fallbackName.trim().ifBlank { DEFAULT_LX_NAME } }
    return CustomAudioSource(
      id = lxStableId(name),
      name = name,
      urlTemplate = LX_SCRIPT_URL_TEMPLATE,
      quality = "320k",
      enabled = true,
      sourceType = CustomSourceType.LX_JS_SCRIPT,
      scriptContent = rawJs,
      version = metadata["version"].orEmpty(),
      author = metadata["author"].orEmpty(),
      description = metadata["description"].orEmpty(),
    )
  }

  /**
   * Parses pasted or downloaded import content, accepting both LX `.js` scripts
   * and `.json` source configs. [fileName] (when known) also marks content as a
   * script even if it does not use any recognisable LX API.
   */
  fun parseImportContent(rawInput: String, fileName: String = ""): List<CustomAudioSource> {
    if (rawInput.isBlank()) return emptyList()
    val isJsFile = fileName.endsWith(".js", ignoreCase = true)
    if (!isLxJsScript(rawInput) && !isJsFile) return parseSourcesJson(rawInput)
    val scriptFallbackName = if (isJsFile) {
      fileName.dropLast(".js".length).substringAfterLast('/').trim()
    } else {
      ""
    }
    return listOfNotNull(parseLxScript(rawInput, scriptFallbackName.ifBlank { DEFAULT_LX_NAME }))
  }

  // ---------- internal helpers ----------

  private fun lxMetadata(rawJs: String): Map<String, String> {
    val metadata = mutableMapOf<String, String>()
    for (rawLine in rawJs.lineSequence().take(LX_METADATA_SCAN_LINES)) {
      val line = rawLine.trim()
      if (!line.startsWith("*") && !line.startsWith("//") && !line.startsWith("/*")) continue
      val body = line.removePrefix("/*").removePrefix("*").removePrefix("//").trim()
      if (!body.startsWith("@")) continue
      val tag = body.removePrefix("@").trim()
      val key = tag.takeWhile { !it.isWhitespace() }.lowercase()
      if (key !in LX_METADATA_TAGS || metadata.containsKey(key)) continue
      val value = tag.drop(key.length).trim()
      if (value.isNotEmpty()) metadata[key] = value
    }
    return metadata
  }

  private fun lxStableId(name: String): String =
    "lx_" + Integer.toHexString("lx|$name".hashCode())

  private fun splitPath(path: String): List<String> =
    path.replace("[", ".")
      .replace("]", "")
      .split('.')
      .map { it.trim() }
      .filter { it.isNotEmpty() }

  private fun navigate(root: JsonElement, segments: List<String>): JsonElement? {
    if (segments.isEmpty()) return root
    var current: JsonElement = root
    for (segment in segments) {
      current = when (val node = current) {
        is JsonObject -> node[segment] ?: return null
        is JsonArray -> {
          val index = segment.toIntOrNull()
          if (index != null) {
            node.getOrNull(index) ?: return null
          } else {
            // Paths such as "data.url" also work when the API wraps results in an array.
            val first = node.firstOrNull() as? JsonObject ?: return null
            first[segment] ?: return null
          }
        }
        else -> return null
      }
    }
    return current
  }

  private fun JsonElement.asHttpUrl(): String? {
    val value = (this as? JsonPrimitive)?.content?.trim().orEmpty()
    return value.takeIf { it.startsWith("http://") || it.startsWith("https://") }
  }

  private fun String.asHttpUrl(): String? =
    takeIf { it.startsWith("http://") || it.startsWith("https://") }

  private fun JsonObject.toCustomSource(): CustomAudioSource? {
    val urlTemplate = firstString("urlTemplate", "url", "api", "apiUrl", "endpoint") ?: return null
    val name = firstString("name", "title", "label") ?: hostOf(urlTemplate)
    val id = firstString("id", "key") ?: stableId(name, urlTemplate)
    return CustomAudioSource(
      id = id,
      name = name,
      urlTemplate = urlTemplate,
      urlJsonPath = firstString("urlJsonPath", "jsonPath", "path").orEmpty(),
      headers = headerMap(),
      quality = firstString("quality", "br") ?: "320",
      enabled = firstBool("enabled", "active") ?: true,
    )
  }

  private fun JsonObject.firstString(vararg keys: String): String? {
    for (key in keys) {
      val value = (this[key] as? JsonPrimitive)?.content?.trim()
      if (!value.isNullOrEmpty()) return value
    }
    return null
  }

  private fun JsonObject.firstBool(vararg keys: String): Boolean? {
    for (key in keys) {
      val primitive = this[key] as? JsonPrimitive ?: continue
      primitive.booleanOrNull?.let { return it }
      when (primitive.content.trim().lowercase()) {
        "true", "1", "yes", "on" -> return true
        "false", "0", "no", "off" -> return false
      }
    }
    return null
  }

  private fun JsonObject.headerMap(): Map<String, String> {
    val headers = this["headers"] as? JsonObject ?: return emptyMap()
    return headers.mapNotNull { (key, value) ->
      val name = key.trim()
      val headerValue = (value as? JsonPrimitive)?.content?.trim().orEmpty()
      if (name.isEmpty() || headerValue.isEmpty()) null else name to headerValue
    }.toMap()
  }

  private fun hostOf(urlTemplate: String): String =
    urlTemplate.substringAfter("//", urlTemplate).substringBefore('/').ifBlank { "自定义音源" }

  private fun stableId(name: String, urlTemplate: String): String =
    "custom_" + Integer.toHexString("$name|$urlTemplate".hashCode())

  val SAMPLE_IMPORT_JSON: String = """
    [
      {
        "name": "星河音源",
        "urlTemplate": "https://api.example-music.com/v1/song/url?id={id}&quality={quality}",
        "urlJsonPath": "data.url",
        "headers": {
          "X-API-Key": "replace-with-your-key"
        },
        "quality": "320",
        "enabled": true
      },
      {
        "name": "自建 Meting 接口",
        "urlTemplate": "https://meting.example.com/api?server=netease&type=url&id={id}",
        "urlJsonPath": "",
        "quality": "320",
        "enabled": false
      }
    ]
  """.trimIndent()
}
