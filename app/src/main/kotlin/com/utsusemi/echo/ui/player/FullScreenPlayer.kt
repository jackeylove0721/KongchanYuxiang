package com.utsusemi.echo.ui.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.DownloadProgress
import com.utsusemi.echo.model.PlayMode
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.albumCoverKey
import com.utsusemi.echo.model.effectiveCoverUrl
import com.utsusemi.echo.model.isLiveRadio
import com.utsusemi.echo.model.isLocalFile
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
import kotlinx.coroutines.delay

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
  onOpenAlbum: (Song) -> Unit = {},
  onInsertSimilarNext: () -> Unit = {},
  onToggleHeartbeat: () -> Unit = {},
  onOpenMv: (Song) -> Unit = {},
  onSetSleepTimerMinutes: (Int) -> Unit = {},
  onSetSleepTimerStopAfterTrack: () -> Unit = {},
  onCancelSleepTimer: () -> Unit = {},
  isCurrentSongDownloaded: Boolean = false,
  currentSongDownloadProgress: DownloadProgress? = null,
  onDownloadSong: (Song) -> Unit = {},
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
      onOpenAlbum = onOpenAlbum,
      onInsertSimilarNext = onInsertSimilarNext,
      onToggleHeartbeat = onToggleHeartbeat,
      onOpenMv = onOpenMv,
      onSetSleepTimerMinutes = onSetSleepTimerMinutes,
      onSetSleepTimerStopAfterTrack = onSetSleepTimerStopAfterTrack,
      onCancelSleepTimer = onCancelSleepTimer,
      isCurrentSongDownloaded = isCurrentSongDownloaded,
      currentSongDownloadProgress = currentSongDownloadProgress,
      onDownloadSong = onDownloadSong,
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
  onOpenAlbum: (Song) -> Unit = {},
  onInsertSimilarNext: () -> Unit = {},
  onToggleHeartbeat: () -> Unit = {},
  onOpenMv: (Song) -> Unit = {},
  onSetSleepTimerMinutes: (Int) -> Unit = {},
  onSetSleepTimerStopAfterTrack: () -> Unit = {},
  onCancelSleepTimer: () -> Unit = {},
  isCurrentSongDownloaded: Boolean = false,
  currentSongDownloadProgress: DownloadProgress? = null,
  onDownloadSong: (Song) -> Unit = {},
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
    var showMoreActionsSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }

    // Bilibili-style confirmation banner shown right after the song is added to favorites.
    var showFavoriteBanner by remember { mutableStateOf(false) }
    var favoriteBannerNonce by remember { mutableStateOf(0) }

    LaunchedEffect(favoriteBannerNonce, showFavoriteBanner) {
      if (showFavoriteBanner) {
        delay(3_500L)
        showFavoriteBanner = false
      }
    }
    LaunchedEffect(song.source, song.id) { showFavoriteBanner = false }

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
        onToggleFavorite = {
          onToggleFavorite()
          if (!isFavorite) {
            showFavoriteBanner = true
            favoriteBannerNonce++
          } else {
            showFavoriteBanner = false
          }
        },
        onOpenMoreActions = { showMoreActionsSheet = true },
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

    PlayerMoreActionsSheet(
      song = if (showMoreActionsSheet) song else null,
      coverUrl = coverUrl,
      isHeartbeat = playbackState.playMode == PlayMode.HEARTBEAT,
      sleepTimerRemainingMs = playbackState.sleepTimerRemainingMs,
      sleepTimerStopAfterTrack = playbackState.sleepTimerStopAfterTrack,
      onDismiss = { showMoreActionsSheet = false },
      onOpenAlbum = { onOpenAlbum(song) },
      onArtistClick = { onArtistClick(song) },
      onAddToPlaylist = onAddToPlaylist,
      onInsertSimilarNext = onInsertSimilarNext,
      onToggleHeartbeat = onToggleHeartbeat,
      onOpenMv = { onOpenMv(song) },
      onChangeCover = { showImportSheet = true },
      onOpenSleepTimer = { showSleepTimerSheet = true },
      isDownloaded = isCurrentSongDownloaded,
      downloadProgress = currentSongDownloadProgress,
      onDownloadSong = { onDownloadSong(song) },
    )

    SleepTimerSheet(
      visible = showSleepTimerSheet,
      remainingMs = playbackState.sleepTimerRemainingMs,
      stopAfterTrack = playbackState.sleepTimerStopAfterTrack,
      onDismiss = { showSleepTimerSheet = false },
      onSetMinutes = onSetSleepTimerMinutes,
      onSetStopAfterTrack = onSetSleepTimerStopAfterTrack,
      onCancel = onCancelSleepTimer,
    )

    AnimatedVisibility(
      visible = showFavoriteBanner,
      enter = slideInVertically(animationSpec = tween(260)) { it / 2 } + fadeIn(tween(200)),
      exit = slideOutVertically(animationSpec = tween(220)) { it / 2 } + fadeOut(tween(160)),
      modifier =
        Modifier
          .align(Alignment.BottomCenter)
          .padding(start = 20.dp, end = 20.dp, bottom = 18.dp)
          .navigationBarsPadding(),
    ) {
      val bannerShape = RoundedCornerShape(18.dp)
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(bannerShape)
            .background(palette.glassCard.copy(alpha = 0.96f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), bannerShape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Filled.CheckCircle,
          contentDescription = null,
          tint = palette.favoritePink,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = "已添加到「我喜欢的音乐」",
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
          text = "修改歌单",
          color = palette.favoritePink,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          modifier =
            Modifier
              .clip(RoundedCornerShape(percent = 50))
              .clickable {
                showFavoriteBanner = false
                onAddToPlaylist()
              }
              .padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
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
  // Minimalist 文A toggle: no circle, no border, no text pill — only the brightness / tint of the
  // icon itself tells the three states apart.
  val targetTint =
    when (subtitleMode) {
      LyricSubtitleMode.NONE -> palette.textTertiary.copy(alpha = 0.50f)
      LyricSubtitleMode.TRANSLATION -> palette.textPrimary
      LyricSubtitleMode.ROMAJI -> palette.accent
    }
  val tint by animateColorAsState(targetValue = targetTint, label = "subtitleModeTint")

  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Box(
      modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.Translate,
        contentDescription = "切换译文 / 罗马音",
        tint = tint,
        modifier = Modifier.size(24.dp),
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
  onOpenMoreActions: () -> Unit,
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
      IconButton(onClick = onOpenMoreActions) {
        Icon(
          imageVector = Icons.Filled.MoreVert,
          contentDescription = "更多操作",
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

// ---------------------------------------------------------------------------------------------
// More actions sheet + sleep timer sheet
// ---------------------------------------------------------------------------------------------

/** Vertical 3-dots action sheet for the currently playing song. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerMoreActionsSheet(
  song: Song?,
  coverUrl: String,
  isHeartbeat: Boolean,
  sleepTimerRemainingMs: Long?,
  sleepTimerStopAfterTrack: Boolean,
  onDismiss: () -> Unit,
  onOpenAlbum: () -> Unit,
  onArtistClick: () -> Unit,
  onAddToPlaylist: () -> Unit,
  onInsertSimilarNext: () -> Unit,
  onToggleHeartbeat: () -> Unit,
  onOpenMv: () -> Unit,
  onChangeCover: () -> Unit,
  onOpenSleepTimer: () -> Unit,
  isDownloaded: Boolean = false,
  downloadProgress: DownloadProgress? = null,
  onDownloadSong: () -> Unit = {},
) {
  if (song == null) return
  val palette = EchoTheme.palette
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val activeDownload = downloadProgress

  val sleepTimerLabel =
    when {
      sleepTimerStopAfterTrack -> "播完当前歌曲"
      sleepTimerRemainingMs != null && sleepTimerRemainingMs > 0L ->
        "剩余 " + formatDuration(sleepTimerRemainingMs)
      else -> null
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = palette.glassCard,
    contentColor = palette.textPrimary,
    scrimColor = Color.Black.copy(alpha = 0.55f),
    dragHandle = {
      Box(
        modifier =
          Modifier
            .padding(vertical = 12.dp)
            .width(38.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.White.copy(alpha = 0.18f))
      )
    },
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CoverImage(
          url = coverUrl,
          modifier = Modifier.size(48.dp),
          shape = RoundedCornerShape(12.dp),
          contentDescription = song.title,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = song.title,
            color = palette.textPrimary,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = song.artist.ifBlank { "未知歌手" },
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
      HorizontalDivider(color = palette.glassBorder)
      Spacer(modifier = Modifier.height(6.dp))

      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState())
      ) {
        if (song.album.isNotBlank()) {
          MoreActionRow(
            icon = Icons.Filled.Album,
            title = "专辑：${song.album}",
            onClick = {
              onDismiss()
              onOpenAlbum()
            },
          )
        }
        MoreActionRow(
          icon = Icons.Filled.Person,
          title = "歌手：${song.artist.ifBlank { "未知歌手" }}",
          onClick = {
            onDismiss()
            onArtistClick()
          },
        )
        MoreActionRow(
          icon = Icons.AutoMirrored.Filled.PlaylistAdd,
          title = "收藏到歌单",
          onClick = {
            onDismiss()
            onAddToPlaylist()
          },
        )
        if (!song.isLiveRadio() && !song.isLocalFile()) {
          MoreActionRow(
            icon = if (isDownloaded) Icons.Filled.DownloadDone else Icons.Filled.Download,
            title =
              when {
                isDownloaded -> "已下载到本地"
                activeDownload != null -> "正在下载…"
                else -> "下载歌曲"
              },
            trailingLabel =
              when {
                isDownloaded -> "离线可用"
                activeDownload != null ->
                  (activeDownload.fraction.coerceIn(0f, 1f) * 100).toInt().toString() + "%"
                else -> "离线可播"
              },
            trailingHighlighted = isDownloaded || activeDownload != null,
            onClick = {
              if (!isDownloaded && activeDownload == null) {
                onDismiss()
                onDownloadSong()
              }
            },
          )
        }
        MoreActionRow(
          icon = Icons.AutoMirrored.Filled.QueueMusic,
          title = "插播相似歌曲",
          onClick = {
            onDismiss()
            onInsertSimilarNext()
          },
        )
        MoreActionRow(
          icon = Icons.Filled.AutoAwesome,
          title = if (isHeartbeat) "退出心动模式" else "打开心动模式",
          onClick = {
            onDismiss()
            onToggleHeartbeat()
          },
        )
        MoreActionRow(
          icon = Icons.Filled.SmartDisplay,
          title = "查看 MV",
          onClick = {
            onDismiss()
            onOpenMv()
          },
        )
        MoreActionRow(
          icon = Icons.Filled.AddPhotoAlternate,
          title = "更换专辑封面",
          onClick = {
            onDismiss()
            onChangeCover()
          },
        )
        MoreActionRow(
          icon = Icons.Filled.Share,
          title = "分享歌曲",
          onClick = {
            onDismiss()
            val shareText =
              buildString {
                append("正在听《${song.title}》- ${song.artist}")
                if (song.source == "netease") {
                  append(" https://music.163.com/song?id=${song.id}")
                }
              }
            val shareIntent =
              Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
              }
            context.startActivity(Intent.createChooser(shareIntent, "分享歌曲"))
          },
        )
        MoreActionRow(
          icon = Icons.Filled.Bedtime,
          title = "定时关闭",
          trailingLabel = sleepTimerLabel,
          trailingHighlighted = true,
          onClick = {
            onDismiss()
            onOpenSleepTimer()
          },
        )
      }

      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

/** One crisp action row of [PlayerMoreActionsSheet]: icon + title + optional trailing label. */
@Composable
private fun MoreActionRow(
  icon: ImageVector,
  title: String,
  onClick: () -> Unit,
  trailingLabel: String? = null,
  trailingHighlighted: Boolean = false,
) {
  val palette = EchoTheme.palette
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = palette.textSecondary,
      modifier = Modifier.size(22.dp),
    )
    Spacer(modifier = Modifier.width(14.dp))
    Text(
      text = title,
      color = palette.textPrimary,
      style = MaterialTheme.typography.bodyLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (trailingLabel != null) {
      Spacer(modifier = Modifier.width(10.dp))
      Text(
        text = trailingLabel,
        color = if (trailingHighlighted) palette.accent else palette.textTertiary,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
      )
    }
  }
}

/** Sleep timer sheet: off / 15 / 30 / 60 minutes / stop after the current track. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerSheet(
  visible: Boolean,
  remainingMs: Long?,
  stopAfterTrack: Boolean,
  onDismiss: () -> Unit,
  onSetMinutes: (Int) -> Unit,
  onSetStopAfterTrack: () -> Unit,
  onCancel: () -> Unit,
) {
  if (!visible) return
  val palette = EchoTheme.palette
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val minuteOptions = listOf(15, 30, 60)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = palette.glassCard,
    contentColor = palette.textPrimary,
    scrimColor = Color.Black.copy(alpha = 0.55f),
    dragHandle = {
      Box(
        modifier =
          Modifier
            .padding(vertical = 12.dp)
            .width(38.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.White.copy(alpha = 0.18f))
      )
    },
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.Bedtime,
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "定时关闭",
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
      }

      Spacer(modifier = Modifier.height(12.dp))
      HorizontalDivider(color = palette.glassBorder)
      Spacer(modifier = Modifier.height(8.dp))

      Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SleepTimerOptionRow(
          text = "不开启",
          active = remainingMs == null && !stopAfterTrack,
          onClick = {
            onCancel()
            onDismiss()
          },
        )
        minuteOptions.forEach { minutes ->
          SleepTimerOptionRow(
            text = "$minutes 分钟",
            active = isMinuteOptionActive(remainingMs, stopAfterTrack, minutes),
            onClick = {
              onSetMinutes(minutes)
              onDismiss()
            },
          )
        }
        SleepTimerOptionRow(
          text = "播完当前歌曲后停止",
          active = stopAfterTrack,
          onClick = {
            onSetStopAfterTrack()
            onDismiss()
          },
        )
      }

      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

@Composable
private fun SleepTimerOptionRow(
  text: String,
  active: Boolean,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(if (active) palette.navActivePill else Color.Transparent)
        .clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = text,
      color = if (active) palette.accent else palette.textPrimary,
      style = MaterialTheme.typography.bodyLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (active) {
      Icon(
        imageVector = Icons.Filled.Check,
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

/** Whether the [minutes] preset is the one currently counting down. */
private fun isMinuteOptionActive(
  remainingMs: Long?,
  stopAfterTrack: Boolean,
  minutes: Int,
): Boolean {
  if (stopAfterTrack || remainingMs == null || remainingMs <= 0L) return false
  val upper = minutes * 60_000L
  val lower = if (minutes <= 15) 0L else (minutes / 2) * 60_000L
  return remainingMs > lower && remainingMs <= upper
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
