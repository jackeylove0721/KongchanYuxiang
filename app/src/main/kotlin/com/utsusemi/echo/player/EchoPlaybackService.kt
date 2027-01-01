package com.utsusemi.echo.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommands
import com.google.common.collect.ImmutableList
import com.utsusemi.echo.EchoApp
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.effectiveCoverUrl
import com.utsusemi.echo.ui.player.activeLyricIndex
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val EXTRA_MIUI_FOCUS_PARAM_MEDIA = "miui.focus.param.media"
private const val FLAG_ALWAYS_SHOW_TICKER = 0x01000000

@OptIn(UnstableApi::class)
class EchoPlaybackService : MediaSessionService() {
  private lateinit var exoPlayer: ExoPlayer
  private lateinit var forwardingPlayer: FluidCloudForwardingPlayer
  private lateinit var bitmapLoader: EchoBitmapLoader
  private lateinit var serviceScope: CoroutineScope
  private var mediaSession: MediaSession? = null

  private val sessionCallback = object : MediaSession.Callback {
    override fun onConnect(
      session: MediaSession,
      controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
      if (controller.packageName == packageName && controller.uid == applicationInfo.uid) {
        return super.onConnect(session, controller)
      }
      return MediaSession.ConnectionResult.accept(SessionCommands.EMPTY, EXTERNAL_PLAYER_COMMANDS)
    }
  }

  override fun onCreate() {
    super.onCreate()
    val container = (application as EchoApp).container
    val audioAttributes = AudioAttributes.Builder()
      .setUsage(C.USAGE_MEDIA)
      .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
      .build()
    val http = DefaultHttpDataSource.Factory()
      .setAllowCrossProtocolRedirects(true)
      .setDefaultRequestProperties(mapOf("Icy-MetaData" to "1"))
    val dataSource = DefaultDataSource.Factory(this, http)
    exoPlayer = ExoPlayer.Builder(this)
      .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
      .setAudioAttributes(audioAttributes, true)
      .setHandleAudioBecomingNoisy(true)
      .build()
    forwardingPlayer = FluidCloudForwardingPlayer(
      exoPlayer,
      onSkipNext = { container.playerController.skipNext() },
      onSkipPrevious = { container.playerController.skipPrevious() },
    )
    bitmapLoader = EchoBitmapLoader(this)
    val notificationProvider = FluidCloudNotificationProvider(this)
    setMediaNotificationProvider(notificationProvider)
    mediaSession = createSession()

    serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    serviceScope.launch {
      container.musicRepository.settings
        .map { it.allowConcurrentPlayback }
        .distinctUntilChanged()
        .collect { allowConcurrent ->
          exoPlayer.setAudioAttributes(audioAttributes, !allowConcurrent)
        }
    }
    serviceScope.launch {
      combine(
        container.musicRepository.settings,
        container.musicRepository.customCovers,
        container.playerController.state,
      ) { settings, covers, state ->
        val song = state.currentSong
        val activeLyric = if (settings.lyricIslandEnabled) {
          state.lyrics.getOrNull(activeLyricIndex(state.lyrics, state.positionMs))
        } else {
          null
        }
        FluidCloudSnapshot(
          enabled = settings.lyricIslandEnabled,
          showBilingual = settings.showBilingualLyrics,
          song = song,
          effectiveCoverUrl = song?.effectiveCoverUrl(covers).orEmpty(),
          lyrics = state.lyrics,
          activeLyric = activeLyric,
          canSkipNext = container.playerController.canSkipNext(state),
          canSkipPrevious = container.playerController.canSkipPrevious(state),
        )
      }.distinctUntilChanged().collect { snapshot ->
        forwardingPlayer.updateTransportAvailability(
          canNext = snapshot.canSkipNext,
          canPrevious = snapshot.canSkipPrevious,
        )
        val song = snapshot.song
        if (song == null) {
          notificationProvider.lyricSyncEnabled = false
          notificationProvider.currentTickerText = null
          notificationProvider.currentHyperOsFocusJson = null
          forwardingPlayer.updateLiveMetadata(null)
        } else {
          val metadata = FluidCloudLyricHelper.buildFluidCloudMetadata(
            song = song,
            effectiveCoverUrl = snapshot.effectiveCoverUrl,
            lyrics = snapshot.lyrics,
            activeLyric = snapshot.activeLyric,
            enabled = snapshot.enabled,
            showBilingual = snapshot.showBilingual,
          )
          notificationProvider.lyricSyncEnabled = snapshot.enabled
          notificationProvider.currentTickerText = if (snapshot.enabled) {
            snapshot.activeLyric?.text?.trim()?.takeIf { it.isNotBlank() }
          } else {
            null
          }
          notificationProvider.currentHyperOsFocusJson = FluidCloudLyricHelper.buildHyperOsFocusMediaJson(
            song = song,
            activeLyric = snapshot.activeLyric,
            enabled = snapshot.enabled,
            showBilingual = snapshot.showBilingual,
          )
          forwardingPlayer.updateLiveMetadata(metadata)
        }
      }
    }
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession =
    mediaSession ?: createSession().also { mediaSession = it }

  private fun createSession(): MediaSession =
    MediaSession.Builder(this, forwardingPlayer)
      .setBitmapLoader(bitmapLoader)
      .setCallback(sessionCallback)
      .build()

  override fun onTaskRemoved(rootIntent: Intent?) {
    if (!exoPlayer.playWhenReady || exoPlayer.mediaItemCount == 0) {
      exoPlayer.stop()
      exoPlayer.clearMediaItems()
      // Closing the session disconnects clients that would otherwise keep the service bound.
      mediaSession?.release()
      mediaSession = null
      stopSelf()
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    bitmapLoader.shutdown()
    mediaSession?.release()
    mediaSession = null
    exoPlayer.release()
    super.onDestroy()
  }

  private companion object {
    val EXTERNAL_PLAYER_COMMANDS: Player.Commands = Player.Commands.Builder()
      .addAll(
        Player.COMMAND_PLAY_PAUSE,
        Player.COMMAND_PREPARE,
        Player.COMMAND_STOP,
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
        Player.COMMAND_SEEK_BACK,
        Player.COMMAND_SEEK_FORWARD,
        Player.COMMAND_SEEK_TO_PREVIOUS,
        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_NEXT,
        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
        Player.COMMAND_GET_TIMELINE,
        Player.COMMAND_GET_METADATA,
      )
      .build()
  }
}

private data class FluidCloudSnapshot(
  val enabled: Boolean,
  val showBilingual: Boolean,
  val song: Song?,
  val effectiveCoverUrl: String,
  val lyrics: List<LyricLine>,
  val activeLyric: LyricLine?,
  val canSkipNext: Boolean,
  val canSkipPrevious: Boolean,
)

@UnstableApi
private class FluidCloudForwardingPlayer(
  delegate: Player,
  private val onSkipNext: () -> Unit,
  private val onSkipPrevious: () -> Unit,
) : ForwardingPlayer(delegate) {
  private var liveMetadata: MediaMetadata? = null
  private var canSkipNext = false
  private var canSkipPrevious = false
  private val trackedListeners = CopyOnWriteArraySet<Player.Listener>()

  init {
    // ForwardingPlayer passes through ExoPlayer's raw commands on track changes.
    // Restore the queue commands before the other listeners receive the batched onEvents.
    delegate.addListener(object : Player.Listener {
      override fun onEvents(player: Player, events: Player.Events) {
        if (!events.contains(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)) return
        val commands = availableCommands
        if (commands != player.availableCommands) {
          trackedListeners.forEach { it.onAvailableCommandsChanged(commands) }
        }
      }
    })
  }

  override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
    .addIf(Player.COMMAND_SEEK_TO_NEXT, canSkipNext)
    .addIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, canSkipNext)
    .addIf(Player.COMMAND_SEEK_TO_PREVIOUS, canSkipPrevious)
    .addIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, canSkipPrevious)
    .build()

  override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)
  override fun hasNextMediaItem(): Boolean = canSkipNext
  override fun hasPreviousMediaItem(): Boolean = canSkipPrevious
  override fun seekToNext() = onSkipNext()
  override fun seekToNextMediaItem() = onSkipNext()
  override fun seekToPrevious() = onSkipPrevious()
  override fun seekToPreviousMediaItem() = onSkipPrevious()

  fun updateTransportAvailability(canNext: Boolean, canPrevious: Boolean) {
    if (canSkipNext == canNext && canSkipPrevious == canPrevious) return
    canSkipNext = canNext
    canSkipPrevious = canPrevious
    val commands = availableCommands
    val events = Player.Events(FlagSet.Builder().add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED).build())
    trackedListeners.forEach { listener ->
      listener.onAvailableCommandsChanged(commands)
      listener.onEvents(this, events)
    }
  }

  override fun getMediaMetadata(): MediaMetadata = liveMetadata ?: super.getMediaMetadata()

  override fun addListener(listener: Player.Listener) {
    trackedListeners.add(listener)
    super.addListener(listener)
  }

  override fun removeListener(listener: Player.Listener) {
    trackedListeners.remove(listener)
    super.removeListener(listener)
  }

  fun updateLiveMetadata(metadata: MediaMetadata?) {
    liveMetadata = metadata
    val effective = metadata ?: super.getMediaMetadata()
    val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build())
    trackedListeners.forEach { listener ->
      listener.onMediaMetadataChanged(effective)
      listener.onEvents(this, events)
    }
  }
}

@UnstableApi
private class FluidCloudNotificationProvider(context: Context) : MediaNotification.Provider {
  // Media3 1.5.1 makes DefaultMediaNotificationProvider.createNotification final.
  private val delegate = DefaultMediaNotificationProvider(context)

  @Volatile
  var lyricSyncEnabled: Boolean = false

  @Volatile
  var currentTickerText: String? = null

  @Volatile
  var currentHyperOsFocusJson: String? = null

  override fun createNotification(
    mediaSession: MediaSession,
    customLayout: ImmutableList<CommandButton>,
    actionFactory: MediaNotification.ActionFactory,
    onNotificationChangedCallback: MediaNotification.Provider.Callback,
  ): MediaNotification {
    val result = delegate.createNotification(mediaSession, customLayout, actionFactory) { updated ->
      applyPlatformExtras(updated)
      onNotificationChangedCallback.onNotificationChanged(updated)
    }
    applyPlatformExtras(result)
    return result
  }

  override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
    delegate.handleCustomCommand(session, action, extras)

  private fun applyPlatformExtras(result: MediaNotification) {
    val notification = result.notification
    val extras = notification.extras ?: Bundle().also { notification.extras = it }
    val focusJson = currentHyperOsFocusJson
    if (!focusJson.isNullOrBlank()) {
      extras.putString(EXTRA_MIUI_FOCUS_PARAM_MEDIA, focusJson)
    }
    val tickerText = currentTickerText
    if (lyricSyncEnabled && !tickerText.isNullOrBlank()) {
      notification.tickerText = tickerText
      notification.flags = notification.flags or FLAG_ALWAYS_SHOW_TICKER
      extras.putBoolean("ticker_icon_switch", false)
    } else {
      notification.flags = notification.flags and FLAG_ALWAYS_SHOW_TICKER.inv()
      extras.remove("ticker_icon_switch")
    }
  }
}
