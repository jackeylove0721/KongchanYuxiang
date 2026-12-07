package com.utsusemi.echo

import android.app.Application
import android.content.Context
import com.utsusemi.echo.data.MusicRepository
import com.utsusemi.echo.data.local.UserMusicStore
import com.utsusemi.echo.data.lx.LxScriptEngine
import com.utsusemi.echo.data.remote.AppUpdateChecker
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
  val musicRepository = MusicRepository(store = UserMusicStore(appContext), lxScriptEngine = lxScriptEngine)
  val playerController = PlayerController(appContext, musicRepository)
  val updateChecker = AppUpdateChecker()
}
