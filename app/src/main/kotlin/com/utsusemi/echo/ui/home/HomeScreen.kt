package com.utsusemi.echo.ui.home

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.unit.sp
import com.utsusemi.echo.model.HomeFeed
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.effectiveCoverUrl
import com.utsusemi.echo.ui.HomeUiState
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.CoverImage
import com.utsusemi.echo.ui.components.ErrorState
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.GlassCard
import com.utsusemi.echo.ui.components.LoadingState
import com.utsusemi.echo.ui.components.LocalCustomCovers
import com.utsusemi.echo.ui.components.SectionHeader
import com.utsusemi.echo.ui.components.SongRowItem
import com.utsusemi.echo.ui.components.favoriteKey
import com.utsusemi.echo.ui.components.formatPlayCount
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** 主页: daily recommendation hero, featured poster row and a playable quick-listen list. */
@Composable
fun HomeScreen(
  uiState: HomeUiState,
  favorites: Set<String>,
  onRefresh: () -> Unit,
  onOpenSearch: () -> Unit,
  onPlayDaily: () -> Unit,
  onPlaySong: (Song, List<Song>) -> Unit,
  onToggleFavorite: (Song) -> Unit,
  onAddToPlaylist: (Song) -> Unit,
  onOpenPlaylist: (OnlinePlaylist) -> Unit,
  modifier: Modifier = Modifier,
  onArtistClick: (Song) -> Unit = {},
) {
  Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
    HomeHeader(onOpenSearch = onOpenSearch, onRefresh = onRefresh)

    when (uiState) {
      HomeUiState.Loading -> LoadingState(modifier = Modifier.fillMaxWidth())
      is HomeUiState.Error ->
        ErrorState(
          message = uiState.message,
          onRetry = onRefresh,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
      is HomeUiState.Success ->
        HomeFeedContent(
          feed = uiState.feed,
          favorites = favorites,
          onPlayDaily = onPlayDaily,
          onPlaySong = onPlaySong,
          onToggleFavorite = onToggleFavorite,
          onAddToPlaylist = onAddToPlaylist,
          onOpenPlaylist = onOpenPlaylist,
          onArtistClick = onArtistClick,
        )
    }
  }
}

@Composable
private fun HomeHeader(onOpenSearch: () -> Unit, onRefresh: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column {
      Text(
        text = "空蝉余响",
        color = EchoTheme.palette.textPrimary,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "Utsusemi Echo",
        color = EchoTheme.palette.textTertiary,
        style = MaterialTheme.typography.labelMedium,
      )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      CircleGlassButton(
        icon = Icons.Filled.Search,
        contentDescription = "搜索",
        onClick = onOpenSearch,
      )
      CircleGlassButton(
        icon = Icons.Filled.Refresh,
        contentDescription = "刷新",
        onClick = onRefresh,
      )
    }
  }
}

@Composable
private fun HomeFeedContent(
  feed: HomeFeed,
  favorites: Set<String>,
  onPlayDaily: () -> Unit,
  onPlaySong: (Song, List<Song>) -> Unit,
  onToggleFavorite: (Song) -> Unit,
  onAddToPlaylist: (Song) -> Unit,
  onOpenPlaylist: (OnlinePlaylist) -> Unit,
  onArtistClick: (Song) -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      DailyRecommendationCard(
        featured = feed.dailyPicks.firstOrNull(),
        secondary = feed.dailyPicks.getOrNull(1),
        onPlay = onPlayDaily,
        onArtistClick = onArtistClick,
      )
    }

    if (feed.featuredPlaylists.isNotEmpty()) {
      item { SectionHeader(title = "今日精选") }
      item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          items(feed.featuredPlaylists, key = { it.id }) { playlist ->
            PosterCard(playlist = playlist, onClick = { onOpenPlaylist(playlist) })
          }
        }
      }
    }

    if (feed.openRadioStations.isNotEmpty()) {
      item { SectionHeader(title = "音乐电台") }
      item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          items(feed.openRadioStations, key = { "${it.source}:${it.id}" }) { station ->
            RadioStationCard(
              station = station,
              onClick = { onPlaySong(station, feed.openRadioStations) },
            )
          }
        }
      }
    }

    if (feed.quickListenSongs.isNotEmpty()) {
      item { SectionHeader(title = "开始收听") }
      items(feed.quickListenSongs, key = { "${it.source}:${it.id}" }) { song ->
        SongRowItem(
          song = song,
          isFavorite = favorites.contains(favoriteKey(song)),
          onClick = { onPlaySong(song, feed.quickListenSongs) },
          onToggleFavorite = { onToggleFavorite(song) },
          onAddToPlaylist = { onAddToPlaylist(song) },
          onArtistClick = { onArtistClick(song) },
        )
      }
    }
  }
}

/**
 * Hero card: badge, featured track, a single periwinkle play pill and stacked dual covers.
 */
@Composable
private fun DailyRecommendationCard(
  featured: Song?,
  secondary: Song?,
  onPlay: () -> Unit,
  onArtistClick: (Song) -> Unit,
) {
  val customCovers = LocalCustomCovers.current
  GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier =
            Modifier
              .clip(RoundedCornerShape(percent = 50))
              .background(Color.White.copy(alpha = 0.08f))
              .padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(text = "✨ 每日推荐", color = EchoTheme.palette.accent, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = featured?.title ?: "今日还没有推荐",
          color = EchoTheme.palette.textPrimary,
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = featured?.artist?.ifBlank { "未知歌手" } ?: "稍后再来看看",
          color = if (featured != null) EchoTheme.palette.accent.copy(alpha = 0.9f) else EchoTheme.palette.textSecondary,
          style = MaterialTheme.typography.bodyMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier =
            if (featured != null) {
              Modifier.clip(RoundedCornerShape(percent = 50)).clickable { onArtistClick(featured) }
            } else {
              Modifier
            },
        )
        Spacer(modifier = Modifier.height(16.dp))
        AccentPillButton(
          text = "播放推荐",
          onClick = onPlay,
          leadingIcon = Icons.Filled.PlayArrow,
          enabled = featured != null,
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      StackedCovers(
        primary = featured?.effectiveCoverUrl(customCovers).orEmpty(),
        secondary = secondary?.effectiveCoverUrl(customCovers).orEmpty(),
      )
    }
  }
}

/** Two overlapping rounded covers, the second tucked behind the first. */
@Composable
private fun StackedCovers(primary: String, secondary: String) {
  Box(modifier = Modifier.size(width = 132.dp, height = 120.dp)) {
    CoverImage(
      url = secondary,
      modifier =
        Modifier
          .align(Alignment.TopEnd)
          .size(84.dp)
          .border(1.dp, EchoTheme.palette.glassBorder, RoundedCornerShape(20.dp)),
      shape = RoundedCornerShape(20.dp),
    )
    CoverImage(
      url = primary,
      modifier =
        Modifier
          .align(Alignment.BottomStart)
          .size(96.dp)
          .border(1.dp, EchoTheme.palette.glassBorder, RoundedCornerShape(24.dp)),
      shape = RoundedCornerShape(24.dp),
    )
  }
}

/** Compact frosted glass card for one curated live radio station. */
@Composable
private fun RadioStationCard(station: Song, onClick: () -> Unit) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(20.dp)
  val coverUrl = station.effectiveCoverUrl(LocalCustomCovers.current)
  Column(
    modifier =
      Modifier
        .width(148.dp)
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(12.dp)
  ) {
    Box(modifier = Modifier.fillMaxWidth().height(96.dp)) {
      if (coverUrl.isNotBlank()) {
        CoverImage(
          url = coverUrl,
          modifier = Modifier.fillMaxSize(),
          shape = RoundedCornerShape(14.dp),
          contentDescription = station.title,
        )
      } else {
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .clip(RoundedCornerShape(14.dp))
              .background(Color.White.copy(alpha = 0.06f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.Radio,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(28.dp),
          )
        }
      }
      Box(
        modifier =
          Modifier
            .align(Alignment.TopStart)
            .padding(8.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
      ) {
        Text(
          text = "直播电台",
          color = palette.accent,
          style = MaterialTheme.typography.labelSmall,
          fontSize = 10.sp,
          maxLines = 1,
        )
      }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = station.title,
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (station.artist.isNotBlank()) {
      Text(
        text = station.artist,
        color = palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** Tall rounded poster card with a full-bleed cover and a bottom scrim. */
@Composable
private fun PosterCard(playlist: OnlinePlaylist, onClick: () -> Unit) {
  val shape = RoundedCornerShape(22.dp)
  Box(
    modifier =
      Modifier
        .size(width = 156.dp, height = 192.dp)
        .clip(shape)
        .border(1.dp, EchoTheme.palette.glassBorder, shape)
        .clickable(onClick = onClick)
  ) {
    CoverImage(url = playlist.coverUrl, modifier = Modifier.fillMaxSize(), shape = shape)
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              0f to Color.Transparent,
              0.45f to Color.Black.copy(alpha = 0.25f),
              1f to Color.Black.copy(alpha = 0.82f),
            )
          )
    )
    Column(
      modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
      Text(
        text = playlist.name,
        color = EchoTheme.palette.textPrimary,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = formatPlayCount(playlist.playCount),
        color = EchoTheme.palette.textSecondary,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 11.sp,
        maxLines = 1,
      )
    }
    Box(
      modifier =
        Modifier
          .align(Alignment.TopEnd)
          .padding(10.dp)
          .size(28.dp)
          .clip(CircleShape)
          .background(Color.Black.copy(alpha = 0.35f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.PlayArrow,
        contentDescription = null,
        tint = EchoTheme.palette.accent,
        modifier = Modifier.size(16.dp),
      )
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun HomeScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      HomeScreen(
        uiState =
          HomeUiState.Success(
            SampleData.feed.copy(openRadioStations = SampleData.songs.take(3))
          ),
        favorites = SampleData.favoriteKeys,
        onRefresh = {},
        onOpenSearch = {},
        onPlayDaily = {},
        onPlaySong = { _, _ -> },
        onToggleFavorite = {},
        onAddToPlaylist = {},
        onOpenPlaylist = {},
        onArtistClick = {},
      )
    }
  }
}
