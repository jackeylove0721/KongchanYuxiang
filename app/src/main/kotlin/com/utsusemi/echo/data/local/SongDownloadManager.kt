package com.utsusemi.echo.data.local

import android.content.Context
import android.os.Environment
import com.utsusemi.echo.model.DownloadProgress
import com.utsusemi.echo.model.DownloadedTrack
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.isLiveRadio
import com.utsusemi.echo.model.isLocalFile
import com.utsusemi.echo.model.songStorageKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class SongDownloadManager(
  private val context: Context,
  private val store: UserMusicStore,
  private val client: OkHttpClient = OkHttpClient(),
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val jobs = ConcurrentHashMap<String, Job>()
  private val progress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
  val downloadedTracks: Flow<List<DownloadedTrack>> get() = store.downloadedTracks
  val activeDownloads: StateFlow<Map<String, DownloadProgress>> = progress.asStateFlow()

  private suspend fun findTrack(key: String): DownloadedTrack? =
    store.currentDownloadedTracks().firstOrNull { songStorageKey(it.song) == key }

  suspend fun findLocalFilePath(song: Song): String? = withContext(Dispatchers.IO) {
    findTrack(songStorageKey(song))?.filePath?.takeIf { path ->
      File(path).let { it.isFile && it.length() > 0L }
    }
  }

  suspend fun findOfflineLyrics(song: Song): List<LyricLine>? = withContext(Dispatchers.Default) {
    val raw = findTrack(songStorageKey(song))?.lyricsJson
    if (raw.isNullOrBlank()) return@withContext null
    try {
      Json.decodeFromString<List<LyricLine>>(raw)
    } catch (_: IllegalArgumentException) {
      null
    }
  }

  fun startDownload(
    song: Song,
    resolveUrl: suspend (Song) -> String?,
    fetchLyrics: suspend (Song) -> List<LyricLine>,
    onResult: ((Boolean, String) -> Unit)? = null,
  ) {
    if (song.isLiveRadio() || song.isLocalFile()) {
      onResult?.invoke(false, "直播电台和本地歌曲无需下载")
      return
    }
    val key = songStorageKey(song)
    val initial = DownloadProgress(key, song)
    val job = scope.launch(start = CoroutineStart.LAZY) {
      val message = try {
        if (findLocalFilePath(song) != null) {
          "该歌曲已下载到本地"
        } else {
          val url = resolveUrl(song)?.takeIf { it.isNotBlank() } ?: throw IOException("无法解析音频地址")
          val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "downloads")
          SongFileDownload(client, dir, initial) { state -> progress.update { it + (key to state) } }
            .save(url, fetchLyrics, store::saveDownloadedTrack)
          "下载完成"
        }
      } catch (error: CancellationException) {
        throw error
      } catch (_: Exception) {
        ensureActive()
        val error = "下载失败，请重试"
        progress.update { it + (key to (it[key] ?: initial).copy(isFailed = true, errorMessage = error)) }
        if (onResult != null) withContext(Dispatchers.Main) { onResult(false, error) }
        return@launch
      }
      if (onResult != null) withContext(Dispatchers.Main) { onResult(true, message) }
    }
    if (jobs.putIfAbsent(key, job) != null) {
      job.cancel()
      return
    }
    progress.update { it + (key to initial) }
    job.invokeOnCompletion { cause ->
      progress.update { if (cause == null && it[key]?.isFailed == true) it else it - key }
      jobs.remove(key, job)
    }
    job.start()
  }

  fun cancelDownload(songKey: String) {
    jobs[songKey]?.cancel()
    progress.update { it - songKey }
  }

  suspend fun deleteDownload(songKey: String) = withContext(Dispatchers.IO) {
    jobs[songKey]?.cancelAndJoin()
    progress.update { it - songKey }
    val track = findTrack(songKey) ?: return@withContext
    val file = File(track.filePath)
    if (file.exists() && !file.delete()) throw IOException("无法删除音频文件")
    store.removeDownloadedTrack(songKey)
  }
}

internal class SongFileDownload(
  private val client: OkHttpClient,
  private val dir: File,
  private val initial: DownloadProgress,
  private val publish: (DownloadProgress) -> Unit,
) {
  suspend fun save(
    url: String,
    fetchLyrics: suspend (Song) -> List<LyricLine>,
    saveTrack: suspend (DownloadedTrack) -> Unit,
  ) {
    if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("无法创建下载目录")
    val safeKey = UUID.nameUUIDFromBytes(initial.songKey.toByteArray()).toString()
    val part = File(dir, "$safeKey.part")
    try {
      val extension = streamToFile(url, part)
      val song = initial.song
      val lyricsJson = try {
        Json.encodeToString(fetchLyrics(song))
      } catch (error: CancellationException) {
        throw error
      } catch (_: Exception) {
        ""
      }
      currentCoroutineContext().ensureActive()
      val file = File(dir, "$safeKey.$extension")
      val track = DownloadedTrack(
        song = if (song.source == "audius") song.copy(audioUrl = null) else song,
        filePath = file.absolutePath,
        fileSizeBytes = part.length(),
        downloadedAtMs = System.currentTimeMillis(),
        lyricsJson = lyricsJson,
      )
      // Finish the file and index together even if the caller cancels during the DataStore write.
      withContext(NonCancellable) {
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        try {
          saveTrack(track)
        } catch (error: Exception) {
          file.delete()
          throw error
        }
      }
    } finally {
      part.delete()
    }
  }

  // Run on the manager's IO dispatcher. Cancelling the call also unblocks a stalled socket read.
  private suspend fun streamToFile(url: String, part: File): String =
    suspendCancellableCoroutine { continuation ->
      val call = client.newCall(Request.Builder().url(url).build())
      continuation.invokeOnCancellation { call.cancel() }
      continuation.resumeWith(runCatching {
        call.execute().use { response ->
          val body = response.body
          if (response.code != 200 || body == null) throw IOException("HTTP ${response.code}")
          val type = body.contentType()
          if (type?.type == "text" || type?.subtype == "json") throw IOException("无效音频")
          val total = body.contentLength().coerceAtLeast(0L)
          var bytes = 0L
          var lastUpdate = 0L
          val buffer = ByteArray(16 * 1024)
          val input = body.byteStream()
          part.outputStream().use { output ->
            while (true) {
              continuation.context.ensureActive()
              val read = input.read(buffer)
              if (read == -1) break
              output.write(buffer, 0, read)
              bytes += read
              if (bytes - lastUpdate >= 64 * 1024L) {
                publish(initial.copy(downloadedBytes = bytes, totalBytes = total))
                lastUpdate = bytes
              }
            }
          }
          if (bytes == 0L || (total > 0L && total != bytes)) throw IOException("音频下载不完整")
          if (bytes != lastUpdate) publish(initial.copy(downloadedBytes = bytes, totalBytes = total))
          audioExtension(response)
        }
      })
    }

  private fun audioExtension(response: Response): String = when (response.body?.contentType()?.subtype) {
    "flac", "x-flac" -> "flac"
    "mp4", "m4a", "x-m4a", "aac" -> "m4a"
    "mpeg", "mp3" -> "mp3"
    else -> response.request.url.pathSegments.last().substringAfterLast('.').lowercase()
      .takeIf { it == "flac" || it == "m4a" } ?: "mp3"
  }

}
