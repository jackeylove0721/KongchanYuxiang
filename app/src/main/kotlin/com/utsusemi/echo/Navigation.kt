package com.utsusemi.echo

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.utsusemi.echo.model.ArtistRef
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.MusicPlatformCatalog
import com.utsusemi.echo.model.PlayMode
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.SongMvInfo
import com.utsusemi.echo.model.UserPlaylist
import com.utsusemi.echo.model.resolvedArtists
import com.utsusemi.echo.model.songStorageKey
import com.utsusemi.echo.ui.AppViewModelFactory
import com.utsusemi.echo.ui.ArtistDetailViewModel
import com.utsusemi.echo.ui.HomeViewModel
import com.utsusemi.echo.ui.LibraryViewModel
import com.utsusemi.echo.ui.PlaylistDetailType
import com.utsusemi.echo.ui.PlaylistDetailViewModel
import com.utsusemi.echo.ui.SearchViewModel
import com.utsusemi.echo.ui.SettingsViewModel
import com.utsusemi.echo.ui.UpdateUiState
import com.utsusemi.echo.ui.account.AccountCenterScreen
import com.utsusemi.echo.ui.account.NetEaseLoginScreen
import com.utsusemi.echo.ui.account.PlatformLoginScreen
import com.utsusemi.echo.ui.artist.ArtistDetailScreen
import com.utsusemi.echo.ui.components.AddToPlaylistSheet
import com.utsusemi.echo.ui.components.AppUpdateDialog
import com.utsusemi.echo.ui.components.AmbientBackground
import com.utsusemi.echo.ui.components.ArtistPickerSheet
import com.utsusemi.echo.ui.components.EchoConnectSheet
import com.utsusemi.echo.ui.components.FloatingBottomNavBar
import com.utsusemi.echo.ui.components.FloatingMiniPlayer
import com.utsusemi.echo.ui.components.LocalCustomCovers
import com.utsusemi.echo.ui.components.PlayQueueSheet
import com.utsusemi.echo.ui.components.favoriteKey
import com.utsusemi.echo.ui.home.HomeScreen
import com.utsusemi.echo.ui.library.LibraryScreen
import com.utsusemi.echo.ui.library.LocalMusicScreen
import com.utsusemi.echo.ui.player.FullScreenPlayerOverlay
import com.utsusemi.echo.ui.player.MvPlayerOverlay
import com.utsusemi.echo.ui.playlist.PlaylistDetailScreen
import com.utsusemi.echo.ui.search.SearchScreen
import com.utsusemi.echo.ui.settings.CustomSourceScreen
import com.utsusemi.echo.ui.settings.SettingsScreen
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val TAB_COUNT = 3

/**
 * Stage 3 root: Navigation 3 back stack, a [HorizontalPager] hosting the three top-level tabs
 * (主页 / 歌单 / 设置), persistent floating chrome (mini player + bottom nav + in-app lyric island), the
 * full-screen player overlay, sheets and snackbar feedback.
 */
@Composable
fun MainNavigation(
  container: AppContainer = (LocalContext.current.applicationContext as EchoApp).container
) {
  val repository = container.musicRepository
  val player = container.playerController

  val backStack = rememberNavBackStack(MainTabs)
  val currentKey: NavKey = backStack.lastOrNull() ?: MainTabs
  val isTopLevel = currentKey is MainTabs

  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val factory = remember(container) { AppViewModelFactory(container) }
  // The pager lives above the back stack so popping a pushed screen returns to the exact page.
  val pagerState = rememberPagerState(pageCount = { TAB_COUNT })

  val playbackState by player.state.collectAsStateWithLifecycle()

  val homeViewModel: HomeViewModel = viewModel(factory = factory)
  val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()

  val searchViewModel: SearchViewModel = viewModel(factory = factory)
  val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
  val searchHistory by searchViewModel.history.collectAsStateWithLifecycle()

  val libraryViewModel: LibraryViewModel = viewModel(factory = factory)
  val favoriteSongs by libraryViewModel.favorites.collectAsStateWithLifecycle()
  val recentSongs by libraryViewModel.recent.collectAsStateWithLifecycle()
  val userPlaylists by libraryViewModel.userPlaylists.collectAsStateWithLifecycle()
  val neteasePlaylists by libraryViewModel.neteasePlaylists.collectAsStateWithLifecycle()
  val favoriteKeys = remember(favoriteSongs) { favoriteSongs.map(::favoriteKey).toSet() }
  val downloadedTracks by libraryViewModel.downloadedTracks.collectAsStateWithLifecycle()
  val activeDownloads by libraryViewModel.activeDownloads.collectAsStateWithLifecycle()
  val deviceLocalSongs by libraryViewModel.deviceLocalSongs.collectAsStateWithLifecycle()
  val isScanningLocal by libraryViewModel.isScanningLocal.collectAsStateWithLifecycle()
  val downloadedKeys = remember(downloadedTracks) { downloadedTracks.map { songStorageKey(it.song) }.toSet() }

  val detailViewModel: PlaylistDetailViewModel = viewModel(factory = factory)
  val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()
  // An online playlist counts as collected once it has been saved into the user's playlists.
  val isDetailCollected =
    remember(userPlaylists, detailState.type, detailState.id) {
      detailState.type == PlaylistDetailType.ONLINE &&
        userPlaylists.any { it.isCollectedOnline && it.id == detailState.id }
    }

  val artistViewModel: ArtistDetailViewModel = viewModel(factory = factory)
  val artistState by artistViewModel.uiState.collectAsStateWithLifecycle()

  val settingsViewModel: SettingsViewModel = viewModel(factory = factory)
  val appSettings by settingsViewModel.settings.collectAsStateWithLifecycle()
  val customCovers by settingsViewModel.customCovers.collectAsStateWithLifecycle()
  val customSources by settingsViewModel.customSources.collectAsStateWithLifecycle()
  val neteaseAccount by settingsViewModel.neteaseAccount.collectAsStateWithLifecycle()
  val platformAccounts by settingsViewModel.platformAccounts.collectAsStateWithLifecycle()
  val testingSourceId by settingsViewModel.testingSourceId.collectAsStateWithLifecycle()
  val customSourceTestResults by settingsViewModel.customSourceTestResults.collectAsStateWithLifecycle()
  val sourceActionMessage by settingsViewModel.sourceActionMessage.collectAsStateWithLifecycle()
  val qrState by settingsViewModel.qrState.collectAsStateWithLifecycle()
  val updateState by settingsViewModel.updateState.collectAsStateWithLifecycle()

  val connectState by container.echoConnectManager.uiState.collectAsStateWithLifecycle()

  var showFullPlayer by remember { mutableStateOf(false) }
  var showQueueSheet by remember { mutableStateOf(false) }
  var showConnectSheet by remember { mutableStateOf(false) }
  var songForPlaylist by remember { mutableStateOf<Song?>(null) }
  var artistsForPicker by remember { mutableStateOf<List<ArtistRef>>(emptyList()) }
  var activeMv by remember { mutableStateOf<SongMvInfo?>(null) }
  var isLoadingMv by remember { mutableStateOf(false) }

  fun notify(message: String) {
    scope.launch { snackbarHostState.showSnackbar(message) }
  }

  fun toggleFavorite(song: Song) {
    scope.launch {
      val added = repository.toggleFavorite(song)
      snackbarHostState.showSnackbar(if (added) "已添加到喜欢" else "已取消喜欢")
    }
  }

  fun addSongToPlaylist(playlist: UserPlaylist, song: Song) {
    scope.launch {
      repository.addSongToPlaylist(playlist.id, song)
      snackbarHostState.showSnackbar("已添加到「" + playlist.name + "」")
    }
  }

  fun createPlaylist(name: String) {
    scope.launch {
      val playlist = repository.createPlaylist(name)
      snackbarHostState.showSnackbar("已创建歌单「" + playlist.name + "」")
    }
  }

  fun popBack() {
    if (backStack.size > 1) backStack.removeLastOrNull()
  }

  fun openDetail(type: PlaylistDetailType, id: String, title: String, coverUrl: String) {
    backStack.add(PlaylistDetail(type.name, id, title, coverUrl))
  }

  fun navigateToArtist(artistId: String, artistName: String) {
    val top = currentKey as? ArtistDetail
    if (top != null && top.artistId == artistId && top.artistName == artistName) return
    backStack.add(ArtistDetail(artistId, artistName))
  }

  /** Opens the artist page directly, or the picker sheet when the song credits several artists. */
  fun openArtistForSong(song: Song) {
    val artists = song.resolvedArtists()
    if (artists.isEmpty()) {
      notify("没有找到这位歌手的信息")
    } else if (artists.size == 1) {
      navigateToArtist(artists.first().id, artists.first().name)
    } else {
      artistsForPicker = artists
    }
  }

  fun startHeartbeat(seedSong: Song?) {
    homeViewModel.startHeartbeatMode(seedSong) { _, message -> notify(message) }
  }

  // Silent startup check: only once per process, and only when the user opted in.
  var startupUpdateChecked by remember { mutableStateOf(false) }
  LaunchedEffect(appSettings.autoCheckUpdates) {
    if (!startupUpdateChecked && appSettings.autoCheckUpdates) {
      startupUpdateChecked = true
      settingsViewModel.checkForUpdates(silent = true)
    }
  }

  // Surface manual check results once, then drop the transient state.
  LaunchedEffect(updateState) {
    when (val state = updateState) {
      is UpdateUiState.UpToDate -> {
        snackbarHostState.showSnackbar("当前已是最新版本 v${state.currentVersion}")
        settingsViewModel.dismissUpdateDialog()
      }
      is UpdateUiState.Error ->
        if (!state.silent) {
          snackbarHostState.showSnackbar(state.message)
          settingsViewModel.dismissUpdateDialog()
        }
      else -> Unit
    }
  }

  // Load whichever detail destination is currently on top of the back stack.
  LaunchedEffect(currentKey) {
    when (val key = currentKey) {
      is PlaylistDetail -> {
        val type =
          PlaylistDetailType.entries.firstOrNull { it.name == key.typeName } ?: PlaylistDetailType.ONLINE
        detailViewModel.load(type, key.id, key.title, key.coverUrl)
      }
      is ArtistDetail -> artistViewModel.load(key.artistId, key.artistName)
      else -> Unit
    }
  }


  // Surface playback errors once, then clear them.
  LaunchedEffect(playbackState.errorMessage) {
    val message = playbackState.errorMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(message)
    player.clearError()
  }

  // Surface custom source import / save feedback.
  LaunchedEffect(sourceActionMessage) {
    val message = sourceActionMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(message)
    settingsViewModel.clearSourceActionMessage()
  }

  val showMiniPlayer = playbackState.currentSong != null
  val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val bottomInset =
    navBarInset +
      when {
        showMiniPlayer && isTopLevel -> 160.dp
        showMiniPlayer -> 92.dp
        isTopLevel -> 92.dp
        else -> 0.dp
      }

  CompositionLocalProvider(LocalCustomCovers provides customCovers) {
    Box(modifier = Modifier.fillMaxSize()) {
      AmbientBackground {
        NavDisplay(
          backStack = backStack,
          onBack = ::popBack,
          modifier = Modifier.fillMaxSize().padding(bottom = bottomInset),
          entryProvider =
            entryProvider {
              entry<MainTabs> {
                HorizontalPager(
                  state = pagerState,
                  beyondViewportPageCount = 1,
                  // Page switching is driven by tapping or sliding across the bottom bar so the
                  // horizontal carousels on Home keep their own swipe gestures.
                  userScrollEnabled = false,
                  modifier = Modifier.fillMaxSize(),
                ) { page ->
                  when (page) {
                    0 ->
                      HomeScreen(
                        uiState = homeState,
                        favorites = favoriteKeys,
                        onRefresh = homeViewModel::refresh,
                        onOpenSearch = { backStack.add(Search) },
                        onPlayDaily = homeViewModel::playDailyRecommendation,
                        onPlaySong = { song, queue -> homeViewModel.playSong(song, queue) },
                        onToggleFavorite = ::toggleFavorite,
                        onAddToPlaylist = { songForPlaylist = it },
                        onOpenPlaylist = { playlist ->
                          openDetail(
                            PlaylistDetailType.ONLINE,
                            playlist.id,
                            playlist.name,
                            playlist.coverUrl,
                          )
                        },
                        onArtistClick = ::openArtistForSong,
                      )
                    1 ->
                      LibraryScreen(
                        favorites = favoriteSongs,
                        recent = recentSongs,
                        queue = playbackState.queue,
                        playlists = userPlaylists,
                        neteaseAccount = neteaseAccount,
                        neteasePlaylists = neteasePlaylists,
                        onOpenFavorites = {
                          openDetail(PlaylistDetailType.FAVORITES, "favorites", "我的收藏", "")
                        },
                        onOpenRecent = {
                          openDetail(PlaylistDetailType.RECENT, "recent", "最近播放", "")
                        },
                        onOpenQueue = {
                          openDetail(PlaylistDetailType.QUEUE, "queue", "播放队列", "")
                        },
                        onOpenPlaylist = { playlist ->
                          openDetail(
                            PlaylistDetailType.USER_PLAYLIST,
                            playlist.id,
                            playlist.name,
                            playlist.coverUrl,
                          )
                        },
                        onCreatePlaylist = ::createPlaylist,
                        onDeletePlaylist = { playlist ->
                          libraryViewModel.deletePlaylist(playlist.id)
                          notify("已删除歌单「" + playlist.name + "」")
                        },
                        onOpenNetEasePlaylist = { playlist ->
                          openDetail(
                            PlaylistDetailType.ONLINE,
                            playlist.id,
                            playlist.name,
                            playlist.coverUrl,
                          )
                        },
                        onRefreshNetEasePlaylists = libraryViewModel::refreshNetEasePlaylists,
                        onStartHeartbeat = { startHeartbeat(null) },
                        isHeartbeatLoading = playbackState.isHeartbeatLoading,
                        localMusicCount = downloadedTracks.size + deviceLocalSongs.size,
                        onOpenLocalMusic = { backStack.add(LocalMusic) },
                        connectedDeviceCount = connectState.peers.size,
                        isRemoteControlling = connectState.activePeerId != null,
                        onOpenConnect = {
                          container.echoConnectManager.refreshPeers()
                          showConnectSheet = true
                        },
                      )
                    2 ->
                      SettingsScreen(
                        settings = appSettings,
                        neteaseAccount = neteaseAccount,
                        enabledCustomSourceCount = customSources.count { it.enabled },
                        onToggleBilingual = settingsViewModel::setShowBilingualLyrics,
                        onLyricFontScale = settingsViewModel::setLyricFontScale,
                        onToggleDynamicColor = settingsViewModel::setDynamicColorEnabled,
                        onOpenNetEaseLogin = { backStack.add(NetEaseLogin) },
                        onOpenCustomSources = { backStack.add(CustomSources) },
                        onLogoutNetEase = {
                          settingsViewModel.logoutNetEase()
                          notify("已退出网易云音乐账号")
                        },
                        onClearRecent = {
                          settingsViewModel.clearRecent()
                          notify("已清空最近播放")
                        },
                        onClearSearchHistory = {
                          settingsViewModel.clearSearchHistory()
                          notify("已清空搜索历史")
                        },
                        onToggleLyricIsland = { enabled ->
                          settingsViewModel.setLyricIslandEnabled(enabled)
                          notify(if (enabled) "已开启系统实况实时歌词" else "已关闭系统实况实时歌词")
                        },
                        customCoverCount = customCovers.size,
                        onClearCustomCovers = {
                          settingsViewModel.clearCustomCovers()
                          notify("已清空自定义专辑封面")
                        },
                        currentVersionName = settingsViewModel.currentVersionName,
                        updateState = updateState,
                        onCheckUpdates = { settingsViewModel.checkForUpdates(silent = false) },
                        onToggleAutoCheckUpdates = settingsViewModel::setAutoCheckUpdates,
                        onToggleReceiveBetaUpdates = settingsViewModel::setReceiveBetaUpdates,
                        onSaveUpdateConfig = { repo, mirror ->
                          settingsViewModel.setUpdateConfig(repo, mirror)
                          notify("已保存更新源设置")
                        },
                        onSelectPlaybackSourcePriority = settingsViewModel::setPlaybackSourcePriority,
                        platformAccounts = platformAccounts,
                        onOpenAccountCenter = { backStack.add(AccountCenter) },
                        onToggleAllowConcurrentPlayback = settingsViewModel::setAllowConcurrentPlayback,
                      )
                  }
                }
              }

              entry<Search> {
                SearchScreen(
                  uiState = searchState,
                  history = searchHistory,
                  hotKeywords = searchViewModel.hotKeywords,
                  favorites = favoriteKeys,
                  onBack = ::popBack,
                  onQueryChange = searchViewModel::onQueryChange,
                  onSubmit = { query -> searchViewModel.submitSearch(query) },
                  onClearHistory = {
                    searchViewModel.clearHistory()
                    notify("已清空搜索历史")
                  },
                  onPlaySong = { song, queue -> homeViewModel.playSong(song, queue) },
                  onToggleFavorite = ::toggleFavorite,
                  onAddToPlaylist = { songForPlaylist = it },
                  loggedInPlatforms = platformAccounts.filterValues { it.isLoggedIn }.keys,
                  onArtistClick = ::openArtistForSong,
                  onSelectCategory = searchViewModel::setCategory,
                )
              }

              entry<LocalMusic> {
                LocalMusicScreen(
                  downloadedTracks = downloadedTracks,
                  activeDownloads = activeDownloads,
                  deviceLocalSongs = deviceLocalSongs,
                  isScanningLocal = isScanningLocal,
                  favorites = favoriteKeys,
                  onBack = ::popBack,
                  onScanDeviceMusic = { libraryViewModel.scanLocalMusic() },
                  onPlaySong = { song, queue -> libraryViewModel.playLocalSongs(song, queue) },
                  onPlayAll = { songs ->
                    songs.firstOrNull()?.let { song -> libraryViewModel.playLocalSongs(song, songs) }
                  },
                  onToggleFavorite = ::toggleFavorite,
                  onAddToPlaylist = { songForPlaylist = it },
                  onCancelDownload = { songKey -> libraryViewModel.cancelDownload(songKey) },
                  onDeleteDownload = { songKey ->
                    libraryViewModel.deleteDownload(songKey)
                    notify("已删除本地下载")
                  },
                  onArtistClick = ::openArtistForSong,
                )
              }

              entry<PlaylistDetail> {
                PlaylistDetailScreen(
                  uiState = detailState,
                  favorites = favoriteKeys,
                  onBack = ::popBack,
                  onPlayAll = detailViewModel::playAll,
                  onPlaySong = { song -> detailViewModel.playSong(song) },
                  onToggleFavorite = ::toggleFavorite,
                  onAddToPlaylist = { songForPlaylist = it },
                  isCollected = isDetailCollected,
                  onCollect = {
                    if (isDetailCollected) {
                      notify("已经收藏过这个歌单了")
                    } else {
                      detailViewModel.collectOnlinePlaylist()
                      notify("已收藏歌单")
                    }
                  },
                  onRemoveSong = { song -> detailViewModel.removeSong(song.id) },
                  onArtistClick = ::openArtistForSong,
                )
              }

              entry<ArtistDetail> {
                ArtistDetailScreen(
                  uiState = artistState,
                  favorites = favoriteKeys,
                  onBack = ::popBack,
                  onPlayAllHotSongs = artistViewModel::playAllHotSongs,
                  onPlaySong = { song -> artistViewModel.playSong(song) },
                  onToggleFavorite = ::toggleFavorite,
                  onAddToPlaylist = { songForPlaylist = it },
                  onOpenAlbum = { album ->
                    openDetail(PlaylistDetailType.ALBUM, album.id, album.name, album.coverUrl)
                  },
                  onArtistClick = ::openArtistForSong,
                  onRetry = {
                    artistViewModel.load(
                      artistState.artistId,
                      artistState.artistName,
                      forceRefresh = true,
                    )
                  },
                )
              }

              entry<CustomSources> {
                CustomSourceScreen(
                  sources = customSources,
                  testingSourceId = testingSourceId,
                  testResults = customSourceTestResults,
                  onBack = ::popBack,
                  onImportContent = settingsViewModel::importCustomSourcesContent,
                  onImportUrl = settingsViewModel::importCustomSourcesUrl,
                  onSaveSource = settingsViewModel::saveCustomSource,
                  onDeleteSource = settingsViewModel::deleteCustomSource,
                  onToggleSource = settingsViewModel::toggleCustomSource,
                  onTestSource = settingsViewModel::testCustomSource,
                )
              }

              entry<NetEaseLogin> {
                NetEaseLoginScreen(
                  qrState = qrState,
                  onStartQrLogin = settingsViewModel::startNetEaseQrLogin,
                  onStopQrLogin = settingsViewModel::stopNetEaseQrLogin,
                  onBack = ::popBack,
                  onLoginCookie = { cookie ->
                    settingsViewModel.loginNetEaseCookie(cookie) { result ->
                      result
                        .onSuccess { account ->
                          notify(
                            if (account.nickname.isNotBlank()) "已登录网易云音乐：" + account.nickname
                            else "已登录网易云音乐"
                          )
                          popBack()
                        }
                        .onFailure { notify("登录失败，请检查 Cookie 后重试") }
                    }
                  },
                )
              }

              entry<AccountCenter> {
                AccountCenterScreen(
                  accounts = platformAccounts,
                  onBack = ::popBack,
                  onOpenPlatformLogin = { platform ->
                    if (platform == MusicPlatform.NETEASE) {
                      backStack.add(NetEaseLogin)
                    } else {
                      backStack.add(PlatformLogin(platform.name))
                    }
                  },
                  onLogoutPlatform = { platform ->
                    settingsViewModel.logoutPlatform(platform)
                    notify("已退出" + MusicPlatformCatalog.specOf(platform).displayName + "账号")
                  },
                )
              }

              entry<PlatformLogin> { key ->
                val platform =
                  MusicPlatform.entries.firstOrNull { it.name == key.platformName }
                    ?: MusicPlatform.QQ
                PlatformLoginScreen(
                  platform = platform,
                  existingAccount = platformAccounts[platform],
                  onBack = ::popBack,
                  onLoginCookie = { cookie, nickname ->
                    settingsViewModel.loginPlatformWithCookie(platform, cookie, nickname) { result ->
                      result
                        .onSuccess { account ->
                          notify(
                            "已登录 " +
                              MusicPlatformCatalog.specOf(platform).displayName +
                              "：" +
                              account.nickname.ifBlank { "登录成功" }
                          )
                          popBack()
                        }
                        .onFailure { notify(it.message ?: "保存登录态失败") }
                    }
                  },
                )
              }
            },
        )
      }

      // Persistent floating chrome.
      Column(
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .padding(bottom = navBarInset),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (showMiniPlayer) {
          FloatingMiniPlayer(
            playbackState = playbackState,
            onClick = { showFullPlayer = true },
            onTogglePlayPause = player::togglePlayPause,
            onNext = player::skipNext,
          )
        }
        if (isTopLevel) {
          FloatingBottomNavBar(
            selectedIndex = pagerState.currentPage.coerceIn(0, TAB_COUNT - 1),
            onSelectIndex = { index ->
              scope.launch {
                pagerState.animateScrollToPage(
                  page = index,
                  animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                )
              }
            },
            pagerProgress =
              (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, (TAB_COUNT - 1).toFloat()),
            onDragPageFraction = { fraction ->
              val clamped = fraction.coerceIn(0f, (TAB_COUNT - 1).toFloat())
              val nearest = clamped.roundToInt().coerceIn(0, TAB_COUNT - 1)
              val offset = (clamped - nearest).coerceIn(-0.5f, 0.5f)
              scope.launch { pagerState.scrollToPage(nearest, offset) }
            },
          )
        }
      }


      FullScreenPlayerOverlay(
        visible = showFullPlayer,
        playbackState = playbackState,
        settings = appSettings,
        isFavorite = playbackState.currentSong?.let { favoriteKeys.contains(favoriteKey(it)) } == true,
        onDismiss = { showFullPlayer = false },
        onTogglePlayPause = player::togglePlayPause,
        onNext = player::skipNext,
        onPrevious = player::skipPrevious,
        onSeek = player::seekTo,
        onCyclePlayMode = { player.cyclePlayMode() },
        // Silent on purpose: FullScreenPlayer shows its own bottom banner confirmation.
        onToggleFavorite = {
          playbackState.currentSong?.let { song -> scope.launch { repository.toggleFavorite(song) } }
        },
        onAddToPlaylist = { playbackState.currentSong?.let { songForPlaylist = it } },
        onOpenQueue = { showQueueSheet = true },
        onArtistClick = { song ->
          showFullPlayer = false
          openArtistForSong(song)
        },
        onImportLocalCover = { uri, applyToAlbum ->
          playbackState.currentSong?.let { song ->
            settingsViewModel.importLocalCover(song, uri, applyToAlbum) { result ->
              result
                .onSuccess { notify("已更新专辑封面") }
                .onFailure { notify("导入封面失败，请重试") }
            }
          }
        },
        onApplyCoverUrl = { url, applyToAlbum ->
          playbackState.currentSong?.let { song ->
            settingsViewModel.setCustomCoverUrl(song, url, applyToAlbum) { result ->
              result
                .onSuccess { notify("已应用封面链接") }
                .onFailure { notify(it.message ?: "封面链接无效，请检查后重试") }
            }
          }
        },
        onResetCover = { resetAlbumToo ->
          playbackState.currentSong?.let { song ->
            settingsViewModel.resetCustomCover(song, resetAlbumToo)
            notify("已恢复默认封面")
          }
        },
        onOpenAlbum = { song ->
          scope.launch {
            val albumId = repository.resolveAlbumId(song)
            if (!albumId.isNullOrBlank()) {
              showFullPlayer = false
              openDetail(
                PlaylistDetailType.ALBUM,
                albumId,
                song.album.ifBlank { "专辑" },
                song.coverUrl,
              )
            } else {
              notify("未找到该歌曲的专辑信息")
            }
          }
        },
        onInsertSimilarNext = { player.insertSimilarNext { _, msg -> notify(msg) } },
        onToggleHeartbeat = {
          if (playbackState.playMode == PlayMode.HEARTBEAT) {
            player.cyclePlayMode()
          } else {
            startHeartbeat(playbackState.currentSong)
          }
        },
        onOpenMv = { song ->
          if (!isLoadingMv) {
            isLoadingMv = true
            scope.launch {
              try {
                val mv = repository.resolveSongMv(song)
                if (mv != null) {
                  player.pause()
                  activeMv = mv
                } else {
                  notify("当前歌曲暂无可用 MV")
                }
              } finally {
                isLoadingMv = false
              }
            }
          }
        },
        onSetSleepTimerMinutes = { minutes ->
          player.setSleepTimerMinutes(minutes)
          notify("已设置 ${minutes} 分钟后定时关闭")
        },
        onSetSleepTimerStopAfterTrack = {
          player.setSleepTimerStopAfterTrack()
          notify("将在播完当前歌曲后停止播放")
        },
        onCancelSleepTimer = {
          player.cancelSleepTimer()
          notify("已取消定时关闭")
        },
        isCurrentSongDownloaded =
          playbackState.currentSong?.let { downloadedKeys.contains(songStorageKey(it)) } == true,
        currentSongDownloadProgress =
          playbackState.currentSong?.let { activeDownloads[songStorageKey(it)] },
        onDownloadSong = { song ->
          libraryViewModel.downloadSong(song, onResult = { _, msg -> notify(msg) })
        },
      )

      MvPlayerOverlay(mv = activeMv, onDismiss = { activeMv = null })

      AddToPlaylistSheet(
        song = songForPlaylist,
        playlists = userPlaylists,
        onDismiss = { songForPlaylist = null },
        onSelectPlaylist = { playlist ->
          songForPlaylist?.let { addSongToPlaylist(playlist, it) }
          songForPlaylist = null
        },
        onCreatePlaylist = ::createPlaylist,
      )

      PlayQueueSheet(
        visible = showQueueSheet,
        queue = playbackState.queue,
        currentIndex = playbackState.currentIndex,
        onDismiss = { showQueueSheet = false },
        onPlayIndex = { index ->
          player.playQueueIndex(index)
          showQueueSheet = false
        },
        onRemoveIndex = { index -> player.removeFromQueue(index) },
      )

      if (showConnectSheet) {
        EchoConnectSheet(
          connectState = connectState,
          localNowPlayingTitle = playbackState.currentSong?.title.orEmpty(),
          localNowPlayingArtist = playbackState.currentSong?.artist.orEmpty(),
          localIsPlaying = playbackState.isPlaying,
          onDismiss = { showConnectSheet = false },
          onToggleEnabled = { enabled -> container.echoConnectManager.setEnabled(enabled) },
          onRefresh = { container.echoConnectManager.refreshPeers() },
          onSelectPeer = { peerId -> container.echoConnectManager.selectPeer(peerId) },
          onTransferToPeer = { peer ->
            container.echoConnectManager.transferPlaybackToPeer(peer) { _, message -> notify(message) }
          },
          onPullFromPeer = { peer ->
            container.echoConnectManager.pullPlaybackFromPeer(peer) { _, message -> notify(message) }
          },
          onSendCommand = { peer, action, positionMs, volume ->
            container.echoConnectManager.sendRemoteCommand(peer, action, positionMs, volume) { _, message ->
              notify(message)
            }
          },
          onConnectManual = { address ->
            container.echoConnectManager.connectManualPeer(address) { _, message -> notify(message) }
          },
        )
      }

      ArtistPickerSheet(
        artists = artistsForPicker,
        onDismiss = { artistsForPicker = emptyList() },
        onSelectArtist = { artist ->
          artistsForPicker = emptyList()
          navigateToArtist(artist.id, artist.name)
        },
      )

      AppUpdateDialog(
        updateState = updateState,
        onStartDownload = settingsViewModel::startUpdateDownload,
        onCancelDownload = settingsViewModel::cancelUpdateDownload,
        onIgnoreVersion = settingsViewModel::ignoreCurrentUpdate,
        onDismiss = settingsViewModel::dismissUpdateDialog,
        onNotify = ::notify,
      )

      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
      )
    }
  }
}
