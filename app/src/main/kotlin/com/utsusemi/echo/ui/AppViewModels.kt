package com.utsusemi.echo.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.utsusemi.echo.AppContainer
import com.utsusemi.echo.data.AppUpdateInstaller
import com.utsusemi.echo.data.MusicRepository
import com.utsusemi.echo.data.remote.AppUpdateChecker
import com.utsusemi.echo.data.toPlatformAccount
import com.utsusemi.echo.model.AppReleaseInfo
import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.ArtistProfile
import com.utsusemi.echo.model.AudioSourceMode
import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.DownloadProgress
import com.utsusemi.echo.model.DownloadedTrack
import com.utsusemi.echo.model.HomeFeed
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.model.PlatformAccount
import com.utsusemi.echo.model.PlaybackSourcePriority
import com.utsusemi.echo.model.SearchCategory
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.UserPlaylist
import com.utsusemi.echo.player.PlayerController
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

sealed interface HomeUiState {
  data object Loading : HomeUiState
  data class Success(val feed: HomeFeed) : HomeUiState
  data class Error(val message: String) : HomeUiState
}

class HomeViewModel(
  private val repository: MusicRepository,
  private val playerController: PlayerController,
) : ViewModel() {
  private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
  val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
  private var loadJob: Job? = null

  init {
    loadFeed(forceRefresh = false)
  }

  fun refresh() = loadFeed(forceRefresh = true)

  private fun loadFeed(forceRefresh: Boolean) {
    loadJob?.cancel()
    _uiState.value = HomeUiState.Loading
    loadJob = viewModelScope.launch {
      _uiState.value = repositoryResult { repository.loadHomeFeed(forceRefresh) }.fold(
        onSuccess = { feed ->
          if (feed.dailyPicks.isEmpty() && feed.featuredPlaylists.isEmpty() &&
            feed.quickListenSongs.isEmpty() && feed.openRadioStations.isEmpty()
          ) {
            HomeUiState.Error("暂无首页内容，请稍后重试")
          } else {
            HomeUiState.Success(feed)
          }
        },
        onFailure = { HomeUiState.Error("加载首页失败，请重试") },
      )
    }
  }

  fun playDailyRecommendation() {
    val feed = (uiState.value as? HomeUiState.Success)?.feed ?: return
    playerController.playQueue(feed.dailyPicks)
  }

  fun startHeartbeatMode(seedSong: Song? = null, onResult: ((Boolean, String) -> Unit)? = null) =
    playerController.startHeartbeatMode(seedSong, onResult)

  fun playSong(song: Song, queue: List<Song> = listOf(song)) {
    playerController.playTrack(song, queue)
  }
}

data class SearchUiState(
  val query: String = "",
  val results: List<Song> = emptyList(),
  val isLoading: Boolean = false,
  val error: String? = null,
  val category: SearchCategory = SearchCategory.ALL,
)

class SearchViewModel internal constructor(
  searchHistory: Flow<List<String>>,
  private val clearSearchHistory: suspend () -> Unit,
  private val searchSongs: suspend (String, SearchCategory) -> List<Song>,
) : ViewModel() {
  constructor(repository: MusicRepository) : this(
    repository.searchHistory, repository::clearSearchHistory, repository::searchSongs,
  )

  private val _uiState = MutableStateFlow(SearchUiState())
  val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()
  val history: StateFlow<List<String>> =
    searchHistory.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val hotKeywords = listOf("高橋優", "シャイトープ", "哭泣少女乐队", "周杰伦", "米津玄師", "毛不易")
  private var searchJob: Job? = null
  private val resultCache = LinkedHashMap<Pair<String, SearchCategory>, List<Song>>(32, 0.75f, true)

  fun onQueryChange(query: String) {
    if (query == uiState.value.query) return
    searchJob?.cancel()
    val category = uiState.value.category
    _uiState.value = SearchUiState(query = query, category = category)
    if (query.isBlank() && category == SearchCategory.RADIO) submitSearch()
  }

  fun setCategory(category: SearchCategory) {
    if (category == uiState.value.category) return
    search(uiState.value.query.trim(), category)
  }

  fun submitSearch(queryOverride: String? = null) {
    search((queryOverride ?: uiState.value.query).trim(), uiState.value.category)
  }

  private fun search(query: String, category: SearchCategory) {
    searchJob?.cancel()
    val initial = SearchUiState(query = query, category = category)
    val key = query to category
    resultCache[key]?.let { cached ->
      _uiState.value = initial.copy(results = cached)
      return
    }
    val load = query.isNotEmpty() || category == SearchCategory.RADIO
    _uiState.value = initial.copy(isLoading = load)
    if (!load) return

    searchJob = viewModelScope.launch {
      _uiState.value = repositoryResult { searchSongs(query, category) }.fold(
        onSuccess = { songs ->
          if (songs.isNotEmpty()) {
            resultCache[key] = songs
            if (resultCache.size > 30) resultCache.remove(resultCache.keys.first())
          }
          initial.copy(results = songs)
        },
        onFailure = { initial.copy(error = "搜索失败，请重试") },
      )
    }
  }

  fun clearHistory() = writeToStore(clearSearchHistory)
}

class LibraryViewModel(
  private val repository: MusicRepository,
  private val playerController: PlayerController,
) : ViewModel() {
  val downloadedTracks: StateFlow<List<DownloadedTrack>> =
    repository.downloadedTracks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val activeDownloads: StateFlow<Map<String, DownloadProgress>> = repository.activeDownloads
  private val _deviceLocalSongs = MutableStateFlow<List<Song>>(emptyList())
  val deviceLocalSongs: StateFlow<List<Song>> = _deviceLocalSongs.asStateFlow()
  private val _isScanningLocal = MutableStateFlow(false)
  val isScanningLocal: StateFlow<Boolean> = _isScanningLocal.asStateFlow()

  val favorites: StateFlow<List<Song>> =
    repository.favoriteSongs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val recent: StateFlow<List<Song>> =
    repository.recentSongs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val userPlaylists: StateFlow<List<UserPlaylist>> =
    repository.userPlaylists.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val neteaseAccount: StateFlow<NetEaseAccount> =
    repository.neteaseAccount.stateIn(viewModelScope, SharingStarted.Eagerly, NetEaseAccount())
  private val _neteasePlaylists = MutableStateFlow<List<OnlinePlaylist>>(emptyList())
  val neteasePlaylists: StateFlow<List<OnlinePlaylist>> = _neteasePlaylists.asStateFlow()
  private var neteasePlaylistsJob: Job? = null

  init {
    viewModelScope.launch {
      neteaseAccount.collect {
        _neteasePlaylists.value = emptyList()
        refreshNetEasePlaylists()
      }
    }
  }

  fun scanLocalMusic() {
    if (!_isScanningLocal.compareAndSet(false, true)) return
    viewModelScope.launch {
      try {
        _deviceLocalSongs.value = repositoryResult { repository.scanDeviceLocalMusic() }.getOrDefault(emptyList())
      } finally {
        _isScanningLocal.value = false
      }
    }
  }

  fun downloadSong(song: Song, onResult: ((Boolean, String) -> Unit)? = null) =
    repository.downloadSong(song, onResult)

  fun cancelDownload(songKey: String) = repository.cancelDownload(songKey)

  fun deleteDownload(songKey: String) = writeToStore { repository.deleteDownloadedTrack(songKey) }

  fun playLocalSongs(song: Song, queue: List<Song>) = playerController.playTrack(song, queue)

  fun refreshNetEasePlaylists() {
    neteasePlaylistsJob?.cancel()
    val account = neteaseAccount.value
    if (!account.isLoggedIn) return

    neteasePlaylistsJob = viewModelScope.launch {
      repositoryResult { repository.loadNetEaseUserPlaylists() }
        .onSuccess { playlists ->
          if (neteaseAccount.value == account) _neteasePlaylists.value = playlists
        }
    }
  }

  fun createPlaylist(name: String) = writeToStore { repository.createPlaylist(name) }

  fun deletePlaylist(playlistId: String) = writeToStore { repository.deletePlaylist(playlistId) }
}

class ChartsViewModel(private val repository: MusicRepository) : ViewModel() {
  private val _toplists = MutableStateFlow<List<OnlinePlaylist>>(emptyList())
  val toplists: StateFlow<List<OnlinePlaylist>> = _toplists.asStateFlow()
  private val _isLoading = MutableStateFlow(true)
  val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
  private val _error = MutableStateFlow<String?>(null)
  val error: StateFlow<String?> = _error.asStateFlow()
  private var loadJob: Job? = null

  init {
    loadToplists(forceRefresh = false)
  }

  fun refresh() = loadToplists(forceRefresh = true)

  private fun loadToplists(forceRefresh: Boolean) {
    loadJob?.cancel()
    _isLoading.value = true
    _error.value = null
    loadJob = viewModelScope.launch {
      repositoryResult { repository.loadToplists(forceRefresh) }
        .onSuccess { playlists ->
          if (playlists.isEmpty()) {
            _error.value = "暂无榜单，请稍后重试"
          } else {
            _toplists.value = playlists
          }
        }
        .onFailure { _error.value = "加载榜单失败，请重试" }
      _isLoading.value = false
    }
  }
}

enum class PlaylistDetailType { ONLINE, FAVORITES, RECENT, USER_PLAYLIST, QUEUE, ALBUM }

data class PlaylistDetailUiState(
  val type: PlaylistDetailType? = null,
  val id: String = "",
  val title: String = "",
  val coverUrl: String = "",
  val songs: List<Song> = emptyList(),
  val isLoading: Boolean = false,
  val error: String? = null,
)

class PlaylistDetailViewModel(
  private val repository: MusicRepository,
  private val playerController: PlayerController,
) : ViewModel() {
  private val _uiState = MutableStateFlow(PlaylistDetailUiState())
  val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()
  private var loadJob: Job? = null
  private var onlinePlaylist: OnlinePlaylist? = null
  private val favoriteRemoval = Mutex()

  fun load(type: PlaylistDetailType, id: String, title: String = "", coverUrl: String = "") {
    loadJob?.cancel()
    onlinePlaylist = null
    val initial = PlaylistDetailUiState(type, id, title.ifBlank { defaultTitle(type) }, coverUrl, isLoading = true)
    _uiState.value = initial
    loadJob = viewModelScope.launch {
      val details = when (type) {
        PlaylistDetailType.ONLINE, PlaylistDetailType.ALBUM -> {
          loadRemoteDetail(initial)
          return@launch
        }
        PlaylistDetailType.FAVORITES -> repository.favoriteSongs.map { initial.copy(songs = it, isLoading = false) }
        PlaylistDetailType.RECENT -> repository.recentSongs.map { initial.copy(songs = it, isLoading = false) }
        PlaylistDetailType.QUEUE -> playerController.state.map { it.queue }.distinctUntilChanged()
          .map { initial.copy(songs = it, isLoading = false) }
        PlaylistDetailType.USER_PLAYLIST -> repository.userPlaylists.map { playlists ->
          val playlist = playlists.firstOrNull { it.id == id }
          if (playlist == null) {
            initial.copy(isLoading = false, error = "歌单不存在")
          } else {
            initial.copy(
              title = playlist.name,
              coverUrl = playlist.coverUrl.ifBlank { initial.coverUrl },
              songs = playlist.songs,
              isLoading = false,
            )
          }
        }
      }
      details.catch { emit(initial.copy(isLoading = false, error = "加载歌单失败，请重试")) }
        .collect { _uiState.value = it }
    }
  }

  private suspend fun loadRemoteDetail(initial: PlaylistDetailUiState) {
    val isAlbum = initial.type == PlaylistDetailType.ALBUM
    val failureMessage = if (isAlbum) "加载专辑失败，请重试" else "加载歌单失败，请重试"
    repositoryResult {
      if (isAlbum) repository.loadAlbumDetail(initial.id) else repository.loadPlaylistDetail(initial.id)
    }
      .onSuccess { (playlist, songs) ->
        if (!isAlbum) onlinePlaylist = playlist
        _uiState.value = initial.copy(
          title = playlist.name.ifBlank { initial.title },
          coverUrl = playlist.coverUrl.ifBlank { initial.coverUrl },
          songs = songs,
          isLoading = false,
          error = failureMessage.takeIf { isAlbum && playlist.name.isBlank() && songs.isEmpty() },
        )
      }
      .onFailure { _uiState.value = initial.copy(isLoading = false, error = failureMessage) }
  }

  fun collectOnlinePlaylist() {
    val playlist = onlinePlaylist ?: return
    val songs = uiState.value.songs
    writeToStore { repository.saveOnlinePlaylist(playlist, songs) }
  }

  fun removeSong(songId: String) {
    val current = uiState.value
    when (current.type) {
      PlaylistDetailType.FAVORITES -> current.songs.firstOrNull { it.id == songId }?.let { song ->
        writeToStore {
          favoriteRemoval.withLock {
            if (repository.favoriteSongs.first().any { it.id == song.id && it.source == song.source }) {
              repository.toggleFavorite(song)
            }
          }
        }
      }
      PlaylistDetailType.USER_PLAYLIST -> writeToStore { repository.removeSongFromPlaylist(current.id, songId) }
      PlaylistDetailType.QUEUE -> {
        val index = playerController.state.value.queue.indexOfFirst { it.id == songId }
        if (index >= 0) playerController.removeFromQueue(index)
      }
      PlaylistDetailType.ONLINE, PlaylistDetailType.RECENT, PlaylistDetailType.ALBUM, null -> Unit
    }
  }

  fun playAll() {
    playerController.playQueue(uiState.value.songs)
  }

  fun playSong(song: Song) {
    playerController.playTrack(song, uiState.value.songs)
  }

  private fun defaultTitle(type: PlaylistDetailType): String = when (type) {
    PlaylistDetailType.ONLINE, PlaylistDetailType.USER_PLAYLIST -> "歌单"
    PlaylistDetailType.ALBUM -> "专辑"
    PlaylistDetailType.FAVORITES -> "我的收藏"
    PlaylistDetailType.RECENT -> "最近播放"
    PlaylistDetailType.QUEUE -> "播放队列"
  }
}

data class ArtistDetailUiState(
  val artistId: String = "",
  val artistName: String = "",
  val profile: ArtistProfile? = null,
  val isLoading: Boolean = false,
  val error: String? = null,
)

class ArtistDetailViewModel(
  private val repository: MusicRepository,
  private val playerController: PlayerController,
) : ViewModel() {
  private val _uiState = MutableStateFlow(ArtistDetailUiState())
  val uiState: StateFlow<ArtistDetailUiState> = _uiState.asStateFlow()
  private var loadJob: Job? = null

  fun load(artistId: String, artistName: String, forceRefresh: Boolean = false) {
    loadJob?.cancel()
    val initial = ArtistDetailUiState(artistId, artistName)
    _uiState.value = initial.copy(isLoading = true)
    loadJob = viewModelScope.launch {
      val profile = repositoryResult { repository.loadArtistProfile(artistId, artistName, forceRefresh) }
        .getOrNull()
        ?.takeUnless { it == ArtistProfile(id = artistId, name = artistName) }
      _uiState.value = if (profile == null) {
        initial.copy(error = "加载歌手详情失败，请重试")
      } else {
        initial.copy(profile = profile)
      }
    }
  }

  fun playAllHotSongs() {
    playerController.playQueue(uiState.value.profile?.hotSongs.orEmpty())
  }

  fun playSong(song: Song) {
    playerController.playTrack(song, uiState.value.profile?.hotSongs.orEmpty())
  }
}

sealed interface NetEaseQrUiState {
  data object Idle : NetEaseQrUiState
  data object Loading : NetEaseQrUiState
  data class Ready(
    val unikey: String,
    val qrUrl: String,
    val statusCode: Int = 801,
    val statusText: String = "请使用手机网易云音乐 App 扫码",
    val scannedNickname: String = "",
    val scannedAvatarUrl: String = "",
  ) : NetEaseQrUiState
  data class Success(val account: NetEaseAccount) : NetEaseQrUiState
  data class Error(val message: String) : NetEaseQrUiState
}

sealed interface UpdateUiState {
  data object Idle : UpdateUiState
  data class Checking(val silent: Boolean) : UpdateUiState
  data class UpToDate(val currentVersion: String) : UpdateUiState
  data class Available(val release: AppReleaseInfo, val currentVersion: String) : UpdateUiState
  data class Downloading(val release: AppReleaseInfo, val downloadedBytes: Long, val totalBytes: Long) : UpdateUiState
  data class ReadyToInstall(val release: AppReleaseInfo, val apkPath: String) : UpdateUiState
  data class Error(val message: String, val silent: Boolean = false) : UpdateUiState
}

class SettingsViewModel(
  private val repository: MusicRepository,
  private val appContext: Context,
  private val updateChecker: AppUpdateChecker,
) : ViewModel() {
  val settings: StateFlow<AppSettings> =
    repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
  val currentVersionName: String = AppUpdateInstaller.getCurrentVersionName(appContext)
  private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
  val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()
  private var updateCheckJob: Job? = null
  private var updateDownloadJob: Job? = null
  private var pendingRelease: AppReleaseInfo? = null
  private val updateDownloadMutex = Mutex()

  val customCovers: StateFlow<Map<String, String>> =
    repository.customCovers.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
  val customSources: StateFlow<List<CustomAudioSource>> =
    repository.customSources.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val neteaseAccount: StateFlow<NetEaseAccount> =
    repository.neteaseAccount.stateIn(viewModelScope, SharingStarted.Eagerly, NetEaseAccount())
  val platformAccounts: StateFlow<Map<MusicPlatform, PlatformAccount>> =
    repository.platformAccounts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
  private val _qrState = MutableStateFlow<NetEaseQrUiState>(NetEaseQrUiState.Idle)
  val qrState: StateFlow<NetEaseQrUiState> = _qrState.asStateFlow()
  private val _sourceActionMessage = MutableStateFlow<String?>(null)
  val sourceActionMessage: StateFlow<String?> = _sourceActionMessage.asStateFlow()
  private val _testingSourceId = MutableStateFlow<String?>(null)
  val testingSourceId: StateFlow<String?> = _testingSourceId.asStateFlow()
  private val _customSourceTestResults = MutableStateFlow<Map<String, Pair<Boolean, String>>>(emptyMap())
  val customSourceTestResults: StateFlow<Map<String, Pair<Boolean, String>>> = _customSourceTestResults.asStateFlow()
  private val _connectivityResult = MutableStateFlow<Pair<Boolean, String>?>(null)
  val connectivityResult: StateFlow<Pair<Boolean, String>?> = _connectivityResult.asStateFlow()
  private val _isTesting = MutableStateFlow(false)
  val isTesting: StateFlow<Boolean> = _isTesting.asStateFlow()
  private var customSourceTestJob: Job? = null
  private val platformLoginJobs = mutableMapOf<MusicPlatform, Job>()
  private var neteaseLoginJob: Job? = null
  private var qrLoginJob: Job? = null
  private val coverWrites = Mutex()

  fun checkForUpdates(silent: Boolean = false) {
    when (val state = updateState.value) {
      is UpdateUiState.Downloading -> return
      is UpdateUiState.Checking -> if (silent || !state.silent) return
      else -> Unit
    }

    updateCheckJob?.cancel()
    pendingRelease = null
    _updateState.value = UpdateUiState.Checking(silent)
    updateCheckJob = viewModelScope.launch {
      _updateState.value = repositoryResult {
        val currentSettings = repository.settings.first()
        val release = updateChecker.fetchLatestRelease(
          currentSettings.updateRepo,
          includePrerelease = currentSettings.receiveBetaUpdates,
        ).getOrThrow()
        when {
          !AppUpdateChecker.isRemoteVersionNewer(currentVersionName, release.tagName) ->
            if (silent) UpdateUiState.Idle else UpdateUiState.UpToDate(currentVersionName)
          silent && release.tagName == currentSettings.ignoredUpdateTag -> UpdateUiState.Idle
          else -> UpdateUiState.Available(release, currentVersionName)
        }
      }.getOrElse { error ->
        if (silent) UpdateUiState.Idle else UpdateUiState.Error(error.message ?: "检查更新失败", silent = false)
      }
    }
  }

  fun startUpdateDownload() {
    val release = when (val state = updateState.value) {
      is UpdateUiState.Available -> state.release
      is UpdateUiState.ReadyToInstall -> state.release
      is UpdateUiState.Error -> pendingRelease
      else -> null
    } ?: return
    if (release.apkDownloadUrl.isBlank()) return

    updateDownloadJob?.cancel()
    pendingRelease = null
    _updateState.value = UpdateUiState.Downloading(release, 0L, release.apkSizeBytes)
    updateDownloadJob = viewModelScope.launch {
      val url = AppUpdateChecker.applyMirrorPrefix(release.apkDownloadUrl, settings.value.updateMirrorPrefix)
      val updatesDir = File(appContext.cacheDir, "updates")
      val fileName = "utsusemi-${release.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk"
      // Let a canceled download finish cleaning the shared updates directory before retrying.
      _updateState.value = updateDownloadMutex.withLock {
        updateChecker.downloadApk(url, updatesDir, fileName) { downloaded, total ->
          launch {
            if (updateState.value is UpdateUiState.Downloading) {
              _updateState.value = UpdateUiState.Downloading(
                release,
                downloaded,
                if (total > 0L) total else release.apkSizeBytes,
              )
            }
          }
        }
      }.fold(
        onSuccess = { file -> UpdateUiState.ReadyToInstall(release, file.absolutePath) },
        onFailure = { error ->
          pendingRelease = release
          UpdateUiState.Error(error.message ?: "下载安装包失败", silent = false)
        },
      )
    }
  }

  fun cancelUpdateDownload() {
    updateDownloadJob?.cancel()
    updateCheckJob?.cancel()
    pendingRelease = null
    _updateState.value = UpdateUiState.Idle
  }

  fun ignoreCurrentUpdate() {
    val tag = (updateState.value as? UpdateUiState.Available)?.release?.tagName ?: return
    writeToStore { repository.updateSettings { it.copy(ignoredUpdateTag = tag) } }
    _updateState.value = UpdateUiState.Idle
  }

  fun dismissUpdateDialog() {
    if (updateState.value is UpdateUiState.Downloading) return
    updateCheckJob?.cancel()
    pendingRelease = null
    _updateState.value = UpdateUiState.Idle
  }

  fun setAutoCheckUpdates(enabled: Boolean) =
    writeToStore { repository.updateSettings { it.copy(autoCheckUpdates = enabled) } }

  fun setReceiveBetaUpdates(enabled: Boolean) =
    writeToStore { repository.updateSettings { it.copy(receiveBetaUpdates = enabled, ignoredUpdateTag = "") } }

  fun setUpdateConfig(repo: String, mirrorPrefix: String) {
    val normalized = AppUpdateChecker.normalizeRepoSlug(repo).ifBlank { "jackeylove0721/KongchanYuxiang" }
    val mirror = mirrorPrefix.trim()
    writeToStore {
      repository.updateSettings { it.copy(updateRepo = normalized, updateMirrorPrefix = mirror, ignoredUpdateTag = "") }
    }
  }

  fun setAudioSourceMode(mode: AudioSourceMode) =
    writeToStore { repository.updateSettings { it.copy(audioSourceMode = mode) } }

  fun setPlaybackSourcePriority(priority: PlaybackSourcePriority) =
    writeToStore { repository.updateSettings { it.copy(playbackSourcePriority = priority) } }

  fun setAllowConcurrentPlayback(enabled: Boolean) =
    writeToStore { repository.updateSettings { it.copy(allowConcurrentPlayback = enabled) } }

  fun setShowBilingualLyrics(show: Boolean) =
    writeToStore { repository.updateSettings { it.copy(showBilingualLyrics = show) } }

  fun setLyricFontScale(scale: Float) =
    writeToStore { repository.updateSettings { it.copy(lyricFontScale = scale) } }

  fun setDynamicColorEnabled(enabled: Boolean) =
    writeToStore { repository.updateSettings { it.copy(dynamicColorEnabled = enabled) } }

  fun setLyricIslandEnabled(enabled: Boolean) =
    writeToStore { repository.updateSettings { it.copy(lyricIslandEnabled = enabled) } }

  fun setLyricIslandOffsetYDp(offsetDp: Int) =
    writeToStore { repository.updateSettings { it.copy(lyricIslandOffsetYDp = offsetDp.coerceIn(0, 60)) } }

  fun importLocalCover(
    song: Song,
    uri: Uri,
    applyToAlbum: Boolean,
    onDone: (Result<String>) -> Unit = {},
  ) {
    viewModelScope.launch {
      val result = repositoryResult {
        coverWrites.withLock { repository.importLocalCoverForSong(song, uri, applyToAlbum).getOrThrow() }
      }
      onDone(result)
    }
  }

  fun setCustomCoverUrl(
    song: Song,
    url: String,
    applyToAlbum: Boolean,
    onDone: (Result<Unit>) -> Unit = {},
  ) {
    val trimmed = url.trim()
    viewModelScope.launch {
      val result = repositoryResult {
        require(
          (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) &&
            trimmed.toHttpUrlOrNull() != null,
        ) { "请输入有效的 HTTP 或 HTTPS 图片链接" }
        coverWrites.withLock { repository.saveCustomCoverForSong(song, trimmed, applyToAlbum) }
      }
      onDone(result)
    }
  }

  fun resetCustomCover(song: Song, resetAlbumToo: Boolean) =
    writeToStore { coverWrites.withLock { repository.resetCustomCoverForSong(song, resetAlbumToo) } }

  fun clearCustomCovers() = writeToStore { coverWrites.withLock { repository.clearCustomCovers() } }

  fun saveCustomSource(source: CustomAudioSource) =
    updateCustomSource("已保存音源", "保存音源失败，请重试") { repository.addOrUpdateCustomSource(source) }

  fun deleteCustomSource(sourceId: String) =
    updateCustomSource("已删除音源", "删除音源失败，请重试") {
      repository.deleteCustomSource(sourceId)
      if (testingSourceId.value == sourceId) customSourceTestJob?.cancel()
      _customSourceTestResults.update { it - sourceId }
    }

  fun toggleCustomSource(sourceId: String) =
    updateCustomSource("已更新音源状态", "更新音源状态失败，请重试") { repository.toggleCustomSourceEnabled(sourceId) }

  private fun updateCustomSource(successMessage: String, failureMessage: String, action: suspend () -> Unit) {
    viewModelScope.launch {
      _sourceActionMessage.value = repositoryResult(action).fold(
        onSuccess = { successMessage },
        onFailure = { failureMessage },
      )
    }
  }

  fun importCustomSourcesJson(rawJson: String) =
    importCustomSourcesContent(rawJson)

  fun importCustomSourcesContent(rawContent: String, fileName: String = "") =
    importCustomSources { repository.importCustomSourcesFromContent(rawContent, fileName).getOrThrow() }

  fun importCustomSourcesUrl(url: String) =
    importCustomSources { repository.importCustomSourcesFromUrl(url.trim()).getOrThrow() }

  private fun importCustomSources(action: suspend () -> Int) {
    viewModelScope.launch {
      _sourceActionMessage.value = repositoryResult(action).fold(
        onSuccess = { count -> "已导入 $count 个音源" },
        onFailure = { it.message ?: "导入音源失败，请重试" },
      )
    }
  }

  fun testCustomSource(source: CustomAudioSource) {
    if (testingSourceId.value != null) return
    _testingSourceId.value = source.id
    customSourceTestJob = viewModelScope.launch {
      try {
        val result = repositoryResult { repository.testCustomSource(source) }
          .getOrElse { false to "音源连接测试失败，请重试" }
        _customSourceTestResults.update { it + (source.id to result) }
      } finally {
        _testingSourceId.value = null
      }
    }
  }

  fun loginPlatformWithCookie(
    platform: MusicPlatform,
    rawCookie: String,
    customNickname: String = "",
    onDone: (Result<PlatformAccount>) -> Unit = {},
  ) {
    if (platform == MusicPlatform.NETEASE) {
      loginNetEaseCookie(rawCookie) { result -> onDone(result.map { it.toPlatformAccount() }) }
      return
    }
    platformLoginJobs[platform]?.cancel()
    platformLoginJobs[platform] = viewModelScope.launch {
      val result = repositoryResult {
        repository.loginPlatformWithCookie(platform, rawCookie, customNickname).getOrThrow()
      }
      onDone(result)
    }
  }

  fun logoutPlatform(platform: MusicPlatform) {
    if (platform == MusicPlatform.NETEASE) {
      logoutNetEase()
      return
    }
    platformLoginJobs.remove(platform)?.cancel()
    writeToStore { repository.logoutPlatform(platform) }
  }

  fun loginNetEaseCookie(rawCookie: String, onDone: (Result<NetEaseAccount>) -> Unit = {}) {
    stopNetEaseQrLogin()
    neteaseLoginJob?.cancel()
    neteaseLoginJob = viewModelScope.launch {
      val result = repositoryResult { repository.loginNetEaseWithCookie(rawCookie).getOrThrow() }
      onDone(result)
    }
  }

  fun startNetEaseQrLogin() {
    qrLoginJob?.cancel()
    neteaseLoginJob?.cancel()
    _qrState.value = NetEaseQrUiState.Loading
    qrLoginJob = viewModelScope.launch {
      _qrState.value = repositoryResult { awaitNetEaseQrLogin() }
        .getOrElse { NetEaseQrUiState.Error(it.message ?: "二维码登录失败，请重试") }
    }
  }

  fun stopNetEaseQrLogin() {
    qrLoginJob?.cancel()
    qrLoginJob = null
    _qrState.value = NetEaseQrUiState.Idle
  }

  private suspend fun awaitNetEaseQrLogin(): NetEaseQrUiState {
    val unikey = repository.createNetEaseQrKey().getOrThrow()
    currentCoroutineContext().ensureActive()
    val qrUrl = "https://music.163.com/login".toHttpUrl().newBuilder()
      .addQueryParameter("codekey", unikey).build().toString()
    val waiting = NetEaseQrUiState.Ready(unikey, qrUrl)
    var ready = waiting
    _qrState.value = ready

    while (true) {
      delay(2_000)
      val status = repository.pollNetEaseQrStatus(unikey)
      currentCoroutineContext().ensureActive()
      ready = when (status.code) {
        801 -> waiting.copy(statusText = status.message.ifBlank { waiting.statusText })
        802 -> ready.copy(
          statusCode = status.code,
          statusText = status.message.ifBlank { "已扫码，请在手机上确认登录" },
          scannedNickname = status.nickname.ifBlank { ready.scannedNickname },
          scannedAvatarUrl = status.avatarUrl.ifBlank { ready.scannedAvatarUrl },
        )
        800 -> return NetEaseQrUiState.Error(status.message.ifBlank { "二维码已过期，请重新扫码" })
        803 -> return NetEaseQrUiState.Success(repository.loginNetEaseWithCookie(status.cookie).getOrThrow())
        else -> return NetEaseQrUiState.Error(status.message.ifBlank { "无法获取二维码状态，请重试" })
      }
      _qrState.value = ready
    }
  }

  fun logoutNetEase() {
    stopNetEaseQrLogin()
    neteaseLoginJob?.cancel()
    writeToStore { repository.logoutNetEase() }
  }

  fun clearSourceActionMessage() {
    _sourceActionMessage.value = null
  }

  fun testConnectivity() {
    if (isTesting.value) return
    _isTesting.value = true
    _connectivityResult.value = null
    viewModelScope.launch {
      try {
        _connectivityResult.value = repositoryResult {
          val mode = repository.settings.first().audioSourceMode
          repository.testSourceConnectivity(mode)
        }.getOrElse { false to "音源连接测试失败，请重试" }
      } finally {
        _isTesting.value = false
      }
    }
  }

  fun clearRecent() = writeToStore { repository.clearRecentSongs() }

  fun clearSearchHistory() = writeToStore { repository.clearSearchHistory() }
}

class AppViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
  @Suppress("UNCHECKED_CAST")
  override fun <T : ViewModel> create(modelClass: Class<T>): T {
    val repository = container.musicRepository
    val viewModel = when (modelClass) {
      HomeViewModel::class.java -> HomeViewModel(repository, container.playerController)
      SearchViewModel::class.java -> SearchViewModel(repository)
      LibraryViewModel::class.java -> LibraryViewModel(repository, container.playerController)
      ChartsViewModel::class.java -> ChartsViewModel(repository)
      PlaylistDetailViewModel::class.java -> PlaylistDetailViewModel(repository, container.playerController)
      ArtistDetailViewModel::class.java -> ArtistDetailViewModel(repository, container.playerController)
      SettingsViewModel::class.java -> SettingsViewModel(repository, container.appContext, container.updateChecker)
      else -> throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
    return viewModel as T
  }
}

private suspend fun <T> repositoryResult(action: suspend () -> T): Result<T> {
  return try {
    val value = action()
    // Some Stage 1 calls return fallback values after catching cancellation.
    currentCoroutineContext().ensureActive()
    Result.success(value)
  } catch (error: CancellationException) {
    throw error
  } catch (error: Exception) {
    currentCoroutineContext().ensureActive()
    Result.failure(error)
  }
}

private fun ViewModel.writeToStore(action: suspend () -> Unit) {
  viewModelScope.launch {
    repositoryResult(action).onFailure { Log.w("AppViewModels", "Could not update local music data", it) }
  }
}
