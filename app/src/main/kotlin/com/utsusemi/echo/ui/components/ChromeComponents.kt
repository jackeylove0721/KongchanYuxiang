package com.utsusemi.echo.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import com.utsusemi.echo.data.AppUpdateInstaller
import com.utsusemi.echo.model.ArtistRef
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.UserPlaylist
import com.utsusemi.echo.model.effectiveCoverUrl
import com.utsusemi.echo.player.PlaybackState
import com.utsusemi.echo.ui.UpdateUiState
import com.utsusemi.echo.ui.theme.EchoTheme

// ---------------------------------------------------------------------------------------------
// Composition locals
// ---------------------------------------------------------------------------------------------

/**
 * User-imported album / song cover overrides, keyed by [com.utsusemi.echo.model.songCoverKey] and
 * [com.utsusemi.echo.model.albumCoverKey]. Read it through [com.utsusemi.echo.model.effectiveCoverUrl]
 * so every surface shows the same artwork.
 */
val LocalCustomCovers = compositionLocalOf<Map<String, String>> { emptyMap() }

// ---------------------------------------------------------------------------------------------
// Formatting helpers
// ---------------------------------------------------------------------------------------------

/** `2570000` -> `"257万 播放"`. */
fun formatPlayCount(count: Long): String {
  if (count <= 0L) return "0 播放"
  if (count >= 100_000_000L) {
    val yi = count / 100_000_000.0
    return "${trimDecimal(yi)}亿 播放"
  }
  if (count >= 10_000L) {
    val wan = count / 10_000.0
    return "${trimDecimal(wan)}万 播放"
  }
  return "$count 播放"
}

private fun trimDecimal(value: Double): String {
  val rounded = Math.round(value * 10.0) / 10.0
  return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}

/** `215000` -> `"03:35"`. */
fun formatDuration(ms: Long): String {
  val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  val mm = minutes.toString().padStart(2, '0')
  val ss = seconds.toString().padStart(2, '0')
  return if (hours > 0L) "$hours:$mm:$ss" else "$mm:$ss"
}

/** Stable identity of a song across sources, used for favorite lookups. */
fun favoriteKey(song: Song): String = "${song.source}:${song.id}"

// ---------------------------------------------------------------------------------------------
// Backdrop
// ---------------------------------------------------------------------------------------------

/** Full-screen atmospheric dark gradient with a slate-lavender glow in the top-right corner. */
@Composable
fun AmbientBackground(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            0f to EchoTheme.palette.backdropTop,
            0.48f to EchoTheme.palette.backdropMid,
            1f to EchoTheme.palette.backdropBottom,
          )
        )
  ) {
    Box(
      modifier =
        Modifier
          .align(Alignment.TopEnd)
          .offset(x = 96.dp, y = (-120).dp)
          .size(380.dp)
          .background(
            Brush.radialGradient(
              colors = listOf(EchoTheme.palette.backdropGlow.copy(alpha = 0.30f), Color.Transparent)
            )
          )
    )
    Box(
      modifier =
        Modifier
          .align(Alignment.BottomStart)
          .offset(x = (-140).dp, y = 160.dp)
          .size(420.dp)
          .background(
            Brush.radialGradient(
              colors = listOf(EchoTheme.palette.backdropGlow.copy(alpha = 0.12f), Color.Transparent)
            )
          )
    )
    content()
  }
}

// ---------------------------------------------------------------------------------------------
// Glass primitives
// ---------------------------------------------------------------------------------------------

/** Floating translucent dark card. */
@Composable
fun GlassCard(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(24.dp),
  contentPadding: PaddingValues = PaddingValues(16.dp),
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(EchoTheme.palette.glassCardFill)
        .border(1.dp, EchoTheme.palette.glassBorder, shape)
        .padding(contentPadding),
    content = content,
  )
}

/** Pill-shaped periwinkle primary action. */
@Composable
fun AccentPillButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null,
  enabled: Boolean = true,
) {
  val shape = RoundedCornerShape(percent = 50)
  Row(
    modifier =
      modifier
        .clip(shape)
        .background(if (enabled) EchoTheme.palette.accent else EchoTheme.palette.accent.copy(alpha = 0.45f))
        .clickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (leadingIcon != null) {
      Icon(
        imageVector = leadingIcon,
        contentDescription = null,
        tint = EchoTheme.palette.onAccent,
        modifier = Modifier.size(18.dp),
      )
    }
    Text(
      text = text,
      color = EchoTheme.palette.onAccent,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
    )
  }
}

/** Circular dark glass icon button, used for header actions. */
@Composable
fun CircleGlassButton(
  icon: ImageVector,
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = 40.dp,
  tint: Color? = null,
) {
  val iconTint = tint ?: EchoTheme.palette.textPrimary
  Box(
    modifier =
      modifier
        .size(size)
        .clip(CircleShape)
        .background(EchoTheme.palette.glassCardFill)
        .border(1.dp, EchoTheme.palette.glassBorder, CircleShape)
        .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = iconTint,
      modifier = Modifier.size(size * 0.5f),
    )
  }
}

/** Small rounded glass chip, used for hot keywords and search history. */
@Composable
fun GlassChip(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  trailingIcon: ImageVector? = null,
) {
  val shape = RoundedCornerShape(percent = 50)
  Row(
    modifier =
      modifier
        .clip(shape)
        .background(if (selected) EchoTheme.palette.navActivePill else EchoTheme.palette.glassCardFill)
        .border(1.dp, EchoTheme.palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text(
      text = text,
      color = if (selected) EchoTheme.palette.textPrimary else EchoTheme.palette.textSecondary,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 1,
    )
    if (trailingIcon != null) {
      Icon(
        imageVector = trailingIcon,
        contentDescription = null,
        tint = EchoTheme.palette.textTertiary,
        modifier = Modifier.size(14.dp),
      )
    }
  }
}

/** Section title with an optional trailing action. */
@Composable
fun SectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  action: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = title,
      color = EchoTheme.palette.textPrimary,
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
    )
    if (action != null) action()
  }
}

// ---------------------------------------------------------------------------------------------
// Cover image
// ---------------------------------------------------------------------------------------------

/** Rounded album cover with a graceful fallback while loading / when the url is missing. */
@Composable
fun CoverImage(
  url: String,
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(16.dp),
  contentDescription: String? = null,
) {
  SubcomposeAsyncImage(
    model = url.takeIf { it.isNotBlank() },
    contentDescription = contentDescription,
    contentScale = ContentScale.Crop,
    modifier = modifier.clip(shape).background(EchoTheme.palette.glassChip),
    loading = { CoverFallback() },
    error = { CoverFallback() },
  )
}

@Composable
private fun CoverFallback() {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Icon(
      imageVector = Icons.Filled.MusicNote,
      contentDescription = null,
      tint = EchoTheme.palette.textTertiary,
      modifier = Modifier.size(22.dp),
    )
  }
}

// ---------------------------------------------------------------------------------------------
// State placeholders
// ---------------------------------------------------------------------------------------------

@Composable
fun LoadingState(modifier: Modifier = Modifier, message: String = "加载中…") {
  Column(
    modifier = modifier.fillMaxWidth().padding(vertical = 48.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    CircularProgressIndicator(color = EchoTheme.palette.accent, strokeWidth = 2.5.dp)
    Text(text = message, color = EchoTheme.palette.textSecondary, style = MaterialTheme.typography.bodySmall)
  }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
  Column(
    modifier = modifier.fillMaxWidth().padding(vertical = 40.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Icon(
      imageVector = Icons.Filled.ErrorOutline,
      contentDescription = null,
      tint = EchoTheme.palette.textTertiary,
      modifier = Modifier.size(34.dp),
    )
    Text(text = message, color = EchoTheme.palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
    AccentPillButton(text = "重试", onClick = onRetry, leadingIcon = Icons.Filled.Refresh)
  }
}

@Composable
fun EmptyState(
  message: String,
  modifier: Modifier = Modifier,
  icon: ImageVector = Icons.Filled.MusicNote,
) {
  Column(
    modifier = modifier.fillMaxWidth().padding(vertical = 40.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = EchoTheme.palette.textTertiary,
      modifier = Modifier.size(32.dp),
    )
    Text(text = message, color = EchoTheme.palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
  }
}

// ---------------------------------------------------------------------------------------------
// Song row
// ---------------------------------------------------------------------------------------------

/**
 * Dark card song row: 52.dp rounded cover, title, artist, favorite heart toggle and an
 * add-to-playlist trigger.
 */
@Composable
fun SongRowItem(
  song: Song,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onAddToPlaylist: () -> Unit,
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  onRemove: (() -> Unit)? = null,
  onArtistClick: (() -> Unit)? = null,
) {
  val shape = RoundedCornerShape(20.dp)
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .background(if (highlighted) EchoTheme.palette.navActivePill.copy(alpha = 0.75f) else EchoTheme.palette.glassCardFill)
        .border(1.dp, EchoTheme.palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CoverImage(
      url = song.effectiveCoverUrl(LocalCustomCovers.current),
      modifier = Modifier.size(52.dp),
      shape = RoundedCornerShape(14.dp),
      contentDescription = song.title,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = song.title,
        color = if (highlighted) EchoTheme.palette.accent else EchoTheme.palette.textPrimary,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Row(
        modifier =
          if (onArtistClick != null) {
            Modifier
              .clip(RoundedCornerShape(percent = 50))
              .clickable(onClick = onArtistClick)
          } else {
            Modifier
          },
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = song.artist.ifBlank { "未知歌手" },
          color =
            if (onArtistClick != null) EchoTheme.palette.accent.copy(alpha = 0.9f)
            else EchoTheme.palette.textSecondary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (onArtistClick != null) {
          Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = "查看歌手",
            tint = EchoTheme.palette.textTertiary,
            modifier = Modifier.size(14.dp),
          )
        }
      }
    }
    IconButton(onClick = onToggleFavorite) {
      Icon(
        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        contentDescription = if (isFavorite) "取消喜欢" else "喜欢",
        tint = if (isFavorite) EchoTheme.palette.favoritePink else EchoTheme.palette.textTertiary,
        modifier = Modifier.size(20.dp),
      )
    }
    IconButton(onClick = onAddToPlaylist) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
        contentDescription = "添加到歌单",
        tint = EchoTheme.palette.textSecondary,
        modifier = Modifier.size(22.dp),
      )
    }
    if (onRemove != null) {
      IconButton(onClick = onRemove) {
        Icon(
          imageVector = Icons.Filled.Close,
          contentDescription = "移除",
          tint = EchoTheme.palette.textTertiary,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

// ---------------------------------------------------------------------------------------------
// Mini player
// ---------------------------------------------------------------------------------------------

/** Pill-shaped floating mini player with a glowing periwinkle border. */
@Composable
fun FloatingMiniPlayer(
  playbackState: PlaybackState,
  onClick: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val song = playbackState.currentSong ?: return
  val shape = RoundedCornerShape(32.dp)
  val progress =
    if (playbackState.durationMs > 0L) {
      (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(68.dp)
        .clip(shape)
        .background(EchoTheme.palette.glassCardFill)
        .border(1.2.dp, EchoTheme.palette.miniPlayerBorder.copy(alpha = 0.85f), shape)
        .clickable(onClick = onClick)
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(start = 12.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CoverImage(
        url = song.effectiveCoverUrl(LocalCustomCovers.current),
        modifier = Modifier.size(40.dp),
        shape = CircleShape,
        contentDescription = song.title,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = song.title,
          color = EchoTheme.palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = song.artist.ifBlank { "未知歌手" },
          color = EchoTheme.palette.textSecondary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onTogglePlayPause) {
        if (playbackState.isBuffering) {
          CircularProgressIndicator(
            color = EchoTheme.palette.accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(20.dp),
          )
        } else {
          Icon(
            imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playbackState.isPlaying) "暂停" else "播放",
            tint = EchoTheme.palette.textPrimary,
            modifier = Modifier.size(26.dp),
          )
        }
      }
      IconButton(onClick = onNext) {
        Icon(
          imageVector = Icons.Filled.SkipNext,
          contentDescription = "下一首",
          tint = EchoTheme.palette.textPrimary,
          modifier = Modifier.size(24.dp),
        )
      }
    }

    // Subtle bottom progress bar.
    Box(
      modifier =
        Modifier
          .align(Alignment.BottomStart)
          .fillMaxWidth()
          .height(2.dp)
          .background(Color.White.copy(alpha = 0.08f))
    )
    Box(
      modifier =
        Modifier
          .align(Alignment.BottomStart)
          .fillMaxWidth(progress)
          .height(2.dp)
          .background(EchoTheme.palette.miniPlayerBorder)
    )
  }
}

// ---------------------------------------------------------------------------------------------
// Bottom navigation
// ---------------------------------------------------------------------------------------------

private data class BottomTab(val label: String, val icon: ImageVector)

private val bottomTabs =
  listOf(
    BottomTab("主页", Icons.Filled.Home),
    BottomTab("歌单", Icons.Filled.LibraryMusic),
    BottomTab("设置", Icons.Filled.Settings),
  )

/**
 * Liquid-glass (液态玻璃) floating bottom navigation dock.
 *
 * A translucent glass shell hosts a silky sliding pill that tracks the finger in real time,
 * stretches like liquid while dragging, and reports a continuous page fraction so the underlying
 * pager glides with the finger. Taps and drags both settle with an elastic spring bounce.
 */
@Composable
fun FloatingBottomNavBar(
  selectedIndex: Int,
  onSelectIndex: (Int) -> Unit,
  modifier: Modifier = Modifier,
  pagerProgress: Float = selectedIndex.toFloat(),
  onDragPageFraction: ((Float) -> Unit)? = null,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(34.dp)
  val pillShape = RoundedCornerShape(percent = 50)
  val haptics = LocalHapticFeedback.current
  val density = LocalDensity.current
  val tabCount = bottomTabs.size
  val maxTabPos = (tabCount - 1).toFloat()

  var trackWidthPx by remember { mutableFloatStateOf(0f) }
  var isDragging by remember { mutableStateOf(false) }
  var dragTabPos by remember { mutableFloatStateOf(0f) }
  var dragVelocity by remember { mutableFloatStateOf(0f) }
  var lastHapticTab by remember { mutableStateOf(-1) }

  val tabWidthPx = if (trackWidthPx > 0f) trackWidthPx / tabCount else 0f

  // Continuous tab-index space: follow the finger 1:1 while dragging, and lock directly to the
  // spring-animated pagerProgress when linked to a pager (eliminating double-damping lag).
  val animatedTabPos by
    animateFloatAsState(
      targetValue = pagerProgress.coerceIn(0f, maxTabPos),
      animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
      label = "bottomNavLiquidPill",
    )
  val effectiveTabPos =
    when {
      isDragging -> dragTabPos
      onDragPageFraction != null -> pagerProgress.coerceIn(0f, maxTabPos)
      else -> animatedTabPos
    }

  // Liquid stretch & lift: grabbing swells the glass droplet gently, faster swipes stretch it
  // horizontally, and releasing rebounds with a tactile spring settle.
  val speedFactor = (abs(dragVelocity) / 36f).coerceIn(0f, 1f)
  val pillScaleX by
    animateFloatAsState(
      targetValue = if (isDragging) 1.05f + 0.11f * speedFactor else 1f,
      animationSpec = spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow),
      label = "liquidPillScaleX",
    )
  val pillScaleY by
    animateFloatAsState(
      targetValue = if (isDragging) 1.04f + 0.05f * speedFactor else 1f,
      animationSpec = spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow),
      label = "liquidPillScaleY",
    )

  // Bleed off drag velocity between pointer events so the stretch settles when the finger pauses.
  LaunchedEffect(isDragging) {
    if (!isDragging) {
      dragVelocity = 0f
      return@LaunchedEffect
    }
    while (true) {
      withFrameNanos { }
      dragVelocity *= 0.88f
    }
  }

  // The gesture block is keyed on Unit, so everything it reads must come from updated states.
  val currentEffectiveTabPos by rememberUpdatedState(effectiveTabPos)
  val currentOnSelectIndex by rememberUpdatedState(onSelectIndex)
  val currentOnDragPageFraction by rememberUpdatedState(onDragPageFraction)

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(68.dp)
        .clip(shape)
        .background(palette.glassCardFill.copy(alpha = 0.84f))
        .background(
          Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.10f),
            0.32f to Color.White.copy(alpha = 0.03f),
            1f to Color.Transparent,
          )
        )
        .border(
          width = 1.dp,
          brush =
            Brush.verticalGradient(
              0f to Color.White.copy(alpha = 0.24f),
              1f to Color.White.copy(alpha = 0.06f),
            ),
          shape = shape,
        )
        .padding(horizontal = 8.dp, vertical = 8.dp),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .onSizeChanged { trackWidthPx = it.width.toFloat() }
          .pointerInput(Unit) {
            val gestureTabWidth = size.width / tabCount.toFloat()
            if (gestureTabWidth <= 0f) return@pointerInput
            detectHorizontalDragGestures(
              onDragStart = {
                // Start from the currently displayed position so the pill never jumps.
                isDragging = true
                dragTabPos = currentEffectiveTabPos.coerceIn(0f, maxTabPos)
                dragVelocity = 0f
                lastHapticTab = dragTabPos.roundToInt().coerceIn(0, tabCount - 1)
              },
              onDragEnd = {
                val target = dragTabPos.roundToInt().coerceIn(0, tabCount - 1)
                isDragging = false
                dragVelocity = 0f
                currentOnSelectIndex(target)
              },
              onDragCancel = {
                val target = dragTabPos.roundToInt().coerceIn(0, tabCount - 1)
                isDragging = false
                dragVelocity = 0f
                currentOnSelectIndex(target)
              },
              onHorizontalDrag = { change, dragAmount ->
                change.consume()
                val next = (dragTabPos + dragAmount / gestureTabWidth).coerceIn(0f, maxTabPos)
                dragVelocity = dragVelocity * 0.70f + dragAmount * 0.30f
                dragTabPos = next
                // Let the pager glide with the finger in real time.
                currentOnDragPageFraction?.invoke(next)
                val hovered = next.roundToInt().coerceIn(0, tabCount - 1)
                if (hovered != lastHapticTab) {
                  lastHapticTab = hovered
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
              },
            )
          },
    ) {
      if (tabWidthPx > 0f) {
        val glowRadiusPx = with(density) { 96.dp.toPx() }
        Box(
          modifier =
            Modifier
              .offset { IntOffset((effectiveTabPos * tabWidthPx).roundToInt(), 0) }
              .width(with(density) { tabWidthPx.toDp() })
              .fillMaxHeight()
              .graphicsLayer {
                scaleX = pillScaleX
                scaleY = pillScaleY
              }
              .clip(pillShape),
        ) {
          // Ambient accent glow behind the glass body.
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(
                  Brush.radialGradient(
                    colors = listOf(palette.accent.copy(alpha = 0.30f), Color.Transparent),
                    radius = glowRadiusPx,
                  )
                )
          )
          // Translucent tinted glass body.
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (isDragging) 0.24f else 0.16f),
                    0.16f to palette.accent.copy(alpha = 0.30f),
                    0.5f to palette.navActivePill.copy(alpha = 0.85f),
                    1f to palette.accent.copy(alpha = 0.16f),
                  )
                )
          )
          // Top liquid specular reflection strip.
          Box(
            modifier =
              Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.80f)
                .height(15.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(
                  Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (isDragging) 0.42f else 0.30f),
                    1f to Color.Transparent,
                  )
                )
          )
          // Crisp luminous glass rim.
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .border(
                  width = 1.2.dp,
                  brush =
                    Brush.verticalGradient(
                      0f to Color.White.copy(alpha = 0.48f),
                      1f to palette.accent.copy(alpha = 0.28f),
                    ),
                  shape = pillShape,
                )
          )
        }
      }

      Row(modifier = Modifier.fillMaxSize()) {
        bottomTabs.forEachIndexed { index, tab ->
          // Continuous refraction: the closer the pill, the brighter and larger the tab content.
          val proximity = (1f - abs(effectiveTabPos - index)).coerceIn(0f, 1f)
          val iconTint = lerp(palette.textTertiary, palette.accent, proximity)
          val labelColor = lerp(palette.textTertiary, palette.textPrimary, proximity)
          val lensScale = 1f + 0.08f * proximity
          Column(
            modifier =
              Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(pillShape)
                .clickable { currentOnSelectIndex(index) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Icon(
              imageVector = tab.icon,
              contentDescription = tab.label,
              tint = iconTint,
              modifier =
                Modifier
                  .size(22.dp)
                  .graphicsLayer {
                    scaleX = lensScale
                    scaleY = lensScale
                  },
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = tab.label,
              color = labelColor,
              style = MaterialTheme.typography.labelSmall,
              fontSize = 11.sp,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}

// ---------------------------------------------------------------------------------------------
// Bottom sheets
// ---------------------------------------------------------------------------------------------

/** Dark sheet that adds [song] to one of the user's playlists (or a freshly created one). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
  song: Song?,
  playlists: List<UserPlaylist>,
  onDismiss: () -> Unit,
  onSelectPlaylist: (UserPlaylist) -> Unit,
  onCreatePlaylist: (String) -> Unit,
) {
  if (song == null) return
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var newName by remember { mutableStateOf("") }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = EchoTheme.palette.glassCard,
    contentColor = EchoTheme.palette.textPrimary,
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
      Text(
        text = "添加到歌单",
        color = EchoTheme.palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = song.title,
        color = EchoTheme.palette.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(16.dp))

      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(percent = 50))
            .background(EchoTheme.palette.glassChip)
            .border(1.dp, EchoTheme.palette.glassBorder, RoundedCornerShape(percent = 50))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BasicTextField(
          value = newName,
          onValueChange = { newName = it },
          singleLine = true,
          textStyle = LocalTextStyle.current.copy(color = EchoTheme.palette.textPrimary, fontSize = 14.sp),
          modifier = Modifier.weight(1f),
          decorationBox = { inner ->
            if (newName.isEmpty()) {
              Text("新建歌单名称", color = EchoTheme.palette.textTertiary, style = MaterialTheme.typography.bodyMedium)
            }
            inner()
          },
        )
        IconButton(
          onClick = {
            val name = newName.trim()
            if (name.isNotEmpty()) {
              onCreatePlaylist(name)
              newName = ""
            }
          }
        ) {
          Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "新建歌单",
            tint = EchoTheme.palette.accent,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      if (playlists.isEmpty()) {
        EmptyState(message = "还没有歌单，先新建一个吧")
      } else {
        LazyColumn(
          modifier = Modifier.heightIn(max = 360.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(bottom = 28.dp),
        ) {
          items(playlists, key = { it.id }) { playlist ->
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(18.dp))
                  .background(EchoTheme.palette.glassChip)
                  .clickable { onSelectPlaylist(playlist) }
                  .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CoverImage(
                url = playlist.coverUrl.ifBlank { playlist.songs.firstOrNull()?.coverUrl.orEmpty() },
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(12.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = playlist.name,
                  color = EchoTheme.palette.textPrimary,
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${playlist.songs.size} 首 · ${playlist.sourceLabel}",
                  color = EchoTheme.palette.textTertiary,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 1,
                )
              }
              Icon(
                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                contentDescription = null,
                tint = EchoTheme.palette.accent,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}

/** Dark sheet listing the current play queue. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayQueueSheet(
  visible: Boolean,
  queue: List<Song>,
  currentIndex: Int,
  onDismiss: () -> Unit,
  onPlayIndex: (Int) -> Unit,
  onRemoveIndex: (Int) -> Unit,
) {
  if (!visible) return
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = EchoTheme.palette.glassCard,
    contentColor = EchoTheme.palette.textPrimary,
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
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
            contentDescription = null,
            tint = EchoTheme.palette.accent,
            modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "播放队列",
            color = EchoTheme.palette.textPrimary,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
        Text(
          text = "${queue.size} 首",
          color = EchoTheme.palette.textTertiary,
          style = MaterialTheme.typography.bodySmall,
        )
      }
      Spacer(modifier = Modifier.height(12.dp))
      HorizontalDivider(color = EchoTheme.palette.glassBorder)
      Spacer(modifier = Modifier.height(8.dp))

      if (queue.isEmpty()) {
        EmptyState(message = "队列是空的，去挑几首歌吧")
      } else {
        LazyColumn(
          modifier = Modifier.heightIn(max = 420.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
          contentPadding = PaddingValues(bottom = 28.dp),
        ) {
          itemsIndexed(queue, key = { index, song -> "$index:${song.source}:${song.id}" }) {
              index,
              song ->
            val active = index == currentIndex
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(16.dp))
                  .background(if (active) EchoTheme.palette.navActivePill else Color.Transparent)
                  .clickable { onPlayIndex(index) }
                  .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CoverImage(
                url = song.coverUrl,
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(10.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = song.title,
                  color = if (active) EchoTheme.palette.accent else EchoTheme.palette.textPrimary,
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = song.artist.ifBlank { "未知歌手" },
                  color = EchoTheme.palette.textSecondary,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              IconButton(onClick = { onRemoveIndex(index) }) {
                Icon(
                  imageVector = Icons.Filled.Delete,
                  contentDescription = "从队列移除",
                  tint = EchoTheme.palette.textTertiary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

/** Shared seek slider used by the full-screen player. */
@Composable
fun PlaybackSlider(
  positionMs: Long,
  durationMs: Long,
  songId: String,
  onSeek: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  // Drag state is keyed on [songId]: when the track auto-advances mid-drag the stale drag is
  // dropped, so the thumb snaps back to the real playback position of the new song.
  var dragging by remember(songId) { mutableStateOf(false) }
  var dragValue by remember(songId) { mutableFloatStateOf(0f) }
  // Song that owned the gesture when it started; a release after an auto-advance must not seek
  // the newly started song. Cleared when the gesture finishes.
  var gestureSongId by remember { mutableStateOf<String?>(null) }
  val safeDuration = durationMs.coerceAtLeast(1L)
  val value = if (dragging) dragValue else positionMs.toFloat().coerceIn(0f, safeDuration.toFloat())

  Slider(
    value = value,
    onValueChange = {
      if (gestureSongId == null) gestureSongId = songId
      if (gestureSongId == songId) {
        dragging = true
        dragValue = it
      }
    },
    onValueChangeFinished = {
      val origin = gestureSongId
      gestureSongId = null
      dragging = false
      if (origin != null && origin == songId) {
        onSeek(dragValue.toLong().coerceIn(0L, safeDuration))
      }
    },
    valueRange = 0f..safeDuration.toFloat(),
    colors =
      SliderDefaults.colors(
        thumbColor = EchoTheme.palette.accent,
        activeTrackColor = EchoTheme.palette.accent,
        inactiveTrackColor = Color.White.copy(alpha = 0.16f),
      ),
    modifier = modifier,
  )
}

// ---------------------------------------------------------------------------------------------
// Album cover import sheet
// ---------------------------------------------------------------------------------------------

/**
 * Bottom sheet that replaces the cover of [song] (and optionally every song of the same album)
 * with a locally picked image or a network image link, or restores the default artwork.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportCoverSheet(
  song: Song?,
  currentCoverUrl: String,
  hasCustomCover: Boolean,
  onDismiss: () -> Unit,
  onImportLocal: (Uri, Boolean) -> Unit,
  onApplyUrl: (String, Boolean) -> Unit,
  onResetCover: (Boolean) -> Unit,
) {
  if (song == null) return
  val palette = EchoTheme.palette
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var urlText by remember(song.id, song.source) { mutableStateOf("") }
  var applyToAlbum by remember(song.id, song.source) { mutableStateOf(false) }
  val canApplyToAlbum = song.album.isNotBlank()

  val picker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        onImportLocal(uri, applyToAlbum && canApplyToAlbum)
        onDismiss()
      }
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
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
      Text(
        text = "引入 / 更换专辑封面",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(14.dp))

      Row(verticalAlignment = Alignment.CenterVertically) {
        CoverImage(
          url = currentCoverUrl,
          modifier = Modifier.size(72.dp),
          shape = RoundedCornerShape(18.dp),
          contentDescription = song.title,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = song.title,
            color = palette.textPrimary,
            style = MaterialTheme.typography.titleSmall,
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
          if (canApplyToAlbum) {
            Text(
              text = "专辑《" + song.album + "》",
              color = palette.textTertiary,
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(18.dp))

      AccentPillButton(
        text = "从本地相册/文件导入",
        onClick = { picker.launch(arrayOf("image/*")) },
        leadingIcon = Icons.Filled.AddPhotoAlternate,
        modifier = Modifier.fillMaxWidth(),
      )

      Spacer(modifier = Modifier.height(14.dp))

      OutlinedTextField(
        value = urlText,
        onValueChange = { urlText = it },
        singleLine = true,
        placeholder = { Text("或输入网络图片链接 (https://...)", color = palette.textTertiary) },
        leadingIcon = {
          Icon(
            imageVector = Icons.Filled.Link,
            contentDescription = null,
            tint = palette.textTertiary,
            modifier = Modifier.size(18.dp),
          )
        },
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.glassBorder,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            cursorColor = palette.accent,
          ),
        modifier = Modifier.fillMaxWidth(),
      )

      Spacer(modifier = Modifier.height(10.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
      ) {
        AccentPillButton(
          text = "应用链接",
          onClick = {
            onApplyUrl(urlText, applyToAlbum && canApplyToAlbum)
            onDismiss()
          },
          leadingIcon = Icons.Filled.Link,
          enabled = urlText.isNotBlank(),
        )
      }

      if (canApplyToAlbum) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "同时应用到同专辑《" + song.album + "》",
            color = palette.textPrimary,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Switch(
            checked = applyToAlbum,
            onCheckedChange = { applyToAlbum = it },
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = palette.accent,
                checkedTrackColor = palette.navActivePill,
                uncheckedThumbColor = palette.textTertiary,
                uncheckedTrackColor = palette.glassChip,
              ),
          )
        }
      }

      if (hasCustomCover) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(percent = 50))
              .border(1.dp, palette.glassBorder, RoundedCornerShape(percent = 50))
              .clickable {
                onResetCover(applyToAlbum && canApplyToAlbum)
                onDismiss()
              }
              .padding(horizontal = 18.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.Restore,
            contentDescription = null,
            tint = palette.textSecondary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = "恢复默认封面",
            color = palette.textPrimary,
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }

      Spacer(modifier = Modifier.height(28.dp))
    }
  }
}

// ---------------------------------------------------------------------------------------------
// Artist picker sheet
// ---------------------------------------------------------------------------------------------

/** Bottom sheet used when a song credits two or more artists and the user taps the artist name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistPickerSheet(
  artists: List<ArtistRef>,
  onDismiss: () -> Unit,
  onSelectArtist: (ArtistRef) -> Unit,
) {
  if (artists.isEmpty()) return
  val palette = EchoTheme.palette
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
      Text(
        text = "选择歌手",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(12.dp))
      artists.forEach { artist ->
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(18.dp))
              .background(palette.glassChip)
              .clickable { onSelectArtist(artist) }
              .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(36.dp).clip(CircleShape).background(palette.navActivePill),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Filled.Person,
              contentDescription = null,
              tint = palette.accent,
              modifier = Modifier.size(20.dp),
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Text(
            text = artist.name,
            color = palette.textPrimary,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = palette.textTertiary,
            modifier = Modifier.size(18.dp),
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
      }
      Spacer(modifier = Modifier.height(20.dp))
    }
  }
}

// ---------------------------------------------------------------------------------------------
// App update dialogs
// ---------------------------------------------------------------------------------------------

/** `12_582_912` -> `"12.0"`, used for the MB readouts below. */
private fun formatMegabytes(bytes: Long): String =
  String.format(Locale.US, "%.1f", bytes.coerceAtLeast(0L) / 1024.0 / 1024.0)

/** Outlined glass pill used for the secondary actions of the update dialogs. */
@Composable
private fun DialogGhostButton(text: String, onClick: () -> Unit) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  Box(
    modifier =
      Modifier
        .clip(shape)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      color = palette.textSecondary,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
    )
  }
}

/**
 * Dark glass dialog driving the whole in-app update flow.
 *
 * It only renders for [UpdateUiState.Available], [UpdateUiState.Downloading] and
 * [UpdateUiState.ReadyToInstall]; every other state is a no-op, so the caller can mount it
 * unconditionally at the root of the navigation graph.
 */
@Composable
fun AppUpdateDialog(
  updateState: UpdateUiState,
  onStartDownload: () -> Unit,
  onCancelDownload: () -> Unit,
  onIgnoreVersion: () -> Unit,
  onDismiss: () -> Unit,
  onNotify: (String) -> Unit,
) {
  val palette = EchoTheme.palette
  val context = LocalContext.current

  when (updateState) {
    is UpdateUiState.Available -> {
      val release = updateState.release
      AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.glassCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "发现新版本 ${release.tagName}",
              color = palette.textPrimary,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            if (release.isPrerelease) {
              val pillShape = RoundedCornerShape(percent = 50)
              Text(
                text = "测试版",
                color = palette.accent,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                modifier =
                  Modifier
                    .clip(pillShape)
                    .background(palette.navActivePill)
                    .border(1.dp, palette.accent.copy(alpha = 0.55f), pillShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "当前版本 v${updateState.currentVersion}",
              color = palette.textSecondary,
              style = MaterialTheme.typography.bodyMedium,
            )
            if (release.apkSizeBytes > 0L) {
              Text(
                text = "安装包大小：${formatMegabytes(release.apkSizeBytes)} MB",
                color = palette.textSecondary,
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            Text(
              text = release.releaseNotes.ifBlank { "包含新功能与稳定性优化" },
              color = palette.textSecondary,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
            )
          }
        },
        confirmButton = {
          if (release.apkDownloadUrl.isNotBlank()) {
            AccentPillButton(text = "立即更新", onClick = onStartDownload)
          } else {
            AccentPillButton(
              text = "前往 GitHub 下载",
              onClick = {
                runCatching {
                  context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                }
                onDismiss()
              },
            )
          }
        },
        dismissButton = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            DialogGhostButton(text = "忽略此版本", onClick = onIgnoreVersion)
            DialogGhostButton(text = "稍后再说", onClick = onDismiss)
          }
        },
      )
    }

    is UpdateUiState.Downloading -> {
      val release = updateState.release
      val downloaded = updateState.downloadedBytes
      val total = updateState.totalBytes
      AlertDialog(
        // A download in flight must not be dismissed by tapping outside the dialog.
        onDismissRequest = {},
        containerColor = palette.glassCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
          Text(
            text = "正在下载 ${release.tagName}",
            color = palette.textPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (total > 0L) {
              LinearProgressIndicator(
                progress = { (downloaded.toFloat() / total).coerceIn(0f, 1f) },
                color = palette.accent,
                trackColor = palette.glassChip,
                modifier = Modifier.fillMaxWidth(),
              )
            } else {
              LinearProgressIndicator(
                color = palette.accent,
                trackColor = palette.glassChip,
                modifier = Modifier.fillMaxWidth(),
              )
            }
            Text(
              text =
                if (total > 0L) {
                  "${formatMegabytes(downloaded)} MB / ${formatMegabytes(total)} MB"
                } else {
                  "${formatMegabytes(downloaded)} MB"
                },
              color = palette.textSecondary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        },
        confirmButton = {},
        dismissButton = {
          DialogGhostButton(text = "取消下载", onClick = onCancelDownload)
        },
      )
    }

    is UpdateUiState.ReadyToInstall -> {
      val release = updateState.release
      AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.glassCard,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
          Text(
            text = "下载完成 ${release.tagName}",
            color = palette.textPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
        },
        text = {
          Text(
            text = "安装包已就绪，点击下方按钮覆盖安装（歌单与配置将保留）",
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium,
          )
        },
        confirmButton = {
          AccentPillButton(
            text = "立即安装",
            onClick = {
              if (!AppUpdateInstaller.canInstallPackages(context)) {
                runCatching {
                  context.startActivity(AppUpdateInstaller.createUnknownSourcesSettingsIntent(context))
                }
                onNotify("请先允许安装未知来源应用，返回后再点立即安装")
              } else if (!AppUpdateInstaller.launchApkInstall(context, File(updateState.apkPath))) {
                onNotify("无法唤起系统安装器，请检查安装包")
              }
            },
          )
        },
        dismissButton = {
          DialogGhostButton(text = "稍后", onClick = onDismiss)
        },
      )
    }

    else -> Unit
  }
}

/** Dark glass dialog editing the GitHub repository and the optional download mirror prefix. */
@Composable
fun UpdateRepoConfigDialog(
  currentRepo: String,
  currentMirrorPrefix: String,
  onDismiss: () -> Unit,
  onSave: (repo: String, mirrorPrefix: String) -> Unit,
) {
  val palette = EchoTheme.palette
  var repoText by remember(currentRepo) { mutableStateOf(currentRepo) }
  var mirrorText by remember(currentMirrorPrefix) { mutableStateOf(currentMirrorPrefix) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.glassCard,
    titleContentColor = palette.textPrimary,
    textContentColor = palette.textSecondary,
    title = {
      Text(
        text = "GitHub 更新源设置",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "GitHub 仓库（owner/repo）",
          color = palette.textSecondary,
          style = MaterialTheme.typography.labelMedium,
        )
        OutlinedTextField(
          value = repoText,
          onValueChange = { repoText = it },
          singleLine = true,
          placeholder = {
            Text(text = "jackeylove0721/KongchanYuxiang", color = palette.textTertiary)
          },
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = palette.accent,
              unfocusedBorderColor = palette.glassBorder,
              focusedTextColor = palette.textPrimary,
              unfocusedTextColor = palette.textPrimary,
              cursorColor = palette.accent,
            ),
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          text = "下载加速镜像前缀（可选）",
          color = palette.textSecondary,
          style = MaterialTheme.typography.labelMedium,
        )
        OutlinedTextField(
          value = mirrorText,
          onValueChange = { mirrorText = it },
          singleLine = true,
          placeholder = {
            Text(text = "留空直连，或填 https://gh-proxy.com/", color = palette.textTertiary)
          },
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = palette.accent,
              unfocusedBorderColor = palette.glassBorder,
              focusedTextColor = palette.textPrimary,
              unfocusedTextColor = palette.textPrimary,
              cursorColor = palette.accent,
            ),
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          GlassChip(
            text = "填入常用加速 (gh-proxy)",
            onClick = { mirrorText = "https://gh-proxy.com/" },
          )
          GlassChip(text = "清空镜像", onClick = { mirrorText = "" })
        }
      }
    },
    confirmButton = {
      AccentPillButton(text = "保存", onClick = { onSave(repoText, mirrorText) })
    },
    dismissButton = {
      DialogGhostButton(text = "取消", onClick = onDismiss)
    },
  )
}
