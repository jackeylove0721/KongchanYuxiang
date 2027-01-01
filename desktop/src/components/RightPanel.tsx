import type { ComponentType } from "react";
import { Disc3, Heart, ListMusic, MicVocal, Music2, X } from "lucide-react";
import LyricsPanel from "./LyricsPanel";
import { CoverArt, EmptyState, Equalizer, isFavoriteSong } from "./shared";
import { songKey } from "../types";
import type { LyricLine, RightTab, Song } from "../types";

interface RightPanelProps {
  tab: RightTab;
  onTabChange: (tab: RightTab) => void;
  onClose: () => void;
  currentSong: Song | null;
  isPlaying: boolean;
  positionMs: number;
  queue: Song[];
  currentIndex: number;
  lyrics: LyricLine[];
  lyricsLoading: boolean;
  favorites: Song[];
  onToggleFavorite: (song: Song) => void;
  onSeek: (positionMs: number) => void;
  onPlayAt: (index: number) => void;
}

interface TabItem {
  id: RightTab;
  label: string;
  icon: ComponentType<{ className?: string }>;
}

const TABS: TabItem[] = [
  { id: "now", label: "正在播放", icon: Disc3 },
  { id: "lyrics", label: "歌词", icon: MicVocal },
  { id: "queue", label: "播放队列", icon: ListMusic },
];

interface NowPlayingProps {
  song: Song | null;
  isPlaying: boolean;
  favorites: Song[];
  onToggleFavorite: (song: Song) => void;
}

function NowPlayingView({
  song,
  isPlaying,
  favorites,
  onToggleFavorite,
}: NowPlayingProps) {
  if (!song) {
    return (
      <EmptyState
        icon={<Music2 className="h-5 w-5" />}
        title="还没有在播放的歌曲"
        hint="从主页、搜索或歌单里挑一首开始吧。"
      />
    );
  }

  const favorite = isFavoriteSong(favorites, song);

  return (
    <div className="flex h-full flex-col overflow-y-auto px-5 pb-6 pt-5">
      <div className="relative mx-auto w-full max-w-[264px]">
        <div className="cover-glow absolute -inset-4 rounded-3xl bg-[#A99BFF]/25 blur-2xl" />
        <CoverArt
          src={song.coverUrl}
          alt={song.title}
          seed={song.id}
          className={
            "relative aspect-square w-full rounded-2xl shadow-2xl ring-1 ring-white/10 transition-transform duration-500 " +
            (isPlaying ? "scale-100" : "scale-[0.97]")
          }
        />
      </div>

      <div className="mt-6 flex items-start gap-3">
        <div className="min-w-0 flex-1">
          <h3 className="truncate text-lg font-bold text-white">{song.title}</h3>
          <p className="mt-1 truncate text-sm text-white/60">{song.artist}</p>
          <p className="mt-0.5 truncate text-xs text-white/40">{song.album}</p>
        </div>
        <button
          type="button"
          onClick={() => onToggleFavorite(song)}
          aria-label={favorite ? "取消喜欢" : "喜欢"}
          className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-white/[0.06] text-white/60 transition hover:bg-white/[0.12] hover:text-white"
        >
          <Heart
            className={
              "h-4 w-4 " + (favorite ? "fill-[#A99BFF] text-[#A99BFF]" : "")
            }
          />
        </button>
      </div>

      <div className="mt-5 flex flex-wrap items-center gap-2">
        <span className="rounded-full bg-white/[0.06] px-2.5 py-1 text-[11px] text-white/50">
          {song.source}
        </span>
        {song.artists && song.artists.length > 0 ? (
          <span className="rounded-full bg-white/[0.06] px-2.5 py-1 text-[11px] text-white/50">
            {song.artists.length} 位艺术家
          </span>
        ) : null}
      </div>
    </div>
  );
}

interface QueueRowProps {
  song: Song;
  active: boolean;
  playing: boolean;
  onClick: () => void;
}

function QueueRow({ song, active, playing, onClick }: QueueRowProps) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={
        "flex w-full items-center gap-3 rounded-lg px-2 py-2 text-left transition " +
        (active ? "bg-white/[0.08]" : "hover:bg-white/[0.05]")
      }
    >
      <CoverArt
        src={song.coverUrl}
        alt={song.title}
        seed={song.id}
        className="h-9 w-9 shrink-0 rounded-md"
      />
      <span className="min-w-0 flex-1">
        <span
          className={
            "block truncate text-xs font-medium " +
            (active ? "text-[#A99BFF]" : "text-white/85")
          }
        >
          {song.title}
        </span>
        <span className="block truncate text-[11px] text-white/45">
          {song.artist}
        </span>
      </span>
      {active ? <Equalizer playing={playing} /> : null}
    </button>
  );
}

interface QueueViewProps {
  queue: Song[];
  currentIndex: number;
  currentSong: Song | null;
  isPlaying: boolean;
  onPlayAt: (index: number) => void;
}

function QueueView({
  queue,
  currentIndex,
  currentSong,
  isPlaying,
  onPlayAt,
}: QueueViewProps) {
  if (!queue.length) {
    return (
      <EmptyState
        icon={<ListMusic className="h-5 w-5" />}
        title="播放队列是空的"
        hint="播放任意歌曲后，队列会显示在这里。"
      />
    );
  }

  const upcoming: { song: Song; index: number }[] = [];
  queue.forEach((song, index) => {
    if (index > currentIndex) upcoming.push({ song, index });
  });

  return (
    <div className="flex h-full flex-col overflow-y-auto px-3 pb-6 pt-4">
      <p className="px-2 pb-2 text-[11px] font-semibold uppercase tracking-wider text-white/35">
        正在播放
      </p>
      {currentSong ? (
        <QueueRow
          song={currentSong}
          active
          playing={isPlaying}
          onClick={() => onPlayAt(currentIndex)}
        />
      ) : null}

      <p className="px-2 pb-2 pt-5 text-[11px] font-semibold uppercase tracking-wider text-white/35">
        接下来播放 · {upcoming.length} 首
      </p>
      {upcoming.length === 0 ? (
        <p className="px-2 py-4 text-xs text-white/35">队列已经播到最后了。</p>
      ) : (
        upcoming.map((item) => (
          <QueueRow
            key={songKey(item.song) + "-" + String(item.index)}
            song={item.song}
            active={false}
            playing={false}
            onClick={() => onPlayAt(item.index)}
          />
        ))
      )}
    </div>
  );
}

export default function RightPanel({
  tab,
  onTabChange,
  onClose,
  currentSong,
  isPlaying,
  positionMs,
  queue,
  currentIndex,
  lyrics,
  lyricsLoading,
  favorites,
  onToggleFavorite,
  onSeek,
  onPlayAt,
}: RightPanelProps) {
  return (
    <aside className="flex w-[320px] shrink-0 flex-col overflow-hidden rounded-xl bg-[#12151E] ring-1 ring-white/[0.06]">
      <div className="flex items-center gap-1 border-b border-white/[0.06] p-2">
        {TABS.map((item) => {
          const Icon = item.icon;
          const active = item.id === tab;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onTabChange(item.id)}
              className={
                "flex flex-1 items-center justify-center gap-1.5 rounded-lg px-2 py-2 text-xs font-medium transition " +
                (active
                  ? "bg-white/[0.1] text-white"
                  : "text-white/50 hover:bg-white/[0.05] hover:text-white")
              }
            >
              <Icon
                className={"h-3.5 w-3.5 " + (active ? "text-[#A99BFF]" : "")}
              />
              {item.label}
            </button>
          );
        })}
        <button
          type="button"
          onClick={onClose}
          aria-label="收起面板"
          className="grid h-7 w-7 shrink-0 place-items-center rounded-lg text-white/40 transition hover:bg-white/[0.08] hover:text-white"
        >
          <X className="h-3.5 w-3.5" />
        </button>
      </div>

      <div className="min-h-0 flex-1 overflow-hidden">
        {tab === "now" ? (
          <NowPlayingView
            song={currentSong}
            isPlaying={isPlaying}
            favorites={favorites}
            onToggleFavorite={onToggleFavorite}
          />
        ) : tab === "lyrics" ? (
          <LyricsPanel
            lines={lyrics}
            loading={lyricsLoading}
            positionMs={positionMs}
            onSeek={onSeek}
          />
        ) : (
          <QueueView
            queue={queue}
            currentIndex={currentIndex}
            currentSong={currentSong}
            isPlaying={isPlaying}
            onPlayAt={onPlayAt}
          />
        )}
      </div>
    </aside>
  );
}
