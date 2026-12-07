package com.utsusemi.echo.ui.playlist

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.ui.PlaylistDetailType
import com.utsusemi.echo.ui.PlaylistDetailUiState
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.CoverImage
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.components.ErrorState
import com.utsusemi.echo.ui.components.LoadingState
import com.utsusemi.echo.ui.components.SongRowItem
import com.utsusemi.echo.ui.components.favoriteKey
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** Unified detail screen for online playlists, charts, favorites, recent plays and user playlists. */
@Composable
fun PlaylistDetailScreen(
  uiState: PlaylistDetailUiState,
  favorites: Set<String>,
  onBack: () -> Unit,
  onPlayAll: () -> Unit,
  onPlaySong: (Song) -> Unit,
  onToggleFavorite: (Song) -> Unit,
  onAddToPlaylist: (Song) -> Unit,
  onCollect: () -> Unit,
  onRemoveSong: (Song) -> Unit,
  isCollected: Boolean = false,
  modifier: Modifier = Modifier,
  onArtistClick: (Song) -> Unit = {},
) {
  val type = uiState.type
  val canRemove =
    type == PlaylistDetailType.FAVORITES ||
      type == PlaylistDetailType.USER_PLAYLIST ||
      type == PlaylistDetailType.QUEUE
  val canCollect = type == PlaylistDetailType.ONLINE

  Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CircleGlassButton(
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = "返回",
        onClick = onBack,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = uiState.title,
        color = EchoTheme.palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    when {
      uiState.isLoading -> LoadingState(modifier = Modifier.fillMaxWidth())
      uiState.error != null ->
        ErrorState(
          message = uiState.error,
          onRetry = onBack,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
      else ->
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item {
            DetailHeader(
              uiState = uiState,
              canCollect = canCollect,
              isCollected = isCollected,
              onPlayAll = onPlayAll,
              onCollect = onCollect,
            )
          }

          if (uiState.songs.isEmpty()) {
            item { EmptyState(message = "这个歌单还没有歌曲") }
          } else {
            itemsIndexed(
              items = uiState.songs,
              key = { index, song -> "${song.source}_${song.id}_$index" },
            ) { _, song ->
              SongRowItem(
                song = song,
                isFavorite = favorites.contains(favoriteKey(song)),
                onClick = { onPlaySong(song) },
                onToggleFavorite = { onToggleFavorite(song) },
                onAddToPlaylist = { onAddToPlaylist(song) },
                onRemove = if (canRemove) ({ onRemoveSong(song) }) else null,
                onArtistClick = { onArtistClick(song) },
              )
            }
          }
        }
    }
  }
}

@Composable
private fun DetailHeader(
  uiState: PlaylistDetailUiState,
  canCollect: Boolean,
  isCollected: Boolean,
  onPlayAll: () -> Unit,
  onCollect: () -> Unit,
) {
  val shape = RoundedCornerShape(24.dp)
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(EchoTheme.palette.glassCardFill)
        .border(1.dp, EchoTheme.palette.glassBorder, shape)
        .padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CoverImage(
      url = uiState.coverUrl.ifBlank { uiState.songs.firstOrNull()?.coverUrl.orEmpty() },
      modifier = Modifier.size(104.dp),
      shape = RoundedCornerShape(20.dp),
      contentDescription = uiState.title,
    )
    Spacer(modifier = Modifier.width(16.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = uiState.title,
        color = EchoTheme.palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "${uiState.songs.size} 首歌曲",
        color = EchoTheme.palette.textSecondary,
        style = MaterialTheme.typography.bodySmall,
      )
      Spacer(modifier = Modifier.height(12.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AccentPillButton(
          text = "播放全部",
          onClick = onPlayAll,
          leadingIcon = Icons.Filled.PlayArrow,
          enabled = uiState.songs.isNotEmpty(),
        )
        if (canCollect) {
          Row(
            modifier =
              Modifier
                .clip(RoundedCornerShape(percent = 50))
                .border(1.dp, EchoTheme.palette.glassBorder, RoundedCornerShape(percent = 50))
                .clickable(enabled = !isCollected, onClick = onCollect)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector =
                if (isCollected) Icons.Filled.Check else Icons.AutoMirrored.Filled.PlaylistAdd,
              contentDescription = null,
              tint = if (isCollected) EchoTheme.palette.textTertiary else EchoTheme.palette.accent,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = if (isCollected) "已收藏" else "收藏歌单",
              color = if (isCollected) EchoTheme.palette.textTertiary else EchoTheme.palette.textPrimary,
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
  Spacer(modifier = Modifier.height(2.dp))
  Text(
    text = "共 ${uiState.songs.size} 首",
    color = EchoTheme.palette.textTertiary,
    style = MaterialTheme.typography.labelMedium,
    modifier = Modifier.padding(top = 4.dp),
  )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun PlaylistDetailScreenPreview() {
  KongchanYuxiangTheme {
    PlaylistDetailScreen(
      uiState =
        PlaylistDetailUiState(
          type = PlaylistDetailType.ONLINE,
          id = "3778678",
          title = "热歌榜",
          coverUrl = SampleData.onlinePlaylists.first().coverUrl,
          songs = SampleData.songs,
        ),
      favorites = SampleData.favoriteKeys,
      onBack = {},
      onPlayAll = {},
      onPlaySong = {},
      onToggleFavorite = {},
      onAddToPlaylist = {},
      onCollect = {},
      onRemoveSong = {},
      onArtistClick = {},
    )
  }
}
