package com.utsusemi.echo.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.utsusemi.echo.data.MusicRepository
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.PlayMode
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.effectiveCoverUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaybackState(
  val currentSong: Song? = null,
  val queue: List<Song> = emptyList(),
  val currentIndex: Int = -1,
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val playMode: PlayMode = PlayMode.ORDER,
  val lyrics: List<LyricLine> = emptyList(),
  val isLyricsLoading: Boolean = false,
  val errorMessage: String? = null,
  val isHeartbeatLoading: Boolean = false,
  val sleepTimerRemainingMs: Long? = null,
  val sleepTimerStopAfterTrack: Boolean = false,
)

private val Song.queueKey get() = source to id

internal fun computeInsertNextQueue(
  queue: List<Song>,
  currentIndex: Int,
  incoming: List<Song>,
): Pair<List<Song>, Int> {
  if (incoming.isEmpty()) return queue to currentIndex
  if (queue.isEmpty()) return incoming.toList() to 0
  val current = queue.getOrNull(currentIndex) ?: return queue to currentIndex
  val next = incoming.filterNot { it.queueKey == current.queueKey }.distinctBy { it.queueKey }
  if (next.isEmpty()) return queue to currentIndex

  val moved = next.mapTo(mutableSetOf()) { it.queueKey }
  val updated = mutableListOf<Song>()
  var adjustedIndex = currentIndex
  queue.forEachIndexed { index, song ->
    if (song.queueKey in moved) {
      if (index < currentIndex) adjustedIndex--
    } else {
      updated.add(song)
      if (index == currentIndex) updated.addAll(next)
    }
  }
  return updated to adjustedIndex
}

/** App-wide playback state and commands. Construct and call on the main thread. */
class PlayerController(
  context: Context,
  private val musicRepository: MusicRepository,
) {
  private val context = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val _state = MutableStateFlow(PlaybackState())
  val state: StateFlow<PlaybackState> = _state.asStateFlow()

  private var controller: MediaController? = null
  private var controllerFuture: ListenableFuture<MediaController>? = null
  private var pendingTrack: Song? = null
  // Null when there is no pending connection or URL resolution for the selected track.
  private var pendingPlayWhenReady: Boolean? = null
  private var pendingSeekMs: Long? = null
  private var trackLoadJob: Job? = null
  private var lyricsJob: Job? = null
  private var coverJob: Job? = null
  private var heartbeatJob: Job? = null
  private var sleepTimerJob: Job? = null
  private val shuffleHistory = ArrayDeque<Int>()
  private var hasMediaItem = false
  private var released = false

  private val playerListener = object : Player.Listener {
    override fun onEvents(player: Player, events: Player.Events) {
      if (!hasMediaItem || player !== controller) return
      updatePlayerState(player)
      if (
        events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) &&
        player.playbackState == Player.STATE_ENDED &&
        player.playWhenReady
      ) {
        handleTrackEnded(player)
      }
    }

    override fun onPlayerError(error: PlaybackException) {
      if (!hasMediaItem) return
      Log.w(TAG, "Media3 playback failed", error)
      showPlaybackError(PLAYBACK_ERROR)
    }
  }

  init {
    connect()
    scope.launch {
      state.map { it.isPlaying }.distinctUntilChanged().collectLatest { isPlaying ->
        while (isPlaying) {
          delay(200L)
          controller?.let(::updatePlayerState)
        }
      }
    }
    scope.launch {
      state.map { current -> current.queue.takeIf { current.needsHeartbeatPrefetch() } }
        .distinctUntilChanged()
        .collectLatest { queue ->
          if (queue != null) prefetchHeartbeatSongs(queue)
        }
    }
  }

  private fun connect() {
    if (released || controllerFuture != null) return
    val sessionToken = SessionToken(context, ComponentName(context, EchoPlaybackService::class.java))
    val future = MediaController.Builder(context, sessionToken)
      .setListener(object : MediaController.Listener {
        override fun onDisconnected(disconnected: MediaController) {
          if (controller !== disconnected) return
          disconnected.removeListener(playerListener)
          controller = null
          controllerFuture = null
          pendingTrack = null
          hasMediaItem = false
          cancelTrackJobs()
          _state.update {
            it.copy(
              isPlaying = false,
              isBuffering = false,
              isLyricsLoading = false,
              errorMessage = if (it.isPlaying || it.isBuffering) CONNECTION_ERROR else it.errorMessage,
            )
          }
        }
      })
      .buildAsync()
    controllerFuture = future
    future.addListener({
      if (controllerFuture === future) {
        val connected = try {
          future.get().also { check(it.isConnected) }
        } catch (error: Exception) {
          Log.w(TAG, "Could not connect to playback service", error)
          controllerFuture = null
          pendingTrack = null
          showPlaybackError(CONNECTION_ERROR)
          null
        }
        if (connected != null) {
          controller = connected
          connected.addListener(playerListener)
          val request = pendingTrack
          pendingTrack = null
          request?.let { loadTrack(connected, it) }
        }
      }
    }, ContextCompat.getMainExecutor(context))
  }

  fun playTrack(song: Song, queue: List<Song> = listOf(song)) {
    val index = queue.indexOf(song).takeIf { it >= 0 }
      ?: queue.indexOfFirst { it.id == song.id && it.source == song.source }
    if (index < 0) {
      playQueue(listOf(song) + queue)
    } else {
      playQueue(queue.toMutableList().apply { this[index] = song }, index)
    }
  }

  fun playQueue(songs: List<Song>, startIndex: Int = 0) {
    loadQueue(songs, startIndex, positionMs = null, autoPlay = true)
  }

  fun handoffQueue(queue: List<Song>, startIndex: Int, positionMs: Long, autoPlay: Boolean = true) {
    if (queue.isEmpty()) return
    loadQueue(queue, startIndex.coerceIn(0, queue.lastIndex), positionMs.coerceAtLeast(0L), autoPlay)
  }

  private fun loadQueue(songs: List<Song>, startIndex: Int, positionMs: Long?, autoPlay: Boolean) {
    if (released || startIndex !in songs.indices) return
    heartbeatJob?.cancel()
    heartbeatJob = null
    if (state.value.isHeartbeatLoading) {
      _state.update {
        it.copy(
          isHeartbeatLoading = false,
          playMode = if (it.playMode == PlayMode.HEARTBEAT) PlayMode.ORDER else it.playMode,
        )
      }
    }
    shuffleHistory.clear()
    selectTrack(songs.toList(), startIndex, autoPlay, positionMs)
  }

  fun insertNextInQueue(songs: List<Song>) {
    if (released || songs.isEmpty()) return
    val current = state.value
    if (current.queue.isEmpty()) {
      playQueue(songs, 0)
      return
    }
    val (queue, index) = computeInsertNextQueue(current.queue, current.currentIndex, songs)
    if (queue === current.queue) return
    if (shuffleHistory.isNotEmpty()) {
      val positions = queue.indices.associateBy { queue[it].queueKey }
      for (i in shuffleHistory.indices) {
        shuffleHistory[i] = positions.getValue(current.queue[shuffleHistory[i]].queueKey)
      }
    }
    _state.update { it.copy(queue = queue, currentIndex = index) }
  }

  fun insertSimilarNext(onResult: ((Boolean, String) -> Unit)? = null) {
    if (released) return
    val seed = state.value.currentSong
    if (seed == null) {
      onResult?.invoke(false, "当前没有正在播放的歌曲")
      return
    }
    scope.launch {
      val (songs, _) = loadHeartbeatSongs(seed)
      val current = state.value
      // A cleared queue must not restart playback when recommendations arrive.
      val playing = current.currentSong
      if (playing == null) {
        onResult?.invoke(false, "当前没有正在播放的歌曲")
        return@launch
      }
      val upcoming = current.queue.asSequence().drop(current.currentIndex + 1).take(3)
        .map { it.queueKey }.toSet()
      val (fresh, queued) = songs
        .filterNot { it.queueKey == seed.queueKey || it.queueKey == playing.queueKey }
        .distinctBy { it.queueKey }
        .partition { it.queueKey !in upcoming }
      val picked = (fresh + queued).take(3)
      if (picked.isEmpty()) {
        onResult?.invoke(false, "暂未找到可插播的相似歌曲")
        return@launch
      }
      insertNextInQueue(picked)
      onResult?.invoke(true, "已将 ${picked.size} 首相似歌曲插播到下一首")
    }
  }

  fun playQueueIndex(index: Int) {
    val current = state.value
    if (released || index !in current.queue.indices) return
    if (
      current.playMode == PlayMode.SHUFFLE && hasMediaItem && index != current.currentIndex &&
      shuffleHistory.lastOrNull() != current.currentIndex
    ) {
      if (shuffleHistory.size == MAX_SHUFFLE_HISTORY) shuffleHistory.removeFirst()
      shuffleHistory.addLast(current.currentIndex)
    }
    selectTrack(current.queue, index)
  }

  private fun selectTrack(
    queue: List<Song>,
    index: Int,
    startPlayback: Boolean = true,
    positionMs: Long? = null,
  ) {
    pendingTrack = null
    cancelTrackJobs()
    // Keep the previous item in the service until the replacement is ready.
    hasMediaItem = false
    // A paused handoff still needs to prepare its item, unlike a paused queue edit.
    val prepareItem = startPlayback || positionMs != null
    if (prepareItem) pendingPlayWhenReady = startPlayback
    pendingSeekMs = positionMs
    if (!startPlayback) controller?.pause()
    val song = queue[index]
    _state.value = PlaybackState(
      currentSong = song,
      queue = queue,
      currentIndex = index,
      isBuffering = prepareItem,
      positionMs = positionMs ?: 0L,
      durationMs = song.durationMs.coerceAtLeast(0L),
      playMode = state.value.playMode,
      isHeartbeatLoading = state.value.isHeartbeatLoading,
      sleepTimerRemainingMs = state.value.sleepTimerRemainingMs,
      sleepTimerStopAfterTrack = state.value.sleepTimerStopAfterTrack,
    )

    if (!prepareItem) return

    val connected = controller
    if (connected == null) {
      pendingTrack = song
      connect()
    } else {
      loadTrack(connected, song)
    }
  }

  private fun loadTrack(connected: MediaController, song: Song) {
    trackLoadJob = scope.launch {
      try {
        val mode = musicRepository.settings.first().audioSourceMode
        val url = musicRepository.resolveAudioUrl(song, mode)
        currentCoroutineContext().ensureActive()
        if (url.isNullOrBlank()) {
          connected.pause()
          showPlaybackError("无法解析音频地址，请尝试切换音源")
          return@launch
        }

        val coverUrl = song.effectiveCoverUrl(musicRepository.customCovers.first())
        val metadata = MediaMetadata.Builder()
          .setTitle(song.title)
          .setArtist(song.artist)
          .setAlbumTitle(song.album)
        if (coverUrl.isNotBlank()) metadata.setArtworkUri(Uri.parse(coverUrl))
        val mediaItem = MediaItem.Builder()
          .setMediaId("${song.source}:${song.id}")
          .setUri(url)
          .setMediaMetadata(metadata.build())
          .build()
        val playWhenReady = pendingPlayWhenReady == true
        pendingPlayWhenReady = null
        if (!playWhenReady) connected.pause()
        // Media3 applies this initial seek as part of preparing the replacement item.
        val startMs = pendingSeekMs
        pendingSeekMs = null
        if (startMs == null) connected.setMediaItem(mediaItem) else connected.setMediaItem(mediaItem, startMs)
        hasMediaItem = true
        connected.prepare()
        if (playWhenReady) connected.play()
        updatePlayerState(connected)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Could not load track", error)
        hasMediaItem = false
        connected.pause()
        showPlaybackError(PLAYBACK_ERROR)
        return@launch
      }

      loadLyrics(song)
      if (song.coverUrl.isBlank()) loadMissingCover(connected, song)
      recordRecent(song)
    }
  }

  private fun loadMissingCover(connected: MediaController, song: Song) {
    coverJob = scope.launch {
      try {
        val enriched = musicRepository.enrichSongCover(song)
        currentCoroutineContext().ensureActive()
        if (enriched.coverUrl.isBlank()) return@launch
        val mediaId = "${song.source}:${song.id}"
        val item = connected.currentMediaItem ?: return@launch
        val current = state.value.currentSong ?: return@launch
        if (item.mediaId != mediaId || current.id != song.id || current.source != song.source) return@launch
        val artwork = enriched.effectiveCoverUrl(musicRepository.customCovers.first())
        currentCoroutineContext().ensureActive()
        if (connected.currentMediaItem?.mediaId != mediaId) return@launch
        _state.update { old ->
          old.copy(currentSong = enriched, queue = old.queue.map {
            if (it.id == song.id && it.source == song.source && it.coverUrl.isBlank()) it.copy(coverUrl = enriched.coverUrl) else it
          })
        }
        if (connected.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
          val metadata = item.mediaMetadata.buildUpon().setArtworkUri(Uri.parse(artwork)).build()
          connected.replaceMediaItem(connected.currentMediaItemIndex, item.buildUpon().setMediaMetadata(metadata).build())
        }
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        Log.w(TAG, "Could not load artwork", error)
      }
    }
  }

  private fun loadLyrics(song: Song) {
    _state.update { it.copy(isLyricsLoading = true) }
    lyricsJob = scope.launch {
      val lyrics = try {
        musicRepository.fetchLyrics(song)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        Log.w(TAG, "Could not load lyrics", error)
        emptyList()
      }
      currentCoroutineContext().ensureActive()
      _state.update { it.copy(lyrics = lyrics, isLyricsLoading = false) }
    }
  }

  private suspend fun recordRecent(song: Song) {
    try {
      musicRepository.recordRecent(song)
    } catch (error: CancellationException) {
      throw error
    } catch (error: Exception) {
      Log.w(TAG, "Could not save playback history", error)
    }
  }

  private fun updatePlayerState(player: Player) {
    if (!hasMediaItem) return
    _state.update {
      it.copy(
        isPlaying = player.isPlaying,
        isBuffering = player.playerError == null && player.playbackState == Player.STATE_BUFFERING,
        positionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = player.duration.takeIf { duration -> duration >= 0L }
          ?: it.currentSong?.durationMs?.coerceAtLeast(0L) ?: 0L,
      )
    }
  }

  private fun handleTrackEnded(player: Player) {
    val current = state.value
    if (current.sleepTimerStopAfterTrack) {
      _state.update { it.copy(sleepTimerStopAfterTrack = false) }
      player.pause()
      return
    }
    if (current.playMode == PlayMode.REPEAT_ONE) {
      player.seekTo(0L)
      player.play()
      return
    }

    val next = nextIndex(current)
    if (next == null) player.pause() else playQueueIndex(next)
  }

  private fun nextIndex(current: PlaybackState): Int? {
    if (current.playMode != PlayMode.SHUFFLE) {
      return (current.currentIndex + 1).takeIf { it in current.queue.indices }
    }
    return current.queue.indices.filterNot { current.isCurrentTrack(it) }.randomOrNull()
  }

  private fun PlaybackState.isCurrentTrack(index: Int): Boolean {
    val current = currentSong ?: return false
    val song = queue[index]
    return song.id == current.id && song.source == current.source
  }

  fun play() {
    val current = state.value
    if (released || current.currentSong == null) return
    if (pendingPlayWhenReady != null) {
      pendingPlayWhenReady = true
      return
    }
    val connected = controller
    if (connected == null || !hasMediaItem || connected.playerError != null) {
      if (!current.isBuffering) playQueueIndex(current.currentIndex)
      return
    }
    if (connected.playbackState == Player.STATE_ENDED) connected.seekTo(0L)
    connected.play()
    updatePlayerState(connected)
  }

  fun pause() {
    if (released) return
    if (pendingPlayWhenReady != null) pendingPlayWhenReady = false
    controller?.let {
      it.pause()
      updatePlayerState(it)
    }
  }

  fun setSleepTimerMinutes(minutes: Int) {
    if (released) return
    if (minutes <= 0) {
      cancelSleepTimer()
      return
    }
    sleepTimerJob?.cancel()
    val duration = minutes * 60_000L
    val deadline = SystemClock.elapsedRealtime() + duration
    _state.update { it.copy(sleepTimerRemainingMs = duration, sleepTimerStopAfterTrack = false) }
    sleepTimerJob = scope.launch {
      var remaining = duration
      while (remaining > 0L) {
        delay(minOf(1_000L, remaining))
        remaining = deadline - SystemClock.elapsedRealtime()
        if (remaining > 0L) _state.update { it.copy(sleepTimerRemainingMs = remaining) }
      }
      sleepTimerJob = null
      pause()
      _state.update { it.copy(sleepTimerRemainingMs = null) }
    }
  }

  fun setSleepTimerStopAfterTrack() {
    if (released) return
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    _state.update { it.copy(sleepTimerRemainingMs = null, sleepTimerStopAfterTrack = true) }
  }

  fun cancelSleepTimer() {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    _state.update { it.copy(sleepTimerRemainingMs = null, sleepTimerStopAfterTrack = false) }
  }

  fun togglePlayPause() {
    if (released || state.value.currentSong == null) return
    val connected = controller
    val shouldPause = pendingPlayWhenReady ?: (
      hasMediaItem && connected != null && connected.playerError == null &&
        connected.playWhenReady && connected.playbackState != Player.STATE_ENDED
      )
    if (shouldPause) pause() else play()
  }

  fun canSkipNext(current: PlaybackState = state.value): Boolean =
    current.queue.size > 1 || (current.queue.isNotEmpty() && current.playMode == PlayMode.HEARTBEAT)

  fun canSkipPrevious(current: PlaybackState = state.value): Boolean = current.queue.isNotEmpty()

  fun skipNext() {
    val current = state.value
    if (released || !canSkipNext(current)) return
    when {
      current.queue.size == 1 -> {
        // Heartbeat may still be waiting for its first recommendation.
        startHeartbeatMode { success, _ -> if (success) playQueueIndex(1) }
      }
      current.playMode != PlayMode.SHUFFLE && current.currentIndex >= current.queue.lastIndex ->
        playQueueIndex(0)
      else -> nextIndex(current)?.let(::playQueueIndex)
    }
  }

  fun skipPrevious() {
    val current = state.value
    if (released || !canSkipPrevious(current)) return
    if (current.queue.size == 1) {
      seekTo(0L)
      return
    }
    if (current.playMode != PlayMode.SHUFFLE) {
      playQueueIndex(if (current.currentIndex > 0) current.currentIndex - 1 else current.queue.lastIndex)
      return
    }
    while (shuffleHistory.isNotEmpty()) {
      val previous = shuffleHistory.removeLast()
      if (!current.isCurrentTrack(previous)) {
        selectTrack(current.queue, previous)
        return
      }
    }
    seekTo(0L)
  }

  fun seekTo(positionMs: Long) {
    if (pendingPlayWhenReady != null) {
      val position = positionMs.coerceAtLeast(0L)
      pendingSeekMs = position
      _state.update { it.copy(positionMs = position) }
      return
    }
    val connected = controller ?: return
    if (!hasMediaItem) return
    val duration = connected.duration
    val position = if (duration >= 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
    connected.seekTo(position)
    updatePlayerState(connected)
  }

  fun startHeartbeatMode(seedSong: Song? = null, onResult: ((Boolean, String) -> Unit)? = null) {
    val current = state.value
    if (released || current.isHeartbeatLoading) return
    startHeartbeatModeInternal(
      seedSong = seedSong ?: current.currentSong,
      keepCurrentTrackSeamless = seedSong == null && current.currentSong != null,
      onResult = onResult,
    )
  }

  private fun startHeartbeatModeInternal(
    seedSong: Song?,
    keepCurrentTrackSeamless: Boolean,
    onResult: ((Boolean, String) -> Unit)?,
  ) {
    heartbeatJob?.cancel()
    val requestedMode = state.value.playMode
    _state.update { it.copy(isHeartbeatLoading = true) }
    heartbeatJob = scope.launch {
      val (songs, fromSimilar) = loadHeartbeatSongs(seedSong)
      // playQueue cancels this job even when the replacement has the same seed.
      currentCoroutineContext().ensureActive()
      val current = state.value
      if (released || current.playMode != requestedMode) return@launch

      val currentSong = current.currentSong
      val upcoming = if (keepCurrentTrackSeamless && currentSong != null) {
        songs.filterNot { it.source == currentSong.source && it.id == currentSong.id }
      } else {
        songs
      }
      if (upcoming.isEmpty()) {
        val fallback = requestedMode == PlayMode.HEARTBEAT
        _state.value = current.copy(
          playMode = if (fallback) PlayMode.ORDER else requestedMode,
          isHeartbeatLoading = false,
        )
        onResult?.invoke(false, if (fallback) "暂未获取到相似推荐，已切回顺序播放" else "启动心动模式失败，请稍后重试")
        return@launch
      }

      shuffleHistory.clear()
      if (keepCurrentTrackSeamless && currentSong != null) {
        // Leave the Media3 item, playback position and play/pause intent untouched.
        _state.value = current.copy(
          queue = listOf(currentSong) + upcoming,
          currentIndex = 0,
          playMode = PlayMode.HEARTBEAT,
          isHeartbeatLoading = false,
        )
      } else {
        _state.update { it.copy(playMode = PlayMode.HEARTBEAT) }
        selectTrack(songs, 0)
        _state.update { it.copy(isHeartbeatLoading = false) }
      }
      onResult?.invoke(true, if (fromSimilar) "已开启心动模式，为你推荐同风格歌曲" else "已开启心动模式")
    }
  }

  private suspend fun loadHeartbeatSongs(seed: Song?): Pair<List<Song>, Boolean> = try {
    musicRepository.loadHeartbeatSongs(seed).also { currentCoroutineContext().ensureActive() }
  } catch (error: CancellationException) {
    throw error
  } catch (error: Exception) {
    currentCoroutineContext().ensureActive()
    Log.w(TAG, "Could not load Heartbeat recommendations", error)
    emptyList<Song>() to false
  }

  private fun PlaybackState.needsHeartbeatPrefetch(): Boolean =
    playMode == PlayMode.HEARTBEAT && !isHeartbeatLoading &&
      currentIndex in queue.indices && currentIndex >= queue.lastIndex - 1

  private suspend fun prefetchHeartbeatSongs(queue: List<Song>) {
    val seen = queue.mapTo(mutableSetOf()) { it.source to it.id }
    val last = queue.lastOrNull() ?: return
    val alternate = queue.asReversed().firstOrNull { it.source != last.source || it.id != last.id }
    for (seed in listOfNotNull(last, alternate)) {
      val (songs, _) = loadHeartbeatSongs(seed)
      val current = state.value
      if (!current.needsHeartbeatPrefetch() || current.queue != queue) return
      val unseen = songs.filter { seen.add(it.source to it.id) }
      if (unseen.isNotEmpty()) {
        _state.value = current.copy(queue = queue + unseen)
        return
      }
    }
  }

  fun cyclePlayMode() = cyclePlayMode(onModeChanged = null)

  fun cyclePlayMode(onModeChanged: ((PlayMode, String) -> Unit)?) {
    if (released) return
    shuffleHistory.clear()
    heartbeatJob?.cancel()
    heartbeatJob = null
    val current = state.value
    val (mode, message) = when (current.playMode) {
      PlayMode.ORDER -> PlayMode.REPEAT_ONE to "单曲循环"
      PlayMode.REPEAT_ONE -> PlayMode.SHUFFLE to "随机播放"
      PlayMode.SHUFFLE -> {
        // Publish both flags together so prefetch cannot run against the old queue.
        _state.value = current.copy(playMode = PlayMode.HEARTBEAT, isHeartbeatLoading = true)
        startHeartbeatModeInternal(
          seedSong = current.currentSong,
          keepCurrentTrackSeamless = current.currentSong != null,
        ) { success, msg ->
          onModeChanged?.invoke(if (success) PlayMode.HEARTBEAT else PlayMode.ORDER, msg)
        }
        return
      }
      PlayMode.HEARTBEAT -> PlayMode.ORDER to "顺序播放"
    }
    _state.value = current.copy(playMode = mode, isHeartbeatLoading = false)
    onModeChanged?.invoke(mode, message)
  }

  fun removeFromQueue(index: Int) {
    val current = state.value
    if (released || index !in current.queue.indices) return
    val queue = current.queue.toMutableList().apply { removeAt(index) }.toList()
    shuffleHistory.removeAll { it == index }
    for (historyIndex in shuffleHistory.indices) {
      val queuedIndex = shuffleHistory[historyIndex]
      if (queuedIndex > index) shuffleHistory[historyIndex] = queuedIndex - 1
    }
    when {
      queue.isEmpty() -> {
        heartbeatJob?.cancel()
        heartbeatJob = null
        pendingTrack = null
        cancelTrackJobs()
        clearMediaItem()
        _state.value = PlaybackState(
          playMode = current.playMode,
          isHeartbeatLoading = false,
          sleepTimerRemainingMs = current.sleepTimerRemainingMs,
        )
      }
      index == current.currentIndex -> {
        val startPlayback = pendingPlayWhenReady ?: (hasMediaItem && controller?.playWhenReady == true)
        selectTrack(queue, index.coerceAtMost(queue.lastIndex), startPlayback)
      }
      else -> {
        val newIndex = if (index < current.currentIndex) current.currentIndex - 1 else current.currentIndex
        _state.update { it.copy(queue = queue, currentIndex = newIndex) }
      }
    }
  }

  fun clearError() {
    _state.update { it.copy(errorMessage = null) }
  }

  private fun showPlaybackError(message: String) {
    pendingPlayWhenReady = null
    pendingSeekMs = null
    _state.update { it.copy(isPlaying = false, isBuffering = false, errorMessage = message) }
  }

  private fun cancelTrackJobs() {
    pendingPlayWhenReady = null
    pendingSeekMs = null
    trackLoadJob?.cancel()
    lyricsJob?.cancel()
    coverJob?.cancel()
    trackLoadJob = null
    lyricsJob = null
    coverJob = null
  }

  private fun clearMediaItem() {
    hasMediaItem = false
    controller?.let {
      it.pause()
      it.stop()
      it.clearMediaItems()
    }
  }

  fun release() {
    if (released) return
    released = true
    pendingTrack = null
    pendingPlayWhenReady = null
    pendingSeekMs = null
    shuffleHistory.clear()
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    scope.cancel()
    controller?.removeListener(playerListener)
    controller = null
    val future = controllerFuture
    controllerFuture = null
    future?.let { MediaController.releaseFuture(it) }
    hasMediaItem = false
    _state.value = PlaybackState(playMode = state.value.playMode)
  }

  private companion object {
    const val MAX_SHUFFLE_HISTORY = 32
    const val TAG = "PlayerController"
    const val CONNECTION_ERROR = "无法连接播放服务，请重试"
    const val PLAYBACK_ERROR = "播放失败，请重试或切换音源"
  }
}
