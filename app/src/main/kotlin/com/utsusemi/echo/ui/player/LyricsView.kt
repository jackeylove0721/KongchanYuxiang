package com.utsusemi.echo.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.components.LoadingState
import com.utsusemi.echo.ui.theme.EchoTheme
import kotlinx.coroutines.delay

/** Index of the lyric line that should be highlighted at [positionMs], or -1 before the first line. */
fun activeLyricIndex(lyrics: List<LyricLine>, positionMs: Long): Int {
  if (lyrics.isEmpty()) return -1
  var index = -1
  for (i in lyrics.indices) {
    if (lyrics[i].timeMs <= positionMs) index = i else break
  }
  return index
}

/** How long auto-centering stays suspended after the user lets go of the list. */
private const val USER_SCROLL_COOLDOWN_MS = 2_500L

/** Fallback height of a single lyric row, used before anything has been measured. */
private val FallbackRowHeight = 56.dp

/**
 * Real-time auto-scrolling lyrics. The active line stays vertically centered, is rendered bright
 * white / bold / larger, and any line can be tapped to seek to its timestamp.
 *
 * Centering math: the list is padded by [halfHeight] on both ends so even the very first and very
 * last line can reach the exact vertical center of the viewport. In a Compose `LazyColumn`,
 * `animateScrollToItem(index, scrollOffset)` places the top of `index` at
 * `beforeContentPadding - scrollOffset`, so with `beforeContentPadding = halfHeight` the offset
 * that centers an item of `itemHeight` is `halfHeight - (viewportHeight / 2 - itemHeight / 2)`.
 * Because `halfHeight = maxHeight / 2 - 28.dp`, that simplifies to `itemHeight / 2 - 28.dp`.
 */
@Composable
fun LyricsView(
  lyrics: List<LyricLine>,
  positionMs: Long,
  isLoading: Boolean,
  fontScale: Float,
  showTranslation: Boolean,
  onSeekToLine: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (isLoading && lyrics.isEmpty()) {
    LoadingState(modifier = modifier, message = "正在加载歌词…")
    return
  }
  if (lyrics.isEmpty()) {
    EmptyState(message = "暂无歌词", modifier = modifier)
    return
  }

  val density = LocalDensity.current
  val listState = rememberLazyListState()
  val activeIndex = remember(lyrics, positionMs) { activeLyricIndex(lyrics, positionMs) }

  // While the user drags the list (and for a short cooldown afterwards) auto-centering is paused
  // so the lyrics do not fight the finger.
  val isDragged by listState.interactionSource.collectIsDraggedAsState()
  var cooldownActive by remember { mutableStateOf(false) }
  LaunchedEffect(isDragged) {
    if (isDragged) {
      cooldownActive = true
    } else {
      delay(USER_SCROLL_COOLDOWN_MS)
      cooldownActive = false
    }
  }
  val isUserInteracting = isDragged || cooldownActive

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    // `maxHeight` is infinite when the caller does not constrain the view; fall back to a sane
    // viewport so the padding math stays finite.
    val viewportHeight: Dp = if (maxHeight == Dp.Infinity) 520.dp else maxHeight
    val halfHeight = (viewportHeight / 2).coerceAtLeast(80.dp)
    val viewportHeightPx = with(density) { viewportHeight.roundToPx() }
    val fallbackRowHeightPx = with(density) { FallbackRowHeight.roundToPx() }
    val halfHeightPx = with(density) { halfHeight.roundToPx() }

    LaunchedEffect(activeIndex, lyrics.size, viewportHeightPx, isUserInteracting) {
      if (isUserInteracting || activeIndex < 0 || viewportHeightPx <= 0) return@LaunchedEffect
      val layoutInfo = listState.layoutInfo
      val measured =
        layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }?.size
          ?: layoutInfo.visibleItemsInfo
            .map { it.size }
            .average()
            .takeIf { it > 0.0 && !it.isNaN() }
            ?.toInt()
          ?: fallbackRowHeightPx
      // Item top lands at `halfHeightPx - scrollOffset`; solve for the exact viewport center.
      val scrollOffset = halfHeightPx - (viewportHeightPx / 2 - measured / 2)
      listState.animateScrollToItem(activeIndex, scrollOffset)
    }

    LazyColumn(
      state = listState,
      modifier =
        Modifier
          .fillMaxSize()
          // Soft fade at the top and bottom edges of the viewport.
          .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
          .drawWithContent {
            drawContent()
            drawRect(
              brush =
                Brush.verticalGradient(
                  0f to Color.Transparent,
                  0.14f to Color.Black,
                  0.86f to Color.Black,
                  1f to Color.Transparent,
                ),
              blendMode = BlendMode.DstIn,
            )
          },
      contentPadding =
        PaddingValues(top = halfHeight, bottom = halfHeight, start = 12.dp, end = 12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      itemsIndexed(lyrics, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
        LyricLineRow(
          line = line,
          active = index == activeIndex,
          fontScale = fontScale,
          showTranslation = showTranslation,
          onClick = { onSeekToLine(line.timeMs) },
        )
      }
    }
  }
}

@Composable
private fun LyricLineRow(
  line: LyricLine,
  active: Boolean,
  fontScale: Float,
  showTranslation: Boolean,
  onClick: () -> Unit,
) {
  val textColor by
    animateColorAsState(
      targetValue = if (active) EchoTheme.palette.textPrimary else EchoTheme.palette.textTertiary,
      animationSpec = tween(durationMillis = 260),
      label = "lyricColor",
    )
  val translationColor by
    animateColorAsState(
      targetValue = if (active) EchoTheme.palette.accent else EchoTheme.palette.textTertiary.copy(alpha = 0.8f),
      animationSpec = tween(durationMillis = 260),
      label = "lyricTranslationColor",
    )

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
      text = line.text,
      color = textColor,
      fontSize = (if (active) 21f else 17f).sp * fontScale,
      lineHeight = (if (active) 30f else 25f).sp * fontScale,
      fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
      style = MaterialTheme.typography.bodyLarge,
      textAlign = TextAlign.Center,
    )
    if (showTranslation && !line.translation.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = line.translation,
        color = translationColor,
        fontSize = (if (active) 15f else 13f).sp * fontScale,
        lineHeight = (if (active) 21f else 18f).sp * fontScale,
        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
        textAlign = TextAlign.Center,
      )
    }
  }
}
