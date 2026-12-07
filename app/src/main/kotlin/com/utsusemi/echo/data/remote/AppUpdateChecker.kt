package com.utsusemi.echo.data.remote

import com.utsusemi.echo.model.AppReleaseInfo
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

private const val GITHUB_RELEASES_API = "https://api.github.com/repos"
private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
private const val UPDATE_USER_AGENT = "UtsusemiEcho-Android"
private const val HTTP_NOT_FOUND = 404
private const val HTTP_FORBIDDEN = 403
private const val DOWNLOAD_BUFFER_BYTES = 16 * 1024
private const val PROGRESS_STEP_BYTES = 64L * 1024L
private const val DEFAULT_APK_BASE_NAME = "app-update"
private const val INVALID_REPO_MESSAGE = "GitHub 仓库格式无效（请使用 用户名/仓库名）"

private val GITHUB_HOST_PREFIXES = listOf("https://github.com/", "http://github.com/")
private val ILLEGAL_FILE_NAME_CHARS = Regex("""[\\/:*?"<>|\s]+""")

class AppUpdateException(message: String) : Exception(message)

/**
 * Checks GitHub Releases for a newer build and downloads its APK.
 *
 * [normalizeRepoSlug], [isRemoteVersionNewer], [applyMirrorPrefix] and
 * [parseGithubReleaseJson] are pure helpers so they can be unit tested on the JVM.
 */
class AppUpdateChecker(
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .followRedirects(true)
    .build(),
) {

  suspend fun fetchLatestRelease(repoSlug: String): Result<AppReleaseInfo> {
    val slug = normalizeRepoSlug(repoSlug)
    if (slug.isBlank()) {
      return Result.failure(AppUpdateException(INVALID_REPO_MESSAGE))
    }
    return try {
      withContext(Dispatchers.IO) {
        val request = Request.Builder()
          .url("$GITHUB_RELEASES_API/$slug/releases/latest")
          .header("Accept", GITHUB_ACCEPT_HEADER)
          .header("User-Agent", UPDATE_USER_AGENT)
          .get()
          .build()
        client.newCall(request).execute().use { response ->
          when {
            response.code == HTTP_NOT_FOUND ->
              Result.failure(AppUpdateException("仓库暂未发布任何 Release 版本"))
            response.code == HTTP_FORBIDDEN ->
              Result.failure(AppUpdateException("GitHub API 请求受限，请稍后再试"))
            !response.isSuccessful ->
              Result.failure(AppUpdateException("检查更新失败（HTTP ${response.code}）"))
            else -> {
              val info = parseGithubReleaseJson(response.body?.string().orEmpty())
              if (info == null) {
                Result.failure(AppUpdateException("版本信息解析失败"))
              } else {
                Result.success(info)
              }
            }
          }
        }
      }
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  suspend fun downloadApk(
    url: String,
    destinationDir: File,
    fileName: String,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
  ): Result<File> {
    return try {
      withContext(Dispatchers.IO) {
        cleanStaleUpdateFiles(destinationDir)
        destinationDir.mkdirs()
        val baseName = safeBaseName(fileName)
        val partFile = File(destinationDir, "$baseName.part")
        val apkFile = File(destinationDir, "$baseName.apk")
        try {
          streamToFile(url, partFile, onProgress)
          if (apkFile.exists()) apkFile.delete()
          if (!partFile.renameTo(apkFile)) {
            throw AppUpdateException("更新包保存失败")
          }
          Result.success(apkFile)
        } catch (exception: CancellationException) {
          partFile.delete()
          throw exception
        } catch (exception: Exception) {
          partFile.delete()
          throw exception
        }
      }
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  private suspend fun streamToFile(
    url: String,
    partFile: File,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
  ) {
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", UPDATE_USER_AGENT)
      .get()
      .build()
    client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) {
        throw AppUpdateException("下载更新失败（HTTP ${response.code}）")
      }
      val body = response.body ?: throw AppUpdateException("下载更新失败（响应为空）")
      val total = body.contentLength().coerceAtLeast(0L)
      var downloaded = 0L
      var lastReported = 0L
      onProgress(0L, total)
      body.byteStream().use { input ->
        partFile.outputStream().use { output ->
          val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
          while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            downloaded += read
            if (downloaded - lastReported >= PROGRESS_STEP_BYTES) {
              lastReported = downloaded
              onProgress(downloaded, total)
            }
          }
          output.flush()
        }
      }
      onProgress(downloaded, total)
    }
  }

  private fun cleanStaleUpdateFiles(directory: File) {
    directory.listFiles()?.forEach { existing ->
      val name = existing.name.lowercase()
      if (name.endsWith(".apk") || name.endsWith(".part")) existing.delete()
    }
  }

  private fun safeBaseName(fileName: String): String {
    val cleaned = fileName.trim().replace(ILLEGAL_FILE_NAME_CHARS, "_").trim('.')
    val base = if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned.dropLast(4) else cleaned
    return base.trim('.', '_').ifBlank { DEFAULT_APK_BASE_NAME }
  }

  companion object {

    private val json = Json {
      ignoreUnknownKeys = true
      isLenient = true
      coerceInputValues = true
    }

    fun normalizeRepoSlug(raw: String): String {
      var slug = raw.trim()
      GITHUB_HOST_PREFIXES.forEach { prefix -> slug = slug.removePrefix(prefix) }
      slug = slug.trim('/')
      slug = slug.removeSuffix(".git").trim('/')
      val segments = slug.split('/')
      if (segments.size != 2) return ""
      val owner = segments[0].trim()
      val name = segments[1].trim()
      if (owner.isEmpty() || name.isEmpty()) return ""
      return "$owner/$name"
    }

    fun isRemoteVersionNewer(currentVersion: String, remoteTag: String): Boolean {
      val current = versionParts(currentVersion)
      val remote = versionParts(remoteTag)
      if (current.isEmpty() || remote.isEmpty()) return false
      val size = maxOf(current.size, remote.size)
      for (index in 0 until size) {
        val currentPart = current.getOrElse(index) { 0 }
        val remotePart = remote.getOrElse(index) { 0 }
        if (remotePart != currentPart) return remotePart > currentPart
      }
      return false
    }

    fun applyMirrorPrefix(downloadUrl: String, mirrorPrefix: String): String {
      if (mirrorPrefix.isBlank()) return downloadUrl
      val prefix = mirrorPrefix.trim().let { if (it.endsWith("/")) it else "$it/" }
      if (downloadUrl.startsWith(prefix)) return downloadUrl
      return prefix + downloadUrl
    }

    fun parseGithubReleaseJson(rawJson: String): AppReleaseInfo? {
      val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
        ?: return null
      val tagName = root.stringOrEmpty("tag_name")
      if (tagName.isBlank()) return null
      val apkAsset = (root["assets"] as? JsonArray).orEmpty()
        .mapNotNull { it as? JsonObject }
        .firstOrNull { asset -> asset.stringOrEmpty("name").endsWith(".apk", ignoreCase = true) }
      return AppReleaseInfo(
        tagName = tagName,
        title = root.stringOrEmpty("name"),
        releaseNotes = root.stringOrEmpty("body"),
        htmlUrl = root.stringOrEmpty("html_url"),
        apkDownloadUrl = apkAsset?.stringOrEmpty("browser_download_url").orEmpty(),
        apkName = apkAsset?.stringOrEmpty("name").orEmpty(),
        apkSizeBytes = apkAsset?.longOrZero("size") ?: 0L,
        publishedAt = root.stringOrEmpty("published_at"),
      )
    }

    private fun versionParts(raw: String): List<Int> {
      val withoutPrefix = raw.trim().removePrefix("v").removePrefix("V")
      val core = withoutPrefix.substringBefore('-').substringBefore('+').trim()
      if (core.isEmpty()) return emptyList()
      return core.split('.').mapNotNull { part -> part.trim().takeIf { it.isNotEmpty() }?.toIntOrNull() }
    }

    private fun JsonObject.stringOrEmpty(key: String): String =
      (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()

    private fun JsonObject.longOrZero(key: String): Long {
      val element = this[key] as? JsonPrimitive ?: return 0L
      return element.longOrNull ?: 0L
    }
  }
}
