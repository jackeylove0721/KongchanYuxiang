import type { ReactNode } from "react";
import HomeView from "./HomeView";
import LocalMusicView from "./LocalMusicView";
import PlaylistView from "./PlaylistView";
import SearchView from "./SearchView";
import SettingsView from "./SettingsView";
import { hashHue } from "./shared";
import type {
  DesktopSettings,
  EchoConnectUiState,
  HomeFeed,
  NavEntry,
  OnlinePlaylist,
  PlatformAccount,
  PlaybackSourcePriority,
  SearchCategory,
  Song,
  ViewId,
} from "../types";

interface MainViewProps {
  entry: NavEntry;
  isPlaying: boolean;
  currentSong: Song | null;
  favorites: Song[];
  homeFeed: HomeFeed | null;
  homeLoading: boolean;
  onPlaySongs: (songs: Song[], startIndex: number) => void;
  onHeartbeat: (seed?: Song) => void;
  onOpenPlaylist: (playlist: OnlinePlaylist) => void;
  onToggleFavorite: (song: Song) => void;
  searchQuery: string;
  searchCategory: SearchCategory;
  searchResults: Song[];
  searchLoading: boolean;
  accounts: Record<string, PlatformAccount>;
  onSearchCategoryChange: (category: SearchCategory) => void;
  onSearchQueryChange: (query: string) => void;
  playlist: OnlinePlaylist | null;
  playlistSongs: Song[];
  playlistLoading: boolean;
  localFolders: string[];
  localSongs: Song[];
  localLoading: boolean;
  onAddLocalFolder: () => void;
  onRescanLocal: () => void;
  settings: DesktopSettings | null;
  echoState: EchoConnectUiState | null;
  onAccountsChanged: () => void;
  onPriorityChange: (priority: PlaybackSourcePriority) => void;
  onNotify: (message: string) => void;
}

const VIEW_TINTS: Record<ViewId, string> = {
  home: "#A99BFF",
  search: "#3FB6C8",
  local: "#E0A458",
  settings: "#7C8AA5",
  playlist: "#A99BFF",
  favorites: "#FF6B8A",
};

const SONG_TINTS = [
  "#A99BFF",
  "#5EC8F2",
  "#F5C451",
  "#FF6B8A",
  "#4ADE80",
  "#FB923C",
];

function gradient(color: string): string {
  return "linear-gradient(180deg, " + color + " 0%, transparent 100%)";
}

export default function MainView(props: MainViewProps) {
  const { entry, currentSong, isPlaying } = props;

  const viewTint =
    entry.view === "playlist" && entry.playlist
      ? SONG_TINTS[hashHue(entry.playlist.id) % SONG_TINTS.length]
      : VIEW_TINTS[entry.view];

  const songTint = currentSong
    ? SONG_TINTS[hashHue(currentSong.id) % SONG_TINTS.length]
    : viewTint;

  let content: ReactNode;
  switch (entry.view) {
    case "home":
      content = (
        <HomeView
          feed={props.homeFeed}
          loading={props.homeLoading}
          currentSong={props.currentSong}
          isPlaying={props.isPlaying}
          favorites={props.favorites}
          onPlaySongs={props.onPlaySongs}
          onHeartbeat={props.onHeartbeat}
          onOpenPlaylist={props.onOpenPlaylist}
          onToggleFavorite={props.onToggleFavorite}
        />
      );
      break;
    case "search":
      content = (
        <SearchView
          query={props.searchQuery}
          category={props.searchCategory}
          results={props.searchResults}
          loading={props.searchLoading}
          accounts={props.accounts}
          currentSong={props.currentSong}
          isPlaying={props.isPlaying}
          favorites={props.favorites}
          onCategoryChange={props.onSearchCategoryChange}
          onQueryChange={props.onSearchQueryChange}
          onPlay={props.onPlaySongs}
          onToggleFavorite={props.onToggleFavorite}
          onHeartbeat={props.onHeartbeat}
        />
      );
      break;
    case "playlist": {
      const playlist = props.playlist ?? entry.playlist;
      content = (
        <PlaylistView
          title={playlist?.name ?? "歌单"}
          subtitle={
            playlist
              ? String(playlist.trackCount) +
                " 首 · " +
                (playlist.updateFrequency || "精选歌单")
              : "精选歌单"
          }
          description={playlist?.description}
          coverUrl={playlist?.coverUrl ?? ""}
          seed={playlist?.id ?? "playlist"}
          badge="歌单"
          songs={props.playlistSongs}
          loading={props.playlistLoading}
          currentSong={props.currentSong}
          isPlaying={props.isPlaying}
          favorites={props.favorites}
          onPlay={props.onPlaySongs}
          onToggleFavorite={props.onToggleFavorite}
          onHeartbeat={props.onHeartbeat}
        />
      );
      break;
    }
    case "favorites":
      content = (
        <PlaylistView
          title="我喜欢的音乐"
          subtitle={"共 " + String(props.favorites.length) + " 首"}
          description="所有被你标记为喜欢的歌曲都会出现在这里。"
          coverUrl={props.favorites[0]?.coverUrl ?? ""}
          seed="favorites"
          badge="音乐库"
          songs={props.favorites}
          loading={false}
          currentSong={props.currentSong}
          isPlaying={props.isPlaying}
          favorites={props.favorites}
          onPlay={props.onPlaySongs}
          onToggleFavorite={props.onToggleFavorite}
          onHeartbeat={props.onHeartbeat}
        />
      );
      break;
    case "local":
      content = (
        <LocalMusicView
          folders={props.localFolders}
          songs={props.localSongs}
          loading={props.localLoading}
          currentSong={props.currentSong}
          isPlaying={props.isPlaying}
          favorites={props.favorites}
          onAddFolder={props.onAddLocalFolder}
          onRescan={props.onRescanLocal}
          onPlay={props.onPlaySongs}
          onToggleFavorite={props.onToggleFavorite}
        />
      );
      break;
    case "settings":
      content = (
        <SettingsView
          accounts={props.accounts}
          settings={props.settings}
          echoState={props.echoState}
          onAccountsChanged={props.onAccountsChanged}
          onPriorityChange={props.onPriorityChange}
          onNotify={props.onNotify}
        />
      );
      break;
    default:
      content = null;
  }

  return (
    <main className="relative flex min-w-0 flex-1 flex-col overflow-hidden rounded-xl bg-[#12151E] ring-1 ring-white/[0.06]">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-0 top-0 h-[420px] opacity-25"
        style={{ backgroundImage: gradient(viewTint) }}
      />
      <div
        aria-hidden="true"
        className={
          "pointer-events-none absolute inset-x-0 top-0 h-[420px] transition-opacity duration-700 " +
          (isPlaying ? "opacity-20" : "opacity-0")
        }
        style={{ backgroundImage: gradient(songTint) }}
      />

      <div className="relative min-h-0 flex-1 overflow-y-auto">
        <div className="mx-auto flex w-full max-w-[1400px] flex-col gap-8 px-6 pb-10 pt-6">
          {content}
        </div>
      </div>
    </main>
  );
}
