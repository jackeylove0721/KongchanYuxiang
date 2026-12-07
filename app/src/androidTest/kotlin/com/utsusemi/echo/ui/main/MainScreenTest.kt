package com.utsusemi.echo.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.utsusemi.echo.ui.HomeUiState
import com.utsusemi.echo.ui.SampleData
import com.utsusemi.echo.ui.home.HomeScreen
import com.utsusemi.echo.ui.library.LibraryScreen
import com.utsusemi.echo.ui.theme.KongchanYuxiangTheme
import org.junit.Rule
import org.junit.Test

/** Instrumented tests for the app's real screens, rendered with the Stage 3 sample data. */
class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun homeScreen_rendersSampleFeed() {
    composeTestRule.setContent {
      KongchanYuxiangTheme {
        HomeScreen(
          uiState = HomeUiState.Success(SampleData.feed),
          favorites = SampleData.favoriteKeys,
          onRefresh = {},
          onOpenSearch = {},
          onPlayDaily = {},
          onPlaySong = { _, _ -> },
          onToggleFavorite = {},
          onAddToPlaylist = {},
          onOpenPlaylist = {},
        )
      }
    }

    composeTestRule.onNodeWithText("空蝉余响").assertExists()
    composeTestRule.onNodeWithText("播放推荐").assertExists()
    composeTestRule.onNodeWithText("今日精选").assertExists()
    composeTestRule.onNodeWithText("热歌榜").assertExists()
    composeTestRule.onNodeWithText("开始收听").assertExists()
  }

  @Test
  fun libraryScreen_rendersSamplePlaylists() {
    composeTestRule.setContent {
      KongchanYuxiangTheme {
        LibraryScreen(
          favorites = SampleData.songs.take(3),
          recent = SampleData.songs.take(4),
          queue = SampleData.songs,
          playlists = SampleData.userPlaylists,
          onOpenFavorites = {},
          onOpenRecent = {},
          onOpenQueue = {},
          onOpenPlaylist = {},
          onCreatePlaylist = {},
          onDeletePlaylist = {},
        )
      }
    }

    composeTestRule.onNodeWithText("歌单").assertExists()
    composeTestRule.onNodeWithText("2 个歌单").assertExists()
    composeTestRule.onNodeWithText("最近播放").assertExists()
    composeTestRule.onNodeWithText("我喜欢的").assertExists()
    composeTestRule.onNodeWithText("我的歌单").assertExists()
    composeTestRule.onNodeWithText("深夜循环").assertExists()
  }

  @Test
  fun mainScreen_rendersGreetingForSampleData() {
    composeTestRule.setContent {
      KongchanYuxiangTheme { MainScreen(listOf("Sample")) }
    }

    composeTestRule.onNodeWithText("Hello Sample !").assertExists()
  }
}
