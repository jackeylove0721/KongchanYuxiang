import { HeartPulse, Music2, Play, Radio, Sparkles } from "lucide-react";
import TrackTable from "./TrackTable";
import {
  CoverArt,
  EmptyState,
  SectionHeader,
  Spinner,
  formatCount,
} from "./shared";
import { songKey } from "../types";
import type { HomeFeed, OnlinePlaylist, Song } from "../types";

interface HomeViewProps {
  feed: HomeFeed | null;
  loading: boolean;
  currentSong: Song | null;
  isPlaying: boolean;
  favorites: Song[];
  onPlaySongs: (songs: Song[], startIndex: number) => void;
  onHeartbeat: (seed?: Song) => void;
  onOpenPlaylist: (playlist: OnlinePlaylist) => void;
  onToggleFavorite: (song: Song) => void;
}

const STACK_CLASSES = [
  "right-0 top-3 rotate-6",
  "right-14 top-0 -rotate-3",
  "right-28 top-4 rotate-0",
];

export default function HomeView({
  feed,
  loading,
  currentSong,
  isPlaying,
  favorites,
  onPlaySongs,
  onHeartbeat,
  onOpenPlaylist,
  onToggleFavorite,
}: HomeViewProps) {
  if (loading && !feed) {
    return (
      <div className="flex items-center justify-center gap-2 py-20 text-sm text-white/45">
        <Spinner />
        正在加载主页内容…
      </div>
    );
  }

  if (!feed) {
    return (
      <EmptyState
        icon={<Music2 className="h-5 w-5" />}
        title="暂时拿不到主页内容"
        hint="请检查网络连接后稍后重试。"
      />
    );
  }

  const daily = feed.dailyPicks;
  const radios = feed.openRadioStations;

  return (
    <div className="flex flex-col gap-8">
      <section className="relative overflow-hidden rounded-2xl border border-white/[0.06] bg-gradient-to-br from-[#A99BFF]/25 via-[#171B26] to-[#12151E] p-6">
        <div className="flex flex-col gap-6 md:flex-row md:items-center md:justify-between">
          <div className="max-w-xl">
            <span className="inline-flex items-center gap-1.5 rounded-full bg-white/10 px-2.5 py-1 text-[11px] font-medium text-white/80">
              <Sparkles className="h-3 w-3 text-[#A99BFF]" />
              每日推荐
            </span>
            <h1 className="mt-3 text-3xl font-bold tracking-tight text-white">
              今日为你甄选
            </h1>
            <p className="mt-2 text-sm text-white/60">
              根据你的听歌口味每日更新 · 共 {daily.length} 首
            </p>
            <div className="mt-5 flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={() => onPlaySongs(daily, 0)}
                disabled={!daily.length}
                className="inline-flex items-center gap-2 rounded-full bg-[#A99BFF] px-5 py-2.5 text-sm font-semibold text-[#0A0C10] shadow-lg shadow-[#A99BFF]/25 transition hover:brightness-110 disabled:opacity-40"
              >
                <Play className="h-4 w-4 fill-current" />
                立即播放
              </button>
              <button
                type="button"
                onClick={() => onHeartbeat(daily[0])}
                disabled={!daily.length}
                className="inline-flex items-center gap-2 rounded-full border border-white/15 bg-white/[0.06] px-4 py-2.5 text-sm font-medium text-white transition hover:bg-white/[0.12] disabled:opacity-40"
              >
                <HeartPulse className="h-4 w-4 text-[#A99BFF]" />
                心动模式
              </button>
            </div>
          </div>

          <div className="relative hidden h-44 w-[280px] shrink-0 md:block">
            {daily.slice(0, 3).map((song, index) => (
              <CoverArt
                key={songKey(song)}
                src={song.coverUrl}
                alt={song.title}
                seed={song.id}
                className={
                  "absolute h-36 w-36 rounded-xl shadow-2xl ring-1 ring-white/10 transition-transform duration-300 " +
                  (STACK_CLASSES[index] ?? "right-0 top-3")
                }
              />
            ))}
          </div>
        </div>
      </section>

      <section>
        <SectionHeader title="精选歌单" subtitle="编辑精选 · 每日更新" />
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4 2xl:grid-cols-5">
          {feed.featuredPlaylists.map((playlist) => (
            <button
              key={playlist.id}
              type="button"
              onClick={() => onOpenPlaylist(playlist)}
              className="group flex flex-col gap-2 rounded-xl p-3 text-left transition hover:bg-white/[0.06]"
            >
              <div className="relative aspect-square w-full overflow-hidden rounded-lg shadow-lg">
                <CoverArt
                  src={playlist.coverUrl}
                  alt={playlist.name}
                  seed={playlist.id}
                  className="h-full w-full"
                />
                <span className="absolute bottom-2 right-2 grid h-11 w-11 translate-y-2 place-items-center rounded-full bg-[#A99BFF] text-[#0A0C10] opacity-0 shadow-xl transition-all duration-200 group-hover:translate-y-0 group-hover:opacity-100">
                  <Play className="h-5 w-5 fill-current" />
                </span>
              </div>
              <span className="line-clamp-1 text-sm font-semibold text-white">
                {playlist.name}
              </span>
              <span className="line-clamp-1 text-xs text-white/50">
                {formatCount(playlist.playCount)} 次播放 · {playlist.trackCount} 首
              </span>
            </button>
          ))}
        </div>
      </section>

      <section>
        <SectionHeader title="音乐电台" subtitle="全天候开放的精选直播电台" />
        {radios.length === 0 ? (
          <p className="px-1 text-sm text-white/40">暂无电台</p>
        ) : (
          <div className="no-scrollbar flex gap-3 overflow-x-auto pb-2">
            {radios.map((station, index) => (
              <button
                key={songKey(station)}
                type="button"
                onClick={() => onPlaySongs(radios, index)}
                className="group flex w-40 shrink-0 flex-col gap-2 rounded-xl border border-white/[0.06] bg-[#171B26] p-3 text-left transition hover:border-[#A99BFF]/40 hover:bg-[#1B2030]"
              >
                <div className="relative aspect-square w-full overflow-hidden rounded-lg">
                  <CoverArt
                    src={station.coverUrl}
                    alt={station.title}
                    seed={station.id}
                    className="h-full w-full"
                  />
                  <span className="absolute left-2 top-2 inline-flex items-center gap-1 rounded-full bg-black/60 px-2 py-0.5 text-[10px] font-medium text-white">
                    <Radio className="h-2.5 w-2.5 text-[#1ED760]" />
                    直播
                  </span>
                  <span className="absolute bottom-2 right-2 grid h-10 w-10 place-items-center rounded-full bg-[#A99BFF] text-[#0A0C10] opacity-0 shadow-xl transition group-hover:opacity-100">
                    <Play className="h-4 w-4 fill-current" />
                  </span>
                </div>
                <span className="line-clamp-1 text-sm font-medium text-white">
                  {station.title}
                </span>
                <span className="line-clamp-1 text-xs text-white/50">
                  {station.artist}
                </span>
              </button>
            ))}
          </div>
        )}
      </section>

      <section>
        <SectionHeader title="快速收听" subtitle="点一下就开始播放" />
        <TrackTable
          songs={feed.quickListenSongs}
          currentSong={currentSong}
          isPlaying={isPlaying}
          favorites={favorites}
          onPlay={(index) => onPlaySongs(feed.quickListenSongs, index)}
          onToggleFavorite={onToggleFavorite}
          emptyHint="暂无快速收听内容"
        />
      </section>
    </div>
  );
}
