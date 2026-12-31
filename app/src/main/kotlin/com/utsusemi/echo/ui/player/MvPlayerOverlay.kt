package com.utsusemi.echo.ui.player

import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.utsusemi.echo.model.SongMvInfo
import com.utsusemi.echo.ui.components.formatDuration
import kotlinx.coroutines.delay

/** How often the MV position / duration labels are refreshed while the video is playing. */
private const val MV_POSITION_POLL_MS = 250L

/**
 * Full-screen in-app MV player. Renders nothing while [mv] is null, so the caller can keep it
 * mounted at the root of the app and drive it with a nullable [SongMvInfo].
 */
@OptIn(UnstableApi::class)
@Composable
fun MvPlayerOverlay(mv: SongMvInfo?, onDismiss: () -> Unit) {
  if (mv == null) return
  val context = LocalContext.current

  val exoPlayer =
    remember(mv.videoUrl) {
      ExoPlayer.Builder(context).build().apply {
        setMediaItem(MediaItem.fromUri(mv.videoUrl))
        prepare()
        playWhenReady = true
      }
    }

  var isPlaying by remember { mutableStateOf(true) }
  var isBuffering by remember { mutableStateOf(true) }
  var hasError by remember { mutableStateOf(false) }
  var positionMs by remember { mutableStateOf(0L) }
  var durationMs by remember { mutableStateOf(0L) }
  var dragPositionMs by remember { mutableStateOf<Long?>(null) }

  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
          isBuffering = playbackState == Player.STATE_BUFFERING
          val duration = exoPlayer.duration
          if (duration > 0L) durationMs = duration
        }

        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlayerError(error: PlaybackException) {
          hasError = true
        }
      }
    exoPlayer.addListener(listener)
    onDispose {
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  LaunchedEffect(exoPlayer, isPlaying) {
    while (isPlaying) {
      positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
      val duration = exoPlayer.duration
      if (duration > 0L) durationMs = duration
      delay(MV_POSITION_POLL_MS)
    }
  }

  BackHandler { onDismiss() }

  val sliderMax = durationMs.coerceAtLeast(1L)
  val sliderValue = (dragPositionMs ?: positionMs).coerceIn(0L, sliderMax)

  Box(modifier = Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
    Box(
      modifier = Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(16f / 9f),
      contentAlignment = Alignment.Center,
    ) {
      AndroidView(
        factory = { ctx -> TextureView(ctx) },
        update = { exoPlayer.setVideoTextureView(it) },
        modifier = Modifier.fillMaxSize(),
      )

      if (hasError) {
        Text(
          text = "MV 加载失败，请稍后重试",
          color = Color.White,
          style = MaterialTheme.typography.bodyMedium,
        )
      } else if (isBuffering) {
        CircularProgressIndicator(
          color = Color.White,
          strokeWidth = 2.5.dp,
          modifier = Modifier.size(36.dp),
        )
      }
    }

    Row(
      modifier =
        Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onDismiss) {
        Icon(
          imageVector = Icons.Filled.Close,
          contentDescription = "关闭 MV",
          tint = Color.White,
        )
      }
      Spacer(modifier = Modifier.width(4.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = mv.title,
          color = Color.White,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = mv.artist,
          color = Color.White.copy(alpha = 0.72f),
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Row(
      modifier =
        Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = {
          if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
        }
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription = if (isPlaying) "暂停" else "播放",
          tint = Color.White,
        )
      }
      Text(
        text = formatDuration(sliderValue),
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
      )
      Slider(
        value = sliderValue.toFloat(),
        valueRange = 0f..sliderMax.toFloat(),
        onValueChange = { dragPositionMs = it.toLong() },
        onValueChangeFinished = {
          dragPositionMs?.let { exoPlayer.seekTo(it) }
          dragPositionMs = null
        },
        colors =
          SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Color.White,
            inactiveTrackColor = Color.White.copy(alpha = 0.28f),
          ),
        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
      )
      Text(
        text = formatDuration(durationMs),
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
      )
    }
  }
}
