import { HeartPulse, Play, Search } from "lucide-react";
import TrackTable from "./TrackTable";
import { EmptyState, SectionHeader, Spinner } from "./shared";
import { SEARCH_CATEGORIES, findAccount } from "../types";
import type {
  PlatformAccount,
  SearchCategory,
  Song,
} from "../types";

interface SearchViewProps {
  query: string;
  category: SearchCategory;
  results: Song[];
  loading: boolean;
  accounts: Record<string, PlatformAccount>;
  currentSong: Song | null;
  isPlaying: boolean;
  favorites: Song[];
  onCategoryChange: (category: SearchCategory) => void;
  onQueryChange: (query: string) => void;
  onPlay: (songs: Song[], index: number) => void;
  onToggleFavorite: (song: Song) => void;
  onHeartbeat: (seed?: Song) => void;
}

const SUGGESTIONS = ["周杰伦", "轻音乐", "空蝉", "电台", "城市", "夜"];

export default function SearchView({
  query,
  category,
  results,
  loading,
  accounts,
  currentSong,
  isPlaying,
  favorites,
  onCategoryChange,
  onQueryChange,
  onPlay,
  onToggleFavorite,
  onHeartbeat,
}: SearchViewProps) {
  const categories = SEARCH_CATEGORIES.filter(
    (item) =>
      item.platform === null || findAccount(accounts, item.platform) !== null,
  );
  const trimmed = query.trim();

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-wrap items-center gap-2">
        {categories.map((item) => {
          const active = item.id === category;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onCategoryChange(item.id)}
              className={
                "inline-flex items-center gap-2 rounded-full px-3.5 py-1.5 text-xs font-medium transition " +
                (active
                  ? "bg-white text-[#0A0C10]"
                  : "bg-white/[0.06] text-white/70 hover:bg-white/[0.12] hover:text-white")
              }
            >
              <span
                className="h-2 w-2 rounded-full"
                style={{ backgroundColor: item.color }}
              />
              {item.label}
            </button>
          );
        })}
      </div>

      {!trimmed ? (
        <div className="flex flex-col gap-4">
          <SectionHeader title="搜索" subtitle="输入歌曲、歌手或专辑名称，按回车开始搜索" />
          <div className="flex flex-wrap items-center gap-2">
            {SUGGESTIONS.map((item) => (
              <button
                key={item}
                type="button"
                onClick={() => onQueryChange(item)}
                className="inline-flex items-center gap-1.5 rounded-full bg-white/[0.06] px-3 py-1.5 text-xs text-white/70 transition hover:bg-white/[0.12] hover:text-white"
              >
                <Search className="h-3 w-3 text-white/40" />
                {item}
              </button>
            ))}
          </div>
        </div>
      ) : loading ? (
        <div className="flex items-center justify-center gap-2 py-16 text-sm text-white/45">
          <Spinner />
          正在搜索「{trimmed}」…
        </div>
      ) : results.length === 0 ? (
        <EmptyState
          icon={<Search className="h-5 w-5" />}
          title="没有找到相关歌曲"
          hint="换个关键词，或者切换上方的平台标签再试一次。"
        />
      ) : (
        <section>
          <SectionHeader
            title={"搜索结果 · " + String(results.length) + " 首"}
            subtitle={"关键词「" + trimmed + "」"}
            action={
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => onPlay(results, 0)}
                  className="inline-flex items-center gap-1.5 rounded-full bg-white/[0.08] px-3 py-1.5 text-xs font-medium text-white transition hover:bg-white/[0.14]"
                >
                  <Play className="h-3 w-3 fill-current" />
                  播放全部
                </button>
                <button
                  type="button"
                  onClick={() => onHeartbeat(results[0])}
                  className="inline-flex items-center gap-1.5 rounded-full bg-white/[0.08] px-3 py-1.5 text-xs font-medium text-white transition hover:bg-white/[0.14]"
                >
                  <HeartPulse className="h-3.5 w-3.5 text-[#A99BFF]" />
                  心动模式
                </button>
              </div>
            }
          />
          <TrackTable
            songs={results}
            currentSong={currentSong}
            isPlaying={isPlaying}
            favorites={favorites}
            onPlay={(index) => onPlay(results, index)}
            onToggleFavorite={onToggleFavorite}
            emptyHint="没有找到相关歌曲"
          />
        </section>
      )}
    </div>
  );
}
