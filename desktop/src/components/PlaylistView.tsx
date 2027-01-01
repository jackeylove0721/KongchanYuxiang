import { HeartPulse, Play } from "lucide-react";
import TrackTable from "./TrackTable";
import { CoverArt, Spinner } from "./shared";
import type { Song } from "../types";

interface PlaylistViewProps {
  title: string;
  subtitle: string;
  description?: string;
  coverUrl: string;
  seed: string;
  badge: string;
  songs: Song[];
  loading: boolean;
  currentSong: Song | null;
  isPlaying: boolean;
  favorites: Song[];
  onPlay: (songs: Song[], index: number) => void;
  onToggleFavorite: (song: Song) => void;
  onHeartbeat: (seed?: Song) => void;
}

export default function PlaylistView({
  title,
  subtitle,
  description,
  coverUrl,
  seed,
  badge,
  songs,
  loading,
  currentSong,
  isPlaying,
  favorites,
  onPlay,
  onToggleFavorite,
  onHeartbeat,
}: PlaylistViewProps) {
  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-col gap-5 sm:flex-row sm:items-end">
        <CoverArt
          src={coverUrl}
          alt={title}
          seed={seed}
          className="h-44 w-44 shrink-0 rounded-xl shadow-2xl ring-1 ring-white/10"
        />
        <div className="min-w-0">
          <span className="inline-flex items-center rounded-full bg-white/10 px-2.5 py-1 text-[11px] font-medium text-white/80">
            {badge}
          </span>
          <h1 className="mt-3 text-3xl font-bold tracking-tight text-white">
            {title}
          </h1>
          <p className="mt-1.5 text-sm text-white/60">{subtitle}</p>
          {description ? (
            <p className="mt-1 line-clamp-2 max-w-2xl text-xs leading-relaxed text-white/45">
              {description}
            </p>
          ) : null}
          <div className="mt-4 flex flex-wrap items-center gap-3">
            <button
              type="button"
              onClick={() => onPlay(songs, 0)}
              disabled={!songs.length}
              className="inline-flex items-center gap-3 rounded-full bg-[#A99BFF] py-2 pl-2 pr-5 text-sm font-semibold text-[#0A0C10] shadow-lg shadow-[#A99BFF]/25 transition hover:brightness-110 disabled:opacity-40"
            >
              <span className="grid h-9 w-9 place-items-center rounded-full bg-[#0A0C10]/15">
                <Play className="h-4 w-4 fill-current" />
              </span>
              播放全部
            </button>
            <button
              type="button"
              onClick={() => onHeartbeat(songs[0])}
              disabled={!songs.length}
              className="inline-flex items-center gap-2 rounded-full border border-white/15 bg-white/[0.06] px-4 py-2.5 text-sm font-medium text-white transition hover:bg-white/[0.12] disabled:opacity-40"
            >
              <HeartPulse className="h-4 w-4 text-[#A99BFF]" />
              心动模式
            </button>
          </div>
        </div>
      </div>

      {loading ? (
        <div className="flex items-center justify-center gap-2 py-16 text-sm text-white/45">
          <Spinner />
          正在加载歌曲…
        </div>
      ) : (
        <TrackTable
          songs={songs}
          currentSong={currentSong}
          isPlaying={isPlaying}
          favorites={favorites}
          onPlay={(index) => onPlay(songs, index)}
          onToggleFavorite={onToggleFavorite}
          emptyHint="这个歌单里还没有歌曲"
        />
      )}
    </div>
  );
}
