package com.utsusemi.echo.ui.player

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.PlayMode
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.albumCoverKey
import com.utsusemi.echo.model.effectiveCoverUrl
import com.utsusemi.echo.model.songCoverKey
import com.utsusemi.echo.player.PlaybackState
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.CoverImage
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.components.ImportCoverSheet
import com.utsusemi.echo.ui.components.LocalCustomCovers
import com.utsusemi.echo.ui.components.PlaybackSlider
import com.utsusemi.echo.ui.components.formatDuration
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** Animated overlay wrapper: slides the player up from the bottom and handles the back gesture. */
@Composable
fun FullScreenPlayerOverlay(
  visible: Boolean,
  playbackState: PlaybackState,
  settings: AppSettings,
  isFavorite: Boolean,
  onDismiss: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onNext: () -> Unit,
  onPrevious: () -> Unit,
  onSeek: (Long) -> Unit,
  onCyclePlayMode: () -> Unit,
  onToggleFavorite: () -> Unit,
  onAddToPlaylist: () -> Unit,
  onOpenQueue: () -> Unit,
  onArtistClick: (Song) -> Unit = {},
  onImportLocalCover: (Uri, Boolean) -> Unit = { _, _ -> },
  onApplyCoverUrl: (String, Boolean) -> Unit = { _, _ -> },
  onResetCover: (Boolean) -> Unit = {},
) {
  BackHandler(enabled = visible) { onDismiss() }

  AnimatedVisibility(
    visible = visible,
    enter = slideInVertically(animationSpec = tween(320)) { it } + fadeIn(tween(220)),
    exit = slideOutVertically(animationSpec = tween(260)) { it } + fadeOut(tween(200)),
    modifier = Modifier.fillMaxSize(),
  ) {
    FullScreenPlayer(
      playbackState = playbackState,
      settings = settings,
      isFavorite = isFavorite,
      onDismiss = onDismiss,
      onTogglePlayPause = onTogglePlayPause,
      onNext = onNext,
      onPrevious = onPrevious,
      onSeek = onSeek,
      onCyclePlayMode = onCyclePlayMode,
      onToggleFavorite = onToggleFavorite,
      onAddToPlaylist = onAddToPlaylist,
      onOpenQueue = onOpenQueue,
      onArtistClick = onArtistClick,
      onImportLocalCover = onImportLocalCover,
      onApplyCoverUrl = onApplyCoverUrl,
      onResetCover = onResetCover,
    )
  }
}

/** Full-screen dark atmospheric player with immersive cover mode and full-screen lyrics mode. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullScreenPlayer(
  playbackState: PlaybackState,
  settings: AppSettings,
  isFavorite: Boolean,
  onDismiss: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onNext: () -> Unit,
  onPrevious: () -> Unit,
  onSeek: (Long) -> Unit,
  onCyclePlayMode: () -> Unit,
  onToggleFavorite: () -> Unit,
  onAddToPlaylist: () -> Unit,
  onOpenQueue: () -> Unit,
  modifier: Modifier = Modifier,
  onArtistClick: (Song) -> Unit = {},
  onImportLocalCover: (Uri, Boolean) -> Unit = { _, _ -> },
  onApplyCoverUrl: (String, Boolean) -> Unit = { _, _ -> },
  onResetCover: (Boolean) -> Unit = {},
) {
  val song = playbackState.currentSong
  var lyricsMode by remember { mutableStateOf(false) }

  // Inner-most enabled BackHandler wins: leave full-screen lyrics before dismissing the player.
  BackHandler(enabled = lyricsMode) { lyricsMode = false }

  AmbientBackground(modifier = modifier) {
    if (song == null) {
      Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(modifier = Modifier.fillMaxWidth()) {
          CircleGlassButton(
            icon = Icons.Filled.KeyboardArrowDown,
            contentDescription = "收起播放器",
            onClick = onDismiss,
          )
        }
        Spacer(modifier = Modifier.height(120.dp))
        EmptyState(message = "当前没有正在播放的歌曲")
      }
      return@AmbientBackground
    }

    val palette = EchoTheme.palette
    val customCovers = LocalCustomCovers.current
    val coverUrl = song.effectiveCoverUrl(customCovers)
    val hasCustomCover =
      customCovers.containsKey(songCoverKey(song)) ||
        (song.album.isNotBlank() && customCovers.containsKey(albumCoverKey(song.album)))
    var showImportSheet by remember { mutableStateOf(false) }

    // Secondary lyric line: always starts hidden and resets for every song.
    var subtitleMode by remember(song.source, song.id) { mutableStateOf(LyricSubtitleMode.NONE) }
    val hasTranslation =
      playbackState.lyrics.any {
        !it.translation.isNullOrBlank() && it.translation.trim() != it.text.trim()
      }
    val hasRomaji =
      playbackState.lyrics.any { !it.romaji.isNullOrBlank() && it.romaji.trim() != it.text.trim() }
    val availableModes =
      buildList {
        add(LyricSubtitleMode.NONE)
        if (hasTranslation) add(LyricSubtitleMode.TRANSLATION)
        if (hasRomaji) add(LyricSubtitleMode.ROMAJI)
      }

    // Layer A — atmospheric blurred cover backdrop, shared by cover mode and lyrics mode.
    CoverImage(
      url = coverUrl,
      modifier = Modifier.fillMaxSize().blur(radius = 36.dp),
      shape = RectangleShape,
      contentDescription = null,
    )
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(palette.backdropTop.copy(alpha = if (lyricsMode) 0.78f else 0.52f))
    )

    // Layer B — immersive full-bleed hero cover whose edges melt into the blurred backdrop.
    if (!lyricsMode) {
      Box(
        modifier =
          Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .fillMaxHeight(0.64f)
            .combinedClickable(
              onClick = { lyricsMode = true },
              onLongClick = { showImportSheet = true },
            )
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
              .drawWithContent {
                drawContent()
                // Bottom feather plus a light top soften, applied as one full-layer mask.
                drawRect(
                  brush =
                    Brush.verticalGradient(
                      0f to Color.Transparent,
                      0.05f to Color.Black,
                      0.58f to Color.Black,
                      1f to Color.Transparent,
                    ),
                  blendMode = BlendMode.DstIn,
                )
                // Soft left / right outer edges.
                drawRect(
                  brush =
                    Brush.horizontalGradient(
                      0f to Color.Transparent,
                      0.07f to Color.Black,
                      0.93f to Color.Black,
                      1f to Color.Transparent,
                    ),
                  blendMode = BlendMode.DstIn,
                )
              }
        ) {
          CoverImage(
            url = coverUrl,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            contentDescription = song.title,
          )
        }
        CircleGlassButton(
          icon = Icons.Filled.AddPhotoAlternate,
          contentDescription = "引入/更换专辑封面",
          onClick = { showImportSheet = true },
          modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 28.dp),
          size = 36.dp,
          tint = palette.accent,
        )
      }
    }

    // Bottom scrim so white lyrics, title, slider and buttons stay crisp on bright covers.
    Box(
      modifier =
        Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .fillMaxHeight(0.58f)
          .background(
            Brush.verticalGradient(
              0f to Color.Transparent,
              0.5f to Color.Black.copy(alpha = 0.62f),
              1f to palette.backdropBottom.copy(alpha = 0.88f),
            )
          )
    )

    Column(modifier = Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
      // Ultra-clean top bar: nothing but the collapse chevron.
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CircleGlassButton(
          icon = Icons.Filled.KeyboardArrowDown,
          contentDescription = if (lyricsMode) "返回封面" else "收起播放器",
          onClick = { if (lyricsMode) lyricsMode = false else onDismiss() },
        )
      }

      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (lyricsMode) {
          LyricsView(
            lyrics = playbackState.lyrics,
            positionMs = playbackState.positionMs,
            isLoading = playbackState.isLyricsLoading,
            fontScale = settings.lyricFontScale,
            isPlaying = playbackState.isPlaying,
            durationMs = playbackState.durationMs,
            subtitleMode = subtitleMode,
            onSeekToLine = onSeek,
            onActiveLineClick = { lyricsMode = false },
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            LyricPreview(
              playbackState = playbackState,
              fontScale = settings.lyricFontScale,
              showTranslation = settings.showBilingualLyrics,
              onShowLyrics = { lyricsMode = true },
            )
          }
        }
      }

      if (lyricsMode && availableModes.size > 1) {
        SubtitleModeRow(
          subtitleMode = subtitleMode,
          onClick = {
            val next = (availableModes.indexOf(subtitleMode) + 1) % availableModes.size
            subtitleMode = availableModes[next]
          },
        )
        Spacer(modifier = Modifier.height(8.dp))
      }

      Spacer(modifier = Modifier.height(8.dp))

      PlayerControls(
        playbackState = playbackState,
        isFavorite = isFavorite,
        onTogglePlayPause = onTogglePlayPause,
        onNext = onNext,
        onPrevious = onPrevious,
        onSeek = onSeek,
        onCyclePlayMode = onCyclePlayMode,
        onToggleFavorite = onToggleFavorite,
        onAddToPlaylist = onAddToPlaylist,
        onOpenQueue = onOpenQueue,
        onArtistClick = onArtistClick,
      )

      Spacer(modifier = Modifier.height(12.dp))
    }

    ImportCoverSheet(
      song = if (showImportSheet) song else null,
      currentCoverUrl = coverUrl,
      hasCustomCover = hasCustomCover,
      onDismiss = { showImportSheet = false },
      onImportLocal = onImportLocalCover,
      onApplyUrl = onApplyCoverUrl,
      onResetCover = onResetCover,
    )
  }
}

/**
 * Left-aligned 文A toggle sitting between the lyrics page and the player controls. It only renders
 * when the current lyrics actually carry a translation and / or a romaji reading.
 */
@Composable
private fun SubtitleModeRow(
  subtitleMode: LyricSubtitleMode,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  val active = subtitleMode != LyricSubtitleMode.NONE
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(40.dp)
          .clip(CircleShape)
          .background(
            if (active) palette.navActivePill else palette.glassCardFill.copy(alpha = 0.92f)
          )
          .border(1.dp, if (active) palette.accent else palette.glassBorder, CircleShape)
          .clickable(onClick = onClick),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.Translate,
        contentDescription = "切换译文 / 罗马音",
        tint = if (active) palette.accent else palette.textPrimary,
        modifier = Modifier.size(20.dp),
      )
    }

    AnimatedVisibility(
      visible = active,
      enter =
        fadeIn(animationSpec = tween(200)) + slideInVertically(animationSpec = tween(220)) { it / 2 },
      exit =
        fadeOut(animationSpec = tween(150)) + slideOutVertically(animationSpec = tween(180)) { it / 2 },
    ) {
      val pill = RoundedCornerShape(percent = 50)
      Text(
        text = if (subtitleMode == LyricSubtitleMode.TRANSLATION) "中文" else "罗马音",
        color = palette.textSecondary,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        modifier =
          Modifier
            .clip(pill)
            .background(palette.glassCardFill.copy(alpha = 0.92f))
            .border(1.dp, palette.glassBorder, pill)
            .padding(horizontal = 10.dp, vertical = 5.dp),
      )
    }
  }
}

/**
 * Auto-centered three-line lyric preview (previous line dimmed, current line bright, next line
 * dimmed) anchored right above the player controls. Tapping it opens the full-screen lyrics page.
 */
@Composable
private fun LyricPreview(
  playbackState: PlaybackState,
  fontScale: Float,
  showTranslation: Boolean,
  onShowLyrics: () -> Unit,
) {
  val activeIndex = activeLyricIndex(playbackState.lyrics, playbackState.positionMs)
  val previousLine = playbackState.lyrics.getOrNull(activeIndex - 1)
  val currentLine = playbackState.lyrics.getOrNull(activeIndex)
  val nextLine = playbackState.lyrics.getOrNull(activeIndex + 1)

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(20.dp))
        .clickable(onClick = onShowLyrics)
        .padding(horizontal = 12.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (playbackState.isLyricsLoading && playbackState.lyrics.isEmpty()) {
      Text(
        text = "正在加载歌词…",
        color = EchoTheme.palette.textTertiary,
        style = MaterialTheme.typography.bodyMedium,
      )
    } else if (currentLine == null) {
      Text(
        text = "暂无歌词",
        color = EchoTheme.palette.textTertiary,
        style = MaterialTheme.typography.bodyMedium,
      )
    } else {
      if (previousLine != null) {
        Text(
          text = previousLine.text,
          color = EchoTheme.palette.textTertiary.copy(alpha = 0.7f),
          fontSize = 15.sp * fontScale,
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(8.dp))
      }
      Text(
        text = currentLine.text,
        color = EchoTheme.palette.textPrimary,
        fontSize = 19.sp * fontScale,
        lineHeight = 27.sp * fontScale,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (showTranslation && !currentLine.translation.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = currentLine.translation,
          color = EchoTheme.palette.accent,
          fontSize = 14.sp * fontScale,
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (nextLine != null) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = nextLine.text,
          color = EchoTheme.palette.textTertiary,
          fontSize = 15.sp * fontScale,
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun PlayerControls(
  playbackState: PlaybackState,
  isFavorite: Boolean,
  onTogglePlayPause: () -> Unit,
  onNext: () -> Unit,
  onPrevious: () -> Unit,
  onSeek: (Long) -> Unit,
  onCyclePlayMode: () -> Unit,
  onToggleFavorite: () -> Unit,
  onAddToPlaylist: () -> Unit,
  onOpenQueue: () -> Unit,
  onArtistClick: (Song) -> Unit,
) {
  val song = playbackState.currentSong ?: return

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = song.title,
          color = EchoTheme.palette.textPrimary,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          modifier =
            Modifier
              .clip(RoundedCornerShape(percent = 50))
              .clickable { onArtistClick(song) },
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = song.artist.ifBlank { "未知歌手" },
            color = EchoTheme.palette.accent.copy(alpha = 0.9f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = "查看歌手",
            tint = EchoTheme.palette.textTertiary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
      IconButton(onClick = onToggleFavorite) {
        Icon(
          imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
          contentDescription = if (isFavorite) "取消喜欢" else "喜欢",
          tint = if (isFavorite) EchoTheme.palette.favoritePink else EchoTheme.palette.textSecondary,
          modifier = Modifier.size(24.dp),
        )
      }
      IconButton(onClick = onAddToPlaylist) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
          contentDescription = "添加到歌单",
          tint = EchoTheme.palette.textSecondary,
          modifier = Modifier.size(24.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    PlaybackSlider(
      positionMs = playbackState.positionMs,
      durationMs = playbackState.durationMs,
      songId = "${song.source}:${song.id}",
      onSeek = onSeek,
      modifier = Modifier.fillMaxWidth(),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = formatDuration(playbackState.positionMs),
        color = EchoTheme.palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
      )
      Text(
        text = formatDuration(playbackState.durationMs),
        color = EchoTheme.palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
      )
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      PlayModeSwitchButton(
        playMode = playbackState.playMode,
        isHeartbeatLoading = playbackState.isHeartbeatLoading,
        onClick = onCyclePlayMode,
      )
      PlayerIconButton(
        icon = Icons.Filled.SkipPrevious,
        contentDescription = "上一首",
        onClick = onPrevious,
        size = 32.dp,
      )
      Box(
        modifier =
          Modifier
            .size(68.dp)
            .clip(CircleShape)
            .background(EchoTheme.palette.accent)
            .clickable(onClick = onTogglePlayPause),
        contentAlignment = Alignment.Center,
      ) {
        if (playbackState.isBuffering) {
          CircularProgressIndicator(
            color = EchoTheme.palette.onAccent,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(26.dp),
          )
        } else {
          Icon(
            imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playbackState.isPlaying) "暂停" else "播放",
            tint = EchoTheme.palette.onAccent,
            modifier = Modifier.size(34.dp),
          )
        }
      }
      PlayerIconButton(
        icon = Icons.Filled.SkipNext,
        contentDescription = "下一首",
        onClick = onNext,
        size = 32.dp,
      )
      PlayerIconButton(
        icon = Icons.AutoMirrored.Filled.QueueMusic,
        contentDescription = "播放队列",
        onClick = onOpenQueue,
      )
    }
  }
}

/**
 * Bottom-left four-mode switcher (ORDER / REPEAT_ONE / SHUFFLE / HEARTBEAT). While Heartbeat
 * recommendations are loading it shows a compact pink spinner in the same 48.dp slot.
 */
@Composable
private fun PlayModeSwitchButton(
  playMode: PlayMode,
  isHeartbeatLoading: Boolean,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    if (isHeartbeatLoading) {
      CircularProgressIndicator(
        color = EchoTheme.palette.favoritePink,
        strokeWidth = 2.dp,
        modifier = Modifier.size(20.dp),
      )
    } else {
      Icon(
        imageVector = playModeIcon(playMode),
        contentDescription = playModeLabel(playMode),
        tint =
          when (playMode) {
            PlayMode.ORDER -> EchoTheme.palette.textSecondary
            PlayMode.HEARTBEAT -> EchoTheme.palette.favoritePink
            else -> EchoTheme.palette.accent
          },
        modifier = Modifier.size(24.dp),
      )
    }
  }
}

@Composable
private fun PlayerIconButton(
  icon: ImageVector,
  contentDescription: String,
  onClick: () -> Unit,
  size: androidx.compose.ui.unit.Dp = 24.dp,
  tint: Color? = null,
) {
  val iconTint = tint ?: EchoTheme.palette.textPrimary
  Box(
    modifier =
      Modifier
        .size(48.dp)
        .clip(CircleShape)
        .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = iconTint,
      modifier = Modifier.size(size),
    )
  }
}

private fun playModeIcon(mode: PlayMode): ImageVector =
  when (mode) {
    PlayMode.ORDER -> Icons.Filled.Repeat
    PlayMode.REPEAT_ONE -> Icons.Filled.RepeatOne
    PlayMode.SHUFFLE -> Icons.Filled.Shuffle
    PlayMode.HEARTBEAT -> Icons.Filled.Favorite
  }

private fun playModeLabel(mode: PlayMode): String =
  when (mode) {
    PlayMode.ORDER -> "顺序播放"
    PlayMode.REPEAT_ONE -> "单曲循环"
    PlayMode.SHUFFLE -> "随机播放"
    PlayMode.HEARTBEAT -> "心动模式"
  }

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun FullScreenPlayerPreview() {
  KongchanYuxiangTheme {
    FullScreenPlayer(
      playbackState = SampleData.playbackState,
      settings = SampleData.settings,
      isFavorite = true,
      onDismiss = {},
      onTogglePlayPause = {},
      onNext = {},
      onPrevious = {},
      onSeek = {},
      onCyclePlayMode = {},
      onToggleFavorite = {},
      onAddToPlaylist = {},
      onOpenQueue = {},
    )
  }
}
