package com.utsusemi.echo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.MusicPlatformCatalog
import com.utsusemi.echo.model.PlaybackSourcePriority
import com.utsusemi.echo.model.PlatformAccount
import com.utsusemi.echo.player.FluidCloudLyricHelper
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.UpdateUiState
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.GlassCard
import com.utsusemi.echo.ui.components.UpdateRepoConfigDialog
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/**
 * 设置: account identity, audio source + account management, Material You dynamic color, lyrics
 * display, lyric island and cache / history actions.
 */
@Composable
fun SettingsScreen(
  settings: AppSettings,
  neteaseAccount: NetEaseAccount,
  enabledCustomSourceCount: Int,
  onToggleBilingual: (Boolean) -> Unit,
  onLyricFontScale: (Float) -> Unit,
  onToggleDynamicColor: (Boolean) -> Unit,
  onOpenNetEaseLogin: () -> Unit,
  onOpenCustomSources: () -> Unit,
  onLogoutNetEase: () -> Unit,
  onClearRecent: () -> Unit,
  onClearSearchHistory: () -> Unit,
  modifier: Modifier = Modifier,
  onToggleLyricIsland: (Boolean) -> Unit = {},
  customCoverCount: Int = 0,
  onClearCustomCovers: () -> Unit = {},
  currentVersionName: String = "1.0",
  updateState: UpdateUiState = UpdateUiState.Idle,
  onCheckUpdates: () -> Unit = {},
  onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
  onToggleReceiveBetaUpdates: (Boolean) -> Unit = {},
  onSaveUpdateConfig: (String, String) -> Unit = { _, _ -> },
  onSelectPlaybackSourcePriority: (PlaybackSourcePriority) -> Unit = {},
  platformAccounts: Map<MusicPlatform, PlatformAccount> = emptyMap(),
  onOpenAccountCenter: () -> Unit = onOpenNetEaseLogin,
  onToggleAllowConcurrentPlayback: (Boolean) -> Unit = {},
) {
  val palette = EchoTheme.palette
  var showUpdateConfigDialog by remember { mutableStateOf(false) }
  val totalPlatformCount = MusicPlatformCatalog.allSpecs.size
  val loggedInPlatforms =
    remember(platformAccounts, neteaseAccount) {
      val fromAccounts = platformAccounts.filterValues { it.isLoggedIn }
      when {
        fromAccounts.isNotEmpty() -> fromAccounts
        neteaseAccount.isLoggedIn ->
          mapOf(
            MusicPlatform.NETEASE to
              PlatformAccount(
                platform = MusicPlatform.NETEASE,
                accountId = neteaseAccount.userId.toString(),
                nickname = neteaseAccount.nickname,
                avatarUrl = neteaseAccount.avatarUrl,
                cookie = neteaseAccount.cookie,
              )
          )
        else -> emptyMap()
      }
    }
  val loggedInCount = loggedInPlatforms.size
  val detectedPlatformName =
    remember {
      FluidCloudLyricHelper.platformDisplayName(
        FluidCloudLyricHelper.detectIslandPlatform(
          android.os.Build.MANUFACTURER.orEmpty(),
          android.os.Build.BRAND.orEmpty(),
          android.os.Build.DISPLAY.orEmpty(),
        )
      )
    }
  val isChecking = updateState is UpdateUiState.Checking
  val updateStatusText =
    when (updateState) {
      is UpdateUiState.Checking -> "正在检查更新…"
      is UpdateUiState.UpToDate -> "已是最新版本"
      is UpdateUiState.Available -> "发现新版本 ${updateState.release.tagName}"
      is UpdateUiState.Downloading -> "正在下载新版本…"
      is UpdateUiState.ReadyToInstall -> "新版本已下载，待安装"
      is UpdateUiState.Error -> updateState.message
      UpdateUiState.Idle -> "点击检查 GitHub Releases 更新"
    }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .statusBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
  ) {
    Text(
      text = "设置",
      color = palette.textPrimary,
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(vertical = 14.dp),
    )

    AccountCard(
      account = neteaseAccount,
      loggedInPlatforms = loggedInPlatforms,
      loggedInCount = loggedInCount,
      totalPlatformCount = totalPlatformCount,
      onOpenAccountCenter = onOpenAccountCenter,
    )
    Spacer(modifier = Modifier.height(14.dp))

    SettingsGroup(title = "音源与账号") {
      ActionRow(
        icon = Icons.Filled.AccountCircle,
        title =
          "音乐平台账号中心（已登录 " + loggedInCount + " / " + totalPlatformCount + "）",
        subtitle = "管理网易云、QQ、酷我、酷狗、概念版、汽水账号",
        onClick = onOpenAccountCenter,
      )
      Spacer(modifier = Modifier.height(8.dp))
      ActionRow(
        icon = Icons.Filled.Tune,
        title = "自定义音源管理（已启用 " + enabledCustomSourceCount + " 个）",
        subtitle = "导入 / 添加 / 测试自定义音源",
        onClick = onOpenCustomSources,
      )

      Spacer(modifier = Modifier.height(12.dp))

      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = "播放音源优先级",
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
        )
        Text(
          text = "本地与已下载歌曲始终最优先离线播放",
          color = palette.textTertiary,
          style = MaterialTheme.typography.bodySmall,
        )
      }

      Spacer(modifier = Modifier.height(8.dp))

      playbackPriorityOptions.forEachIndexed { index, option ->
        if (index > 0) {
          Spacer(modifier = Modifier.height(8.dp))
        }
        PlaybackPriorityOptionRow(
          title = option.title,
          subtitle = option.subtitle,
          selected = settings.playbackSourcePriority == option.priority,
          onClick = { onSelectPlaybackSourcePriority(option.priority) },
        )
      }

      Spacer(modifier = Modifier.height(14.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "允许与其他应用同时播放",
              color = palette.textPrimary,
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "开启后不抢占系统音频焦点，可与 B 站、视频或游戏同时出声",
              color = palette.textTertiary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        Switch(
          checked = settings.allowConcurrentPlayback,
          onCheckedChange = onToggleAllowConcurrentPlayback,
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

    Spacer(modifier = Modifier.height(14.dp))

    SettingsGroup(title = "系统实况与状态栏歌词") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Subtitles,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "流体云 / 超级岛 / 状态栏实时歌词",
              color = palette.textPrimary,
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text =
                "已自动适配：$detectedPlatformName · 兼容 ColorOS 流体云、小米澎湃超级岛、Flyme 及通用安卓媒体实况（不弹出桌面悬浮框）",
              color = palette.textTertiary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        Switch(
          checked = settings.lyricIslandEnabled,
          onCheckedChange = onToggleLyricIsland,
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

    Spacer(modifier = Modifier.height(14.dp))

    SettingsGroup(title = "界面与主题") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Palette,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              "壁纸动态取色 (Material You)",
              color = palette.textPrimary,
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              "跟随系统壁纸配色，实时更新全应用配色",
              color = palette.textTertiary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        Switch(
          checked = settings.dynamicColorEnabled,
          onCheckedChange = onToggleDynamicColor,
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

    Spacer(modifier = Modifier.height(14.dp))

    SettingsGroup(title = "歌词显示") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Language,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text("双语翻译", color = palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text(
              "同时显示中文翻译（如果有）",
              color = palette.textTertiary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        Switch(
          checked = settings.showBilingualLyrics,
          onCheckedChange = onToggleBilingual,
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = palette.accent,
              checkedTrackColor = palette.navActivePill,
              uncheckedThumbColor = palette.textTertiary,
              uncheckedTrackColor = palette.glassChip,
            ),
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.TextFields,
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text("歌词字号", color = palette.textPrimary, style = MaterialTheme.typography.titleSmall)
        Spacer(modifier = Modifier.weight(1f))
        Text(
          text = ((settings.lyricFontScale * 100).toInt()).toString() + "%",
          color = palette.textSecondary,
          style = MaterialTheme.typography.labelMedium,
        )
      }
      Slider(
        value = settings.lyricFontScale,
        onValueChange = onLyricFontScale,
        valueRange = 0.8f..1.6f,
        colors =
          SliderDefaults.colors(
            thumbColor = palette.accent,
            activeTrackColor = palette.accent,
            inactiveTrackColor = Color.White.copy(alpha = 0.16f),
          ),
      )
    }

    Spacer(modifier = Modifier.height(14.dp))

    SettingsGroup(title = "应用更新") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.SystemUpdate,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "空蝉余响 v" + currentVersionName,
              color = palette.textPrimary,
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = updateStatusText,
              color = palette.textTertiary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        AccentPillButton(
          text = if (isChecking) "检查中…" else "检查更新",
          enabled = updateState !is UpdateUiState.Checking && updateState !is UpdateUiState.Downloading,
          onClick = onCheckUpdates,
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.CloudDownload,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "启动时自动检查更新",
              color = palette.textPrimary,
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "应用启动后静默检查 GitHub Releases",
              color = palette.textTertiary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        Switch(
          checked = settings.autoCheckUpdates,
          onCheckedChange = onToggleAutoCheckUpdates,
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = palette.accent,
              checkedTrackColor = palette.navActivePill,
              uncheckedThumbColor = palette.textTertiary,
              uncheckedTrackColor = palette.glassChip,
            ),
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.SystemUpdate,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "接收测试版更新",
              color = palette.textPrimary,
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "开启后可提前接收 Beta 测试版推送（可能存在不稳定情况）",
              color = palette.textTertiary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        Switch(
          checked = settings.receiveBetaUpdates,
          onCheckedChange = onToggleReceiveBetaUpdates,
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = palette.accent,
              checkedTrackColor = palette.navActivePill,
              uncheckedThumbColor = palette.textTertiary,
              uncheckedTrackColor = palette.glassChip,
            ),
        )
      }

      Spacer(modifier = Modifier.height(8.dp))

      ActionRow(
        icon = Icons.Filled.CloudDownload,
        title = "GitHub 更新源设置",
        subtitle =
          settings.updateRepo +
            if (settings.updateMirrorPrefix.isNotBlank()) " · 已启用加速镜像" else "",
        onClick = { showUpdateConfigDialog = true },
      )
    }

    Spacer(modifier = Modifier.height(14.dp))
    SettingsGroup(title = "缓存与记录") {
      ActionRow(
        icon = Icons.Filled.DeleteSweep,
        title = "清空最近播放",
        subtitle = "删除本地播放记录",
        onClick = onClearRecent,
      )
      Spacer(modifier = Modifier.height(8.dp))
      ActionRow(
        icon = Icons.Filled.DeleteSweep,
        title = "清空搜索历史",
        subtitle = "删除所有搜索关键词",
        onClick = onClearSearchHistory,
      )
      Spacer(modifier = Modifier.height(8.dp))
      ActionRow(
        icon = Icons.Filled.Image,
        title = "清空自定义专辑封面（已导入 " + customCoverCount + " 张）",
        subtitle = "恢复所有歌曲与专辑的默认封面",
        onClick = onClearCustomCovers,
      )
    }

    Spacer(modifier = Modifier.height(28.dp))
  }

  if (showUpdateConfigDialog) {
    UpdateRepoConfigDialog(
      currentRepo = settings.updateRepo,
      currentMirrorPrefix = settings.updateMirrorPrefix,
      onDismiss = { showUpdateConfigDialog = false },
      onSave = { repo, mirror ->
        onSaveUpdateConfig(repo, mirror)
        showUpdateConfigDialog = false
      },
    )
  }
}

@Composable
private fun AccountCard(
  account: NetEaseAccount,
  loggedInPlatforms: Map<MusicPlatform, PlatformAccount>,
  loggedInCount: Int,
  totalPlatformCount: Int,
  onOpenAccountCenter: () -> Unit,
) {
  val palette = EchoTheme.palette
  val neteasePlatform = loggedInPlatforms[MusicPlatform.NETEASE]
  val primaryPlatform = neteasePlatform ?: loggedInPlatforms.values.firstOrNull()
  val avatarUrl = primaryPlatform?.avatarUrl.orEmpty()
  val displayName =
    when {
      neteasePlatform != null ->
        account.nickname.ifBlank { neteasePlatform.nickname }.ifBlank { "网易云音乐用户" }
      primaryPlatform != null ->
        primaryPlatform.nickname.ifBlank { primaryPlatform.accountId }.ifBlank { "已登录平台账号" }
      else -> "空蝉余响 · Utsusemi"
    }
  GlassCard(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAccountCenter),
    contentPadding = PaddingValues(18.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier.size(52.dp).clip(CircleShape).background(palette.navActivePill),
        contentAlignment = Alignment.Center,
      ) {
        if (avatarUrl.isNotBlank()) {
          AsyncImage(
            model = avatarUrl,
            contentDescription = displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape),
          )
        } else {
          Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(26.dp),
          )
        }
      }
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = displayName,
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text =
            if (loggedInCount > 0) {
              "已登录 " + loggedInCount + " / " + totalPlatformCount + " 个音乐平台"
            } else {
              "点击进入音乐平台账号中心"
            },
          color = if (loggedInCount > 0) palette.statusOk else palette.textTertiary,
          style = MaterialTheme.typography.bodySmall,
        )
      }
      AccentPillButton(text = "账号中心", onClick = onOpenAccountCenter)
    }
  }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
  val palette = EchoTheme.palette
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = title,
      color = palette.textSecondary,
      style = MaterialTheme.typography.labelLarge,
      modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
      content()
    }
  }
}

/** One selectable row of the playback source priority selector. */
private data class PlaybackPriorityOption(
  val priority: PlaybackSourcePriority,
  val title: String,
  val subtitle: String,
)

/** Display order of the playback source priority selector. */
private val playbackPriorityOptions: List<PlaybackPriorityOption> =
  listOf(
    PlaybackPriorityOption(
      priority = PlaybackSourcePriority.OFFICIAL_FIRST,
      title = "官方与开放源优先",
      subtitle = "网易云与内置开放源优先，无法播放时自动回退自定义音源",
    ),
    PlaybackPriorityOption(
      priority = PlaybackSourcePriority.CUSTOM_FIRST,
      title = "自定义音源优先",
      subtitle = "优先使用已启用的自定义音源，失败时回退官方与开放源",
    ),
    PlaybackPriorityOption(
      priority = PlaybackSourcePriority.OFFICIAL_ONLY,
      title = "仅使用官方与开放源",
      subtitle = "暂时跳过自定义音源，仅使用网易云与内置开放源",
    ),
  )

@Composable
private fun PlaybackPriorityOptionRow(
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(18.dp)
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(if (selected) palette.accent.copy(alpha = 0.14f) else palette.glassCardFill)
        .border(
          width = if (selected) 1.5.dp else 1.dp,
          color = if (selected) palette.accent else palette.glassBorder,
          shape = shape,
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = subtitle,
        color = if (selected) palette.textSecondary else palette.textTertiary,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    Spacer(modifier = Modifier.width(12.dp))
    if (selected) {
      Icon(
        imageVector = Icons.Filled.CheckCircle,
        contentDescription = "已选择",
        tint = palette.accent,
        modifier = Modifier.size(20.dp),
      )
    } else {
      Box(modifier = Modifier.size(20.dp).clip(CircleShape).border(1.5.dp, palette.textTertiary, CircleShape))
    }
  }
}

@Composable
private fun ActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(18.dp)
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = palette.accent,
      modifier = Modifier.size(20.dp),
    )
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, color = palette.textPrimary, style = MaterialTheme.typography.titleSmall)
      Text(text = subtitle, color = palette.textTertiary, style = MaterialTheme.typography.bodySmall)
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun SettingsScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      SettingsScreen(
        settings = SampleData.settings,
        neteaseAccount = NetEaseAccount(userId = 1L, nickname = "空蝉", cookie = "MUSIC_U=demo"),
        enabledCustomSourceCount = 2,
        onToggleBilingual = {},
        onLyricFontScale = {},
        onToggleDynamicColor = {},
        onOpenNetEaseLogin = {},
        onOpenCustomSources = {},
        onLogoutNetEase = {},
        onClearRecent = {},
        onClearSearchHistory = {},
        onToggleLyricIsland = {},
        customCoverCount = 3,
        onClearCustomCovers = {},
        onSelectPlaybackSourcePriority = {},
        platformAccounts =
          mapOf(
            MusicPlatform.NETEASE to
              PlatformAccount(
                platform = MusicPlatform.NETEASE,
                accountId = "123456789",
                nickname = "空蝉",
                cookie = "MUSIC_U=demo",
              ),
            MusicPlatform.QQ to
              PlatformAccount(
                platform = MusicPlatform.QQ,
                accountId = "888888",
                nickname = "余响",
                cookie = "qqmusic_key=demo",
              ),
          ),
      )
    }
  }
}
