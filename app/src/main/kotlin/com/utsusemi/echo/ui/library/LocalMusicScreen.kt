package com.utsusemi.echo.ui.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.utsusemi.echo.model.DownloadProgress
import com.utsusemi.echo.model.DownloadedTrack
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.effectiveCoverUrl
import com.utsusemi.echo.model.songStorageKey
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.CoverImage
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.components.GlassCard
import com.utsusemi.echo.ui.components.LoadingState
import com.utsusemi.echo.ui.components.LocalCustomCovers
import com.utsusemi.echo.ui.components.SongRowItem
import com.utsusemi.echo.ui.components.favoriteKey
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme
import java.util.Locale

/** Audio permission required to scan MediaStore on the running platform version. */
private val audioPermission: String
  get() =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      Manifest.permission.READ_MEDIA_AUDIO
    } else {
      Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun hasAudioPermission(context: Context): Boolean =
  runCatching { context.checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED }
    .getOrDefault(false)

/** `5_452_595` -> `"5.2"`, used for the offline size readouts. */
private fun formatMegabytes(bytes: Long): String =
  String.format(Locale.US, "%.1f", bytes.coerceAtLeast(0L) / 1024.0 / 1024.0)

/** Prefers the cover saved next to the downloaded file, falling back to the song artwork. */
private fun coverModel(localCoverPath: String, fallbackUrl: String): String =
  when {
    localCoverPath.isBlank() -> fallbackUrl
    localCoverPath.startsWith("file://") || localCoverPath.startsWith("content://") -> localCoverPath
    else -> "file://" + localCoverPath
  }

/**
 * 本地音乐: offline downloads (with live download progress) and the device's own MediaStore audio,
 * split by a two-tab pill switcher.
 */
@Composable
fun LocalMusicScreen(
  downloadedTracks: List<DownloadedTrack>,
  activeDownloads: Map<String, DownloadProgress>,
  deviceLocalSongs: List<Song>,
  isScanningLocal: Boolean,
  favorites: Set<String>,
  onBack: () -> Unit,
  onScanDeviceMusic: () -> Unit,
  onPlaySong: (Song, List<Song>) -> Unit,
  onPlayAll: (List<Song>) -> Unit,
  onToggleFavorite: (Song) -> Unit,
  onAddToPlaylist: (Song) -> Unit,
  onCancelDownload: (String) -> Unit,
  onDeleteDownload: (String) -> Unit,
  onArtistClick: (Song) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val context = LocalContext.current
  var hasPermission by remember { mutableStateOf(hasAudioPermission(context)) }
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasPermission = granted
      if (granted) onScanDeviceMusic()
    }

  val requestScan: () -> Unit = {
    if (hasPermission) {
      onScanDeviceMusic()
    } else {
      permissionLauncher.launch(audioPermission)
    }
  }

  // Only scan automatically when the permission is already granted, never on first prompt.
  LaunchedEffect(Unit) {
    if (hasPermission && deviceLocalSongs.isEmpty()) onScanDeviceMusic()
  }

  val downloadedSongs = remember(downloadedTracks) { downloadedTracks.map { it.song } }
  val activeDownloadList = remember(activeDownloads) { activeDownloads.values.toList() }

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
        text = "本地音乐",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      CircleGlassButton(
        icon = Icons.Filled.Refresh,
        contentDescription = "扫描手机本地音乐",
        onClick = requestScan,
        tint = palette.accent,
      )
    }

    LocalMusicTabSwitcher(
      selectedTab = selectedTab,
      downloadedCount = downloadedTracks.size,
      deviceCount = deviceLocalSongs.size,
      onSelect = { selectedTab = it },
      modifier = Modifier.padding(horizontal = 20.dp),
    )

    Spacer(modifier = Modifier.height(12.dp))

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (selectedTab == 0) {
        if (activeDownloadList.isNotEmpty()) {
          items(activeDownloadList, key = { it.songKey }) { progress ->
            DownloadProgressCard(
              progress = progress,
              onCancel = { onCancelDownload(progress.songKey) },
            )
          }
        }

        if (downloadedTracks.isNotEmpty()) {
          item {
            AccentPillButton(
              text = "播放全部",
              onClick = { onPlayAll(downloadedSongs) },
              leadingIcon = Icons.Filled.PlayArrow,
            )
          }
          items(downloadedTracks, key = { songStorageKey(it.song) }) { track ->
            DownloadedTrackRow(
              track = track,
              isFavorite = favorites.contains(favoriteKey(track.song)),
              onClick = { onPlaySong(track.song, downloadedSongs) },
              onToggleFavorite = { onToggleFavorite(track.song) },
              onDelete = { onDeleteDownload(songStorageKey(track.song)) },
            )
          }
        }

        if (downloadedTracks.isEmpty() && activeDownloadList.isEmpty()) {
          item {
            EmptyState(
              message = "还没有离线下载的歌曲，可在播放页右上三点菜单点击「下载歌曲」",
              icon = Icons.Filled.Download,
            )
          }
        }
      } else {
        when {
          !hasPermission ->
            item {
              LocalMusicPermissionCard(onRequest = { permissionLauncher.launch(audioPermission) })
            }
          isScanningLocal -> item { LoadingState(message = "正在扫描手机本地音频…") }
          deviceLocalSongs.isEmpty() ->
            item {
              Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                EmptyState(message = "未在手机存储中发现本地音频文件", icon = Icons.Filled.PhoneAndroid)
                AccentPillButton(
                  text = "重新扫描",
                  onClick = requestScan,
                  leadingIcon = Icons.Filled.Refresh,
                )
              }
            }
          else -> {
            item {
              AccentPillButton(
                text = "播放全部 (" + deviceLocalSongs.size + " 首)",
                onClick = { onPlayAll(deviceLocalSongs) },
                leadingIcon = Icons.Filled.PlayArrow,
              )
            }
            items(deviceLocalSongs, key = { "${it.source}:${it.id}" }) { song ->
              SongRowItem(
                song = song,
                isFavorite = favorites.contains(favoriteKey(song)),
                onClick = { onPlaySong(song, deviceLocalSongs) },
                onToggleFavorite = { onToggleFavorite(song) },
                onAddToPlaylist = { onAddToPlaylist(song) },
                onArtistClick = { onArtistClick(song) },
              )
            }
          }
        }
      }
    }
  }
}

/** Two-tab pill switcher: 已下载 / 手机本地. */
@Composable
private fun LocalMusicTabSwitcher(
  selectedTab: Int,
  downloadedCount: Int,
  deviceCount: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    LocalMusicTab(
      text = "已下载 (" + downloadedCount + ")",
      selected = selectedTab == 0,
      onClick = { onSelect(0) },
      modifier = Modifier.weight(1f),
    )
    LocalMusicTab(
      text = "手机本地 (" + deviceCount + ")",
      selected = selectedTab == 1,
      onClick = { onSelect(1) },
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun LocalMusicTab(
  text: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  Box(
    modifier =
      modifier
        .clip(shape)
        .background(if (selected) palette.navActivePill else Color.Transparent)
        .clickable(onClick = onClick)
        .padding(vertical = 9.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      color = if (selected) palette.accent else palette.textSecondary,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
    )
  }
}

/** Compact frosted card for one in-flight download. */
@Composable
private fun DownloadProgressCard(progress: DownloadProgress, onCancel: () -> Unit) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(20.dp)
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = progress.song.title,
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      LinearProgressIndicator(
        progress = { progress.fraction.coerceIn(0f, 1f) },
        color = palette.accent,
        trackColor = palette.glassChip,
        modifier = Modifier.fillMaxWidth(),
      )
      Text(
        text =
          if (progress.isFailed) {
            progress.errorMessage.ifBlank { "下载失败" }
          } else {
            formatMegabytes(progress.downloadedBytes) +
              " MB / " +
              formatMegabytes(progress.totalBytes) +
              " MB · " +
              (progress.fraction.coerceIn(0f, 1f) * 100).toInt() +
              "%"
          },
        color = if (progress.isFailed) palette.statusError else palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    IconButton(onClick = onCancel) {
      Icon(
        imageVector = Icons.Filled.Close,
        contentDescription = "取消下载",
        tint = palette.textSecondary,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

/** One offline track: cover, title, artist, file-size badge, favorite toggle and delete. */
@Composable
private fun DownloadedTrackRow(
  track: DownloadedTrack,
  isFavorite: Boolean,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDelete: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(20.dp)
  val song = track.song
  val customCovers = LocalCustomCovers.current
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CoverImage(
      url = coverModel(track.localCoverPath, song.effectiveCoverUrl(customCovers)),
      modifier = Modifier.size(52.dp),
      shape = RoundedCornerShape(14.dp),
      contentDescription = song.title,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = song.title,
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = song.artist.ifBlank { "未知歌手" },
          color = palette.textSecondary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        OfflineSizeBadge(text = formatMegabytes(track.fileSizeBytes) + " MB · 离线")
      }
    }
    IconButton(onClick = onToggleFavorite) {
      Icon(
        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        contentDescription = if (isFavorite) "取消喜欢" else "喜欢",
        tint = if (isFavorite) palette.favoritePink else palette.textTertiary,
        modifier = Modifier.size(20.dp),
      )
    }
    IconButton(onClick = onDelete) {
      Icon(
        imageVector = Icons.Filled.Delete,
        contentDescription = "删除下载",
        tint = palette.textTertiary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun OfflineSizeBadge(text: String) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  Text(
    text = text,
    color = palette.accent,
    style = MaterialTheme.typography.labelSmall,
    maxLines = 1,
    modifier =
      Modifier.clip(shape).background(palette.navActivePill).padding(horizontal = 8.dp, vertical = 2.dp),
  )
}

/** Glass card asking for the audio permission before the first MediaStore scan. */
@Composable
private fun LocalMusicPermissionCard(onRequest: () -> Unit) {
  val palette = EchoTheme.palette
  GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier =
          Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(palette.accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Filled.PhoneAndroid,
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(22.dp),
        )
      }
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "扫描手机本地音乐",
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "授权读取音频文件后，即可在这里播放手机里的歌曲",
          color = palette.textSecondary,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    Spacer(modifier = Modifier.height(14.dp))
    AccentPillButton(
      text = "授权扫描手机本地音乐",
      onClick = onRequest,
      leadingIcon = Icons.Filled.PhoneAndroid,
    )
  }
}

/** Previews never run inside an activity, so a stub registry owner keeps the launcher happy. */
private object PreviewActivityResultOwner : ActivityResultRegistryOwner {
  override val activityResultRegistry: ActivityResultRegistry =
    object : ActivityResultRegistry() {
      override fun <I, O> onLaunch(
        requestCode: Int,
        contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
        input: I,
        options: androidx.core.app.ActivityOptionsCompat?,
      ) = Unit
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun LocalMusicScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      val downloaded =
        SampleData.songs.take(2).map { song ->
          DownloadedTrack(
            song = song,
            filePath = "/storage/emulated/0/Music/" + song.id + ".mp3",
            fileSizeBytes = 5_452_595L,
            downloadedAtMs = 0L,
            localCoverPath = "",
            lyricsJson = "",
          )
        }
      val active =
        SampleData.songs.drop(2).take(1).associate { song ->
          songStorageKey(song) to
            DownloadProgress(
              songKey = songStorageKey(song),
              song = song,
              downloadedBytes = 1_800_000L,
              totalBytes = 5_400_000L,
              isFailed = false,
              errorMessage = "",
            )
        }
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides PreviewActivityResultOwner) {
        LocalMusicScreen(
          downloadedTracks = downloaded,
          activeDownloads = active,
          deviceLocalSongs = SampleData.songs,
          isScanningLocal = false,
          favorites = SampleData.favoriteKeys,
          onBack = {},
          onScanDeviceMusic = {},
          onPlaySong = { _, _ -> },
          onPlayAll = {},
          onToggleFavorite = {},
          onAddToPlaylist = {},
          onCancelDownload = {},
          onDeleteDownload = {},
        )
      }
    }
  }
}
