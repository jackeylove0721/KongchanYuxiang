package com.utsusemi.echo.ui.artist

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.utsusemi.echo.model.ArtistAlbum
import com.utsusemi.echo.model.ArtistProfile
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.ui.ArtistDetailUiState
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.CoverImage
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.components.ErrorState
import com.utsusemi.echo.ui.components.GlassCard
import com.utsusemi.echo.ui.components.LoadingState
import com.utsusemi.echo.ui.components.SongRowItem
import com.utsusemi.echo.ui.components.favoriteKey
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme
import java.util.Calendar

private enum class ArtistTab(val label: String) {
  HOT_SONGS("热门歌曲"),
  ALBUMS("专辑"),
}

/** 四位年份, e.g. `1711929600000` -> `"2024"`; blank when the timestamp is unknown. */
private fun releaseYear(publishTime: Long): String {
  if (publishTime <= 0L) return ""
  val calendar = Calendar.getInstance().apply { timeInMillis = publishTime }
  return calendar.get(Calendar.YEAR).toString()
}

/** Artist home: hero card with bio + hot songs and an album grid. */
@Composable
fun ArtistDetailScreen(
  uiState: ArtistDetailUiState,
  favorites: Set<String>,
  onBack: () -> Unit,
  onPlayAllHotSongs: () -> Unit,
  onPlaySong: (Song) -> Unit,
  onToggleFavorite: (Song) -> Unit,
  onAddToPlaylist: (Song) -> Unit,
  onOpenAlbum: (ArtistAlbum) -> Unit,
  modifier: Modifier = Modifier,
  onArtistClick: (Song) -> Unit = {},
  onRetry: () -> Unit = {},
) {
  val palette = EchoTheme.palette
  var selectedTab by rememberSaveable { mutableStateOf(ArtistTab.HOT_SONGS) }
  val profile = uiState.profile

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
        text = profile?.name?.ifBlank { uiState.artistName } ?: uiState.artistName.ifBlank { "歌手" },
        color = palette.textPrimary,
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
          onRetry = onRetry,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
      profile == null -> EmptyState(message = "暂时找不到这位歌手的信息")
      else ->
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item {
            ArtistHeroCard(
              profile = profile,
              onPlayHotSongs = onPlayAllHotSongs,
            )
          }

          item {
            ArtistTabs(
              selected = selectedTab,
              onSelect = { selectedTab = it },
            )
          }

          if (selectedTab == ArtistTab.HOT_SONGS) {
            if (profile.hotSongs.isEmpty()) {
              item { EmptyState(message = "还没有热门歌曲") }
            } else {
              items(profile.hotSongs, key = { "${it.source}:${it.id}" }) { song ->
                SongRowItem(
                  song = song,
                  isFavorite = favorites.contains(favoriteKey(song)),
                  onClick = { onPlaySong(song) },
                  onToggleFavorite = { onToggleFavorite(song) },
                  onAddToPlaylist = { onAddToPlaylist(song) },
                  onArtistClick = { onArtistClick(song) },
                )
              }
            }
          } else {
            if (profile.albums.isEmpty()) {
              item { EmptyState(message = "还没有专辑") }
            } else {
              items(profile.albums.chunked(2).size) { rowIndex ->
                val row = profile.albums.chunked(2)[rowIndex]
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                  row.forEach { album ->
                    AlbumGridCard(
                      modifier = Modifier.weight(1f),
                      album = album,
                      onClick = { onOpenAlbum(album) },
                    )
                  }
                  if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        }
    }
  }
}

/** Glass hero card: avatar, name, aliases, stats, expandable bio and the play-hot-songs pill. */
@Composable
private fun ArtistHeroCard(profile: ArtistProfile, onPlayHotSongs: () -> Unit) {
  val palette = EchoTheme.palette
  var bioExpanded by remember(profile.id, profile.name) { mutableStateOf(false) }

  GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      CoverImage(
        url = profile.avatarUrl,
        modifier = Modifier.size(84.dp),
        shape = CircleShape,
        contentDescription = profile.name,
      )
      Spacer(modifier = Modifier.width(16.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = profile.name,
          color = palette.textPrimary,
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (profile.alias.isNotEmpty()) {
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = profile.alias.joinToString(" / "),
            color = palette.textTertiary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "${profile.musicCount} 首单曲 · ${profile.albumCount} 张专辑",
          color = palette.textSecondary,
          style = MaterialTheme.typography.labelMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (profile.briefDesc.isNotBlank()) {
      Spacer(modifier = Modifier.height(14.dp))
      Text(
        text = profile.briefDesc,
        color = palette.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        maxLines = if (bioExpanded) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { bioExpanded = !bioExpanded }
            .padding(vertical = 4.dp),
      )
      Text(
        text = if (bioExpanded) "收起简介" else "展开简介",
        color = palette.accent,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.clickable { bioExpanded = !bioExpanded },
      )
    }

    Spacer(modifier = Modifier.height(16.dp))
    AccentPillButton(
      text = "播放热门歌曲",
      onClick = onPlayHotSongs,
      leadingIcon = Icons.Filled.PlayArrow,
      enabled = profile.hotSongs.isNotEmpty(),
    )
  }
}

/** Segmented pill tabs switching between hot songs and albums. */
@Composable
private fun ArtistTabs(selected: ArtistTab, onSelect: (ArtistTab) -> Unit) {
  val palette = EchoTheme.palette
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    ArtistTab.entries.forEach { tab ->
      val active = tab == selected
      val shape = RoundedCornerShape(percent = 50)
      Box(
        modifier =
          Modifier
            .weight(1f)
            .clip(shape)
            .background(if (active) palette.navActivePill else palette.glassCardFill)
            .border(
              1.dp,
              if (active) palette.accent.copy(alpha = 0.5f) else palette.glassBorder,
              shape,
            )
            .clickable { onSelect(tab) }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = tab.label,
          color = if (active) palette.textPrimary else palette.textSecondary,
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
        )
      }
    }
  }
}

/** Album card used by the two-column album grid. */
@Composable
private fun AlbumGridCard(
  album: ArtistAlbum,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  val year = releaseYear(album.publishTime)
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(12.dp)
  ) {
    CoverImage(
      url = album.coverUrl,
      modifier = Modifier.fillMaxWidth().aspectRatio(1f),
      shape = RoundedCornerShape(16.dp),
      contentDescription = album.name,
    )
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = album.name,
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text =
        buildString {
          if (year.isNotBlank()) append(year).append(" · ")
          append(album.trackCount).append(" 首")
        },
      color = palette.textTertiary,
      style = MaterialTheme.typography.labelSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun ArtistDetailScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      ArtistDetailScreen(
        uiState = ArtistDetailUiState(
          artistId = SampleData.artistProfile.id,
          artistName = SampleData.artistProfile.name,
          profile = SampleData.artistProfile,
        ),
        favorites = SampleData.favoriteKeys,
        onBack = {},
        onPlayAllHotSongs = {},
        onPlaySong = {},
        onToggleFavorite = {},
        onAddToPlaylist = {},
        onOpenAlbum = {},
      )
    }
  }
}
