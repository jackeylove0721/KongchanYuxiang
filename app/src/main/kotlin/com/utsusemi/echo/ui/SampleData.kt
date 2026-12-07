package com.utsusemi.echo.ui

import com.utsusemi.echo.model.AppSettings
import com.utsusemi.echo.model.ArtistAlbum
import com.utsusemi.echo.model.ArtistProfile
import com.utsusemi.echo.model.HomeFeed
import com.utsusemi.echo.model.LyricLine
import com.utsusemi.echo.model.OnlinePlaylist
import com.utsusemi.echo.model.Song
import com.utsusemi.echo.model.UserPlaylist
import com.utsusemi.echo.player.PlaybackState
import com.utsusemi.echo.ui.components.favoriteKey

/** Static sample data used by the @Preview functions of the Stage 3 screens. */
internal object SampleData {

  val songs: List<Song> =
    listOf(
      Song(
        id = "1861560266",
        title = "晴る",
        artist = "ヨルシカ",
        album = "晴る",
        coverUrl = "https://p1.music.126.net/sample-cover-1.jpg",
        durationMs = 215_000L,
      ),
      Song(
        id = "1974443814",
        title = "アイドル",
        artist = "YOASOBI",
        album = "アイドル",
        coverUrl = "https://p1.music.126.net/sample-cover-2.jpg",
        durationMs = 202_000L,
      ),
      Song(
        id = "1859246101",
        title = "我记得",
        artist = "赵雷",
        album = "署前街少年",
        coverUrl = "https://p1.music.126.net/sample-cover-3.jpg",
        durationMs = 248_000L,
      ),
      Song(
        id = "2600492013",
        title = "怪谈",
        artist = "米津玄師",
        album = "LOST CORNER",
        coverUrl = "https://p1.music.126.net/sample-cover-4.jpg",
        durationMs = 233_000L,
      ),
      Song(
        id = "1950326139",
        title = "消愁",
        artist = "毛不易",
        album = "平凡的一天",
        coverUrl = "https://p1.music.126.net/sample-cover-5.jpg",
        durationMs = 271_000L,
      ),
    )

  val onlinePlaylists: List<OnlinePlaylist> =
    listOf(
      OnlinePlaylist(
        id = "3778678",
        name = "热歌榜",
        coverUrl = "https://p1.music.126.net/sample-chart-1.jpg",
        playCount = 2_570_000L,
        trackCount = 200,
        updateFrequency = "每天更新",
      ),
      OnlinePlaylist(
        id = "19723756",
        name = "飙升榜",
        coverUrl = "https://p1.music.126.net/sample-chart-2.jpg",
        playCount = 1_380_000L,
        trackCount = 100,
        updateFrequency = "每天更新",
      ),
      OnlinePlaylist(
        id = "3779629",
        name = "新歌榜",
        coverUrl = "https://p1.music.126.net/sample-chart-3.jpg",
        playCount = 980_000L,
        trackCount = 100,
        updateFrequency = "每天更新",
      ),
      OnlinePlaylist(
        id = "2250011882",
        name = "日系独立 · 城市夜晚",
        coverUrl = "https://p1.music.126.net/sample-playlist-1.jpg",
        playCount = 4_120_000L,
        trackCount = 48,
        updateFrequency = "每周更新",
      ),
    )

  val userPlaylists: List<UserPlaylist> =
    listOf(
      UserPlaylist(
        id = "local_1",
        name = "深夜循环",
        coverUrl = "https://p1.music.126.net/sample-cover-2.jpg",
        songs = songs.take(3),
        sourceLabel = "自建歌单",
      ),
      UserPlaylist(
        id = "3778678",
        name = "热歌榜",
        coverUrl = "https://p1.music.126.net/sample-chart-1.jpg",
        songs = songs,
        isCollectedOnline = true,
        sourceLabel = "在线歌单",
      ),
    )

  val lyrics: List<LyricLine> =
    listOf(
      LyricLine(0L, "晴る", "放晴"),
      LyricLine(12_000L, "空が晴れた", "天空放晴了"),
      LyricLine(24_000L, "遠くの声がする", "远处传来声响"),
      LyricLine(36_000L, "Summer has come", "夏天已经到来"),
      LyricLine(48_000L, "蝉の余響", "蝉声的余响"),
      LyricLine(60_000L, "まだ夏が終わらない", "夏天还没有结束"),
    )

  val feed: HomeFeed =
    HomeFeed(
      dailyPicks = songs,
      featuredPlaylists = onlinePlaylists,
      quickListenSongs = songs,
    )

  val playbackState: PlaybackState =
    PlaybackState(
      currentSong = songs.first(),
      queue = songs,
      currentIndex = 0,
      isPlaying = true,
      positionMs = 40_000L,
      durationMs = songs.first().durationMs,
      lyrics = lyrics,
    )

  val settings: AppSettings = AppSettings(showBilingualLyrics = true, lyricFontScale = 1.0f)

  val favoriteKeys: Set<String> = setOf(favoriteKey(songs.first()), favoriteKey(songs[3]))

  val artistAlbums: List<ArtistAlbum> =
    listOf(
      ArtistAlbum(
        id = "93027183",
        name = "晴る",
        coverUrl = "https://p1.music.126.net/sample-cover-1.jpg",
        publishTime = 1_704_067_200_000L,
        trackCount = 4,
      ),
      ArtistAlbum(
        id = "93027184",
        name = "負け犬にアンコールはいらない",
        coverUrl = "https://p1.music.126.net/sample-cover-2.jpg",
        publishTime = 1_577_836_800_000L,
        trackCount = 9,
      ),
      ArtistAlbum(
        id = "93027185",
        name = "エルマ",
        coverUrl = "https://p1.music.126.net/sample-cover-3.jpg",
        publishTime = 1_615_289_600_000L,
        trackCount = 11,
      ),
      ArtistAlbum(
        id = "93027186",
        name = "盗作",
        coverUrl = "https://p1.music.126.net/sample-cover-4.jpg",
        publishTime = 1_640_995_200_000L,
        trackCount = 11,
      ),
    )

  val artistProfile: ArtistProfile =
    ArtistProfile(
      id = "1203802",
      name = "ヨルシカ",
      alias = listOf("Yorushika", "ヨル"),
      avatarUrl = "https://p1.music.126.net/sample-artist-1.jpg",
      briefDesc =
        "日本摇滚双人组，由作词作曲的 n-buna 与主唱 suis 组成。" +
          "以细腻的叙事与极具辨识度的旋律闻名，作品常在夏日与城市风景之间往返。",
      musicCount = 128,
      albumCount = 6,
      hotSongs = songs,
      albums = artistAlbums,
    )
}
