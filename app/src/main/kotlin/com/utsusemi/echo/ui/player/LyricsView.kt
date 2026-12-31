package com.utsusemi.echo.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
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

/**
 * Secondary lyric line rendered under the original one on the full-screen lyrics page.
 *
 * The mode always starts at [NONE] for every song; the player only offers the toggle when the
 * current lyrics actually carry a translation and / or a romaji reading.
 */
enum class LyricSubtitleMode {
  NONE,
  TRANSLATION,
  ROMAJI,
}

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
 * Maximum distance the interpolated playback position may run ahead of the last reported
 * [positionMs]. Keeps the karaoke sweep honest when the player stalls or buffers.
 */
private const val MAX_SWEEP_DRIFT_MS = 450L

/** Soft width of the leading edge of the karaoke sweep, so the highlight never looks like a hard bar. */
private val SweepFeather = 26.dp

/**
 * Real-time auto-scrolling lyrics. The active line stays vertically centered, is rendered bright
 * white / bold / larger with a progressive left-to-right karaoke sweep, and any line can be tapped
 * to seek to its timestamp (tapping the active line instead calls [onActiveLineClick]).
 *
 * Centering math: the list is padded by [halfHeight] on both ends so even the very first and very
 * last line can reach the exact vertical center of the viewport. In a Compose LazyColumn,
 * animateScrollToItem(index, scrollOffset) places the top of index at
 * beforeContentPadding - scrollOffset, so with beforeContentPadding = halfHeight the offset
 * that centers an item of itemHeight is halfHeight - (viewportHeight / 2 - itemHeight / 2).
 * Because halfHeight = maxHeight / 2 - 28.dp, that simplifies to itemHeight / 2 - 28.dp.
 */
@Composable
fun LyricsView(
  lyrics: List<LyricLine>,
  positionMs: Long,
  isLoading: Boolean,
  fontScale: Float,
  onSeekToLine: (Long) -> Unit,
  modifier: Modifier = Modifier,
  isPlaying: Boolean = false,
  durationMs: Long = 0L,
  subtitleMode: LyricSubtitleMode = LyricSubtitleMode.NONE,
  onActiveLineClick: () -> Unit = {},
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

  // Smooth 60fps playback position. It is anchored to the authoritative [positionMs] whenever the
  // player reports a new position (or pauses), and advances frame by frame in between so the
  // karaoke sweep glides instead of stepping.
  var displayPositionMs by remember { mutableStateOf(positionMs) }
  val latestDurationMs by rememberUpdatedState(durationMs)
  LaunchedEffect(positionMs, isPlaying) {
    if (!isPlaying || displayPositionMs < positionMs || displayPositionMs - positionMs > MAX_SWEEP_DRIFT_MS) {
      displayPositionMs = positionMs
    }
    if (!isPlaying) return@LaunchedEffect
    var lastFrameNanos = withFrameNanos { it }
    while (true) {
      val nowNanos = withFrameNanos { it }
      val deltaMs = ((nowNanos - lastFrameNanos) / 1_000_000L).coerceAtLeast(0L)
      lastFrameNanos = nowNanos
      val duration = latestDurationMs
      val ceiling =
        minOf(positionMs + MAX_SWEEP_DRIFT_MS, if (duration > 0L) duration else Long.MAX_VALUE)
          .coerceAtLeast(positionMs)
      displayPositionMs = (displayPositionMs + deltaMs).coerceIn(positionMs, ceiling)
    }
  }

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
    // maxHeight is infinite when the caller does not constrain the view; fall back to a sane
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
      // Item top lands at halfHeightPx - scrollOffset; solve for the exact viewport center.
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
      itemsIndexed(lyrics, key = { index, line -> index.toString() + ":" + line.timeMs }) { index, line ->
        val isActive = index == activeIndex
        LyricLineRow(
          line = line,
          active = isActive,
          fontScale = fontScale,
          subtitleText = subtitleTextFor(line, subtitleMode),
          // Only the active row reads the interpolated position, so it is the only row that
          // recomposes on every frame.
          sweepProgress =
            if (isActive) sweepProgressFor(line, lyrics.getOrNull(index + 1), displayPositionMs)
            else 0f,
          onClick = { if (isActive) onActiveLineClick() else onSeekToLine(line.timeMs) },
        )
      }
    }
  }
}

/** Secondary line rendered under [line] for the currently selected [mode], or null when hidden. */
private fun subtitleTextFor(line: LyricLine, mode: LyricSubtitleMode): String? =
  when (mode) {
    LyricSubtitleMode.NONE -> null
    LyricSubtitleMode.TRANSLATION -> line.translation?.takeIf { it.isNotBlank() }
    LyricSubtitleMode.ROMAJI -> line.romaji?.takeIf { it.isNotBlank() }
  }

/**
 * Left-to-right sweep progress in [0f, 1f] for [line] at [positionMs].
 *
 * Word-timed lyrics walk their words and weight every word by its character count, so the
 * highlight follows the exact per-word timestamps. Plain LRC lyrics fall back to the gap between
 * this line and the next one.
 */
private fun sweepProgressFor(line: LyricLine, nextLine: LyricLine?, positionMs: Long): Float {
  val words = line.words
  if (words.isNotEmpty()) {
    val totalChars = words.sumOf { it.text.length.coerceAtLeast(1) }.toFloat()
    if (totalChars <= 0f) return 0f
    var lit = 0f
    for (word in words) {
      val weight = word.text.length.coerceAtLeast(1).toFloat()
      val start = word.startMs
      val end = start + word.durationMs.coerceAtLeast(1L)
      if (positionMs >= end) {
        lit += weight
      } else if (positionMs <= start) {
        break
      } else {
        lit += weight * ((positionMs - start).toFloat() / (end - start).toFloat())
        break
      }
    }
    return (lit / totalChars).coerceIn(0f, 1f)
  }
  val lineStart = line.timeMs
  val nextStart = nextLine?.timeMs
  val lineDuration =
    if (nextStart != null && nextStart > lineStart) (nextStart - lineStart).coerceIn(600L, 12_000L)
    else 4_500L
  return ((positionMs - lineStart).toFloat() / lineDuration.toFloat()).coerceIn(0f, 1f)
}

@Composable
private fun LyricLineRow(
  line: LyricLine,
  active: Boolean,
  fontScale: Float,
  subtitleText: String?,
  sweepProgress: Float,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  val subtitleColor by
    animateColorAsState(
      targetValue = if (active) palette.accent else palette.textTertiary.copy(alpha = 0.8f),
      animationSpec = tween(durationMillis = 260),
      label = "lyricSubtitleColor",
    )

  val fontSize = (if (active) 21f else 17f).sp * fontScale
  val lineHeight = (if (active) 30f else 25f).sp * fontScale
  val fontWeight = if (active) FontWeight.Bold else FontWeight.Normal

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (active) {
      // Two stacked copies of the same text: a dimmed base that starts completely unlit, and a
      // bright copy revealed by a wrap-aware left-to-right mask.
      var layoutResult by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
      Box(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = line.text,
          color = palette.textTertiary.copy(alpha = 0.50f),
          fontSize = fontSize,
          lineHeight = lineHeight,
          fontWeight = fontWeight,
          style = MaterialTheme.typography.bodyLarge,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          text = line.text,
          color = palette.textPrimary,
          fontSize = fontSize,
          lineHeight = lineHeight,
          fontWeight = fontWeight,
          style = MaterialTheme.typography.bodyLarge,
          textAlign = TextAlign.Center,
          onTextLayout = { layoutResult = it },
          modifier =
            Modifier
              .fillMaxWidth()
              .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
              .drawWithContent {
                val layout = layoutResult
                if (layout == null || sweepProgress >= 1f) {
                  drawContent()
                  return@drawWithContent
                }
                if (sweepProgress <= 0f || layout.lineCount <= 0) return@drawWithContent

                val lineCount = layout.lineCount
                val widths = FloatArray(lineCount)
                var totalWidth = 0f
                for (i in 0 until lineCount) {
                  val width = (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
                  widths[i] = width
                  totalWidth += width
                }
                if (totalWidth <= 0f) {
                  drawContent()
                  return@drawWithContent
                }

                val feather = SweepFeather.toPx()
                val targetX = sweepProgress * totalWidth
                var consumed = 0f
                for (i in 0 until lineCount) {
                  val width = widths[i]
                  val left = layout.getLineLeft(i)
                  val top = layout.getLineTop(i)
                  val bottom = layout.getLineBottom(i)
                  val start = consumed
                  val end = consumed + width
                  consumed = end

                  if (targetX >= end) {
                    // Fully swept visual line.
                    clipRect(left = left, top = top, right = left + width, bottom = bottom) {
                      this@drawWithContent.drawContent()
                    }
                  } else if (targetX > start) {
                    // The single partially swept visual line: solid body + feathered leading edge.
                    val litEnd = (left + (targetX - start)).coerceIn(left, left + width)
                    val solidEnd = (litEnd - feather).coerceAtLeast(left)
                    clipRect(left = left, top = top, right = solidEnd, bottom = bottom) {
                      this@drawWithContent.drawContent()
                    }
                    if (litEnd > solidEnd) {
                      drawContext.canvas.saveLayer(Rect(solidEnd, top, litEnd, bottom), Paint())
                      clipRect(left = solidEnd, top = top, right = litEnd, bottom = bottom) {
                        this@drawWithContent.drawContent()
                      }
                      drawRect(
                        brush =
                          Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = solidEnd,
                            endX = litEnd,
                          ),
                        topLeft = Offset(solidEnd, top),
                        size = Size(litEnd - solidEnd, bottom - top),
                        blendMode = BlendMode.DstIn,
                      )
                      drawContext.canvas.restore()
                    }
                    break
                  } else {
                    break
                  }
                }
              },
        )
      }
    } else {
      Text(
        text = line.text,
        color = palette.textTertiary,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    // Secondary line pops downward out from underneath the original lyric line.
    AnimatedVisibility(
      visible = !subtitleText.isNullOrBlank(),
      enter =
        expandVertically(
            expandFrom = Alignment.Top,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
          ) +
          slideInVertically(animationSpec = tween(240)) { -it / 2 } +
          fadeIn(animationSpec = tween(220)),
      exit =
        shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = tween(200)) +
          fadeOut(animationSpec = tween(150)),
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(modifier = Modifier.height(4.dp))
        // Cross-slides when the user switches directly from translation to romaji.
        AnimatedContent(
          targetState = subtitleText.orEmpty(),
          transitionSpec = {
            (fadeIn(animationSpec = tween(220)) +
                slideInVertically(animationSpec = tween(260)) { -it / 3 })
              .togetherWith(
                fadeOut(animationSpec = tween(150)) +
                  slideOutVertically(animationSpec = tween(200)) { it / 3 }
              )
          },
          label = "lyricSubtitle",
        ) { text ->
          Text(
            text = text,
            color = subtitleColor,
            fontSize = (if (active) 15f else 13f).sp * fontScale,
            lineHeight = (if (active) 21f else 18f).sp * fontScale,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }
  }
}
