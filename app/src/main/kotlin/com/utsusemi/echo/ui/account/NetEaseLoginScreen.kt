package com.utsusemi.echo.ui.account

import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.utsusemi.echo.ui.NetEaseQrUiState
import com.utsusemi.echo.ui.components.AccentPillButton
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.theme.EchoTheme
import kotlinx.coroutines.delay

private const val NETEASE_HOST = "https://music.163.com"
private const val MOBILE_LOGIN_URL = "https://music.163.com/m/login"
private const val DESKTOP_LOGIN_URL = "https://music.163.com/#/login"

private const val QR_SIZE_PX = 512
private val QrModuleColor = Color(0xFF111827)
private const val QR_MODULE_ARGB = 0xFF111827.toInt()
private const val QR_BACKGROUND_ARGB = 0xFFFFFFFF.toInt()

/** Login methods offered by [NetEaseLoginScreen]. */
private enum class LoginTab(val label: String) {
  QR("扫码登录"),
  WEB("网页登录"),
  MANUAL("手动 Cookie"),
}

/**
 * 网易云音乐登录 with three methods side by side: an on-device QR code (default), the embedded
 * WebView that captures the MUSIC_U cookie, and manual cookie paste.
 */
@Composable
fun NetEaseLoginScreen(
  qrState: NetEaseQrUiState,
  onStartQrLogin: () -> Unit,
  onStopQrLogin: () -> Unit,
  onBack: () -> Unit,
  onLoginCookie: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  var tab by remember { mutableStateOf(LoginTab.QR) }

  val currentOnStartQrLogin by rememberUpdatedState(onStartQrLogin)
  val currentOnStopQrLogin by rememberUpdatedState(onStopQrLogin)
  val currentOnBack by rememberUpdatedState(onBack)

  // Start polling while the QR tab is active; stop as soon as the tab changes or the screen leaves.
  LaunchedEffect(tab) {
    if (tab == LoginTab.QR) currentOnStartQrLogin()
  }
  DisposableEffect(tab) {
    onDispose {
      if (tab == LoginTab.QR) currentOnStopQrLogin()
    }
  }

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
        text = "网易云音乐登录",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      CircleGlassButton(
        icon = Icons.Filled.Edit,
        contentDescription = "手动 Cookie",
        onClick = { tab = LoginTab.MANUAL },
        tint = palette.accent,
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      LoginTab.entries.forEach { entry ->
        ModeChip(text = entry.label, selected = tab == entry, onClick = { tab = entry })
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    when (tab) {
      LoginTab.QR ->
        QrLoginPanel(
          qrState = qrState,
          onRetry = currentOnStartQrLogin,
          onBack = currentOnBack,
          modifier = Modifier.weight(1f),
        )
      LoginTab.WEB ->
        WebLoginPanel(onLoginCookie = onLoginCookie, modifier = Modifier.weight(1f))
      LoginTab.MANUAL ->
        ManualCookiePanel(onLoginCookie = onLoginCookie, modifier = Modifier.weight(1f))
    }

    Spacer(modifier = Modifier.height(16.dp))
  }
}

// ---------------------------------------------------------------------------------------------
// QR code login
// ---------------------------------------------------------------------------------------------

@Composable
private fun QrLoginPanel(
  qrState: NetEaseQrUiState,
  onRetry: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val currentOnBack by rememberUpdatedState(onBack)
  var successMessage by remember { mutableStateOf("") }

  val ready = qrState as? NetEaseQrUiState.Ready
  val qrBitmap =
    remember(ready?.qrUrl) { ready?.qrUrl?.takeIf { it.isNotBlank() }?.let(::generateQrBitmap) }

  // A successful scan already saved the account in the repository: tell the user and pop back.
  LaunchedEffect(qrState) {
    val success = qrState as? NetEaseQrUiState.Success ?: return@LaunchedEffect
    successMessage =
      if (success.account.nickname.isNotBlank()) {
        "登录成功：" + success.account.nickname
      } else {
        "登录成功，正在返回…"
      }
    delay(700)
    currentOnBack()
  }

  val expired = ready?.statusCode == 800
  val failed = qrState is NetEaseQrUiState.Error
  val statusText =
    when (qrState) {
      is NetEaseQrUiState.Ready -> qrState.statusText
      NetEaseQrUiState.Loading -> "正在获取二维码…"
      NetEaseQrUiState.Idle -> "正在准备二维码…"
      is NetEaseQrUiState.Error -> qrState.message
      is NetEaseQrUiState.Success -> successMessage.ifBlank { "登录成功" }
    }

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    val cardShape = RoundedCornerShape(24.dp)
    Box(
      modifier =
        Modifier
          .size(220.dp)
          .clip(cardShape)
          .background(Color.White)
          .padding(16.dp),
      contentAlignment = Alignment.Center,
    ) {
      if (qrBitmap != null) {
        Image(
          bitmap = qrBitmap,
          contentDescription = "网易云音乐登录二维码",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        CircularProgressIndicator(
          color = palette.accent,
          strokeWidth = 2.dp,
          modifier = Modifier.size(28.dp),
        )
      }

      if (expired || failed) {
        Box(
          modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.92f)),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = if (expired) "二维码已过期" else "二维码不可用",
              color = QrModuleColor,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(10.dp))
            AccentPillButton(
              text = if (expired) "刷新二维码" else "重试",
              onClick = onRetry,
              leadingIcon = Icons.Filled.Refresh,
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    StatusBanner(text = statusText, highlighted = qrState is NetEaseQrUiState.Success)

    if (ready != null && ready.statusCode == 802) {
      Spacer(modifier = Modifier.height(12.dp))
      val scannedShape = RoundedCornerShape(16.dp)
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(scannedShape)
            .background(palette.glassCardFill)
            .border(1.dp, palette.glassBorder, scannedShape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (ready.scannedAvatarUrl.isNotBlank()) {
          AsyncImage(
            model = ready.scannedAvatarUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(CircleShape),
          )
          Spacer(modifier = Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = ready.scannedNickname.ifBlank { "已扫码" },
            color = palette.textPrimary,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "请在手机网易云确认登录",
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    Text(
      text = "打开手机网易云音乐 App，使用「扫一扫」扫描上方二维码。",
      color = palette.textTertiary,
      style = MaterialTheme.typography.labelMedium,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

/** Renders [content] into a square QR bitmap entirely on device. */
private fun generateQrBitmap(content: String): ImageBitmap? =
  runCatching {
      val hints = mapOf<EncodeHintType, Any>(EncodeHintType.MARGIN to 1)
      val matrix =
        QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, QR_SIZE_PX, QR_SIZE_PX, hints)
      val pixels = IntArray(QR_SIZE_PX * QR_SIZE_PX)
      for (y in 0 until QR_SIZE_PX) {
        val rowOffset = y * QR_SIZE_PX
        for (x in 0 until QR_SIZE_PX) {
          pixels[rowOffset + x] = if (matrix.get(x, y)) QR_MODULE_ARGB else QR_BACKGROUND_ARGB
        }
      }
      Bitmap.createBitmap(pixels, QR_SIZE_PX, QR_SIZE_PX, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    .getOrNull()

// ---------------------------------------------------------------------------------------------
// WebView login
// ---------------------------------------------------------------------------------------------

@Composable
private fun WebLoginPanel(onLoginCookie: (String) -> Unit, modifier: Modifier = Modifier) {
  val palette = EchoTheme.palette
  val context = LocalContext.current
  val currentOnLoginCookie by rememberUpdatedState(onLoginCookie)

  var desktopMode by remember { mutableStateOf(false) }
  var isLoading by remember { mutableStateOf(true) }
  var detectedCookie by remember { mutableStateOf<String?>(null) }
  var submittedCookie by remember { mutableStateOf<String?>(null) }
  var statusMessage by remember { mutableStateOf("请在下方完成网易云音乐登录，登录成功后会自动提取登录态") }

  val loginUrl = if (desktopMode) DESKTOP_LOGIN_URL else MOBILE_LOGIN_URL

  val webView =
    remember {
      WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient =
          object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
              isLoading = false
              val cookie = CookieManager.getInstance().getCookie(NETEASE_HOST).orEmpty()
              if (cookie.contains("MUSIC_U=")) {
                detectedCookie = cookie
                statusMessage = "已检测到登录态，正在保存…"
                if (cookie != submittedCookie) {
                  submittedCookie = cookie
                  currentOnLoginCookie(cookie)
                }
              }
            }
          }
      }
    }

  LaunchedEffect(desktopMode) {
    isLoading = true
    webView.loadUrl(loginUrl)
  }

  DisposableEffect(webView) {
    onDispose {
      webView.stopLoading()
      webView.destroy()
    }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      ModeChip(text = "移动版", selected = !desktopMode, onClick = { desktopMode = false })
      ModeChip(text = "桌面版", selected = desktopMode, onClick = { desktopMode = true })
    }

    Spacer(modifier = Modifier.height(8.dp))

    StatusBanner(text = statusMessage, highlighted = detectedCookie != null)

    Spacer(modifier = Modifier.height(10.dp))

    val webShape = RoundedCornerShape(20.dp)
    Box(
      modifier =
        Modifier
          .weight(1f)
          .fillMaxWidth()
          .padding(horizontal = 12.dp)
          .clip(webShape)
          .border(1.dp, palette.glassBorder, webShape)
    ) {
      AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
      if (isLoading) {
        CircularProgressIndicator(
          color = palette.accent,
          strokeWidth = 2.dp,
          modifier = Modifier.align(Alignment.Center).size(28.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    AccentPillButton(
      text = "提取并保存登录态",
      onClick = {
        val cookie = CookieManager.getInstance().getCookie(NETEASE_HOST).orEmpty()
        if (cookie.contains("MUSIC_U=")) {
          detectedCookie = cookie
          statusMessage = "已提取登录态，正在保存…"
          if (cookie != submittedCookie) {
            submittedCookie = cookie
            currentOnLoginCookie(cookie)
          }
        } else {
          statusMessage = "还没有检测到 MUSIC_U，请先完成登录或使用「手动 Cookie」"
        }
      },
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    )
  }
}

// ---------------------------------------------------------------------------------------------
// Manual cookie
// ---------------------------------------------------------------------------------------------

@Composable
private fun ManualCookiePanel(onLoginCookie: (String) -> Unit, modifier: Modifier = Modifier) {
  val palette = EchoTheme.palette
  var cookie by remember { mutableStateOf("") }
  val valid = cookie.contains("MUSIC_U=")

  Column(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
    Text(
      text = "粘贴包含 MUSIC_U=... 的完整 Cookie 字符串。",
      color = palette.textSecondary,
      style = MaterialTheme.typography.bodySmall,
    )
    Spacer(modifier = Modifier.height(10.dp))
    OutlinedTextField(
      value = cookie,
      onValueChange = { cookie = it },
      singleLine = false,
      minLines = 5,
      modifier = Modifier.fillMaxWidth(),
      placeholder = { Text("MUSIC_U=xxxx; __csrf=xxxx", color = palette.textTertiary) },
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = palette.accent,
          unfocusedBorderColor = palette.glassBorder,
          focusedTextColor = palette.textPrimary,
          unfocusedTextColor = palette.textPrimary,
          cursorColor = palette.accent,
        ),
    )
    if (!valid && cookie.isNotBlank()) {
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = "Cookie 中需要包含 MUSIC_U=",
        color = palette.statusError,
        style = MaterialTheme.typography.labelSmall,
      )
    }
    Spacer(modifier = Modifier.height(14.dp))
    AccentPillButton(
      text = "保存登录态",
      onClick = { onLoginCookie(cookie.trim()) },
      enabled = valid,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun ModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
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
private fun StatusBanner(text: String, highlighted: Boolean, modifier: Modifier = Modifier) {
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
