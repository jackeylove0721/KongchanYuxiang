import type { ComponentType } from "react";
import { HardDrive, Heart, House, Search, Settings } from "lucide-react";
import { CoverArt, Spinner } from "./shared";
import type { OnlinePlaylist, ViewId } from "../types";

interface SidebarProps {
  activeView: ViewId;
  activePlaylistId: string | null;
  onNavigate: (view: ViewId) => void;
  favoritesCount: number;
  localCount: number;
  userPlaylists: OnlinePlaylist[];
  userPlaylistsLoading: boolean;
  neteaseLoggedIn: boolean;
  onOpenPlaylist: (playlist: OnlinePlaylist) => void;
}

interface NavItem {
  id: ViewId;
  label: string;
  icon: ComponentType<{ className?: string }>;
}

const NAV_ITEMS: NavItem[] = [
  { id: "home", label: "主页", icon: House },
  { id: "search", label: "搜索", icon: Search },
  { id: "local", label: "本地音乐", icon: HardDrive },
  { id: "settings", label: "账号与设置", icon: Settings },
];

export default function Sidebar({
  activeView,
  activePlaylistId,
  onNavigate,
  favoritesCount,
  localCount,
  userPlaylists,
  userPlaylistsLoading,
  neteaseLoggedIn,
  onOpenPlaylist,
}: SidebarProps) {
  return (
    <aside className="flex w-[248px] shrink-0 flex-col overflow-hidden rounded-xl bg-[#12151E] ring-1 ring-white/[0.06]">
      <nav className="flex flex-col gap-1 p-3">
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const active = activeView === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onNavigate(item.id)}
              className={
                "flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition " +
                (active
                  ? "bg-white/[0.1] text-white"
                  : "text-white/60 hover:bg-white/[0.05] hover:text-white")
              }
            >
              <Icon
                className={"h-4 w-4 " + (active ? "text-[#A99BFF]" : "")}
              />
              <span>{item.label}</span>
              {item.id === "local" && localCount > 0 ? (
                <span className="ml-auto text-[11px] tabular-nums text-white/35">
                  {localCount}
                </span>
              ) : null}
            </button>
          );
        })}
      </nav>

      <div className="mx-3 border-t border-white/[0.06]" />

      <div className="flex min-h-0 flex-1 flex-col p-3">
        <p className="px-3 pb-2 text-[11px] font-semibold uppercase tracking-wider text-white/35">
          我的音乐库
        </p>

        <button
          type="button"
          onClick={() => onNavigate("favorites")}
          className={
            "flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition " +
            (activeView === "favorites"
              ? "bg-white/[0.1] text-white"
              : "text-white/60 hover:bg-white/[0.05] hover:text-white")
          }
        >
          <span className="grid h-8 w-8 shrink-0 place-items-center rounded-md bg-gradient-to-br from-[#A99BFF] to-[#6C5CE7] text-[#0A0C10]">
            <Heart className="h-4 w-4 fill-current" />
          </span>
          <span className="min-w-0 flex-1 text-left">我喜欢的音乐</span>
          <span className="text-[11px] tabular-nums text-white/35">
            {favoritesCount}
          </span>
        </button>

        <div className="mt-3 flex min-h-0 flex-1 flex-col">
          <p className="px-3 pb-1.5 text-[11px] text-white/35">网易云个人歌单</p>
          <div className="min-h-0 flex-1 overflow-y-auto pr-1">
            {userPlaylistsLoading ? (
              <div className="flex items-center gap-2 px-3 py-2 text-xs text-white/40">
                <Spinner />
                同步中…
              </div>
            ) : !neteaseLoggedIn ? (
              <p className="px-3 py-2 text-xs leading-relaxed text-white/35">
                登录网易云音乐后，这里会同步你的个人歌单。
              </p>
            ) : userPlaylists.length === 0 ? (
              <p className="px-3 py-2 text-xs text-white/35">暂无个人歌单</p>
            ) : (
              userPlaylists.map((playlist) => (
                <button
                  key={playlist.id}
                  type="button"
                  onClick={() => onOpenPlaylist(playlist)}
                  className={
                    "flex w-full items-center gap-3 rounded-lg px-3 py-2 text-left transition " +
                    (activePlaylistId === playlist.id
                      ? "bg-white/[0.1]"
                      : "hover:bg-white/[0.05]")
                  }
                >
                  <CoverArt
                    src={playlist.coverUrl}
                    alt={playlist.name}
                    seed={playlist.id}
                    className="h-8 w-8 shrink-0 rounded-md"
                  />
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-xs font-medium text-white/85">
                      {playlist.name}
                    </span>
                    <span className="block truncate text-[11px] text-white/35">
                      {playlist.trackCount} 首
                    </span>
                  </span>
                </button>
              ))
            )}
          </div>
        </div>
      </div>
    </aside>
  );
}
