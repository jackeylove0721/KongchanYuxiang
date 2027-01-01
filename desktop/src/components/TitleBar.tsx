import { useEffect, useState } from "react";
import {
  ChevronLeft,
  ChevronRight,
  Copy,
  Disc3,
  HeartPulse,
  Minus,
  Search,
  Square,
  UserRound,
  X,
} from "lucide-react";
import { getCurrentWindow } from "@tauri-apps/api/window";
import { isTauriRuntime } from "../api";
import { CoverArt } from "./shared";
import type { PlatformAccount } from "../types";

interface TitleBarProps {
  canGoBack: boolean;
  canGoForward: boolean;
  onBack: () => void;
  onForward: () => void;
  query: string;
  onQueryChange: (value: string) => void;
  onSubmitSearch: (value: string) => void;
  onHeartbeat: () => void;
  heartbeatActive: boolean;
  account: PlatformAccount | null;
  onOpenAccounts: () => void;
}

export default function TitleBar({
  canGoBack,
  canGoForward,
  onBack,
  onForward,
  query,
  onQueryChange,
  onSubmitSearch,
  onHeartbeat,
  heartbeatActive,
  account,
  onOpenAccounts,
}: TitleBarProps) {
  const [maximized, setMaximized] = useState(false);

  useEffect(() => {
    if (!isTauriRuntime()) return;
    const win = getCurrentWindow();
    let cancelled = false;
    const sync = () => {
      void win
        .isMaximized()
        .then((value) => {
          if (!cancelled) setMaximized(value);
        })
        .catch(() => undefined);
    };
    sync();
    window.addEventListener("resize", sync);
    return () => {
      cancelled = true;
      window.removeEventListener("resize", sync);
    };
  }, []);

  const handleMinimize = () => {
    if (!isTauriRuntime()) return;
    void getCurrentWindow().minimize();
  };

  const handleToggleMaximize = () => {
    if (!isTauriRuntime()) return;
    const win = getCurrentWindow();
    void win
      .toggleMaximize()
      .then(() => win.isMaximized())
      .then(setMaximized)
      .catch(() => undefined);
  };

  const handleClose = () => {
    if (!isTauriRuntime()) return;
    void getCurrentWindow().close();
  };

  return (
    <header
      data-tauri-drag-region
      className="flex h-[52px] shrink-0 items-center gap-3 px-3"
    >
      <div className="flex items-center gap-2">
        <div data-tauri-drag-region className="flex items-center gap-2 pr-2">
          <span className="grid h-8 w-8 place-items-center rounded-xl bg-gradient-to-br from-[#A99BFF] to-[#6C5CE7] text-[#0A0C10] shadow-md shadow-[#A99BFF]/20">
            <Disc3 className="h-4 w-4" />
          </span>
          <span className="text-sm font-semibold tracking-wide text-white">
            空蝉余响
          </span>
        </div>

        <button
          type="button"
          onClick={onBack}
          disabled={!canGoBack}
          aria-label="后退"
          className="grid h-8 w-8 place-items-center rounded-full bg-white/[0.06] text-white/70 transition hover:bg-white/[0.12] hover:text-white disabled:cursor-not-allowed disabled:opacity-30"
        >
          <ChevronLeft className="h-4 w-4" />
        </button>
        <button
          type="button"
          onClick={onForward}
          disabled={!canGoForward}
          aria-label="前进"
          className="grid h-8 w-8 place-items-center rounded-full bg-white/[0.06] text-white/70 transition hover:bg-white/[0.12] hover:text-white disabled:cursor-not-allowed disabled:opacity-30"
        >
          <ChevronRight className="h-4 w-4" />
        </button>
      </div>

      <form
        onSubmit={(event) => {
          event.preventDefault();
          onSubmitSearch(query);
        }}
        className="mx-auto w-full max-w-[440px]"
      >
        <div className="relative">
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-white/45" />
          <input
            value={query}
            onChange={(event) => onQueryChange(event.target.value)}
            placeholder="搜索歌曲、歌手、专辑"
            spellCheck={false}
            className="h-9 w-full rounded-full bg-white/[0.07] pl-10 pr-9 text-sm text-white ring-1 ring-inset ring-white/[0.06] transition placeholder:text-white/40 hover:bg-white/[0.09] focus:bg-white/[0.11] focus:ring-[#A99BFF]/60"
          />
          {query ? (
            <button
              type="button"
              aria-label="清空搜索"
              onClick={() => onQueryChange("")}
              className="absolute right-2.5 top-1/2 grid h-5 w-5 -translate-y-1/2 place-items-center rounded-full text-white/45 transition hover:bg-white/10 hover:text-white"
            >
              <X className="h-3 w-3" />
            </button>
          ) : null}
        </div>
      </form>

      <div className="flex items-center gap-2">
        <button
          type="button"
          onClick={onHeartbeat}
          className={
            "inline-flex h-8 items-center gap-1.5 rounded-full px-3 text-xs font-medium transition " +
            (heartbeatActive
              ? "bg-[#A99BFF] text-[#0A0C10]"
              : "bg-white/[0.07] text-white/80 hover:bg-white/[0.12] hover:text-white")
          }
        >
          <HeartPulse className="h-3.5 w-3.5" />
          心动模式
        </button>

        <button
          type="button"
          onClick={onOpenAccounts}
          className="inline-flex h-8 items-center gap-2 rounded-full bg-white/[0.07] pl-1 pr-3 text-xs text-white/80 transition hover:bg-white/[0.12] hover:text-white"
        >
          {account?.avatarUrl ? (
            <CoverArt
              src={account.avatarUrl}
              alt={account.nickname}
              seed={account.accountId}
              className="h-6 w-6 rounded-full"
            />
          ) : (
            <span className="grid h-6 w-6 place-items-center rounded-full bg-white/10">
              <UserRound className="h-3.5 w-3.5" />
            </span>
          )}
          <span className="max-w-[120px] truncate">
            {account?.nickname || "未登录"}
          </span>
        </button>

        <div className="ml-1 flex items-center gap-0.5">
          <button
            type="button"
            onClick={handleMinimize}
            aria-label="最小化"
            className="grid h-8 w-11 place-items-center rounded-lg text-white/60 transition hover:bg-white/10 hover:text-white"
          >
            <Minus className="h-3.5 w-3.5" />
          </button>
          <button
            type="button"
            onClick={handleToggleMaximize}
            aria-label={maximized ? "还原" : "最大化"}
            className="grid h-8 w-11 place-items-center rounded-lg text-white/60 transition hover:bg-white/10 hover:text-white"
          >
            {maximized ? (
              <Copy className="h-3 w-3" />
            ) : (
              <Square className="h-3 w-3" />
            )}
          </button>
          <button
            type="button"
            onClick={handleClose}
            aria-label="关闭"
            className="grid h-8 w-11 place-items-center rounded-lg text-white/60 transition hover:bg-[#E5484D] hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      </div>
    </header>
  );
}
