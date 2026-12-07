package com.utsusemi.echo.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

@UnstableApi
class EchoBitmapLoader(context: Context) : BitmapLoader {
  private val contentResolver = context.contentResolver
  private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
  private val client = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()
  private val cacheLock = Any()
  private var cachedArtwork: Pair<String, Bitmap>? = null

  override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/", ignoreCase = true)

  override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
    executor.submit<Bitmap> { decodeBytes(data) }

  override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
    val key = uri.toString()
    cachedBitmap(key)?.let { return Futures.immediateFuture(it) }
    return executor.submit<Bitmap> {
      // Requests queued while the cover was loading can reuse the completed bitmap.
      cachedBitmap(key)?.let { return@submit it }
      val bitmap = when (uri.scheme) {
        "http", "https" -> decodeBytes(downloadArtwork(key))
        "file" -> {
          val file = File(uri.path ?: throw IOException("Artwork URI has no file path"))
          decodeDownsampled { BitmapFactory.decodeFile(file.path, it) }
        }
        "content" -> decodeDownsampled { options ->
          val stream = contentResolver.openInputStream(uri) ?: throw IOException("Could not open artwork URI")
          stream.use { BitmapFactory.decodeStream(it, null, options) }
        }
        else -> throw IOException("Unsupported artwork URI scheme: ${uri.scheme}")
      }
      synchronized(cacheLock) { cachedArtwork = key to bitmap }
      bitmap
    }
  }

  fun shutdown() {
    executor.shutdown()
  }

  private fun cachedBitmap(key: String): Bitmap? =
    synchronized(cacheLock) { cachedArtwork?.takeIf { it.first == key }?.second }

  private fun downloadArtwork(url: String): ByteArray {
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36")
      .header("Referer", "https://music.163.com/")
      .get()
      .build()
    return client.newCall(request).execute().use { response ->
      if (!response.isSuccessful) throw IOException("Artwork request failed with HTTP ${response.code}")
      val body = response.body ?: throw IOException("Artwork response has no body")
      if (body.contentLength() > MAX_ARTWORK_BYTES) throw IOException("Artwork exceeds 8 MB")
      val source = body.source()
      if (source.request(MAX_ARTWORK_BYTES + 1)) throw IOException("Artwork exceeds 8 MB")
      source.readByteArray()
    }
  }

  private fun decodeBytes(data: ByteArray): Bitmap =
    decodeDownsampled { BitmapFactory.decodeByteArray(data, 0, data.size, it) }

  private fun decodeDownsampled(decode: (BitmapFactory.Options) -> Bitmap?): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid artwork dimensions")
    val maxEdge = maxOf(bounds.outWidth, bounds.outHeight).toLong()
    val options = BitmapFactory.Options().apply { inSampleSize = 1 }
    while ((maxEdge + options.inSampleSize - 1) / options.inSampleSize > MAX_ARTWORK_EDGE_PX) {
      options.inSampleSize *= 2
    }
    return decode(options) ?: throw IOException("Could not decode artwork")
  }

  private companion object {
    const val MAX_ARTWORK_BYTES = 8L * 1024 * 1024
    const val MAX_ARTWORK_EDGE_PX = 512
  }
}
