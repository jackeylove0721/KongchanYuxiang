package com.utsusemi.echo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.utsusemi.echo.model.EchoConnectPeer
import com.utsusemi.echo.model.EchoConnectStatus
import com.utsusemi.echo.model.EchoConnectUiState
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** Remote command vocabulary shared with [com.utsusemi.echo.connect.EchoConnectManager]. */
private const val ACTION_PLAY = "play"
private const val ACTION_PAUSE = "pause"
private const val ACTION_NEXT = "next"
private const val ACTION_PREVIOUS = "previous"
private const val ACTION_VOLUME = "set_volume"

private const val DESKTOP_DEVICE_TYPE = "desktop"

/**
 * Spotify Connect-inspired LAN device picker.
 *
 * The sheet is a pure view over [EchoConnectUiState]: every interaction is forwarded to the
 * caller, which wires it to the connect manager. [EchoConnectSheetContent] holds the layout so
 * it can be previewed without a bottom sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EchoConnectSheet(
  connectState: EchoConnectUiState,
  localNowPlayingTitle: String,
  localNowPlayingArtist: String,
  localIsPlaying: Boolean,
  onDismiss: () -> Unit,
  onToggleEnabled: (Boolean) -> Unit,
  onRefresh: () -> Unit,
  onSelectPeer: (String?) -> Unit,
  onTransferToPeer: (EchoConnectPeer) -> Unit,
  onPullFromPeer: (EchoConnectPeer) -> Unit,
  onSendCommand: (EchoConnectPeer, String, Long?, Float?) -> Unit,
  onConnectManual: (String) -> Unit,
) {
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
    EchoConnectSheetContent(
      connectState = connectState,
      localNowPlayingTitle = localNowPlayingTitle,
      localNowPlayingArtist = localNowPlayingArtist,
      localIsPlaying = localIsPlaying,
      onToggleEnabled = onToggleEnabled,
      onRefresh = onRefresh,
      onSelectPeer = onSelectPeer,
      onTransferToPeer = onTransferToPeer,
      onPullFromPeer = onPullFromPeer,
      onSendCommand = onSendCommand,
      onConnectManual = onConnectManual,
      modifier = Modifier.padding(bottom = 12.dp),
    )
  }
}

/** Sheet body, extracted so it can be rendered in a preview without a [ModalBottomSheet]. */
@Composable
fun EchoConnectSheetContent(
  connectState: EchoConnectUiState,
  localNowPlayingTitle: String,
  localNowPlayingArtist: String,
  localIsPlaying: Boolean,
  onToggleEnabled: (Boolean) -> Unit,
  onRefresh: () -> Unit,
  onSelectPeer: (String?) -> Unit,
  onTransferToPeer: (EchoConnectPeer) -> Unit,
  onPullFromPeer: (EchoConnectPeer) -> Unit,
  onSendCommand: (EchoConnectPeer, String, Long?, Float?) -> Unit,
  onConnectManual: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val activePeer = connectState.peers.firstOrNull { it.deviceId == connectState.activePeerId }
  val statusMessage = connectState.statusMessage.orEmpty()
  var manualExpanded by remember { mutableStateOf(false) }
  var manualAddress by remember { mutableStateOf("") }

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Header.
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "局域网设备互联",
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "把播放无缝切到同一 Wi-Fi 下的电脑或手机",
          color = palette.textTertiary,
          style = MaterialTheme.typography.bodySmall,
        )
      }
      IconButton(onClick = onRefresh) {
        if (connectState.isBusy) {
          CircularProgressIndicator(
            color = palette.accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(20.dp),
          )
        } else {
          Icon(
            imageVector = Icons.Filled.Refresh,
            contentDescription = "刷新设备列表",
            tint = palette.accent,
            modifier = Modifier.size(22.dp),
          )
        }
      }
    }

    // 2. Current device card.
    LocalDeviceCard(
      connectState = connectState,
      localNowPlayingTitle = localNowPlayingTitle,
      localNowPlayingArtist = localNowPlayingArtist,
      localIsPlaying = localIsPlaying,
      onToggleEnabled = onToggleEnabled,
    )

    // 3. Active remote control card.
    if (activePeer != null) {
      RemoteControlCard(
        peer = activePeer,
        status = connectState.activePeerStatus,
        onSendCommand = onSendCommand,
        onPullFromPeer = onPullFromPeer,
      )
    }

    // 4. Discovered LAN devices.
    Text(
      text = "同一局域网设备（" + connectState.peers.size + "）",
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
    )
    if (connectState.peers.isEmpty()) {
      Text(
        text =
          if (connectState.enabled) {
            "未发现其他设备，请确保电脑端与手机在同一 Wi-Fi 下并已打开空蝉余响"
          } else {
            "局域网发现已关闭，打开上方开关即可搜索同一 Wi-Fi 下的设备"
          },
        color = palette.textTertiary,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(vertical = 6.dp),
      )
    } else {
      connectState.peers.forEach { peer ->
        val isRemoteTarget = connectState.activePeerId == peer.deviceId
        PeerCard(
          peer = peer,
          isActive = isRemoteTarget,
          onTransfer = { onTransferToPeer(peer) },
          onPull = { onPullFromPeer(peer) },
          onToggleRemote = { onSelectPeer(if (isRemoteTarget) null else peer.deviceId) },
        )
      }
    }

    // 5. Manual IP fallback.
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.glassChip)
            .clickable { manualExpanded = !manualExpanded }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "手动输入设备 IP 连接",
          color = palette.textSecondary,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.weight(1f),
        )
        Icon(
          imageVector =
            if (manualExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = null,
          tint = palette.textTertiary,
          modifier = Modifier.size(20.dp),
        )
      }
      if (manualExpanded) {
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = manualAddress,
            onValueChange = { manualAddress = it },
            singleLine = true,
            placeholder = { Text(text = "192.168.x.x:38922", color = palette.textTertiary) },
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.glassBorder,
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                cursorColor = palette.accent,
              ),
            modifier = Modifier.weight(1f),
          )
          AccentPillButton(
            text = "连接",
            onClick = { onConnectManual(manualAddress.trim()) },
            enabled = manualAddress.isNotBlank(),
          )
        }
      }
    }

    if (statusMessage.isNotBlank()) {
      Text(
        text = statusMessage,
        color = palette.textSecondary,
        style = MaterialTheme.typography.bodySmall,
      )
    }

    Spacer(modifier = Modifier.height(20.dp))
  }
}

/** The phone itself: address, discovery switch and what is playing locally. */
@Composable
private fun LocalDeviceCard(
  connectState: EchoConnectUiState,
  localNowPlayingTitle: String,
  localNowPlayingArtist: String,
  localIsPlaying: Boolean,
  onToggleEnabled: (Boolean) -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  val isActiveDevice = connectState.activePeerId == null
  val address = connectState.localIpAddress.orEmpty()
  val subtitle =
    if (address.isNotBlank()) address + ":" + connectState.localHttpPort else "等待局域网连接"

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(
          if (isActiveDevice) palette.statusOk.copy(alpha = 0.10f) else palette.glassCardFill
        )
        .border(
          1.dp,
          if (isActiveDevice) palette.statusOk.copy(alpha = 0.45f) else palette.glassBorder,
          shape,
        )
        .padding(16.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      DeviceBadge(
        icon = Icons.Filled.Smartphone,
        tint = if (isActiveDevice) palette.statusOk else palette.accent,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "本机 · " + connectState.localDeviceName.ifBlank { "当前手机" },
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          color = palette.textSecondary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Column(horizontalAlignment = Alignment.End) {
        Text(
          text = "局域网发现",
          color = palette.textTertiary,
          style = MaterialTheme.typography.labelSmall,
        )
        Switch(
          checked = connectState.enabled,
          onCheckedChange = onToggleEnabled,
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

    if (localNowPlayingTitle.isNotBlank()) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text =
          (if (localIsPlaying) "正在播放：" else "已暂停：") +
            localNowPlayingTitle +
            if (localNowPlayingArtist.isNotBlank()) " · " + localNowPlayingArtist else "",
        color = palette.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (isActiveDevice) {
      Spacer(modifier = Modifier.height(10.dp))
      StatusBadge(text = "当前播放设备", color = palette.statusOk)
    }
  }
}

/** Transport + volume for the device currently under remote control. */
@Composable
private fun RemoteControlCard(
  peer: EchoConnectPeer,
  status: EchoConnectStatus?,
  onSendCommand: (EchoConnectPeer, String, Long?, Float?) -> Unit,
  onPullFromPeer: (EchoConnectPeer) -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  val remoteSong: Song? = status?.currentSong
  val title = remoteSong?.title?.takeIf { it.isNotBlank() } ?: peer.nowPlayingTitle.orEmpty()
  val artist = remoteSong?.artist?.takeIf { it.isNotBlank() } ?: peer.nowPlayingArtist.orEmpty()
  val isPlaying = status?.isPlaying ?: peer.isPlaying
  val rawVolume = status?.volume ?: 1f
  val remoteVolume =
    if (rawVolume > 1f) (rawVolume / 100f).coerceIn(0f, 1f) else rawVolume.coerceIn(0f, 1f)
  val durationMs = status?.durationMs ?: 0L
  val positionMs = status?.positionMs ?: 0L
  val progress =
    if (durationMs > 0L) {
      (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  var volumeDraft by remember(peer.deviceId) { mutableFloatStateOf(remoteVolume) }
  var isDraggingVolume by remember { mutableStateOf(false) }
  val shownVolume = if (isDraggingVolume) volumeDraft else remoteVolume

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.statusOk.copy(alpha = 0.45f), shape)
        .padding(16.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      DeviceBadge(icon = deviceIcon(peer.deviceType), tint = palette.statusOk)
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "正在遥控 · " + peer.deviceName,
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            if (title.isBlank()) {
              "该设备当前没有播放内容"
            } else if (artist.isBlank()) {
              title
            } else {
              title + " · " + artist
            },
          color = palette.textSecondary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      StatusBadge(text = if (isPlaying) "播放中" else "已暂停", color = palette.statusOk)
    }

    Spacer(modifier = Modifier.height(12.dp))
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(4.dp)
          .clip(RoundedCornerShape(percent = 50))
          .background(Color.White.copy(alpha = 0.10f))
    ) {
      Box(
        modifier =
          Modifier
            .fillMaxWidth(progress)
            .height(4.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(palette.accent)
      )
    }

    Spacer(modifier = Modifier.height(10.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      IconButton(onClick = { onSendCommand(peer, ACTION_PREVIOUS, null, null) }) {
        Icon(
          imageVector = Icons.Filled.SkipPrevious,
          contentDescription = "上一首",
          tint = palette.textPrimary,
          modifier = Modifier.size(26.dp),
        )
      }
      Spacer(modifier = Modifier.width(14.dp))
      Box(
        modifier =
          Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(palette.accent)
            .clickable {
              onSendCommand(peer, if (isPlaying) ACTION_PAUSE else ACTION_PLAY, null, null)
            },
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription = if (isPlaying) "暂停" else "播放",
          tint = palette.onAccent,
          modifier = Modifier.size(26.dp),
        )
      }
      Spacer(modifier = Modifier.width(14.dp))
      IconButton(onClick = { onSendCommand(peer, ACTION_NEXT, null, null) }) {
        Icon(
          imageVector = Icons.Filled.SkipNext,
          contentDescription = "下一首",
          tint = palette.textPrimary,
          modifier = Modifier.size(26.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
        contentDescription = null,
        tint = palette.textTertiary,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Slider(
        value = shownVolume,
        onValueChange = {
          isDraggingVolume = true
          volumeDraft = it
        },
        onValueChangeFinished = {
          isDraggingVolume = false
          onSendCommand(peer, ACTION_VOLUME, null, volumeDraft)
        },
        valueRange = 0f..1f,
        colors =
          SliderDefaults.colors(
            thumbColor = palette.accent,
            activeTrackColor = palette.accent,
            inactiveTrackColor = Color.White.copy(alpha = 0.16f),
          ),
        modifier = Modifier.weight(1f),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = (shownVolume * 100f).toInt().toString() + "%",
        color = palette.textTertiary,
        style = MaterialTheme.typography.labelSmall,
      )
    }

    Spacer(modifier = Modifier.height(10.dp))
    ConnectPill(
      text = "拉回本机播放",
      onClick = { onPullFromPeer(peer) },
      emphasized = true,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

/** One discovered LAN device with its transfer / pull-back / remote actions. */
@Composable
private fun PeerCard(
  peer: EchoConnectPeer,
  isActive: Boolean,
  onTransfer: () -> Unit,
  onPull: () -> Unit,
  onToggleRemote: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  val nowPlayingTitle = peer.nowPlayingTitle.orEmpty()

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(if (isActive) palette.navActivePill.copy(alpha = 0.55f) else palette.glassCardFill)
        .border(
          1.dp,
          if (isActive) palette.statusOk.copy(alpha = 0.45f) else palette.glassBorder,
          shape,
        )
        .padding(14.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      DeviceBadge(
        icon = deviceIcon(peer.deviceType),
        tint = if (isActive) palette.statusOk else palette.accent,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = peer.deviceName,
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = peer.host + ":" + peer.httpPort,
          color = palette.textSecondary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (nowPlayingTitle.isNotBlank()) {
          Text(
            text = "正在播放：" + nowPlayingTitle,
            color = palette.textTertiary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (peer.isManual) {
        StatusBadge(text = "手动", color = palette.accent)
      } else if (peer.isPlaying) {
        StatusBadge(text = "播放中", color = palette.statusOk)
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      ConnectPill(text = "切到此设备", onClick = onTransfer, emphasized = true)
      ConnectPill(text = "拉回本机", onClick = onPull)
      ConnectPill(
        text = if (isActive) "停止遥控" else "遥控",
        onClick = onToggleRemote,
        selected = isActive,
      )
    }
  }
}

private fun deviceIcon(deviceType: String): ImageVector =
  if (deviceType == DESKTOP_DEVICE_TYPE) Icons.Filled.Computer else Icons.Filled.Smartphone

/** Rounded circle badge holding a device glyph. */
@Composable
private fun DeviceBadge(icon: ImageVector, tint: Color) {
  val palette = EchoTheme.palette
  Box(
    modifier =
      Modifier
        .size(42.dp)
        .clip(CircleShape)
        .background(palette.glassChip)
        .border(1.dp, palette.glassBorder, CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(20.dp),
    )
  }
}

/** Small outlined pill used for state callouts such as 「当前播放设备」. */
@Composable
private fun StatusBadge(text: String, color: Color) {
  val shape = RoundedCornerShape(percent = 50)
  Text(
    text = text,
    color = color,
    style = MaterialTheme.typography.labelSmall,
    maxLines = 1,
    modifier =
      Modifier
        .clip(shape)
        .background(color.copy(alpha = 0.14f))
        .border(1.dp, color.copy(alpha = 0.4f), shape)
        .padding(horizontal = 10.dp, vertical = 4.dp),
  )
}

/** Compact pill action: accent fill, highlighted (selected) or plain glass. */
@Composable
private fun ConnectPill(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  emphasized: Boolean = false,
  selected: Boolean = false,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  val fill =
    when {
      emphasized -> palette.accent
      selected -> palette.navActivePill
      else -> palette.glassChip
    }
  val labelColor =
    when {
      emphasized -> palette.onAccent
      selected -> palette.statusOk
      else -> palette.textSecondary
    }
  val borderColor =
    when {
      emphasized -> Color.Transparent
      selected -> palette.statusOk.copy(alpha = 0.45f)
      else -> palette.glassBorder
    }
  Row(
    modifier =
      modifier
        .clip(shape)
        .background(fill)
        .border(1.dp, borderColor, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.Center,
  ) {
    Text(
      text = text,
      color = labelColor,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 1,
    )
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun EchoConnectSheetPreview() {
  KongchanYuxiangTheme(dynamicColor = false) {
    AmbientBackground {
      val peer =
        EchoConnectPeer(
          deviceId = "desktop-echo",
          deviceName = "DESKTOP-ECHO",
          deviceType = DESKTOP_DEVICE_TYPE,
          host = "192.168.1.24",
          httpPort = 38922,
          isPlaying = true,
          nowPlayingTitle = "夏空",
          nowPlayingArtist = "空蝉余响",
          lastSeenMs = 0L,
          isManual = false,
        )
      val state =
        EchoConnectUiState(
          enabled = true,
          localDeviceName = "Pixel 8",
          localIpAddress = "192.168.1.8",
          localHttpPort = 38922,
          peers = listOf(peer),
          activePeerId = peer.deviceId,
        )
      EchoConnectSheetContent(
        connectState = state,
        localNowPlayingTitle = "萤火虫",
        localNowPlayingArtist = "空蝉余响",
        localIsPlaying = false,
        onToggleEnabled = {},
        onRefresh = {},
        onSelectPeer = {},
        onTransferToPeer = {},
        onPullFromPeer = {},
        onSendCommand = { _, _, _, _ -> },
        onConnectManual = {},
      )
    }
  }
}
