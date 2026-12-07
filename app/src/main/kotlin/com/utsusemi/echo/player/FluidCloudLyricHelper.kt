package com.utsusemi.echo.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaMetadata
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.Song
import java.util.Locale
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object FluidCloudLyricHelper {
  fun formatLrcTimestamp(timeMs: Long): String {
    val clampedTimeMs = timeMs.coerceAtLeast(0L)
    val minutes = clampedTimeMs / 60_000L
    val seconds = clampedTimeMs / 1_000L % 60L
    val millis = clampedTimeMs % 1_000L
    return String.format(Locale.ROOT, "[%02d:%02d.%03d]", minutes, seconds, millis)
  }

  fun buildColorOsLyricInfoJson(song: Song, lyrics: List<LyricLine>, includeTranslation: Boolean): String =
    buildJsonObject {
      put("songName", song.title)
      put("artist", song.artist)
      put("songId", song.id)
      put("album", song.album)
      put("lyricType", 0)
      put("noLyric", lyrics.isEmpty())
      put("lyric", lyrics.joinToString("\n") { "${formatLrcTimestamp(it.timeMs)}${it.text}" })
      put("provider", "com.utsusemi.echo")
      put("source", "utsusemi-echo")
      if (includeTranslation && lyrics.any { !it.translation.isNullOrBlank() }) {
        val translationLrc = lyrics.filter { !it.translation.isNullOrBlank() }.joinToString("\n") {
          "${formatLrcTimestamp(it.timeMs)}${it.translation!!.trim()}"
        }
        put("translation", translationLrc)
        put("translationLyric", translationLrc)
      }
    }.toString()

  fun resolveFluidCloudDisplayText(
    song: Song,
    activeLyric: LyricLine?,
    enabled: Boolean,
    showBilingual: Boolean,
  ): Pair<String, String> {
    val songArtistLabel = listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" · ")
    val liveLine = activeLyric?.text?.trim()?.takeIf { enabled && it.isNotBlank() }
    val liveTranslation = activeLyric?.translation?.trim()?.takeIf { enabled && showBilingual && it.isNotBlank() }
    val titleText = liveLine ?: song.title
    val artistText = when {
      liveLine != null && liveTranslation != null -> "$liveTranslation · ${song.title}"
      liveLine != null -> songArtistLabel.ifBlank { song.artist }
      else -> song.artist
    }
    return titleText to artistText
  }

  fun buildFluidCloudMetadata(
    song: Song,
    effectiveCoverUrl: String,
    lyrics: List<LyricLine>,
    activeLyric: LyricLine?,
    enabled: Boolean,
    showBilingual: Boolean,
  ): MediaMetadata {
    val (titleText, artistText) = resolveFluidCloudDisplayText(song, activeLyric, enabled, showBilingual)
    return MediaMetadata.Builder()
      .setTitle(titleText)
      .setDisplayTitle(titleText)
      .setArtist(artistText)
      .setSubtitle(artistText)
      .setAlbumTitle(song.album)
      .apply {
        if (effectiveCoverUrl.isNotBlank()) setArtworkUri(Uri.parse(effectiveCoverUrl))
        if (enabled) {
          setExtras(Bundle().apply { putString("lyricInfo", buildColorOsLyricInfoJson(song, lyrics, showBilingual)) })
        }
      }
      .build()
  }
}
