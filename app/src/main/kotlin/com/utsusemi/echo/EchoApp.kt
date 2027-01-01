package com.utsusemi.echo

import android.app.Application
import android.content.Context
import com.utsusemi.echo.connect.EchoConnectManager
import com.utsusemi.echo.data.MusicRepository
import com.utsusemi.echo.data.local.LocalMusicScanner
import com.utsusemi.echo.data.local.SongDownloadManager
import com.utsusemi.echo.data.local.UserMusicStore
import com.utsusemi.echo.data.lx.LxScriptEngine
import com.utsusemi.echo.data.remote.AppUpdateChecker
import com.utsusemi.echo.data.remote.OpenMusicSourcesApi
import com.utsusemi.echo.player.PlayerController

class EchoApp : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
  }
}

class AppContainer(context: Context) {
  val appContext: Context = context.applicationContext

  val lxScriptEngine = LxScriptEngine(appContext)
  private val store = UserMusicStore(appContext)
  val musicRepository = MusicRepository(
    store = store,
    lxScriptEngine = lxScriptEngine,
    openSourcesApi = OpenMusicSourcesApi(),
    localMusicScanner = LocalMusicScanner(appContext),
    downloadManager = SongDownloadManager(appContext, store),
  )
  val playerController = PlayerController(appContext, musicRepository)
  val echoConnectManager = EchoConnectManager(appContext, playerController)
  val updateChecker = AppUpdateChecker()
}
