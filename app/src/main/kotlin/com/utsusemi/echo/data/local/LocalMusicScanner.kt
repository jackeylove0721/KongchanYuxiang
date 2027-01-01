package com.utsusemi.echo.data.local

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore.Audio.Media
import com.utsusemi.echo.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class LocalMusicScanner(private val context: Context) {
  suspend fun scanDeviceAudio(): List<Song> = withContext(Dispatchers.IO) {
    val projection = arrayOf(Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID, Media.DURATION)
    try {
      context.contentResolver.query(
        Media.EXTERNAL_CONTENT_URI,
        projection,
        "${Media.IS_MUSIC} != 0 AND ${Media.DURATION} >= 5000",
        null,
        "${Media.DATE_ADDED} DESC",
      )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(Media._ID)
        val titleColumn = cursor.getColumnIndexOrThrow(Media.TITLE)
        val artistColumn = cursor.getColumnIndexOrThrow(Media.ARTIST)
        val albumColumn = cursor.getColumnIndexOrThrow(Media.ALBUM)
        val albumIdColumn = cursor.getColumnIndexOrThrow(Media.ALBUM_ID)
        val durationColumn = cursor.getColumnIndexOrThrow(Media.DURATION)
        buildList {
          while (cursor.moveToNext()) {
            ensureActive()
            val id = cursor.getLong(idColumn)
            val albumId = cursor.getLong(albumIdColumn)
            add(
              Song(
                id = id.toString(),
                title = cursor.getString(titleColumn).orEmpty(),
                artist = cursor.getString(artistColumn).takeUnless { it == "<unknown>" }.orEmpty(),
                album = cursor.getString(albumColumn).takeUnless { it == "<unknown>" }.orEmpty(),
                coverUrl = if (albumId > 0L) "content://media/external/audio/albumart/$albumId" else "",
                durationMs = cursor.getLong(durationColumn),
                source = "local",
                audioUrl = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, id).toString(),
                albumId = if (albumId > 0L) albumId.toString() else "",
              ),
            )
          }
        }
      }.orEmpty()
    } catch (_: SecurityException) {
      emptyList()
    }
  }
}
