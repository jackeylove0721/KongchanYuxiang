import { useEffect, useRef, useState } from "react";
import type { CSSProperties, PointerEvent as ReactPointerEvent, ReactNode } from "react";
import { LoaderCircle, Music2 } from "lucide-react";
import { isSameSong } from "../types";
import type { Song } from "../types";

export function formatTime(ms: number): string {
  if (!Number.isFinite(ms) || ms <= 0) return "00:00";
  const totalSeconds = Math.floor(ms / 1000);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return (
    String(minutes).padStart(2, "0") + ":" + String(seconds).padStart(2, "0")
  );
}

export function formatCount(value: number): string {
  if (!Number.isFinite(value) || value <= 0) return "0";
  if (value >= 100000000) return (value / 100000000).toFixed(1) + "亿";
  if (value >= 10000) return (value / 10000).toFixed(1) + "万";
  return String(Math.round(value));
}

export function hashHue(seed: string): number {
  let hash = 0;
  for (let i = 0; i < seed.length; i += 1) {
    hash = (hash * 31 + seed.charCodeAt(i)) % 360;
  }
  return Math.abs(hash);
}

export function isFavoriteSong(
  favorites: Song[],
  song: Song | null | undefined,
): boolean {
  if (!song) return false;
  return favorites.some((item) => isSameSong(item, song));
}

interface CoverArtProps {
  src?: string | null;
  alt?: string;
  seed?: string;
  className?: string;
}

/** 封面：加载失败或缺省时退化为按 id 派生的渐变占位。 */
export function CoverArt({ src, alt = "", seed = "", className = "" }: CoverArtProps) {
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    setFailed(false);
  }, [src]);

  if (!src || failed) {
    const hue = hashHue(seed || alt);
    const style: CSSProperties = {
      backgroundImage:
        "linear-gradient(135deg, hsl(" +
        hue +
        " 62% 36%), hsl(" +
        ((hue + 48) % 360) +
        " 58% 16%))",
    };
    return (
      <div
        className={"relative overflow-hidden bg-[#171B26] " + className}
        style={style}
        role="img"
        aria-label={alt}
      >
        <Music2 className="absolute left-1/2 top-1/2 h-1/3 w-1/3 -translate-x-1/2 -translate-y-1/2 text-white/35" />
      </div>
    );
  }

  return (
    <img
      src={src}
      alt={alt}
      loading="lazy"
      draggable={false}
      onError={() => setFailed(true)}
      className={"object-cover " + className}
    />
  );
}

interface ProgressBarProps {
  value: number;
  max: number;
  onCommit?: (value: number) => void;
  onScrub?: (value: number) => void;
  label?: string;
  className?: string;
}

/** Spotify 风格的可拖拽进度条（基于 pointer 事件）。 */
export function ProgressBar({
  value,
  max,
  onCommit,
  onScrub,
  label = "进度",
  className = "",
}: ProgressBarProps) {
  const trackRef = useRef<HTMLDivElement | null>(null);
  const [dragValue, setDragValue] = useState<number | null>(null);

  const ratioAt = (clientX: number): number => {
    const element = trackRef.current;
    if (!element) return 0;
    const rect = element.getBoundingClientRect();
    if (rect.width <= 0) return 0;
    return Math.min(1, Math.max(0, (clientX - rect.left) / rect.width));
  };

  const handlePointerDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (!onCommit) return;
    event.currentTarget.setPointerCapture(event.pointerId);
    const next = ratioAt(event.clientX) * max;
    setDragValue(next);
    onScrub?.(next);
  };

  const handlePointerMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (dragValue === null) return;
    const next = ratioAt(event.clientX) * max;
    setDragValue(next);
    onScrub?.(next);
  };

  const handlePointerUp = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (dragValue === null) return;
    const next = ratioAt(event.clientX) * max;
    setDragValue(null);
    onCommit?.(next);
  };

  const handlePointerCancel = () => {
    setDragValue(null);
  };

  const shown = dragValue ?? value;
  const percent = max > 0 ? Math.min(100, Math.max(0, (shown / max) * 100)) : 0;

  return (
    <div
      ref={trackRef}
      role="slider"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={Math.round(max)}
      aria-valuenow={Math.round(shown)}
      tabIndex={-1}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onPointerCancel={handlePointerCancel}
      className={"group relative flex h-4 cursor-pointer items-center " + className}
    >
      <div className="h-1 w-full overflow-hidden rounded-full bg-white/15 transition-[height] duration-150 group-hover:h-1.5">
        <div
          className="h-full rounded-full bg-white transition-colors group-hover:bg-[#A99BFF]"
          style={{ width: percent + "%" }}
        />
      </div>
      <div
        className="pointer-events-none absolute h-3 w-3 -translate-x-1/2 rounded-full bg-white opacity-0 shadow-md transition-opacity group-hover:opacity-100"
        style={{ left: percent + "%" }}
      />
    </div>
  );
}

/** 播放中的跳动音量柱。 */
export function Equalizer({ playing }: { playing: boolean }) {
  const delays = ["0ms", "140ms", "280ms", "90ms"];
  return (
    <span className="flex h-3.5 items-end gap-[2px]" aria-hidden="true">
      {delays.map((delay) => (
        <span
          key={delay}
          className={
            playing
              ? "eq-bar w-[2.5px] rounded-full bg-[#A99BFF]"
              : "h-1 w-[2.5px] rounded-full bg-white/40"
          }
          style={playing ? { animationDelay: delay } : undefined}
        />
      ))}
    </span>
  );
}

interface SectionHeaderProps {
  title: string;
  subtitle?: string;
  action?: ReactNode;
}

export function SectionHeader({ title, subtitle, action }: SectionHeaderProps) {
  return (
    <div className="mb-3 flex items-end justify-between gap-4">
      <div>
        <h2 className="text-lg font-bold tracking-tight text-white">{title}</h2>
        {subtitle ? (
          <p className="mt-0.5 text-xs text-white/45">{subtitle}</p>
        ) : null}
      </div>
      {action}
    </div>
  );
}

interface EmptyStateProps {
  icon?: ReactNode;
  title: string;
  hint?: string;
  action?: ReactNode;
}

export function EmptyState({ icon, title, hint, action }: EmptyStateProps) {
  return (
    <div className="flex flex-col items-center justify-center gap-2 px-6 py-12 text-center">
      {icon ? (
        <div className="grid h-12 w-12 place-items-center rounded-full bg-white/[0.06] text-white/50">
          {icon}
        </div>
      ) : null}
      <p className="text-sm font-medium text-white/80">{title}</p>
      {hint ? <p className="max-w-sm text-xs text-white/45">{hint}</p> : null}
      {action}
    </div>
  );
}

export function Spinner({ className = "" }: { className?: string }) {
  return (
    <LoaderCircle
      className={"h-4 w-4 animate-spin text-[#A99BFF] " + className}
    />
  );
}
