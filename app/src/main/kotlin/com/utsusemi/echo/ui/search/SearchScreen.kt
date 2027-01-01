package com.utsusemi.echo.ui.search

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.SearchCategory
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.isLiveRadio
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.SearchUiState
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.CircleGlassButton
import com.utsusemi.echo.ui.components.EmptyState
import com.utsusemi.echo.ui.components.ErrorState
import com.utsusemi.echo.ui.components.GlassChip
import com.utsusemi.echo.ui.components.LoadingState
import com.utsusemi.echo.ui.components.SectionHeader
import com.utsusemi.echo.ui.components.SongRowItem
import com.utsusemi.echo.ui.components.favoriteKey
import com.utsusemi.echo.ui.theme.EchoTheme
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme

/** Online search: pill input, hot keywords, persisted history and result rows. */
@Composable
fun SearchScreen(
  uiState: SearchUiState,
  history: List<String>,
  hotKeywords: List<String>,
  favorites: Set<String>,
  onBack: () -> Unit,
  onQueryChange: (String) -> Unit,
  onSubmit: (String?) -> Unit,
  onClearHistory: () -> Unit,
  onPlaySong: (Song, List<Song>) -> Unit,
  onToggleFavorite: (Song) -> Unit,
  onAddToPlaylist: (Song) -> Unit,
  modifier: Modifier = Modifier,
  loggedInPlatforms: Set<MusicPlatform> = emptySet(),
  onArtistClick: (Song) -> Unit = {},
  onSelectCategory: (SearchCategory) -> Unit = {},
) {
  val keyboard = LocalSoftwareKeyboardController.current
  val platformTabs = platformSearchTabs(EchoTheme.palette.accent, loggedInPlatforms)

  LaunchedEffect(platformTabs, uiState.category) {
    if (platformTabs.none { it.category == uiState.category }) {
      onSelectCategory(SearchCategory.ALL)
    }
  }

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
      Spacer(modifier = Modifier.width(10.dp))
      SearchInput(
        query = uiState.query,
        onQueryChange = onQueryChange,
        onSubmit = {
          keyboard?.hide()
          onSubmit(null)
        },
        modifier = Modifier.weight(1f),
      )
      Spacer(modifier = Modifier.width(10.dp))
      CircleGlassButton(
        icon = Icons.Filled.Search,
        contentDescription = "搜索",
        onClick = {
          keyboard?.hide()
          onSubmit(null)
        },
        tint = EchoTheme.palette.accent,
      )
    }

    LazyRow(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 20.dp),
      horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      items(platformTabs, key = { it.category }) { tab ->
        PlatformSearchTab(
          label = categoryLabel(tab.category),
          dotColor = tab.dotColor,
          selected = uiState.category == tab.category,
          onClick = { onSelectCategory(tab.category) },
        )
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    if (uiState.isLoading) {
      LoadingState(modifier = Modifier.fillMaxWidth(), message = "正在搜索…")
      return@Column
    }

    if (uiState.error != null) {
      ErrorState(
        message = uiState.error,
        onRetry = { onSubmit(null) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      )
      return@Column
    }

    val hasResults = uiState.results.isNotEmpty()
    val isRadio = uiState.category == SearchCategory.RADIO
    val showSuggestions = !hasResults && !isRadio && uiState.query.isBlank()

    if (showSuggestions) {
      Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        SectionHeader(title = "热门搜索")
        ChipFlow(
          items = hotKeywords,
          onClick = { keyword ->
            onQueryChange(keyword)
            onSubmit(keyword)
          },
        )
        if (history.isNotEmpty()) {
          SectionHeader(
            title = "搜索历史",
            action = {
              IconButton(onClick = onClearHistory) {
                Icon(
                  imageVector = Icons.Filled.Close,
                  contentDescription = "清空搜索历史",
                  tint = EchoTheme.palette.textTertiary,
                  modifier = Modifier.size(18.dp),
                )
              }
            },
          )
          ChipFlow(
            items = history,
            onClick = { keyword ->
              onQueryChange(keyword)
              onSubmit(keyword)
            },
          )
        }
      }
      return@Column
    }

    if (!hasResults) {
      if (isRadio && uiState.query.isBlank()) {
        EmptyState(message = "暂时没有可用的音乐电台，请稍后重试")
      } else {
        EmptyState(message = "没有找到与「${uiState.query}」相关的歌曲")
      }
      return@Column
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        Text(
          text =
            if (isRadio && uiState.query.isBlank()) {
              "音乐电台 · ${uiState.results.size} 个"
            } else {
              "${categoryLabel(uiState.category)} · 找到 ${uiState.results.size} 首"
            },
          color = EchoTheme.palette.textSecondary,
          style = MaterialTheme.typography.labelMedium,
        )
      }
      items(uiState.results, key = { "${it.source}:${it.id}" }) { song ->
        // Radio stations have no artist page, so they never show the artist chevron.
        val artistClick: (() -> Unit)? =
          if (song.isLiveRadio()) {
            null
          } else {
            { onArtistClick(song) }
          }
        SongRowItem(
          song = song,
          isFavorite = favorites.contains(favoriteKey(song)),
          onClick = { onPlaySong(song, uiState.results) },
          onToggleFavorite = { onToggleFavorite(song) },
          onAddToPlaylist = { onAddToPlaylist(song) },
          onArtistClick = artistClick,
        )
      }
    }
  }
}

/** One platform tab of the switcher: which category it selects and its signature dot color. */
private data class PlatformTabSpec(val category: SearchCategory, val dotColor: Color)

/**
 * The user-facing search scopes, in display order: built-in scopes are always visible, while
 * platform tabs appear dynamically once their corresponding platform account is logged in.
 */
private fun platformSearchTabs(
  accent: Color,
  loggedInPlatforms: Set<MusicPlatform>,
): List<PlatformTabSpec> =
  buildList {
    add(PlatformTabSpec(SearchCategory.ALL, accent))
    if (MusicPlatform.NETEASE in loggedInPlatforms) {
      add(PlatformTabSpec(SearchCategory.NETEASE, Color(0xFFE60026)))
    }
    if (MusicPlatform.KUGOU in loggedInPlatforms || MusicPlatform.KUGOU_CONCEPT in loggedInPlatforms) {
      add(PlatformTabSpec(SearchCategory.KUGOU, Color(0xFF2D8CF0)))
    }
    if (MusicPlatform.KUWO in loggedInPlatforms) {
      add(PlatformTabSpec(SearchCategory.KUWO, Color(0xFFF5B700)))
    }
    if (MusicPlatform.QQ in loggedInPlatforms) {
      add(PlatformTabSpec(SearchCategory.QQ, Color(0xFF1EC96F)))
    }
    add(PlatformTabSpec(SearchCategory.INSTRUMENTAL, Color(0xFFB39DDB)))
    add(PlatformTabSpec(SearchCategory.RADIO, Color(0xFF00D1B2)))
  }

/** Jargon-free tab labels; upstream provider names must never reach the UI. */
private fun categoryLabel(category: SearchCategory): String =
  when (category) {
    SearchCategory.ALL -> "综合"
    SearchCategory.NETEASE -> "网易云"
    SearchCategory.KUGOU -> "酷狗"
    SearchCategory.KUWO -> "酷我"
    SearchCategory.QQ -> "QQ音乐"
    SearchCategory.INSTRUMENTAL -> "纯音乐"
    SearchCategory.RADIO -> "音乐电台"
  }

/** Colored-dot platform tab: dot + label, with an underline bar while selected. */
@Composable
private fun PlatformSearchTab(
  label: String,
  dotColor: Color,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val palette = EchoTheme.palette
  Column(
    modifier = Modifier.clickable(onClick = onClick).padding(vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor))
      Text(
        text = label,
        color = if (selected) palette.textPrimary else palette.textSecondary,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Box(
      modifier =
        Modifier.width(24.dp)
          .height(2.5.dp)
          .clip(RoundedCornerShape(percent = 50))
          .background(if (selected) dotColor else Color.Transparent)
    )
  }
}

@Composable
private fun SearchInput(
  query: String,
  onQueryChange: (String) -> Unit,
  onSubmit: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(percent = 50)
  Row(
    modifier =
      modifier
        .height(44.dp)
        .clip(shape)
        .background(EchoTheme.palette.glassCardFill)
        .border(1.dp, EchoTheme.palette.glassBorder, shape)
        .padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BasicTextField(
      value = query,
      onValueChange = onQueryChange,
      singleLine = true,
      textStyle = LocalTextStyle.current.copy(color = EchoTheme.palette.textPrimary, fontSize = 15.sp),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
      modifier = Modifier.weight(1f),
      decorationBox = { inner ->
        if (query.isEmpty()) {
          Text(
            text = "搜索歌曲、歌手",
            color = EchoTheme.palette.textTertiary,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
        inner()
      },
    )
    if (query.isNotEmpty()) {
      IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(24.dp)) {
        Icon(
          imageVector = Icons.Filled.Close,
          contentDescription = "清除",
          tint = EchoTheme.palette.textTertiary,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

/** Simple wrapping row of chips (kept dependency-free on purpose). */
@Composable
private fun ChipFlow(items: List<String>, onClick: (String) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    items.chunked(3).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { keyword ->
          GlassChip(text = keyword, onClick = { onClick(keyword) })
        }
      }
    }
  }
}

/** Realistic NetEase results for the preview, matching the "周杰伦" sample query. */
private val previewNeteaseResults: List<Song> =
  listOf(
    Song(
      id = "186016",
      title = "晴天",
      artist = "周杰伦",
      album = "叶惠美",
      coverUrl = "https://p1.music.126.net/sample-cover-1.jpg",
      durationMs = 269_000L,
    ),
    Song(
      id = "186020",
      title = "稻香",
      artist = "周杰伦",
      album = "魔杰座",
      coverUrl = "https://p1.music.126.net/sample-cover-2.jpg",
      durationMs = 223_000L,
    ),
    Song(
      id = "186024",
      title = "七里香",
      artist = "周杰伦",
      album = "七里香",
      coverUrl = "https://p1.music.126.net/sample-cover-3.jpg",
      durationMs = 299_000L,
    ),
    Song(
      id = "186028",
      title = "夜曲",
      artist = "周杰伦",
      album = "十一月的萧邦",
      coverUrl = "https://p1.music.126.net/sample-cover-4.jpg",
      durationMs = 227_000L,
    ),
    Song(
      id = "186032",
      title = "青花瓷",
      artist = "周杰伦",
      album = "我很忙",
      coverUrl = "https://p1.music.126.net/sample-cover-5.jpg",
      durationMs = 239_000L,
    ),
  )

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun SearchScreenPreview() {
  KongchanYuxiangTheme {
    AmbientBackground {
      SearchScreen(
        uiState =
          SearchUiState(
            query = "周杰伦",
            results = previewNeteaseResults,
            category = SearchCategory.NETEASE,
          ),
        history = listOf("周杰伦", "ヨルシカ", "米津玄師"),
        hotKeywords = listOf("高橋優", "シャイトープ", "哭泣少女乐队", "周杰伦", "米津玄師", "毛不易"),
        favorites = SampleData.favoriteKeys,
        onBack = {},
        onQueryChange = {},
        onSubmit = {},
        onClearHistory = {},
        onPlaySong = { _, _ -> },
        onToggleFavorite = {},
        onAddToPlaylist = {},
        loggedInPlatforms =
          setOf(
            MusicPlatform.NETEASE,
            MusicPlatform.KUGOU,
            MusicPlatform.KUWO,
            MusicPlatform.QQ,
          ),
        onArtistClick = {},
        onSelectCategory = {},
      )
    }
  }
}
