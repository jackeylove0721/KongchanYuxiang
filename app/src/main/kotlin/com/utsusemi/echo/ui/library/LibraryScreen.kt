package com.utsusemi.echo.ui.library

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.UserPlaylist
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.CoverImage
import com.utsusemi.echo.ui.components.SectionHeader
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** 歌单: shortcuts, NetEase account playlists, then a two-column grid of local playlists. */
@Composable
fun LibraryScreen(
  favorites: List<Song>,
  recent: List<Song>,
  queue: List<Song>,
  playlists: List<UserPlaylist>,
  neteaseAccount: NetEaseAccount = NetEaseAccount(),
  neteasePlaylists: List<OnlinePlaylist> = emptyList(),
  onOpenFavorites: () -> Unit,
  onOpenRecent: () -> Unit,
  onOpenQueue: () -> Unit,
  onOpenPlaylist: (UserPlaylist) -> Unit,
  onCreatePlaylist: (String) -> Unit,
  onDeletePlaylist: (UserPlaylist) -> Unit,
  onOpenNetEasePlaylist: (OnlinePlaylist) -> Unit = {},
  onRefreshNetEasePlaylists: () -> Unit = {},
  onStartHeartbeat: () -> Unit = {},
  isHeartbeatLoading: Boolean = false,
  localMusicCount: Int = 0,
  onOpenLocalMusic: () -> Unit = {},
  connectedDeviceCount: Int = 0,
  isRemoteControlling: Boolean = false,
  onOpenConnect: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  var showCreateDialog by remember { mutableStateOf(false) }
  val showNetEaseSection = neteaseAccount.isLoggedIn && neteasePlaylists.isNotEmpty()

  Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column {
        Text(
          text = "歌单",
          color = palette.textPrimary,
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = playlists.size.toString() + " 个歌单",
          color = palette.textTertiary,
          style = MaterialTheme.typography.labelMedium,
        )
      }
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // LAN device button sits immediately left of the "+" button, same 40.dp glass circle.
        Box {
          CircleGlassButton(
            icon = Icons.Filled.Devices,
            contentDescription = "局域网设备互联",
            onClick = onOpenConnect,
            tint = if (isRemoteControlling) palette.statusOk else palette.accent,
          )
          if (isRemoteControlling || connectedDeviceCount > 0) {
            Box(
              modifier =
                Modifier
                  .align(Alignment.TopEnd)
                  .offset(x = (-1).dp, y = 1.dp)
                  .size(8.dp)
                  .clip(RoundedCornerShape(percent = 50))
                  .background(palette.statusOk)
            )
          }
        }
        CircleGlassButton(
          icon = Icons.Filled.Add,
          contentDescription = "新建歌单",
          onClick = { showCreateDialog = true },
          tint = palette.accent,
        )
      }
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          ShortcutCard(
            modifier = Modifier.weight(1f),
            title = "最近播放",
            count = recent.size,
            coverUrl = recent.firstOrNull()?.coverUrl.orEmpty(),
            icon = Icons.Filled.History,
            onClick = onOpenRecent,
          )
          ShortcutCard(
            modifier = Modifier.weight(1f),
            title = "我喜欢的",
            count = favorites.size,
            coverUrl = favorites.firstOrNull()?.coverUrl.orEmpty(),
            icon = Icons.Filled.Favorite,
            iconTint = palette.favoritePink,
            onClick = onOpenFavorites,
          )
          ShortcutCard(
            modifier = Modifier.weight(1f),
            title = "播放队列",
            count = queue.size,
            coverUrl = queue.firstOrNull()?.coverUrl.orEmpty(),
            icon = Icons.AutoMirrored.Filled.QueueMusic,
            onClick = onOpenQueue,
          )
        }
      }

      item {
        HeartbeatBannerCard(onClick = onStartHeartbeat, isLoading = isHeartbeatLoading)
      }

      if (showNetEaseSection) {
        item {
          SectionHeader(
            title = "网易云音乐歌单",
            action = {
              IconButton(onClick = onRefreshNetEasePlaylists) {
                Icon(
                  imageVector = Icons.Filled.Refresh,
                  contentDescription = "刷新网易云歌单",
                  tint = palette.accent,
                  modifier = Modifier.size(20.dp),
                )
              }
            },
          )
        }

        items(neteasePlaylists.chunked(2).size) { rowIndex ->
          val row = neteasePlaylists.chunked(2)[rowIndex]
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { playlist ->
              NetEasePlaylistCard(
                modifier = Modifier.weight(1f),
                playlist = playlist,
                onClick = { onOpenNetEasePlaylist(playlist) },
              )
            }
            if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
          }
        }
      }

      item { SectionHeader(title = "我的歌单") }

      // 「本地音乐」 is pinned as the first card, so this section never renders an empty state.
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          LocalMusicGridCard(
            modifier = Modifier.weight(1f),
            count = localMusicCount,
            onClick = onOpenLocalMusic,
          )
          val firstPlaylist = playlists.firstOrNull()
          if (firstPlaylist != null) {
            PlaylistGridCard(
              modifier = Modifier.weight(1f),
              playlist = firstPlaylist,
              onClick = { onOpenPlaylist(firstPlaylist) },
              onDelete = { onDeletePlaylist(firstPlaylist) },
            )
          } else {
            Spacer(modifier = Modifier.weight(1f))
          }
        }
      }

      val restPlaylists = playlists.drop(1)
      if (restPlaylists.isNotEmpty()) {
        items(restPlaylists.chunked(2).size) { rowIndex ->
          val row = restPlaylists.chunked(2)[rowIndex]
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { playlist ->
              PlaylistGridCard(
                modifier = Modifier.weight(1f),
                playlist = playlist,
                onClick = { onOpenPlaylist(playlist) },
                onDelete = { onDeletePlaylist(playlist) },
              )
            }
            if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    CreatePlaylistDialog(
      onDismiss = { showCreateDialog = false },
      onConfirm = { name ->
        onCreatePlaylist(name)
        showCreateDialog = false
      },
    )
  }
}

/** Prominent banner that seeds NetEase Heartbeat Mode from the user's liked songs. */
@Composable
private fun HeartbeatBannerCard(onClick: () -> Unit, isLoading: Boolean) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.favoritePink.copy(alpha = 0.45f), shape)
        .clickable(enabled = !isLoading, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier
          .size(44.dp)
          .clip(RoundedCornerShape(percent = 50))
          .background(palette.favoritePink.copy(alpha = 0.16f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.Favorite,
        contentDescription = null,
        tint = palette.favoritePink,
        modifier = Modifier.size(22.dp),
      )
    }
    Spacer(modifier = Modifier.width(14.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = "心动模式",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "智能推荐同风格相似歌曲",
        color = palette.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.width(10.dp))
    if (isLoading) {
      CircularProgressIndicator(
        color = palette.favoritePink,
        strokeWidth = 2.dp,
        modifier = Modifier.size(22.dp),
      )
    } else {
      Icon(
        imageVector = Icons.Filled.AutoAwesome,
        contentDescription = "启动心动模式",
        tint = palette.favoritePink,
        modifier = Modifier.size(22.dp),
      )
    }
  }
}

@Composable
private fun ShortcutCard(
  modifier: Modifier = Modifier,
  title: String,
  count: Int,
  coverUrl: String,
  icon: ImageVector,
  onClick: () -> Unit,
  iconTint: Color? = null,
) {
  val palette = EchoTheme.palette
  val tint = iconTint ?: palette.accent
  val shape = RoundedCornerShape(22.dp)
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(12.dp)
  ) {
    Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
      if (coverUrl.isNotBlank()) {
        CoverImage(
          url = coverUrl,
          modifier = Modifier.fillMaxSize(),
          shape = RoundedCornerShape(16.dp),
        )
      } else {
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .clip(RoundedCornerShape(16.dp))
              .background(Color.White.copy(alpha = 0.06f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
          )
        }
      }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = title,
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = count.toString() + " 首",
      color = palette.textTertiary,
      style = MaterialTheme.typography.labelSmall,
    )
  }
}

@Composable
private fun NetEasePlaylistCard(
  modifier: Modifier = Modifier,
  playlist: OnlinePlaylist,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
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
      url = playlist.coverUrl,
      modifier = Modifier.fillMaxWidth().height(132.dp),
      shape = RoundedCornerShape(16.dp),
      contentDescription = playlist.name,
    )
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = playlist.name,
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Filled.MusicNote,
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(12.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = playlist.trackCount.toString() + " 首 · 网易云音乐",
        color = palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PlaylistGridCard(
  modifier: Modifier = Modifier,
  playlist: UserPlaylist,
  onClick: () -> Unit,
  onDelete: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(12.dp)
  ) {
    Box(modifier = Modifier.fillMaxWidth().height(132.dp)) {
      CoverImage(
        url = playlist.coverUrl.ifBlank { playlist.songs.firstOrNull()?.coverUrl.orEmpty() },
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(16.dp),
        contentDescription = playlist.name,
      )
      IconButton(
        onClick = onDelete,
        modifier =
          Modifier
            .align(Alignment.TopEnd)
            .padding(4.dp)
            .size(28.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.Black.copy(alpha = 0.38f)),
      ) {
        Icon(
          imageVector = Icons.Filled.Delete,
          contentDescription = "删除歌单",
          tint = palette.textSecondary,
          modifier = Modifier.size(16.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = playlist.name,
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Filled.MusicNote,
        contentDescription = null,
        tint = palette.textTertiary,
        modifier = Modifier.size(12.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = playlist.songs.size.toString() + " 首 · " + playlist.sourceLabel,
        color = palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** Built-in pinned card opening the local music & offline downloads page. */
@Composable
private fun LocalMusicGridCard(
  modifier: Modifier = Modifier,
  count: Int,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(12.dp)
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(132.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(Color.White.copy(alpha = 0.06f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.LibraryMusic,
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(44.dp),
      )
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = "本地音乐",
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.Filled.MusicNote,
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(12.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = count.toString() + " 首 · 本地与离线下载",
        color = palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun CreatePlaylistDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
  val palette = EchoTheme.palette
  var name by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.glassCard,
    titleContentColor = palette.textPrimary,
    textContentColor = palette.textSecondary,
    title = { Text("新建歌单") },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        singleLine = true,
        placeholder = { Text("歌单名称", color = palette.textTertiary) },
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.glassBorder,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            cursorColor = palette.accent,
          ),
      )
    },
    confirmButton = {
      TextButton(
        onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
        enabled = name.isNotBlank(),
      ) {
        Text("创建", color = palette.accent)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
    },
  )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun LibraryScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      LibraryScreen(
        favorites = SampleData.songs.take(3),
        recent = SampleData.songs.take(4),
        queue = SampleData.songs,
        playlists = SampleData.userPlaylists,
        onOpenFavorites = {},
        onOpenRecent = {},
        onOpenQueue = {},
        onOpenPlaylist = {},
        onCreatePlaylist = {},
        onDeletePlaylist = {},
        onStartHeartbeat = {},
        isHeartbeatLoading = false,
        localMusicCount = 6,
        onOpenLocalMusic = {},
        connectedDeviceCount = 1,
      )
    }
  }
}
