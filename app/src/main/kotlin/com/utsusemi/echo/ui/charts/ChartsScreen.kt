package com.utsusemi.echo.ui.charts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.CoverImage
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.components.ErrorState
import com.utsusemi.echo.ui.components.LoadingState
import com.utsusemi.echo.ui.components.formatPlayCount
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** 排行榜: two-column grid of official toplists. */
@Composable
fun ChartsScreen(
  toplists: List<OnlinePlaylist>,
  isLoading: Boolean,
  error: String?,
  onRefresh: () -> Unit,
  onOpenChart: (OnlinePlaylist) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column {
        Text(
          text = "排行榜",
          color = EchoTheme.palette.textPrimary,
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "官方榜单 · 实时热度",
          color = EchoTheme.palette.textTertiary,
          style = MaterialTheme.typography.labelMedium,
        )
      }
      CircleGlassButton(
        icon = Icons.Filled.Refresh,
        contentDescription = "刷新榜单",
        onClick = onRefresh,
      )
    }

    when {
      isLoading && toplists.isEmpty() -> LoadingState(modifier = Modifier.fillMaxWidth())
      error != null && toplists.isEmpty() ->
        ErrorState(
          message = error,
          onRetry = onRefresh,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
      toplists.isEmpty() -> EmptyState(message = "暂无榜单")
      else ->
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          val rows = toplists.chunked(2)
          items(rows.size) { index ->
            val row = rows[index]
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              row.forEach { chart ->
                ChartCard(
                  modifier = Modifier.weight(1f),
                  chart = chart,
                  onClick = { onOpenChart(chart) },
                )
              }
              if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
          }
        }
    }
  }
}

@Composable
private fun ChartCard(
  modifier: Modifier = Modifier,
  chart: OnlinePlaylist,
  onClick: () -> Unit,
) {
  val shape = RoundedCornerShape(22.dp)
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(EchoTheme.palette.glassCardFill)
        .border(1.dp, EchoTheme.palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(12.dp)
  ) {
    Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
      CoverImage(
        url = chart.coverUrl,
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(16.dp),
        contentDescription = chart.name,
      )
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(
              Brush.verticalGradient(
                0f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.6f),
              )
            )
      )
      Row(
        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Filled.PlayArrow,
          contentDescription = null,
          tint = EchoTheme.palette.accent,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.size(4.dp))
        Text(
          text = formatPlayCount(chart.playCount),
          color = EchoTheme.palette.textPrimary,
          style = MaterialTheme.typography.labelSmall,
        )
      }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = chart.name,
      color = EchoTheme.palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = chart.updateFrequency.ifBlank { "定期更新" },
      color = EchoTheme.palette.textSecondary,
      style = MaterialTheme.typography.labelSmall,
      maxLines = 1,
    )
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun ChartsScreenPreview() {
  KongchanYuxiangTheme {
    ChartsScreen(
      toplists = SampleData.onlinePlaylists,
      isLoading = false,
      error = null,
      onRefresh = {},
      onOpenChart = {},
    )
  }
}
