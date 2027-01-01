package com.utsusemi.echo.data.local

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.CustomAudioSource
import com.utsusemi.echo.model.CustomSourceType
import com.utsusemi.echo.model.DownloadedTrack
import com.utsusemi.echo.model.MusicPlatform
import com.utsusemi.echo.model.NetEaseAccount
import com.utsusemi.echo.model.PlatformAccount
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.UserPlaylist
import com.utsusemi.echo.model.songStorageKey
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "utsusemi_echo_store")

class UserMusicStore(private val context: Context) {

  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }

  private object Keys {
    val FAVORITE_SONGS = stringPreferencesKey("favorite_songs")
    val RECENT_SONGS = stringPreferencesKey("recent_songs")
    val DOWNLOADED_TRACKS = stringPreferencesKey("downloaded_tracks")
    val USER_PLAYLISTS = stringPreferencesKey("user_playlists")
    val SEARCH_HISTORY = stringPreferencesKey("search_history")
    val SETTINGS = stringPreferencesKey("settings")
    val CUSTOM_SOURCES = stringPreferencesKey("custom_audio_sources")
    val NETEASE_ACCOUNT = stringPreferencesKey("netease_account")
    val PLATFORM_ACCOUNTS = stringPreferencesKey("platform_accounts")
    val CUSTOM_COVERS = stringPreferencesKey("custom_covers")
  }

  private val preferences = context.dataStore.data.catch { exception ->
    if (exception is IOException) emit(emptyPreferences()) else throw exception
  }

  val favoriteSongs: Flow<List<Song>> =
    preferences.map { prefs -> decodePreference(prefs, Keys.FAVORITE_SONGS, emptyList<Song>()).orEmpty() }

  val recentSongs: Flow<List<Song>> =
    preferences.map { prefs -> decodePreference(prefs, Keys.RECENT_SONGS, emptyList<Song>()).orEmpty() }

  val userPlaylists: Flow<List<UserPlaylist>> =
    preferences.map { prefs -> decodePreference(prefs, Keys.USER_PLAYLISTS, emptyList<UserPlaylist>()).orEmpty() }

  val searchHistory: Flow<List<String>> =
    preferences.map { prefs -> decodePreference(prefs, Keys.SEARCH_HISTORY, emptyList<String>()).orEmpty() }

  val settings: Flow<AppSettings> =
    preferences.map { prefs -> decodePreference(prefs, Keys.SETTINGS, AppSettings()) ?: AppSettings() }

  val customSources: Flow<List<CustomAudioSource>> =
    preferences.map { prefs ->
      decodePreference(prefs, Keys.CUSTOM_SOURCES, emptyList<CustomAudioSource>()).orEmpty()
    }

  val neteaseAccount: Flow<NetEaseAccount> =
    preferences.map { prefs -> decodePreference(prefs, Keys.NETEASE_ACCOUNT, NetEaseAccount()) ?: NetEaseAccount() }

  val platformAccounts: Flow<Map<MusicPlatform, PlatformAccount>> = preferences
    .distinctUntilChanged { old, new -> old[Keys.PLATFORM_ACCOUNTS] == new[Keys.PLATFORM_ACCOUNTS] }
    .map { prefs -> readPlatformAccounts(prefs).orEmpty() }

  val customCovers: Flow<Map<String, String>> =
    preferences.map { prefs ->
      decodePreference(prefs, Keys.CUSTOM_COVERS, emptyMap<String, String>()).orEmpty()
    }

  val downloadedTracks: Flow<List<DownloadedTrack>> = preferences
    .distinctUntilChanged { old, new -> old[Keys.DOWNLOADED_TRACKS] == new[Keys.DOWNLOADED_TRACKS] }
    .map { prefs -> decodePreference(prefs, Keys.DOWNLOADED_TRACKS, emptyList<DownloadedTrack>()).orEmpty() }
    .flowOn(Dispatchers.Default)

  suspend fun currentDownloadedTracks(): List<DownloadedTrack> = downloadedTracks.first()

  suspend fun saveDownloadedTrack(track: DownloadedTrack) =
    updateDownloads(songStorageKey(track.song), track)

  suspend fun removeDownloadedTrack(songKey: String) = updateDownloads(songKey, null)

  private suspend fun updateDownloads(songKey: String, replacement: DownloadedTrack?) {
    context.dataStore.edit { prefs ->
      val tracks = decodePreference(prefs, Keys.DOWNLOADED_TRACKS, emptyList<DownloadedTrack>())
        ?: throw IOException("无法读取下载记录")
      val remaining = tracks.filterNot { songStorageKey(it.song) == songKey }
      prefs[Keys.DOWNLOADED_TRACKS] = json.encodeToString(listOfNotNull(replacement) + remaining)
    }
  }

  suspend fun toggleFavorite(song: Song): Boolean {
    var isFavorite = false
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.FAVORITE_SONGS, emptyList<Song>())?.toMutableList() ?: return@edit
      val index = current.indexOfFirst { it.id == song.id && it.source == song.source }
      if (index >= 0) {
        current.removeAt(index)
        isFavorite = false
      } else {
        current.add(0, song)
        isFavorite = true
      }
      prefs[Keys.FAVORITE_SONGS] = json.encodeToString(current)
    }
    return isFavorite
  }

  suspend fun recordRecent(song: Song) {
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.RECENT_SONGS, emptyList<Song>())?.toMutableList() ?: return@edit
      current.removeAll { it.id == song.id && it.source == song.source }
      current.add(0, song)
      while (current.size > MAX_RECENT_SONGS) current.removeAt(current.lastIndex)
      prefs[Keys.RECENT_SONGS] = json.encodeToString(current)
    }
  }

  suspend fun createPlaylist(name: String): UserPlaylist {
    val playlist = UserPlaylist(
      id = "local_${System.currentTimeMillis()}",
      name = name.trim().ifEmpty { "未命名歌单" },
    )
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.USER_PLAYLISTS, emptyList<UserPlaylist>())?.toMutableList() ?: return@edit
      current.add(0, playlist)
      prefs[Keys.USER_PLAYLISTS] = json.encodeToString(current)
    }
    return playlist
  }

  suspend fun deletePlaylist(playlistId: String) {
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.USER_PLAYLISTS, emptyList<UserPlaylist>()) ?: return@edit
      prefs[Keys.USER_PLAYLISTS] = json.encodeToString(current.filterNot { it.id == playlistId })
    }
  }

  suspend fun addSongToPlaylist(playlistId: String, song: Song) {
    updatePlaylist(playlistId) { playlist ->
      if (playlist.songs.none { it.id == song.id && it.source == song.source }) {
        playlist.copy(songs = playlist.songs + song)
      } else playlist
    }
  }

  suspend fun removeSongFromPlaylist(playlistId: String, songId: String) {
    updatePlaylist(playlistId) { playlist ->
      playlist.copy(songs = playlist.songs.filterNot { it.id == songId })
    }
  }

  suspend fun saveOnlinePlaylist(playlist: com.utsusemi.echo.model.OnlinePlaylist, songs: List<Song>) {
    val userPlaylist = UserPlaylist(
      id = playlist.id,
      name = playlist.name,
      coverUrl = playlist.coverUrl,
      songs = songs,
      isCollectedOnline = true,
      sourceLabel = "在线歌单",
    )
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.USER_PLAYLISTS, emptyList<UserPlaylist>()) ?: return@edit
      if (current.any { it.id == playlist.id }) return@edit
      prefs[Keys.USER_PLAYLISTS] = json.encodeToString(listOf(userPlaylist) + current)
    }
  }

  suspend fun addSearchQuery(query: String) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.SEARCH_HISTORY, emptyList<String>())?.toMutableList() ?: return@edit
      current.remove(trimmed)
      current.add(0, trimmed)
      while (current.size > MAX_SEARCH_HISTORY) current.removeAt(current.lastIndex)
      prefs[Keys.SEARCH_HISTORY] = json.encodeToString(current)
    }
  }

  suspend fun clearSearchHistory() {
    context.dataStore.edit { prefs -> prefs.remove(Keys.SEARCH_HISTORY) }
  }

  suspend fun clearRecentSongs() {
    context.dataStore.edit { prefs -> prefs.remove(Keys.RECENT_SONGS) }
  }

  suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.SETTINGS, AppSettings()) ?: return@edit
      prefs[Keys.SETTINGS] = json.encodeToString(transform(current))
    }
  }

  suspend fun currentSettings(): AppSettings = settings.first()

  // ---------- custom audio sources ----------

  suspend fun addOrUpdateCustomSource(source: CustomAudioSource) {
    val normalized = source.copy(id = source.id.ifBlank { "custom_${System.currentTimeMillis()}" })
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.CUSTOM_SOURCES, emptyList<CustomAudioSource>())?.toMutableList()
      if (current == null) return@edit
      val index = current.indexOfFirst { it.id == normalized.id }
      if (index >= 0) current[index] = normalized else current.add(0, normalized)
      prefs[Keys.CUSTOM_SOURCES] = json.encodeToString(current)
    }
  }

  suspend fun importCustomSources(sources: List<CustomAudioSource>): Int {
    if (sources.isEmpty()) return 0
    var imported = 0
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.CUSTOM_SOURCES, emptyList<CustomAudioSource>())?.toMutableList()
      if (current == null) return@edit
      for (source in sources) {
        if (source.urlTemplate.isBlank()) continue
        // Script sources all share the `lx://script` placeholder URL, so they are
        // matched by id only; template sources still dedupe by URL.
        val index = current.indexOfFirst {
          it.id == source.id ||
            (source.sourceType != CustomSourceType.LX_JS_SCRIPT && it.urlTemplate == source.urlTemplate)
        }
        if (index >= 0) current[index] = source else current.add(0, source)
        imported++
      }
      prefs[Keys.CUSTOM_SOURCES] = json.encodeToString(current)
    }
    return imported
  }

  suspend fun deleteCustomSource(id: String) {
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.CUSTOM_SOURCES, emptyList<CustomAudioSource>()) ?: return@edit
      prefs[Keys.CUSTOM_SOURCES] = json.encodeToString(current.filterNot { it.id == id })
    }
  }

  suspend fun toggleCustomSourceEnabled(id: String) {
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.CUSTOM_SOURCES, emptyList<CustomAudioSource>()) ?: return@edit
      prefs[Keys.CUSTOM_SOURCES] = json.encodeToString(
        current.map { if (it.id == id) it.copy(enabled = !it.enabled) else it },
      )
    }
  }

  suspend fun currentCustomSources(): List<CustomAudioSource> = customSources.first()

  // ---------- netease account ----------

  suspend fun saveNetEaseAccount(account: NetEaseAccount) {
    context.dataStore.edit { prefs -> prefs[Keys.NETEASE_ACCOUNT] = json.encodeToString(account) }
  }

  suspend fun clearNetEaseAccount() {
    context.dataStore.edit { prefs -> prefs.remove(Keys.NETEASE_ACCOUNT) }
  }

  suspend fun currentNetEaseAccount(): NetEaseAccount = neteaseAccount.first()

  // ---------- platform accounts ----------

  private fun readPlatformAccounts(prefs: Preferences): Map<MusicPlatform, PlatformAccount>? =
    decodePreference(prefs, Keys.PLATFORM_ACCOUNTS, emptyList<PlatformAccount>())?.associateBy { it.platform }

  suspend fun currentPlatformAccounts(): Map<MusicPlatform, PlatformAccount> = platformAccounts.first()

  suspend fun savePlatformAccount(account: PlatformAccount) = updatePlatformAccount(account.platform, account)

  suspend fun clearPlatformAccount(platform: MusicPlatform) = updatePlatformAccount(platform, null)

  private suspend fun updatePlatformAccount(platform: MusicPlatform, account: PlatformAccount?) {
    context.dataStore.edit { prefs ->
      val accounts = readPlatformAccounts(prefs)?.toMutableMap() ?: throw IOException("无法读取平台账号")
      if (account == null) accounts.remove(platform) else accounts[platform] = account
      if (accounts.isEmpty()) {
        prefs.remove(Keys.PLATFORM_ACCOUNTS)
      } else {
        prefs[Keys.PLATFORM_ACCOUNTS] = json.encodeToString(accounts.values.toList())
      }
    }
  }

  // ---------- custom covers ----------

  suspend fun setCustomCovers(entries: Map<String, String>) {
    val sanitized = entries.filterValues { it.isNotBlank() }
    context.dataStore.edit { prefs ->
      if (sanitized.isEmpty()) {
        prefs.remove(Keys.CUSTOM_COVERS)
      } else {
        prefs[Keys.CUSTOM_COVERS] = json.encodeToString(sanitized)
      }
    }
  }

  suspend fun removeCustomCoverKeys(keys: Set<String>) {
    if (keys.isEmpty()) return
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.CUSTOM_COVERS, emptyMap<String, String>()) ?: return@edit
      val remaining = current.filterKeys { it !in keys }
      if (remaining.isEmpty()) {
        prefs.remove(Keys.CUSTOM_COVERS)
      } else {
        prefs[Keys.CUSTOM_COVERS] = json.encodeToString(remaining)
      }
    }
  }

  suspend fun clearCustomCovers() {
    context.dataStore.edit { prefs -> prefs.remove(Keys.CUSTOM_COVERS) }
    withContext(Dispatchers.IO) {
      customCoverDir().listFiles()?.forEach { it.delete() }
    }
  }

  suspend fun currentCustomCovers(): Map<String, String> = customCovers.first()

  /**
   * Copies a picked image into app-private storage so the cover survives the
   * temporary read permission of a photo-picker URI.
   */
  suspend fun copyCoverUriToInternalStorage(sourceUri: Uri): String = withContext(Dispatchers.IO) {
    val dir = customCoverDir()
    val file = File(
      dir,
      "cover_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg",
    )
    val input = context.contentResolver.openInputStream(sourceUri)
      ?: throw IOException("无法读取所选图片")
    try {
      input.use { stream ->
        file.outputStream().use { output ->
          val buffer = ByteArray(COPY_BUFFER_BYTES)
          var total = 0L
          while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_CUSTOM_COVER_BYTES) {
              throw IOException("图片超过 10MB 限制")
            }
            output.write(buffer, 0, read)
          }
        }
      }
    } catch (exception: Exception) {
      file.delete()
      throw exception
    }
    Uri.fromFile(file).toString()
  }

  private fun customCoverDir(): File = File(context.filesDir, CUSTOM_COVER_DIR).apply { mkdirs() }

  private suspend fun updatePlaylist(playlistId: String, transform: (UserPlaylist) -> UserPlaylist) {
    context.dataStore.edit { prefs ->
      val current = decodePreference(prefs, Keys.USER_PLAYLISTS, emptyList<UserPlaylist>()) ?: return@edit
      val updated = current.map {
        if (it.id == playlistId) transform(it) else it
      }
      prefs[Keys.USER_PLAYLISTS] = json.encodeToString(updated)
    }
  }

  // Null signals a decode failure. Writers leave that stored value in place.
  private inline fun <reified T : Any> decodePreference(prefs: Preferences, key: Preferences.Key<String>, default: T): T? {
    val raw = prefs[key]
    if (raw.isNullOrBlank()) return default
    return try {
      json.decodeFromString<T>(raw)
    } catch (_: IllegalArgumentException) {
      Log.w(TAG, "Could not decode preference ${key.name}")
      null
    }
  }

  private companion object {
    const val TAG = "UserMusicStore"
    const val MAX_RECENT_SONGS = 100
    const val MAX_SEARCH_HISTORY = 15
    const val CUSTOM_COVER_DIR = "custom_covers"
    const val MAX_CUSTOM_COVER_BYTES = 10L * 1024L * 1024L
    const val COPY_BUFFER_BYTES = 64 * 1024
  }
}
