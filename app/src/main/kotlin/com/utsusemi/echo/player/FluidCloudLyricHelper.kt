package com.utsusemi.echo.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaMetadata
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.Song
import java.util.Locale
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

enum class IslandPlatform {
  COLOROS,
  HYPEROS,
  ORIGINOS,
  FLYME,
  MAGIC_HARMONY,
  UNIVERSAL,
}

object FluidCloudLyricHelper {
  fun detectIslandPlatform(manufacturer: String, brand: String, display: String = ""): IslandPlatform {
    val device = "$manufacturer $brand $display".lowercase(Locale.ROOT)
    return when {
      listOf("xiaomi", "redmi", "poco", "hyperos", "miui").any { it in device } -> IslandPlatform.HYPEROS
      listOf("oppo", "oneplus", "realme", "coloros").any { it in device } -> IslandPlatform.COLOROS
      listOf("vivo", "iqoo", "originos").any { it in device } -> IslandPlatform.ORIGINOS
      listOf("meizu", "flyme").any { it in device } -> IslandPlatform.FLYME
      listOf("honor", "huawei", "magicos", "harmonyos").any { it in device } -> IslandPlatform.MAGIC_HARMONY
      else -> IslandPlatform.UNIVERSAL
    }
  }

  fun platformDisplayName(platform: IslandPlatform): String = when (platform) {
    IslandPlatform.HYPEROS -> "小米澎湃 OS（超级岛 / 焦点通知）"
    IslandPlatform.COLOROS -> "OPPO / 一加 ColorOS（流体云）"
    IslandPlatform.ORIGINOS -> "vivo OriginOS（原子岛 / 实况媒体）"
    IslandPlatform.FLYME -> "魅族 Flyme（状态栏歌词）"
    IslandPlatform.MAGIC_HARMONY -> "荣耀 / 华为（灵动胶囊 / 实况窗）"
    IslandPlatform.UNIVERSAL -> "Android 通用媒体实况 / 蓝牙车机"
  }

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

  fun buildHyperOsFocusMediaJson(
    song: Song,
    activeLyric: LyricLine?,
    enabled: Boolean,
    showBilingual: Boolean,
  ): String {
    val shareContent = if (song.source == "netease" && song.id.isNotBlank()) {
      "https://music.163.com/song?id=${song.id}"
    } else {
      "${song.title} - ${song.artist}".trim(' ', '-')
    }
    val ticker = activeLyric?.text?.trim()?.takeIf { enabled && it.isNotBlank() }
      ?: listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" - ")
    return buildJsonObject {
      putJsonObject("param_v2") {
        putJsonObject("param_island") {
          putJsonObject("shareData") {
            put("title", song.title)
            put("content", song.artist.ifBlank { "空蝉余响" })
            put("shareContent", shareContent)
          }
        }
        put("aodTitle", resolveFluidCloudDisplayText(song, activeLyric, enabled, showBilingual).first)
        put("ticker", ticker)
      }
    }.toString()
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
          setExtras(Bundle().apply {
            putString("lyricInfo", buildColorOsLyricInfoJson(song, lyrics, showBilingual))
            activeLyric?.text?.trim()?.takeIf { it.isNotBlank() }?.let {
              putString("lyric", it)
              putString("android.media.metadata.LYRIC", it)
            }
            activeLyric?.translation?.trim()?.takeIf { showBilingual && it.isNotBlank() }?.let {
              putString("translation", it)
            }
          })
        }
      }
      .build()
  }
}
