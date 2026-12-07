package com.utsusemi.echo.ui.settings

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utsusemi.echo.data.CustomSourceParser
import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.CustomSourceType
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.theme.EchoTheme

private val LX_QUALITY_OPTIONS = listOf("128k", "320k", "flac")

/**
 * 自定义音源: import LX `.js` scripts or JSON configs from a file / pasted text / a link, add or
 * edit HTTP template sources manually, and test them.
 */
@Composable
fun CustomSourceScreen(
  sources: List<CustomAudioSource>,
  testingSourceId: String?,
  testResults: Map<String, Pair<Boolean, String>>,
  onBack: () -> Unit,
  onImportContent: (String, String) -> Unit,
  onImportUrl: (String) -> Unit,
  onSaveSource: (CustomAudioSource) -> Unit,
  onDeleteSource: (String) -> Unit,
  onToggleSource: (String) -> Unit,
  onTestSource: (CustomAudioSource) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = EchoTheme.palette
  val context = LocalContext.current

  var showPasteDialog by remember { mutableStateOf(false) }
  var showUrlDialog by remember { mutableStateOf(false) }
  var editing by remember { mutableStateOf<CustomAudioSource?>(null) }
  var showEditor by remember { mutableStateOf(false) }
  var inspectingScript by remember { mutableStateOf<CustomAudioSource?>(null) }

  val fileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      val fileName = queryDisplayName(context.contentResolver, uri)
      val text =
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
          }
          .getOrNull()
          .orEmpty()
      if (text.isNotBlank()) onImportContent(text, fileName)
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
        text = "自定义音源",
        color = palette.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      CircleGlassButton(
        icon = Icons.Filled.Add,
        contentDescription = "手动添加音源",
        onClick = {
          editing = null
          showEditor = true
        },
        tint = palette.accent,
      )
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Text(
          text = "快速导入",
          color = palette.textSecondary,
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.padding(start = 4.dp),
        )
      }

      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          ImportActionCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Filled.ContentPaste,
            title = "粘贴脚本 / JSON",
            onClick = { showPasteDialog = true },
          )
          ImportActionCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Filled.FolderOpen,
            title = "导入本地 .js / .json",
            onClick = {
              // "*/*" keeps .js files such as 星海音乐源.js selectable in every file picker.
              fileLauncher.launch(arrayOf("*/*"))
            },
          )
          ImportActionCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Filled.CloudDownload,
            title = "在线 .js / .json 链接",
            onClick = { showUrlDialog = true },
          )
        }
      }

      item {
        Text(
          text = "已保存音源（" + sources.count { it.enabled } + " 个已启用）",
          color = palette.textSecondary,
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.padding(start = 4.dp, top = 6.dp),
        )
      }

      if (sources.isEmpty()) {
        item { EmptyState(message = "还没有自定义音源，先导入或手动添加一个吧") }
      } else {
        items(sources, key = { it.id }) { source ->
          val isTesting = testingSourceId == source.id
          val testResult = testResults[source.id]
          if (source.sourceType == CustomSourceType.LX_JS_SCRIPT) {
            LxScriptSourceCard(
              source = source,
              isTesting = isTesting,
              testResult = testResult,
              onToggle = { onToggleSource(source.id) },
              onTest = { onTestSource(source) },
              onInspect = { inspectingScript = source },
              onDelete = { onDeleteSource(source.id) },
            )
          } else {
            SourceCard(
              source = source,
              isTesting = isTesting,
              testResult = testResult,
              onToggle = { onToggleSource(source.id) },
              onTest = { onTestSource(source) },
              onEdit = {
                editing = source
                showEditor = true
              },
              onDelete = { onDeleteSource(source.id) },
            )
          }
        }
      }
    }
  }

  if (showPasteDialog) {
    PasteImportDialog(
      onDismiss = { showPasteDialog = false },
      onConfirm = { raw ->
        onImportContent(raw, "")
        showPasteDialog = false
      },
    )
  }

  if (showUrlDialog) {
    UrlImportDialog(
      onDismiss = { showUrlDialog = false },
      onConfirm = { url ->
        onImportUrl(url)
        showUrlDialog = false
      },
    )
  }

  if (showEditor) {
    SourceEditorDialog(
      initial = editing,
      onDismiss = { showEditor = false },
      onConfirm = { source ->
        onSaveSource(source)
        showEditor = false
      },
    )
  }

  val script = inspectingScript
  if (script != null) {
    LxScriptInfoDialog(
      source = script,
      onDismiss = { inspectingScript = null },
      onConfirmQuality = { quality ->
        onSaveSource(script.copy(quality = quality))
        inspectingScript = null
      },
    )
  }
}

/** Reads the user-visible file name of [uri] so imported `.js` scripts keep their name. */
private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String {
  val fromResolver =
    runCatching {
        resolver
          .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
          ?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
          }
      }
      .getOrNull()
  return fromResolver?.takeIf { it.isNotBlank() }
    ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
}

@Composable
private fun ImportActionCard(
  modifier: Modifier = Modifier,
  icon: ImageVector,
  title: String,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(20.dp)
  Column(
    modifier =
      modifier
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = palette.accent,
      modifier = Modifier.size(22.dp),
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = title,
      color = palette.textPrimary,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun SourceCard(
  source: CustomAudioSource,
  isTesting: Boolean,
  testResult: Pair<Boolean, String>?,
  onToggle: () -> Unit,
  onTest: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .padding(14.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = source.name,
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = source.urlTemplate,
          color = palette.textTertiary,
          style = MaterialTheme.typography.bodySmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      SourceSwitch(checked = source.enabled, onToggle = onToggle)
    }

    Spacer(modifier = Modifier.height(8.dp))

    Text(
      text =
        "音质 " +
          source.quality +
          if (source.urlJsonPath.isNotBlank()) " · 路径 " + source.urlJsonPath else "",
      color = palette.textSecondary,
      style = MaterialTheme.typography.labelSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SmallGlassButton(text = if (isTesting) "测试中…" else "测试", onClick = onTest, enabled = !isTesting)
      if (isTesting) {
        CircularProgressIndicator(
          color = palette.accent,
          strokeWidth = 2.dp,
          modifier = Modifier.size(16.dp),
        )
      }
      Spacer(modifier = Modifier.weight(1f))
      SmallGlassButton(text = "编辑", onClick = onEdit, icon = Icons.Filled.Edit)
      SmallGlassButton(text = "删除", onClick = onDelete, icon = Icons.Filled.Delete)
    }

    TestResultBadge(testResult)
  }
}

/** Card for a LX Music `.js` script source: metadata badge, description preview, test + delete. */
@Composable
private fun LxScriptSourceCard(
  source: CustomAudioSource,
  isTesting: Boolean,
  testResult: Pair<Boolean, String>?,
  onToggle: () -> Unit,
  onTest: () -> Unit,
  onInspect: () -> Unit,
  onDelete: () -> Unit,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(22.dp)
  val meta = listOf(source.version, source.author).filter { it.isNotBlank() }.joinToString(" · ")

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.glassCardFill)
        .border(1.dp, palette.glassBorder, shape)
        .padding(14.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = source.name,
          color = palette.textPrimary,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "LX JS",
            color = palette.onAccent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier =
              Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(palette.accent)
                .padding(horizontal = 8.dp, vertical = 2.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = meta.ifBlank { "洛雪脚本音源" },
            color = palette.textTertiary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      SourceSwitch(checked = source.enabled, onToggle = onToggle)
    }

    if (source.description.isNotBlank()) {
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = source.description,
        color = palette.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Spacer(modifier = Modifier.height(8.dp))

    Text(
      text = "音质 " + source.quality,
      color = palette.textSecondary,
      style = MaterialTheme.typography.labelSmall,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SmallGlassButton(text = if (isTesting) "测试中…" else "测试", onClick = onTest, enabled = !isTesting)
      if (isTesting) {
        CircularProgressIndicator(
          color = palette.accent,
          strokeWidth = 2.dp,
          modifier = Modifier.size(16.dp),
        )
      }
      Spacer(modifier = Modifier.weight(1f))
      SmallGlassButton(text = "信息", onClick = onInspect, icon = Icons.Filled.Edit)
      SmallGlassButton(text = "删除", onClick = onDelete, icon = Icons.Filled.Delete)
    }

    TestResultBadge(testResult)
  }
}

@Composable
private fun SourceSwitch(checked: Boolean, onToggle: () -> Unit) {
  val palette = EchoTheme.palette
  Switch(
    checked = checked,
    onCheckedChange = { onToggle() },
    colors =
      SwitchDefaults.colors(
        checkedThumbColor = palette.accent,
        checkedTrackColor = palette.navActivePill,
        uncheckedThumbColor = palette.textTertiary,
        uncheckedTrackColor = palette.glassChip,
      ),
  )
}

@Composable
private fun TestResultBadge(testResult: Pair<Boolean, String>?) {
  val palette = EchoTheme.palette
  if (testResult == null) return
  Spacer(modifier = Modifier.height(10.dp))
  val ok = testResult.first
  val badgeShape = RoundedCornerShape(percent = 50)
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(badgeShape)
        .background(
          if (ok) palette.statusOk.copy(alpha = 0.14f) else palette.statusError.copy(alpha = 0.14f)
        )
        .border(
          1.dp,
          if (ok) palette.statusOk.copy(alpha = 0.4f) else palette.statusError.copy(alpha = 0.4f),
          badgeShape,
        )
        .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
      contentDescription = null,
      tint = if (ok) palette.statusOk else palette.statusError,
      modifier = Modifier.size(16.dp),
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = testResult.second,
      color = if (ok) palette.statusOk else palette.statusError,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun SmallGlassButton(
  text: String,
  onClick: () -> Unit,
  icon: ImageVector? = null,
  enabled: Boolean = true,
) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  Row(
    modifier =
      Modifier
        .clip(shape)
        .background(palette.glassChip)
        .border(1.dp, palette.glassBorder, shape)
        .clickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(14.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
    }
    Text(
      text = text,
      color = if (enabled) palette.textPrimary else palette.textTertiary,
      style = MaterialTheme.typography.labelMedium,
    )
  }
}

@Composable
private fun EchoTextField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  placeholder: String = "",
  singleLine: Boolean = true,
  minLines: Int = 1,
) {
  val palette = EchoTheme.palette
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    placeholder = { if (placeholder.isNotEmpty()) Text(placeholder, color = palette.textTertiary) },
    singleLine = singleLine,
    minLines = minLines,
    modifier = Modifier.fillMaxWidth(),
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.glassBorder,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = palette.textTertiary,
        focusedTextColor = palette.textPrimary,
        unfocusedTextColor = palette.textPrimary,
        cursorColor = palette.accent,
      ),
  )
}

@Composable
private fun PasteImportDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
  val palette = EchoTheme.palette
  var raw by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.glassCard,
    titleContentColor = palette.textPrimary,
    textContentColor = palette.textSecondary,
    title = { Text("粘贴脚本 / JSON") },
    text = {
      Column {
        EchoTextField(
          value = raw,
          onValueChange = { raw = it },
          label = "LX .js 脚本或 JSON 配置",
          placeholder = "可直接粘贴洛雪音乐源 .js 脚本，或单个对象 / 数组 / sources 包装对象",
          singleLine = false,
          minLines = 6,
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = { raw = CustomSourceParser.SAMPLE_IMPORT_JSON }) {
          Text("填入 JSON 示例", color = palette.accent)
        }
      }
    },
    confirmButton = {
      TextButton(onClick = { if (raw.isNotBlank()) onConfirm(raw) }, enabled = raw.isNotBlank()) {
        Text("导入", color = palette.accent)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
    },
  )
}

@Composable
private fun UrlImportDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
  val palette = EchoTheme.palette
  var url by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.glassCard,
    titleContentColor = palette.textPrimary,
    textContentColor = palette.textSecondary,
    title = { Text("在线 .js / .json 链接") },
    text = {
      EchoTextField(
        value = url,
        onValueChange = { url = it },
        label = "远程 .js / .json 地址",
        placeholder = "https://example.com/sources.json",
      )
    },
    confirmButton = {
      TextButton(
        onClick = { if (url.isNotBlank()) onConfirm(url.trim()) },
        enabled = url.isNotBlank(),
      ) {
        Text("导入", color = palette.accent)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
    },
  )
}

/** Read-only script overview with the only editable field: the requested audio quality. */
@Composable
private fun LxScriptInfoDialog(
  source: CustomAudioSource,
  onDismiss: () -> Unit,
  onConfirmQuality: (String) -> Unit,
) {
  val palette = EchoTheme.palette
  var quality by remember { mutableStateOf(source.quality.ifBlank { "320k" }) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.glassCard,
    titleContentColor = palette.textPrimary,
    textContentColor = palette.textSecondary,
    title = { Text(source.name) },
    text = {
      Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        InfoLine(label = "类型", value = "LX JS 脚本音源")
        InfoLine(label = "版本", value = source.version.ifBlank { "未知" })
        InfoLine(label = "作者", value = source.author.ifBlank { "未知" })
        InfoLine(label = "脚本大小", value = (source.scriptContent.length / 1024 + 1).toString() + " KB")
        if (source.description.isNotBlank()) {
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = source.description,
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = "音质",
          color = palette.textSecondary,
          style = MaterialTheme.typography.labelMedium,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          LX_QUALITY_OPTIONS.forEach { option ->
            QualityChip(
              text = option,
              selected = quality == option,
              onClick = { quality = option },
            )
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
          text = "脚本内容为只读，重新导入同名脚本即可更新。",
          color = palette.textTertiary,
          style = MaterialTheme.typography.labelSmall,
        )
      }
    },
    confirmButton = {
      TextButton(onClick = { onConfirmQuality(quality) }) { Text("保存", color = palette.accent) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("关闭", color = palette.textSecondary) }
    },
  )
}

@Composable
private fun InfoLine(label: String, value: String) {
  val palette = EchoTheme.palette
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      color = palette.textTertiary,
      style = MaterialTheme.typography.labelSmall,
      modifier = Modifier.width(64.dp),
    )
    Text(
      text = value,
      color = palette.textPrimary,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun QualityChip(text: String, selected: Boolean, onClick: () -> Unit) {
  val palette = EchoTheme.palette
  val shape = RoundedCornerShape(percent = 50)
  Text(
    text = text,
    color = if (selected) palette.onAccent else palette.textSecondary,
    style = MaterialTheme.typography.labelMedium,
    modifier =
      Modifier
        .clip(shape)
        .background(if (selected) palette.accent else palette.glassChip)
        .border(1.dp, if (selected) palette.accent else palette.glassBorder, shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 7.dp),
  )
}

@Composable
private fun SourceEditorDialog(
  initial: CustomAudioSource?,
  onDismiss: () -> Unit,
  onConfirm: (CustomAudioSource) -> Unit,
) {
  val palette = EchoTheme.palette
  var name by remember { mutableStateOf(initial?.name.orEmpty()) }
  var urlTemplate by remember { mutableStateOf(initial?.urlTemplate.orEmpty()) }
  var jsonPath by remember { mutableStateOf(initial?.urlJsonPath.orEmpty()) }
  var quality by remember { mutableStateOf(initial?.quality ?: "320") }
  var headers by remember {
    mutableStateOf(
      initial?.headers?.entries?.joinToString("\n") { entry -> entry.key + ": " + entry.value }.orEmpty()
    )
  }

  val canSave = name.isNotBlank() && urlTemplate.isNotBlank()

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = palette.glassCard,
    titleContentColor = palette.textPrimary,
    textContentColor = palette.textSecondary,
    title = { Text(if (initial == null) "添加音源" else "编辑音源") },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        EchoTextField(value = name, onValueChange = { name = it }, label = "名称")
        Spacer(modifier = Modifier.height(8.dp))
        EchoTextField(
          value = urlTemplate,
          onValueChange = { urlTemplate = it },
          label = "接口 URL 模板",
          placeholder = "https://api.example.com/song?id={id}&q={quality}",
        )
        Spacer(modifier = Modifier.height(8.dp))
        EchoTextField(
          value = jsonPath,
          onValueChange = { jsonPath = it },
          label = "JSON 提取路径（可选）",
          placeholder = "data.url",
        )
        Spacer(modifier = Modifier.height(8.dp))
        EchoTextField(value = quality, onValueChange = { quality = it }, label = "音质")
        Spacer(modifier = Modifier.height(8.dp))
        EchoTextField(
          value = headers,
          onValueChange = { headers = it },
          label = "自定义 Headers（可选）",
          placeholder = "Key: Value，每行一条",
          singleLine = false,
          minLines = 3,
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val trimmedName = name.trim()
          val trimmedUrl = urlTemplate.trim()
          onConfirm(
            CustomAudioSource(
              id =
                initial?.id
                  ?: "custom_" + Integer.toHexString((trimmedName + "|" + trimmedUrl).hashCode()),
              name = trimmedName,
              urlTemplate = trimmedUrl,
              urlJsonPath = jsonPath.trim(),
              headers = parseHeaders(headers),
              quality = quality.trim().ifEmpty { "320" },
              enabled = initial?.enabled ?: true,
            )
          )
        },
        enabled = canSave,
      ) {
        Text("保存", color = palette.accent)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
    },
  )
}

private fun parseHeaders(raw: String): Map<String, String> =
  raw
    .lines()
    .mapNotNull { line ->
      val trimmed = line.trim()
      if (trimmed.isEmpty()) return@mapNotNull null
      val separator = trimmed.indexOf(':')
      if (separator <= 0) return@mapNotNull null
      val key = trimmed.substring(0, separator).trim()
      val value = trimmed.substring(separator + 1).trim()
      if (key.isEmpty() || value.isEmpty()) null else key to value
    }
    .toMap()
