import { FolderPlus, HardDrive, RefreshCw } from "lucide-react";
import TrackTable from "./TrackTable";
import { EmptyState, Spinner } from "./shared";
import type { Song } from "../types";

interface LocalMusicViewProps {
  folders: string[];
  songs: Song[];
  loading: boolean;
  currentSong: Song | null;
  isPlaying: boolean;
  favorites: Song[];
  onAddFolder: () => void;
  onRescan: () => void;
  onPlay: (songs: Song[], index: number) => void;
  onToggleFavorite: (song: Song) => void;
}

export default function LocalMusicView({
  folders,
  songs,
  loading,
  currentSong,
  isPlaying,
  favorites,
  onAddFolder,
  onRescan,
  onPlay,
  onToggleFavorite,
}: LocalMusicViewProps) {
  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <span className="inline-flex items-center rounded-full bg-white/10 px-2.5 py-1 text-[11px] font-medium text-white/80">
            本地音乐
          </span>
          <h1 className="mt-3 text-3xl font-bold tracking-tight text-white">
            我的本地曲库
          </h1>
          <p className="mt-1.5 text-sm text-white/60">
            已扫描 {folders.length} 个文件夹 · 共 {songs.length} 首
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={onAddFolder}
            className="inline-flex items-center gap-2 rounded-full bg-[#A99BFF] px-4 py-2.5 text-sm font-semibold text-[#0A0C10] shadow-lg shadow-[#A99BFF]/25 transition hover:brightness-110"
          >
            <FolderPlus className="h-4 w-4" />
            添加本地音乐文件夹
          </button>
          <button
            type="button"
            onClick={onRescan}
            disabled={!folders.length}
            className="inline-flex items-center gap-1.5 rounded-full border border-white/15 bg-white/[0.06] px-3.5 py-2.5 text-sm text-white/80 transition hover:bg-white/[0.12] hover:text-white disabled:opacity-40"
          >
            <RefreshCw className="h-4 w-4" />
            重新扫描
          </button>
        </div>
      </div>

      {folders.length ? (
        <div className="flex flex-wrap items-center gap-2">
          {folders.map((folder) => (
            <span
              key={folder}
              className="inline-flex items-center gap-1.5 rounded-full bg-white/[0.06] px-3 py-1.5 text-xs text-white/60"
            >
              <HardDrive className="h-3 w-3 text-white/40" />
              {folder}
            </span>
          ))}
        </div>
      ) : null}

      {loading ? (
        <div className="flex items-center justify-center gap-2 py-16 text-sm text-white/45">
          <Spinner />
          正在扫描本地音乐…
        </div>
      ) : songs.length === 0 ? (
        <EmptyState
          icon={<HardDrive className="h-5 w-5" />}
          title="还没有本地音乐"
          hint="点击上方「添加本地音乐文件夹」，选择存放 MP3 / FLAC / M4A / OGG / WAV 的目录。"
        />
      ) : (
        <TrackTable
          songs={songs}
          currentSong={currentSong}
          isPlaying={isPlaying}
          favorites={favorites}
          onPlay={(index) => onPlay(songs, index)}
          onToggleFavorite={onToggleFavorite}
          emptyHint="这个文件夹里没有可播放的音频文件"
        />
      )}
    </div>
  );
}
