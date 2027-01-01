package com.utsusemi.echo

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Root destination hosting the four swipeable top-level tabs. */
@Serializable data object MainTabs : NavKey

/** Full-screen online search. */
@Serializable data object Search : NavKey

/** Custom audio source management. */
@Serializable data object CustomSources : NavKey

/** NetEase Cloud Music WebView login. */
@Serializable data object NetEaseLogin : NavKey

/** Local device music (MediaStore) and offline downloaded songs. */
@Serializable data object LocalMusic : NavKey

@Serializable data class ArtistDetail(val artistId: String, val artistName: String) : NavKey

/**
 * Unified detail destination for online playlists, albums, charts, favorites, recent plays, the play
 * queue and local user playlists.
 *
 * @param typeName name of a [com.utsusemi.echo.ui.PlaylistDetailType] entry.
 */
@Serializable
data class PlaylistDetail(
  val typeName: String,
  val id: String,
  val title: String,
  val coverUrl: String,
) : NavKey
