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
import com.utsusemi.echo.data.remote.PlatformAccountHelper
import com.utsusemi.echo.data.remote.PlatformSearchApi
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
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.NetEaseQrStatus
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.model.PlatformAccount
import com.utsusemi.echo.model.PlaybackSourcePriority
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal fun mergeUnifiedSearchResults(
  primary: List<Song>,
  audius: List<Song>,
  archive: List<Song>,
  query: String = "",
): List<Song> {
  val relevantAudius = if (query.isBlank()) audius else rankOpenSourceResults(audius, query, strictCjkPhrase = false)
  val relevantArchive = if (query.isBlank()) archive else rankOpenSourceResults(archive, query, strictCjkPhrase = true)
  return (relevantAudius + relevantArchive + primary).distinctBy { it.source to it.id }
}

// Common artist and title variants. Fold only for matching, never for display.
private val simplifiedChars = mapOf(
  '倫' to '伦', '髮' to '发', '愛' to '爱', '戰' to '战', '殤' to '殇', '蘭' to '兰',
  '鐵' to '铁', '廢' to '废', '國' to '国', '樂' to '乐', '語' to '语', '華' to '华',
  '陳' to '陈', '張' to '张', '劉' to '刘', '鄧' to '邓', '黃' to '黄', '許' to '许',
  '孫' to '孙', '鄭' to '郑', '蘇' to '苏', '謝' to '谢', '楊' to '杨', '趙' to '赵',
  '葉' to '叶', '盧' to '卢', '蕭' to '萧', '歐' to '欧', '陽' to '阳', '韋' to '韦',
  '馬' to '马', '馮' to '冯', '龍' to '龙', '鳳' to '凤', '夢' to '梦', '風' to '风',
  '雲' to '云', '無' to '无', '時' to '时', '間' to '间', '東' to '东', '為' to '为',
  '與' to '与', '這' to '这', '說' to '说', '來' to '来', '會' to '会', '對' to '对',
  '開' to '开', '關' to '关', '聽' to '听', '見' to '见', '點' to '点', '經' to '经',
  '頭' to '头', '書' to '书', '畫' to '画', '聲' to '声', '響' to '响', '飛' to '飞',
  '紅' to '红', '藍' to '蓝', '綠' to '绿', '遠' to '远', '長' to '长', '誰' to '谁',
  '讓' to '让', '給' to '给', '從' to '从', '進' to '进', '過' to '过', '還' to '还',
  '裏' to '里', '裡' to '里', '邊' to '边', '動' to '动', '靜' to '静', '歡' to '欢',
  '傷' to '伤', '淚' to '泪', '寫' to '写', '詩' to '诗', '詞' to '词', '調' to '调',
  '彈' to '弹', '舊' to '旧', '歲' to '岁', '櫻' to '樱', '陰' to '阴', '島' to '岛',
  '橋' to '桥', '車' to '车', '門' to '门', '燈' to '灯', '煙' to '烟', '記' to '记',
  '憶' to '忆', '戀' to '恋', '緣' to '缘', '願' to '愿', '別' to '别', '離' to '离',
  '歸' to '归', '護' to '护', '問' to '问', '嘆' to '叹', '話' to '话', '節' to '节',
  '鐘' to '钟', '鈴' to '铃', '鳥' to '鸟', '蟬' to '蝉', '魚' to '鱼', '鯨' to '鲸',
  '貓' to '猫', '鶴' to '鹤', '發' to '发', '傑' to '杰', '臺' to '台', '灣' to '湾',
  '劍' to '剑', '體' to '体', '達' to '达', '學' to '学', '處' to '处', '區' to '区',
  '後' to '后', '萬' to '万', '雙' to '双', '隻' to '只', '簡' to '简', '單' to '单',
  '氣' to '气', '園' to '园', '親' to '亲', '寶' to '宝',
  '優' to '优', '髙' to '高', '澤' to '泽', '齋' to '斋', '廣' to '广', '濱' to '浜', '嶋' to '岛',
)

private fun String.normalizedForSearch(): String = buildString {
  for (char in this@normalizedForSearch.lowercase()) {
    if (char.isLetterOrDigit()) append(simplifiedChars[char] ?: char)
  }
}

private fun Char.isCjk(): Boolean = when (Character.UnicodeScript.of(code)) {
  Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA,
  Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL -> true
  else -> false
}

private val searchToken = Regex("[\\p{L}\\p{N}]+")

private fun rankOpenSourceResults(
  songs: List<Song>,
  query: String,
  strictCjkPhrase: Boolean,
): List<Song> {
  val normalized = query.normalizedForSearch()
  if (normalized.isEmpty()) return songs
  val cjk = normalized.filter { it.isCjk() }
  val distinctCjk = cjk.toSet()
  val words = searchToken.findAll(query).map { it.value.normalizedForSearch() }.toList()
  val tokens = words.filter { it.length >= 2 }.ifEmpty { words }

  fun score(song: Song): Int {
    val title = song.title.normalizedForSearch()
    val artist = song.artist.normalizedForSearch()
    if (normalized in title || normalized in artist) return 3
    val searchable = title + artist
    if (cjk.length >= 2) {
      if (strictCjkPhrase) return 0
      return if (distinctCjk.all { it in searchable }) 2 else 0
    }
    val withAlbum = searchable + song.album.normalizedForSearch()
    val matches = tokens.count { it in withAlbum }
    return when {
      matches == tokens.size -> 2
      !strictCjkPhrase && matches * 10 >= tokens.size * 7 -> 1
      else -> 0
    }
  }

  return songs.map { it to score(it) }
    .filter { it.second > 0 }
    .sortedByDescending { it.second }
    .map { it.first }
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

internal class PlaybackUrlResolver(
  private val api: OnlineMusicApi,
  private val openSourcesApi: OpenMusicSourcesApi,
  private val lxScriptEngine: LxScriptEngine?,
  private val downloadedUrl: suspend (Song) -> String?,
  private val notifyRadioClick: (String) -> Unit,
  private val currentSettings: suspend () -> AppSettings,
  private val currentCustomSources: suspend () -> List<CustomAudioSource>,
  private val currentCookie: suspend () -> String,
) {
  suspend fun resolve(song: Song, mode: AudioSourceMode? = null): String? {
    if (song.isLocalFile()) return song.audioUrl?.takeIf { it.isNotBlank() }
    downloadedUrl(song)?.let { return it }
    if (song.source == "radio") {
      notifyRadioClick(song.id)
      return song.audioUrl
    }

    val settings = currentSettings()
    val priority = settings.playbackSourcePriority
    val effectiveMode = mode ?: settings.audioSourceMode

    suspend fun custom(): String? =
      resolveViaCustomSources(song, currentCustomSources().filter { it.enabled })

    suspend fun resolveByPriority(builtIn: suspend () -> String?): String? = when (priority) {
      PlaybackSourcePriority.OFFICIAL_FIRST -> builtIn() ?: custom()
      PlaybackSourcePriority.CUSTOM_FIRST -> custom() ?: builtIn()
      PlaybackSourcePriority.OFFICIAL_ONLY -> builtIn()
    }

    return when (song.source) {
      "audius" -> resolveByPriority { openSourcesApi.resolveAudiusStreamUrl(song.id) }
      "archive" -> resolveByPriority { openSourcesApi.resolveArchiveStreamUrl(song.id) }
      "itunes" -> resolveByPriority { song.audioUrl?.takeIf { it.isNotBlank() } }
      "qq", "kugou", "kuwo" -> when (priority) {
        PlaybackSourcePriority.OFFICIAL_ONLY -> api.resolveItunesFallback(song)
        PlaybackSourcePriority.OFFICIAL_FIRST,
        PlaybackSourcePriority.CUSTOM_FIRST,
        -> custom() ?: api.resolveItunesFallback(song)
      }
      else -> resolveByPriority {
        // The repository owns custom routing. Defer previews until both full-stream paths miss.
        api.resolveAudioUrl(song, effectiveMode, emptyList(), currentCookie(), allowItunesFallback = false, accountFirst = true)
      } ?: api.resolveItunesFallback(song)
    }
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
}

internal suspend fun OnlineMusicApi.fetchCatalogLyrics(song: Song, cookie: String): List<LyricLine> {
  if (song.source !in setOf("qq", "kugou", "kuwo")) return fetchLyrics(song, cookie)

  val match = withNetworkFallback(null) {
    searchSongs("${song.title} ${song.artist}", neteaseCookie = cookie)
      .firstOrNull { it.source == "netease" }
  }
  // OnlineMusicApi skips the NetEase ID lookup only for iTunes and goes straight to LRCLIB.
  return fetchLyrics(match ?: song.copy(source = "itunes"), cookie)
}

internal fun NetEaseAccount.toPlatformAccount(): PlatformAccount = PlatformAccount(
  platform = MusicPlatform.NETEASE,
  accountId = userId.toString(),
  nickname = nickname,
  avatarUrl = avatarUrl,
  cookie = cookie,
  statusNote = if (vipType > 0) "已登录 · 会员账号" else "已登录",
)

internal fun mergePlatformAccounts(
  netease: NetEaseAccount,
  accounts: Map<MusicPlatform, PlatformAccount>,
): Map<MusicPlatform, PlatformAccount> =
  if (netease.isLoggedIn) accounts + (MusicPlatform.NETEASE to netease.toPlatformAccount())
  else accounts - MusicPlatform.NETEASE

class MusicRepository(
  private val api: OnlineMusicApi = OnlineMusicApi(),
  private val store: UserMusicStore,
  private val lxScriptEngine: LxScriptEngine? = null,
  private val openSourcesApi: OpenMusicSourcesApi = OpenMusicSourcesApi(),
  private val localMusicScanner: LocalMusicScanner? = null,
  private val downloadManager: SongDownloadManager? = null,
  private val platformAccountHelper: PlatformAccountHelper = PlatformAccountHelper(),
  private val platformSearchApi: PlatformSearchApi = PlatformSearchApi(),
) {

  private val radioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val playbackResolver = PlaybackUrlResolver(
    api, openSourcesApi, lxScriptEngine,
    downloadedUrl = { song -> downloadManager?.findLocalFilePath(song)?.let { Uri.fromFile(File(it)).toString() } },
    notifyRadioClick = { id -> radioScope.launch { openSourcesApi.notifyRadioClick(id) } },
    currentSettings = store::currentSettings,
    currentCustomSources = store::currentCustomSources,
    currentCookie = { store.currentNetEaseAccount().cookie },
  )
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
      SearchCategory.NETEASE -> withNetworkFallback(emptyList()) {
        api.searchSongs(trimmed, neteaseCookie = store.currentNetEaseAccount().cookie)
      }
      SearchCategory.QQ -> withNetworkFallback(emptyList()) {
        platformSearchApi.searchQqMusic(trimmed, cookie = store.currentPlatformAccounts()[MusicPlatform.QQ]?.cookie.orEmpty())
      }
      SearchCategory.KUGOU -> withNetworkFallback(emptyList()) {
        val accounts = store.currentPlatformAccounts()
        val cookie = accounts[MusicPlatform.KUGOU]?.cookie?.ifBlank { null }
          ?: accounts[MusicPlatform.KUGOU_CONCEPT]?.cookie
        platformSearchApi.searchKugou(trimmed, cookie = cookie.orEmpty())
      }
      SearchCategory.KUWO -> withNetworkFallback(emptyList()) {
        platformSearchApi.searchKuwo(trimmed, cookie = store.currentPlatformAccounts()[MusicPlatform.KUWO]?.cookie.orEmpty())
      }
      SearchCategory.INSTRUMENTAL -> openSourcesApi.searchArchiveInstrumental(trimmed)
      SearchCategory.RADIO -> openSourcesApi.searchRadioStations(trimmed)
      SearchCategory.ALL -> coroutineScope {
        val primary = async {
          withNetworkFallback(emptyList()) { api.searchSongs(trimmed, neteaseCookie = store.currentNetEaseAccount().cookie) }
        }
        val audius = async { withNetworkFallback(emptyList()) { openSourcesApi.searchAudius(trimmed, limit = 20) } }
        val archive = async {
          withNetworkFallback(emptyList()) { openSourcesApi.searchArchiveInstrumental(trimmed, limit = 8) }
        }
        mergeUnifiedSearchResults(primary.await(), audius.await(), archive.await(), query = trimmed)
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

  suspend fun resolveAudioUrl(song: Song, mode: AudioSourceMode? = null): String? =
    playbackResolver.resolve(song, mode)

  suspend fun fetchLyrics(song: Song, forceRefresh: Boolean = false): List<LyricLine> {
    downloadManager?.findOfflineLyrics(song)?.takeIf { it.isNotEmpty() }?.let { return it }
    if (song.isLiveRadio() || song.isLocalFile()) return emptyList()
    val key = songStorageKey(song)
    if (!forceRefresh) lyricsCache[key]?.let { return it }
    val lyrics = withNetworkFallback(emptyList()) {
      api.fetchCatalogLyrics(song, store.currentNetEaseAccount().cookie)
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

  // ---------- platform accounts ----------

  val platformAccounts: Flow<Map<MusicPlatform, PlatformAccount>> =
    combine(store.neteaseAccount, store.platformAccounts) { netease, accounts ->
      mergePlatformAccounts(netease, accounts)
    }

  suspend fun loginPlatformWithCookie(
    platform: MusicPlatform,
    rawCookie: String,
    customNickname: String = "",
  ): Result<PlatformAccount> {
    if (platform == MusicPlatform.NETEASE) {
      return loginNetEaseWithCookie(rawCookie).map { it.toPlatformAccount() }
    }
    return try {
      val result = platformAccountHelper.verifyAndBuildAccount(platform, rawCookie, customNickname)
      result.onSuccess { store.savePlatformAccount(it) }
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: Exception) {
      currentCoroutineContext().ensureActive()
      Result.failure(exception)
    }
  }

  suspend fun logoutPlatform(platform: MusicPlatform) {
    if (platform == MusicPlatform.NETEASE) logoutNetEase() else store.clearPlatformAccount(platform)
  }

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
