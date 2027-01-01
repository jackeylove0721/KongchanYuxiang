import { Heart, Play } from "lucide-react";
import { CoverArt, Equalizer, formatTime, isFavoriteSong } from "./shared";
import { isSameSong, songKey } from "../types";
import type { Song } from "../types";

interface TrackTableProps {
  songs: Song[];
  currentSong: Song | null;
  isPlaying: boolean;
  favorites: Song[];
  onPlay: (index: number) => void;
  onToggleFavorite: (song: Song) => void;
  showAlbum?: boolean;
  showCover?: boolean;
  emptyHint?: string;
}

export default function TrackTable({
  songs,
  currentSong,
  isPlaying,
  favorites,
  onPlay,
  onToggleFavorite,
  showAlbum = true,
  showCover = true,
  emptyHint,
}: TrackTableProps) {
  if (!songs.length) {
    return (
      <p className="px-4 py-10 text-center text-sm text-white/40">
        {emptyHint ?? "暂无歌曲"}
      </p>
    );
  }

  return (
    <div className="flex flex-col">
      <div className="flex items-center gap-3 border-b border-white/[0.06] px-3 pb-2 text-[11px] font-medium tracking-wider text-white/35">
        <span className="w-7 shrink-0 text-center">#</span>
        <span className="min-w-0 flex-1">标题 / 歌手</span>
        {showAlbum ? (
          <span className="hidden w-[26%] min-w-0 lg:block">专辑</span>
        ) : null}
        <span className="w-14 shrink-0 text-right">时长</span>
        <span className="w-7 shrink-0" />
      </div>

      {songs.map((song, index) => {
        const active = isSameSong(song, currentSong);
        const favorite = isFavoriteSong(favorites, song);
        return (
          <div
            key={songKey(song) + "-" + String(index)}
            onClick={() => onPlay(index)}
            className={
              "group flex cursor-pointer items-center gap-3 rounded-lg px-3 py-2 transition-colors " +
              (active ? "bg-white/[0.07]" : "hover:bg-white/[0.05]")
            }
          >
            <span className="flex w-7 shrink-0 items-center justify-center">
              <span className="group-hover:hidden">
                {active ? (
                  <Equalizer playing={isPlaying} />
                ) : (
                  <span className="text-xs tabular-nums text-white/40">
                    {index + 1}
                  </span>
                )}
              </span>
              <Play className="hidden h-3.5 w-3.5 fill-white text-white group-hover:block" />
            </span>

            <div className="flex min-w-0 flex-1 items-center gap-3">
              {showCover ? (
                <CoverArt
                  src={song.coverUrl}
                  alt={song.title}
                  seed={song.id}
                  className="h-10 w-10 shrink-0 rounded-md"
                />
              ) : null}
              <div className="min-w-0">
                <p
                  className={
                    "truncate text-sm font-medium " +
                    (active ? "text-[#A99BFF]" : "text-white")
                  }
                >
                  {song.title}
                </p>
                <p className="truncate text-xs text-white/50">{song.artist}</p>
              </div>
            </div>

            {showAlbum ? (
              <span className="hidden w-[26%] min-w-0 truncate text-xs text-white/45 lg:block">
                {song.album}
              </span>
            ) : null}

            <span className="w-14 shrink-0 text-right text-xs tabular-nums text-white/45">
              {formatTime(song.durationMs)}
            </span>

            <button
              type="button"
              aria-label={favorite ? "取消喜欢" : "喜欢"}
              onClick={(event) => {
                event.stopPropagation();
                onToggleFavorite(song);
              }}
              className="grid h-7 w-7 shrink-0 place-items-center rounded-full text-white/35 transition hover:bg-white/10 hover:text-white"
            >
              <Heart
                className={
                  "h-4 w-4 " + (favorite ? "fill-[#A99BFF] text-[#A99BFF]" : "")
                }
              />
            </button>
          </div>
        );
      })}
    </div>
  );
}
