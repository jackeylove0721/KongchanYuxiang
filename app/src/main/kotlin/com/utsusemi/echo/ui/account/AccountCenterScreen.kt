package com.utsusemi.echo.ui.account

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.MusicPlatformCatalog
import com.utsusemi.echo.model.MusicPlatformSpec
import com.utsusemi.echo.model.PlatformAccount
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.GlassCard
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** Accent tint, emblem text and emblem color of one music platform. */
private data class PlatformVisual(val accent: Color, val onAccent: Color, val emblem: String)

private fun platformVisualOf(platform: MusicPlatform): PlatformVisual =
  when (platform) {
    MusicPlatform.NETEASE -> PlatformVisual(Color(0xFFE60026), Color.White, "网")
    MusicPlatform.QQ -> PlatformVisual(Color(0xFF1EC96F), Color.White, "Q")
    MusicPlatform.KUWO -> PlatformVisual(Color(0xFFF5B700), Color(0xFF1B1E26), "酷我")
    MusicPlatform.KUGOU -> PlatformVisual(Color(0xFF2D8CF0), Color.White, "酷狗")
    MusicPlatform.KUGOU_CONCEPT -> PlatformVisual(Color(0xFF53B8FF), Color(0xFF12202E), "概念")
    MusicPlatform.QISHUI -> PlatformVisual(Color(0xFF00D1B2), Color(0xFF0E2420), "汽水")
  }

/**
 * 音乐平台账号中心: one glass card per supported music platform, showing the saved login state and
 * the login / re-login / logout actions for that platform.
 */
@Composable
fun AccountCenterScreen(
  accounts: Map<MusicPlatform, PlatformAccount>,
  onBack: () -> Unit,
  onOpenPlatformLogin: (MusicPlatform) -> Unit,
  onLogoutPlatform: (MusicPlatform) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val specs = MusicPlatformCatalog.allSpecs
  val loggedInCount = specs.count { accounts[it.platform]?.isLoggedIn == true }

  Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CircleGlassButton(
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = "返回",
        onClick = onBack,
      )
      Text(
        text = "音乐平台账号中心",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier.weight(1f),
      )
      // Balances the back button so the title stays visually centered.
      Spacer(modifier = Modifier.size(40.dp))
    }

    LazyColumn(
      modifier = Modifier.fillMaxWidth().weight(1f),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        SummaryBanner(
          specs = specs,
          accounts = accounts,
          loggedInCount = loggedInCount,
        )
      }
      items(items = specs, key = { it.platform.name }) { spec ->
        PlatformAccountCard(
          spec = spec,
          account = accounts[spec.platform],
          onOpenLogin = { onOpenPlatformLogin(spec.platform) },
          onLogout = { onLogoutPlatform(spec.platform) },
        )
      }
    }
  }
}

@Composable
private fun SummaryBanner(
  specs: List<MusicPlatformSpec>,
  accounts: Map<MusicPlatform, PlatformAccount>,
  loggedInCount: Int,
) {
  val palette = EchoTheme.palette
  GlassCard(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
  ) {
    Text(
      text = "已登录 " + loggedInCount + " / " + specs.size + " 个平台",
      color = palette.textPrimary,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = "账号凭证仅保存在本机，可随时切换或退出",
      color = palette.textTertiary,
      style = MaterialTheme.typography.bodySmall,
    )
    Spacer(modifier = Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      specs.forEach { spec ->
        val loggedIn = accounts[spec.platform]?.isLoggedIn == true
        Box(
          modifier =
            Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(
                if (loggedIn) platformVisualOf(spec.platform).accent else palette.glassChip
              )
        )
      }
    }
  }
}

@Composable
private fun PlatformAccountCard(
  spec: MusicPlatformSpec,
  account: PlatformAccount?,
  onOpenLogin: () -> Unit,
  onLogout: () -> Unit,
) {
  val palette = EchoTheme.palette
  val visual = platformVisualOf(spec.platform)
  val loggedIn = account?.isLoggedIn == true
  val avatarUrl = account?.avatarUrl.orEmpty()

  GlassCard(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    contentPadding = PaddingValues(16.dp),
  ) {
    Row(verticalAlignment = Alignment.Top) {
      Box(
        modifier =
          Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(visual.accent)
            .border(1.dp, visual.accent.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        if (loggedIn && avatarUrl.isNotBlank()) {
          AsyncImage(
            model = avatarUrl,
            contentDescription = spec.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape),
          )
        } else {
          Text(
            text = visual.emblem,
            color = visual.onAccent,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            fontSize = if (visual.emblem.length > 1) 13.sp else 18.sp,
          )
        }
      }

      Spacer(modifier = Modifier.width(14.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = spec.displayName,
            color = palette.textPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          Spacer(modifier = Modifier.width(8.dp))
          StatusChip(loggedIn = loggedIn)
        }

        if (loggedIn) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = accountLabel(account),
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = spec.capabilitySummary,
          color = palette.textTertiary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.End,
    ) {
      if (loggedIn) {
        GlassOutlineButton(text = "重登 / 换号", onClick = onOpenLogin, tint = palette.textSecondary)
        Spacer(modifier = Modifier.width(8.dp))
        GlassOutlineButton(text = "退出", onClick = onLogout, tint = palette.statusError)
      } else {
        AccentPillButton(
          text = if (spec.supportsNativeQr) "扫码 / 网页登录" else "网页 / Cookie 登录",
          onClick = onOpenLogin,
        )
      }
    }
  }
}

/** Nickname first, then account id, then a neutral "session saved" label. */
private fun accountLabel(account: PlatformAccount): String {
  val nickname = account.nickname
  val accountId = account.accountId
  val name = nickname.ifBlank { accountId }.ifBlank { "已保存登录态" }
  return if (nickname.isNotBlank() && accountId.isNotBlank() && accountId != nickname) {
    name + " · ID " + accountId
  } else {
    name
  }
}

@Composable
private fun StatusChip(loggedIn: Boolean) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  val color = if (loggedIn) palette.statusOk else palette.textTertiary
  Text(
    text = if (loggedIn) "已登录" else "未登录",
    color = color,
    style = MaterialTheme.typography.labelSmall,
    modifier =
      Modifier
        .clip(shape)
        .background(
          if (loggedIn) palette.statusOk.copy(alpha = 0.14f) else palette.glassCardFill
        )
        .border(
          1.dp,
          if (loggedIn) palette.statusOk.copy(alpha = 0.4f) else palette.glassBorder,
          shape,
        )
        .padding(horizontal = 8.dp, vertical = 3.dp),
  )
}

/** Subtle glass pill used for the secondary card actions. */
@Composable
private fun GlassOutlineButton(text: String, onClick: () -> Unit, tint: Color) {
  val shape = RoundedCornerShape(percent = 50)
  Text(
    text = text,
    color = tint,
    style = MaterialTheme.typography.labelMedium,
    modifier =
      Modifier
        .clip(shape)
        .background(EchoTheme.palette.glassCardFill)
        .border(1.dp, tint.copy(alpha = 0.35f), shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 9.dp),
  )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun AccountCenterScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      AccountCenterScreen(
        accounts =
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
        onBack = {},
        onOpenPlatformLogin = {},
        onLogoutPlatform = {},
      )
    }
  }
}
