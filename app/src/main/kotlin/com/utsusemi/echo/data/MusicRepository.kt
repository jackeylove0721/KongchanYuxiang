package com.utsusemi.echo.data

import android.net.Uri
import com.utsusemi.echo.data.local.LocalMusicScanner
import com.utsusemi.echo.data.local.SongDownloadManager
import com.utsusemi.echo.data.local.UserMusicStore
import com.utsusemi.echo.data.lx.LxScriptEngine
import com.utsusemi.echo.data.remote.HeartbeatApiResult
import com.utsusemi.echo.data.remote.OnlineMusicApi
import com.utsusemi.echo.data.remote.OnlineMusicException
import com.utsusemi.echo.data.remote.OpenMusicSourcesApi
import com.utsusemi.echo.data.remote.withNetworkFallback
import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.ArtistProfile
import com.utsusemi.echo.model.AudioSourceMode
import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.CustomSourceType
import com.utsusemi.echo.model.DownloadProgress
import com.utsusemi.echo.model.DownloadedTrack
import com.utsusemi.echo.model.HomeFeed
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.NetEaseQrStatus
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.model.SearchCategory
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.SongMvInfo
import com.utsusemi.echo.model.UserPlaylist
import com.utsusemi.echo.model.albumCoverKey
import com.utsusemi.echo.model.isLiveRadio
import com.utsusemi.echo.model.isLocalFile
import com.utsusemi.echo.model.resolvedArtists
import com.utsusemi.echo.model.songCoverKey
import com.utsusemi.echo.model.songStorageKey
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal fun mergeUnifiedSearchResults(
  primary: List<Song>,
  audius: List<Song>,
  archive: List<Song>,
): List<Song> {
  val ordered = if (primary.all { it.source == "itunes" }) {
    audius + archive + primary
  } else {
    primary + audius + archive
  }
  return ordered.distinctBy { it.source to it.id }
}

internal fun blendHeartbeatQueue(
  seed: Song?,
  keepSeedFirst: Boolean,
  similarSongs: List<Song>,
  familiarSongs: List<Song>,
): List<Song> {
  val first = seed?.takeIf { keepSeedFirst }
  val firstKey = first?.let { it.source to it.id }
  fun pool(songs: List<Song>) = songs
    .filterNot { (it.source to it.id) == firstKey }
    .distinctBy { it.source to it.id }

  val familiar = pool(familiarSongs)
  val similar = pool(similarSongs)
  if (similar.isEmpty()) return listOfNotNull(first) + familiar
  if (familiar.isEmpty()) return listOfNotNull(first) + similar

  val familiarKeys = familiar.mapTo(mutableSetOf()) { it.source to it.id }
  val (freshSimilar, overlappingSimilar) = similar.partition { (it.source to it.id) !in familiarKeys }
  val prioritizedSimilar = freshSimilar + overlappingSimilar

  // Only insert favorites while recommendations last. A shared song may fill either slot.
  val queue = mutableListOf<Song>()
  if (first != null) queue.add(first)
  val seen = mutableSetOf<Pair<String, String>>()
  val favorites = familiar.iterator()
  var similarCount = 0
  for (song in prioritizedSimilar) {
    if (!seen.add(song.source to song.id)) continue
    queue.add(song)
    similarCount++
    if (similarCount % 3 == 0) {
      for (favorite in favorites) {
        if (!seen.add(favorite.source to favorite.id)) continue
        queue.add(favorite)
        break
      }
    }
  }
  return queue
}

class MusicRepository(
  private val api: OnlineMusicApi = OnlineMusicApi(),
  private val store: UserMusicStore,
  private val lxScriptEngine: LxScriptEngine? = null,
  private val openSourcesApi: OpenMusicSourcesApi = OpenMusicSourcesApi(),
  private val localMusicScanner: LocalMusicScanner? = null,
  private val downloadManager: SongDownloadManager? = null,
) {

  private val radioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var cachedHomeFeed: HomeFeed? = null
  private var cachedToplists: List<OnlinePlaylist>? = null
  private val playlistDetailCache = ConcurrentHashMap<String, Pair<OnlinePlaylist, List<Song>>>()
  private val lyricsCache = ConcurrentHashMap<String, List<LyricLine>>()
  private val artistProfileCache = ConcurrentHashMap<String, ArtistProfile>()
  private val albumDetailCache = ConcurrentHashMap<String, Pair<OnlinePlaylist, List<Song>>>()

  // ---------- home feed / charts ----------

  suspend fun loadHomeFeed(forceRefresh: Boolean = false): HomeFeed {
    if (!forceRefresh) cachedHomeFeed?.let { return it }

    val cookie = store.currentNetEaseAccount().cookie
    val feed = coroutineScope {
      val featured = async { withNetworkFallback(emptyList()) { api.fetchRecommendedPlaylists(12, cookie) } }
      val radios = async { withNetworkFallback(emptyList()) { openSourcesApi.fetchCuratedMusicRadios(8) } }
      val hot = async { loadPlaylistSongs(HOT_CHART_ID) }
      val rising = async { loadPlaylistSongs(RISING_CHART_ID) }
      val newSongs = async { loadPlaylistSongs(NEW_SONGS_CHART_ID) }
      val daily = hot.await().ifEmpty { rising.await() }
      val quick = newSongs.await().ifEmpty { rising.await() }
      val trending = if (daily.isEmpty() && quick.isEmpty()) {
        withNetworkFallback(emptyList()) { openSourcesApi.fetchAudiusTrending(12) }
      } else emptyList()
      HomeFeed(
        dailyPicks = daily.ifEmpty { trending },
        featuredPlaylists = featured.await(),
        quickListenSongs = quick.ifEmpty { trending },
        openRadioStations = radios.await(),
      )
    }
    currentCoroutineContext().ensureActive()
    cachedHomeFeed = feed
    return feed
  }

  suspend fun loadToplists(forceRefresh: Boolean = false): List<OnlinePlaylist> {
    if (!forceRefresh) cachedToplists?.let { return it }
    val toplists = withNetworkFallback(emptyList()) { api.fetchToplists(store.currentNetEaseAccount().cookie) }
    currentCoroutineContext().ensureActive()
    cachedToplists = toplists
    return toplists
  }

  suspend fun loadPlaylistDetail(playlistId: String, limit: Int = 60, forceRefresh: Boolean = false): Pair<OnlinePlaylist, List<Song>> {
    if (!forceRefresh) playlistDetailCache[playlistId]?.let { return it }
    val detail = api.fetchPlaylistDetail(playlistId, limit, store.currentNetEaseAccount().cookie)
    currentCoroutineContext().ensureActive()
    playlistDetailCache[playlistId] = detail
    return detail
  }

  private suspend fun loadPlaylistSongs(playlistId: String): List<Song> =
    withNetworkFallback(emptyList()) { loadPlaylistDetail(playlistId).second }

  // ---------- search ----------

  suspend fun searchSongs(query: String, category: SearchCategory = SearchCategory.ALL): List<Song> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
      return if (category == SearchCategory.RADIO) {
        withNetworkFallback(emptyList()) { openSourcesApi.fetchCuratedMusicRadios() }
      } else emptyList()
    }
    store.addSearchQuery(trimmed)
    return when (category) {
      SearchCategory.INSTRUMENTAL -> openSourcesApi.searchArchiveInstrumental(trimmed)
      SearchCategory.RADIO -> openSourcesApi.searchRadioStations(trimmed)
      SearchCategory.ALL -> coroutineScope {
        val primary = async {
          withNetworkFallback(emptyList()) { api.searchSongs(trimmed, neteaseCookie = store.currentNetEaseAccount().cookie) }
        }
        val audius = async { withNetworkFallback(emptyList()) { openSourcesApi.searchAudius(trimmed, limit = 12) } }
        val archive = async {
          withNetworkFallback(emptyList()) { openSourcesApi.searchArchiveInstrumental(trimmed, limit = 8) }
        }
        mergeUnifiedSearchResults(primary.await(), audius.await(), archive.await())
      }
    }
  }

  // ---------- playback ----------

  suspend fun enrichSongCover(song: Song): Song = api.enrichCovers(listOf(song)).first()

  private fun Song.canFetchMetadata(): Boolean =
    source == "netease" && id.isNotEmpty() && id.all { it in '0'..'9' }

  suspend fun resolveAlbumId(song: Song): String? {
    if (song.albumId.isNotBlank() && song.albumId != "0") return song.albumId
    if (!song.canFetchMetadata()) return null
    val cookie = store.currentNetEaseAccount().cookie
    return api.fetchSongMetadata(song.id, cookie).first.takeIf { it.isNotBlank() }
  }

  suspend fun resolveSongMv(song: Song): SongMvInfo? {
    val knownId = song.mvId.takeIf { it.isNotBlank() && it != "0" }
    if (knownId == null && !song.canFetchMetadata()) return null
    val cookie = store.currentNetEaseAccount().cookie
    val mvId = knownId ?: api.fetchSongMetadata(song.id, cookie).second.takeIf { it.isNotBlank() }
      ?: return null
    return api.fetchMvInfo(mvId, song.title, song.artist, song.coverUrl, cookie)
  }

  suspend fun resolveAudioUrl(song: Song, mode: AudioSourceMode? = null): String? {
    if (song.isLocalFile()) return song.audioUrl?.takeIf { it.isNotBlank() }
    downloadManager?.findLocalFilePath(song)?.let { return Uri.fromFile(File(it)).toString() }
    when (song.source) {
      "audius" -> return openSourcesApi.resolveAudiusStreamUrl(song.id)
      "archive" -> return openSourcesApi.resolveArchiveStreamUrl(song.id)
      "radio" -> {
        radioScope.launch { openSourcesApi.notifyRadioClick(song.id) }
        return song.audioUrl
      }
    }
    if (song.audioUrl != null && song.source == "itunes") return song.audioUrl
    val effectiveMode = mode ?: store.currentSettings().audioSourceMode
    val customSources = store.currentCustomSources()
    val enabledSources = customSources.filter { it.enabled }
    val cookie = store.currentNetEaseAccount().cookie

    // Hidden routing: any enabled custom source wins over the legacy mode, so an
    // imported source keeps working even when the mode is still METING_PRIMARY.
    if (enabledSources.isNotEmpty()) {
      val customUrl = resolveViaCustomSources(song, enabledSources)
      if (!customUrl.isNullOrBlank()) return customUrl
    }

    if (cookie.isNotBlank()) {
      val accountUrl = withNetworkFallback(null) { api.resolveNetEaseEnhanceUrl(song.id, cookie) }
      if (!accountUrl.isNullOrBlank()) return accountUrl
    }

    return api.resolveAudioUrl(song, effectiveMode, customSources, cookie)
  }

  private suspend fun resolveViaCustomSources(song: Song, sources: List<CustomAudioSource>): String? {
    for (source in sources) {
      val url = when (source.sourceType) {
        CustomSourceType.LX_JS_SCRIPT ->
          lxScriptEngine?.resolveMusicUrl(source, song, source.quality.ifBlank { "320k" })?.getOrNull()
        CustomSourceType.HTTP_TEMPLATE ->
          withNetworkFallback(null) { api.resolveCustomSourceUrl(source, song) }
      }
      if (!url.isNullOrBlank()) return url
    }
    return null
  }

  suspend fun fetchLyrics(song: Song, forceRefresh: Boolean = false): List<LyricLine> {
    downloadManager?.findOfflineLyrics(song)?.takeIf { it.isNotEmpty() }?.let { return it }
    if (song.isLiveRadio() || song.isLocalFile()) return emptyList()
    val key = songStorageKey(song)
    if (!forceRefresh) lyricsCache[key]?.let { return it }
    val lyrics = withNetworkFallback(emptyList()) {
      api.fetchLyrics(song, store.currentNetEaseAccount().cookie)
    }
    currentCoroutineContext().ensureActive()
    if (lyrics.isNotEmpty()) lyricsCache[key] = lyrics
    return lyrics
  }

  suspend fun testSourceConnectivity(mode: AudioSourceMode): Pair<Boolean, String> =
    api.testSourceConnectivity(
      mode = mode,
      customSources = store.currentCustomSources(),
      neteaseCookie = store.currentNetEaseAccount().cookie,
    )

  // ---------- netease account ----------

  suspend fun loginNetEaseWithCookie(rawCookie: String): Result<NetEaseAccount> {
    val cookie = sanitizeCookie(rawCookie)
    if (cookie.isEmpty()) {
      return Result.failure(OnlineMusicException("Cookie 不能为空"))
    }
    return try {
      val account = api.fetchNetEaseAccount(cookie)
      if (account == null) {
        Result.failure(OnlineMusicException("登录失败：Cookie 无效或已过期"))
      } else {
        store.saveNetEaseAccount(account)
        Result.success(account)
      }
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  suspend fun logoutNetEase() = store.clearNetEaseAccount()

  suspend fun createNetEaseQrKey(): Result<String> = api.createNetEaseQrKey()

  suspend fun pollNetEaseQrStatus(unikey: String): NetEaseQrStatus = api.pollNetEaseQrStatus(unikey)

  suspend fun loadNetEaseUserPlaylists(): List<OnlinePlaylist> {
    val account = store.currentNetEaseAccount()
    if (!account.isLoggedIn || account.userId <= 0L) return emptyList()
    return withNetworkFallback(emptyList()) {
      api.fetchNetEaseUserPlaylists(account.userId, account.cookie)
    }
  }

  // ---------- heartbeat mode ----------

  suspend fun loadHeartbeatSongs(seedSong: Song? = null): Pair<List<Song>, Boolean> {
    val account = store.currentNetEaseAccount()
    val playlists = loadNetEaseUserPlaylists()
    val likedPlaylistId = (playlists.firstOrNull { it.specialType == 5 } ?: playlists.firstOrNull())?.id
    val favorites = withNetworkFallback(emptyList()) { store.favoriteSongs.first() }
    val seed = resolveHeartbeatSeed(seedSong, account, likedPlaylistId, favorites)
    val result = if (seed != null) {
      withNetworkFallback(HeartbeatApiResult()) {
        api.fetchHeartbeatRecommendations(seed.id, likedPlaylistId, account.cookie)
      }
    } else {
      HeartbeatApiResult()
    }

    val similar = result.recommended.toMutableList()
    if (seed != null && similar.size < 8) {
      val primaryArtist = seed.resolvedArtists().firstOrNull()
      if (primaryArtist != null) {
        similar += loadArtistProfile(primaryArtist.id, primaryArtist.name).hotSongs
          .filterNot { it.source == seed.source && it.id == seed.id }
      }
    }
    val blended = blendHeartbeatQueue(
      seed = seedSong ?: seed,
      keepSeedFirst = seedSong != null,
      similarSongs = similar,
      familiarSongs = result.familiar + favorites.shuffled(),
    )
    val hasFreshSimilarSongs = similar.any { seedSong == null || it.source != seedSong.source || it.id != seedSong.id }
    return blended to hasFreshSimilarSongs
  }

  private suspend fun resolveHeartbeatSeed(
    seedSong: Song?,
    account: NetEaseAccount,
    likedPlaylistId: String?,
    favorites: List<Song>,
  ): Song? {
    fun isNetEase(song: Song) = song.source == "netease" && song.id.isNotBlank()
    seedSong?.takeIf(::isNetEase)?.let { return it }
    if (seedSong != null && seedSong.source != "netease") {
      // searchSongs can fall back to iTunes, whose IDs are unusable on NetEase.
      val match = withNetworkFallback(null) {
        api.searchSongs("${seedSong.title} ${seedSong.artist}", limit = 1, neteaseCookie = account.cookie)
          .firstOrNull()?.takeIf(::isNetEase)
      }
      if (match != null) return match
    }
    if (account.isLoggedIn && !likedPlaylistId.isNullOrBlank()) {
      val likedSongs = withNetworkFallback(emptyList()) {
        loadPlaylistDetail(likedPlaylistId, limit = 30).second
      }
      likedSongs.firstOrNull(::isNetEase)?.let { return it }
    }
    favorites.firstOrNull(::isNetEase)?.let { return it }
    return withNetworkFallback(emptyList()) { loadHomeFeed().dailyPicks }.firstOrNull(::isNetEase)
  }

  // ---------- artists & albums ----------

  suspend fun loadArtistProfile(
    artistId: String,
    artistName: String,
    forceRefresh: Boolean = false,
  ): ArtistProfile {
    val key = if (artistId.isNotBlank()) "id:$artistId" else "name:${artistName.trim().lowercase()}"
    if (!forceRefresh) artistProfileCache[key]?.let { return it }
    val cookie = store.currentNetEaseAccount().cookie
    val profile = withNetworkFallback(ArtistProfile(id = artistId, name = artistName)) {
      api.fetchArtistDetail(artistId, artistName, cookie)
    }
    currentCoroutineContext().ensureActive()
    if (profile.hotSongs.isNotEmpty() || profile.avatarUrl.isNotBlank()) {
      artistProfileCache[key] = profile
    }
    return profile
  }

  suspend fun loadAlbumDetail(
    albumId: String,
    forceRefresh: Boolean = false,
  ): Pair<OnlinePlaylist, List<Song>> {
    if (!forceRefresh) albumDetailCache[albumId]?.let { return it }
    val cookie = store.currentNetEaseAccount().cookie
    val detail = withNetworkFallback(OnlinePlaylist(id = albumId, name = "", coverUrl = "") to emptyList<Song>()) {
      api.fetchAlbumDetail(albumId, cookie)
    }
    currentCoroutineContext().ensureActive()
    if (detail.second.isNotEmpty()) albumDetailCache[albumId] = detail
    return detail
  }

  // ---------- custom covers ----------

  val customCovers: Flow<Map<String, String>> get() = store.customCovers

  suspend fun saveCustomCoverForSong(song: Song, coverUri: String, applyToAlbum: Boolean) {
    val trimmed = coverUri.trim()
    if (trimmed.isEmpty()) return
    val updated = store.currentCustomCovers().toMutableMap()
    updated[songCoverKey(song)] = trimmed
    if (applyToAlbum && song.album.isNotBlank()) {
      updated[albumCoverKey(song.album)] = trimmed
    }
    store.setCustomCovers(updated)
  }

  suspend fun importLocalCoverForSong(
    song: Song,
    sourceUri: Uri,
    applyToAlbum: Boolean,
  ): Result<String> {
    return try {
      val internalUri = store.copyCoverUriToInternalStorage(sourceUri)
      saveCustomCoverForSong(song, internalUri, applyToAlbum)
      Result.success(internalUri)
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  suspend fun resetCustomCoverForSong(song: Song, resetAlbumToo: Boolean) {
    val keys = mutableSetOf(songCoverKey(song))
    if (resetAlbumToo && song.album.isNotBlank()) keys.add(albumCoverKey(song.album))
    store.removeCustomCoverKeys(keys)
  }

  suspend fun clearCustomCovers() = store.clearCustomCovers()

  // ---------- custom audio sources ----------

  suspend fun importCustomSourcesFromJson(rawJson: String): Result<Int> =
    importCustomSourcesFromContent(rawJson)

  suspend fun importCustomSourcesFromContent(rawContent: String, fileName: String = ""): Result<Int> {
    return try {
      val sources = CustomSourceParser.parseImportContent(rawContent, fileName)
      if (sources.isEmpty()) {
        Result.failure(IllegalArgumentException("未识别到有效的 .js 音源脚本或 JSON 配置文件"))
      } else {
        val count = store.importCustomSources(sources)
        enableCustomSourcesAfterImport(count)
        Result.success(count)
      }
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  suspend fun importCustomSourcesFromUrl(url: String): Result<Int> {
    if (url.isBlank()) return Result.failure(IllegalArgumentException("配置地址不能为空"))
    return try {
      val sources = api.fetchCustomSourcesFromUrl(url)
      if (sources.isEmpty()) {
        Result.failure(IllegalArgumentException("未识别到有效的 .js 音源脚本或 JSON 配置文件"))
      } else {
        val count = store.importCustomSources(sources)
        enableCustomSourcesAfterImport(count)
        Result.success(count)
      }
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  /**
   * Freshly imported sources are only reached by the resolver once the mode is
   * custom-first, so promote a Meting-only setup after a successful import.
   */
  private suspend fun enableCustomSourcesAfterImport(importedCount: Int) {
    if (importedCount <= 0) return
    if (store.currentSettings().audioSourceMode != AudioSourceMode.METING_PRIMARY) return
    store.updateSettings { it.copy(audioSourceMode = AudioSourceMode.CUSTOM_FIRST) }
  }

  suspend fun testCustomSource(source: CustomAudioSource): Pair<Boolean, String> {
    if (source.sourceType != CustomSourceType.LX_JS_SCRIPT) return api.testCustomSource(source)
    val sample = Song(
      id = "1973665667",
      title = "海屿你",
      artist = "马也_Crabbit",
      album = "海屿你",
      coverUrl = "",
      durationMs = 295940L,
    )
    val result = lxScriptEngine?.resolveMusicUrl(source, sample, source.quality.ifBlank { "320k" })
      ?: return false to "脚本解析失败"
    return result.fold(
      onSuccess = { true to "脚本音源可用" },
      onFailure = { false to (it.message ?: "脚本解析失败") },
    )
  }

  private fun sanitizeCookie(rawCookie: String): String =
    rawCookie.trim()
      .removePrefix("Cookie:")
      .removePrefix("cookie:")
      .replace("\r", " ")
      .replace("\n", " ")
      .split(';')
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .joinToString("; ")

  // ---------- device audio and downloads ----------

  val downloadedTracks: Flow<List<DownloadedTrack>> get() = downloadManager?.downloadedTracks ?: store.downloadedTracks
  val activeDownloads: StateFlow<Map<String, DownloadProgress>> =
    downloadManager?.activeDownloads ?: MutableStateFlow(emptyMap())

  suspend fun scanDeviceLocalMusic(): List<Song> = localMusicScanner?.scanDeviceAudio().orEmpty()

  fun downloadSong(song: Song, onResult: ((Boolean, String) -> Unit)? = null) {
    if (downloadManager == null) {
      onResult?.invoke(false, "下载服务不可用")
      return
    }
    downloadManager.startDownload(song, { resolveAudioUrl(it) }, { fetchLyrics(it) }, onResult)
  }

  fun cancelDownload(songKey: String) {
    downloadManager?.cancelDownload(songKey)
  }

  suspend fun deleteDownloadedTrack(songKey: String) {
    downloadManager?.deleteDownload(songKey)
  }

  // ---------- local store passthrough ----------

  val favoriteSongs: Flow<List<Song>> get() = store.favoriteSongs
  val recentSongs: Flow<List<Song>> get() = store.recentSongs
  val userPlaylists: Flow<List<UserPlaylist>> get() = store.userPlaylists
  val searchHistory: Flow<List<String>> get() = store.searchHistory
  val settings: Flow<AppSettings> get() = store.settings
  val customSources: Flow<List<CustomAudioSource>> get() = store.customSources
  val neteaseAccount: Flow<NetEaseAccount> get() = store.neteaseAccount

  suspend fun toggleFavorite(song: Song): Boolean = store.toggleFavorite(song)

  suspend fun recordRecent(song: Song) = store.recordRecent(song)

  suspend fun createPlaylist(name: String): UserPlaylist = store.createPlaylist(name)

  suspend fun deletePlaylist(playlistId: String) = store.deletePlaylist(playlistId)

  suspend fun addSongToPlaylist(playlistId: String, song: Song) = store.addSongToPlaylist(playlistId, song)

  suspend fun removeSongFromPlaylist(playlistId: String, songId: String) = store.removeSongFromPlaylist(playlistId, songId)

  suspend fun saveOnlinePlaylist(playlist: OnlinePlaylist, songs: List<Song>) = store.saveOnlinePlaylist(playlist, songs)

  suspend fun addSearchQuery(query: String) = store.addSearchQuery(query)

  suspend fun clearSearchHistory() = store.clearSearchHistory()

  suspend fun clearRecentSongs() = store.clearRecentSongs()

  suspend fun updateSettings(transform: (AppSettings) -> AppSettings) = store.updateSettings(transform)

  suspend fun addOrUpdateCustomSource(source: CustomAudioSource) = store.addOrUpdateCustomSource(source)

  suspend fun deleteCustomSource(id: String) = store.deleteCustomSource(id)

  suspend fun toggleCustomSourceEnabled(id: String) = store.toggleCustomSourceEnabled(id)

  suspend fun currentCustomSources(): List<CustomAudioSource> = store.currentCustomSources()

  suspend fun currentNetEaseAccount(): NetEaseAccount = store.currentNetEaseAccount()

  fun invalidateCaches() {
    cachedHomeFeed = null
    cachedToplists = null
    playlistDetailCache.clear()
    lyricsCache.clear()
    artistProfileCache.clear()
    albumDetailCache.clear()
  }

  private companion object {
    const val HOT_CHART_ID = "3778678"      // 热歌榜
    const val RISING_CHART_ID = "19723756"  // 飙升榜
    const val NEW_SONGS_CHART_ID = "3779629" // 新歌榜
  }
}
