package com.utsusemi.echo.ui.account

import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.MusicPlatformCatalog
import com.utsusemi.echo.model.MusicPlatformSpec
import com.utsusemi.echo.model.PlatformAccount
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** Standard desktop Chrome UA, so desktop QR login pages render correctly inside the WebView. */
private const val DESKTOP_USER_AGENT =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
    "Chrome/126.0.0.0 Safari/537.36"

/** Login methods offered by [PlatformLoginScreen]. */
private enum class PlatformLoginTab(val label: String) {
  WEB("网页登录"),
  MANUAL("手动 Cookie"),
}

/**
 * 音乐平台登录 for every non-NetEase platform: an embedded WebView that captures the platform auth
 * cookie across all of its cookie domains, plus a manual cookie paste tab.
 */
@Composable
fun PlatformLoginScreen(
  platform: MusicPlatform,
  existingAccount: PlatformAccount?,
  onBack: () -> Unit,
  onLoginCookie: (cookie: String, customNickname: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val spec = remember(platform) { MusicPlatformCatalog.specOf(platform) }
  var tab by remember { mutableStateOf(PlatformLoginTab.WEB) }

  Column(modifier = modifier.fillMaxSize().statusBarsPadding()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      CircleGlassButton(
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = "返回",
        onClick = onBack,
      )
      Text(
        text = spec.displayName + "登录",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      CircleGlassButton(
        icon = Icons.Filled.Edit,
        contentDescription = "手动 Cookie",
        onClick = { tab = PlatformLoginTab.MANUAL },
        tint = palette.accent,
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      PlatformLoginTab.entries.forEach { entry ->
        PlatformModeChip(text = entry.label, selected = tab == entry, onClick = { tab = entry })
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    when (tab) {
      PlatformLoginTab.WEB ->
        PlatformWebLoginPanel(
          spec = spec,
          existingAccount = existingAccount,
          onLoginCookie = onLoginCookie,
          modifier = Modifier.weight(1f),
        )
      PlatformLoginTab.MANUAL ->
        PlatformManualCookiePanel(
          spec = spec,
          existingAccount = existingAccount,
          onLoginCookie = onLoginCookie,
          modifier = Modifier.weight(1f),
        )
    }

    Spacer(modifier = Modifier.height(16.dp))
  }
}

// ---------------------------------------------------------------------------------------------
// WebView login
// ---------------------------------------------------------------------------------------------

@Composable
private fun PlatformWebLoginPanel(
  spec: MusicPlatformSpec,
  existingAccount: PlatformAccount?,
  onLoginCookie: (cookie: String, customNickname: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val context = LocalContext.current
  val isInspection = LocalInspectionMode.current
  val currentOnLoginCookie by rememberUpdatedState(onLoginCookie)
  val currentExistingCookie by rememberUpdatedState(existingAccount?.cookie.orEmpty())

  var desktopMode by remember { mutableStateOf(false) }
  var isLoading by remember { mutableStateOf(true) }
  var detectedCookie by remember { mutableStateOf<String?>(null) }
  var submittedCookie by remember { mutableStateOf<String?>(null) }
  var mobileUserAgent by remember { mutableStateOf("") }
  var statusMessage by remember {
    mutableStateOf("请在下方完成" + spec.displayName + "登录，登录成功后会自动提取登录态")
  }

  val loginUrl = if (desktopMode) spec.desktopLoginUrl else spec.webLoginUrl

  // Never instantiate a WebView inside a @Preview: show a static glass placeholder instead.
  val webView =
    remember(spec, isInspection) {
      if (isInspection) {
        null
      } else {
        WebView(context).apply {
          settings.javaScriptEnabled = true
          settings.domStorageEnabled = true
          mobileUserAgent = settings.userAgentString
          CookieManager.getInstance().setAcceptCookie(true)
          CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
          webViewClient =
            object : WebViewClient() {
              override fun onPageFinished(view: WebView?, url: String?) {
                isLoading = false
                val merged = extractMergedCookie(spec.cookieDomains)
                if (MusicPlatformCatalog.hasValidAuthCookie(spec.platform, merged)) {
                  detectedCookie = merged
                  statusMessage = "已检测到登录态，正在保存…"
                  if (merged != submittedCookie && merged != currentExistingCookie) {
                    submittedCookie = merged
                    currentOnLoginCookie(merged, "")
                  }
                } else {
                  statusMessage = "尚未检测到登录态，请完成登录后重试"
                }
              }
            }
        }
      }
    }

  LaunchedEffect(desktopMode, webView) {
    val view = webView ?: return@LaunchedEffect
    isLoading = true
    view.settings.userAgentString =
      if (desktopMode) DESKTOP_USER_AGENT else mobileUserAgent.ifBlank { view.settings.userAgentString }
    view.loadUrl(loginUrl)
  }

  DisposableEffect(webView) {
    onDispose {
      webView?.let { view ->
        view.stopLoading()
        view.destroy()
      }
    }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    PlatformHintBanner(text = spec.capabilitySummary, modifier = Modifier.padding(horizontal = 20.dp))

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      PlatformModeChip(text = "移动版", selected = !desktopMode, onClick = { desktopMode = false })
      PlatformModeChip(text = "桌面版", selected = desktopMode, onClick = { desktopMode = true })
      Spacer(modifier = Modifier.weight(1f))
      PlatformModeChip(
        text = "清缓存重登",
        selected = false,
        onClick = {
          webView?.let { view ->
            // Only this WebView's cache and history are cleared; cookies of other platforms stay.
            view.clearCache(true)
            view.clearHistory()
            isLoading = true
            statusMessage = "已清理网页缓存，正在重新加载登录页…"
            view.loadUrl(loginUrl)
          }
        },
      )
    }

    Spacer(modifier = Modifier.height(10.dp))

    PlatformStatusBanner(
      text = statusMessage,
      highlighted = detectedCookie != null,
      modifier = Modifier.padding(horizontal = 20.dp),
    )

    Spacer(modifier = Modifier.height(10.dp))

    val webShape = RoundedCornerShape(20.dp)
    Box(
      modifier =
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .padding(horizontal = 12.dp)
          .clip(webShape)
          .border(1.dp, palette.glassBorder, webShape),
      contentAlignment = Alignment.Center,
    ) {
      val view = webView
      if (view != null) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        if (isLoading) {
          CircularProgressIndicator(
            color = palette.accent,
            strokeWidth = 2.dp,
            modifier = Modifier.align(Alignment.Center).size(28.dp),
          )
        }
      } else {
        Column(
          modifier = Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = spec.displayName + " 登录页",
            color = palette.textSecondary,
            style = MaterialTheme.typography.titleSmall,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = "运行时会加载 " + loginUrl,
            color = palette.textTertiary,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    AccentPillButton(
      text = "提取并保存登录态",
      onClick = {
        val merged = webView?.let { extractMergedCookie(spec.cookieDomains) }.orEmpty()
        if (merged.isNotBlank() && MusicPlatformCatalog.hasValidAuthCookie(spec.platform, merged)) {
          detectedCookie = merged
          statusMessage = "已提取登录态，正在保存…"
          if (merged != submittedCookie) {
            submittedCookie = merged
            currentOnLoginCookie(merged, "")
          }
        } else {
          statusMessage = "还没有检测到登录态，请先完成登录或使用「手动 Cookie」"
        }
      },
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    )
  }
}

/**
 * Reads the cookies of every domain in [domains] and merges them into a single cookie header
 * string. Later non-empty values win, so the primary domain overrides shared cookies.
 */
private fun extractMergedCookie(domains: List<String>): String {
  val manager = CookieManager.getInstance()
  val merged = LinkedHashMap<String, String>()
  domains.forEach { domain ->
    val raw = runCatching { manager.getCookie(domain).orEmpty() }.getOrDefault("")
    raw.split(';').forEach { part ->
      val pair = part.trim()
      if (pair.isEmpty()) return@forEach
      val separator = pair.indexOf('=')
      if (separator <= 0) return@forEach
      val key = pair.substring(0, separator).trim()
      val value = pair.substring(separator + 1).trim()
      if (key.isNotEmpty() && value.isNotEmpty()) merged[key] = value
    }
  }
  return merged.entries.joinToString("; ") { entry -> entry.key + "=" + entry.value }
}

// ---------------------------------------------------------------------------------------------
// Manual cookie
// ---------------------------------------------------------------------------------------------

@Composable
private fun PlatformManualCookiePanel(
  spec: MusicPlatformSpec,
  existingAccount: PlatformAccount?,
  onLoginCookie: (cookie: String, customNickname: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  var cookie by remember { mutableStateOf("") }
  var nickname by remember(existingAccount?.nickname) {
    mutableStateOf(existingAccount?.nickname.orEmpty())
  }
  val requiredKeys = spec.requiredCookieKeys.joinToString(" / ")
  val valid = MusicPlatformCatalog.hasValidAuthCookie(spec.platform, cookie)

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .verticalScroll(rememberScrollState())
  ) {
    Text(
      text = "粘贴包含 " + requiredKeys + " 的完整 Cookie 字符串。",
      color = palette.textSecondary,
      style = MaterialTheme.typography.bodySmall,
    )

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
      value = nickname,
      onValueChange = { nickname = it },
      singleLine = true,
      label = { Text(text = "账号备注昵称（可选）", color = palette.textTertiary) },
      modifier = Modifier.fillMaxWidth(),
      colors = glassFieldColors(),
    )

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
      value = cookie,
      onValueChange = { cookie = it },
      singleLine = false,
      minLines = 5,
      modifier = Modifier.fillMaxWidth(),
      placeholder = { Text(text = spec.cookieHint, color = palette.textTertiary) },
      colors = glassFieldColors(),
    )

    if (!valid && cookie.isNotBlank()) {
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = "Cookie 中需要包含 " + requiredKeys,
        color = palette.statusError,
        style = MaterialTheme.typography.labelSmall,
      )
    }

    Spacer(modifier = Modifier.height(14.dp))

    AccentPillButton(
      text = "保存登录态",
      onClick = { onLoginCookie(cookie.trim(), nickname.trim()) },
      enabled = valid,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun glassFieldColors() =
  OutlinedTextFieldDefaults.colors(
    focusedBorderColor = EchoTheme.palette.accent,
    unfocusedBorderColor = EchoTheme.palette.glassBorder,
    focusedTextColor = EchoTheme.palette.textPrimary,
    unfocusedTextColor = EchoTheme.palette.textPrimary,
    cursorColor = EchoTheme.palette.accent,
  )

@Composable
private fun PlatformModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  Text(
    text = text,
    color = if (selected) palette.textPrimary else palette.textSecondary,
    style = MaterialTheme.typography.labelMedium,
    modifier =
      Modifier
        .clip(shape)
        .background(if (selected) palette.navActivePill else palette.glassCardFill)
        .border(
          1.dp,
          if (selected) palette.accent.copy(alpha = 0.5f) else palette.glassBorder,
          shape,
        )
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp),
  )
}

@Composable
private fun PlatformHintBanner(text: String, modifier: Modifier = Modifier) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(16.dp)
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = text,
      color = palette.textTertiary,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PlatformStatusBanner(
  text: String,
  highlighted: Boolean,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(16.dp)
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(shape)
        .background(
          if (highlighted) palette.statusOk.copy(alpha = 0.14f) else palette.glassCardFill
        )
        .border(
          1.dp,
          if (highlighted) palette.statusOk.copy(alpha = 0.4f) else palette.glassBorder,
          shape,
        )
        .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = text,
      color = if (highlighted) palette.statusOk else palette.textSecondary,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun PlatformLoginScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      PlatformLoginScreen(
        platform = MusicPlatform.QQ,
        existingAccount = null,
        onBack = {},
        onLoginCookie = { _, _ -> },
      )
    }
  }
}
