import { useEffect, useMemo, useRef, useState } from "react";
import type { CSSProperties, ReactNode } from "react";
import { MicVocal } from "lucide-react";
import { EmptyState, Spinner } from "./shared";
import type { LyricLine, LyricMode } from "../types";

interface LyricsPanelProps {
  lines: LyricLine[];
  loading: boolean;
  positionMs: number;
  onSeek: (positionMs: number) => void;
}

function clamp01(value: number): number {
  if (!Number.isFinite(value)) return 0;
  return Math.min(1, Math.max(0, value));
}

function needsSpace(previous: string, next: string): boolean {
  if (!previous || !next) return false;
  if (/\s$/.test(previous) || /^\s/.test(next)) return false;
  return /[A-Za-z0-9]$/.test(previous) && /^[A-Za-z0-9]/.test(next);
}

/** 左→右渐进高亮：已唱部分为强调色，未唱部分保持白色。 */
function karaokeStyle(fill: number): CSSProperties {
  const percent = String(Math.round(clamp01(fill) * 1000) / 10) + "%";
  return {
    backgroundImage:
      "linear-gradient(90deg, #A99BFF 0%, #A99BFF " +
      percent +
      ", rgba(255,255,255,0.92) " +
      percent +
      ")",
    WebkitBackgroundClip: "text",
    backgroundClip: "text",
    color: "transparent",
  };
}

function lineEnd(lines: LyricLine[], index: number): number {
  const line = lines[index];
  const next = lines[index + 1];
  if (next && next.timeMs > line.timeMs) return next.timeMs;
  const words = line.words;
  if (words && words.length) {
    const last = words[words.length - 1];
    return last.startMs + Math.max(last.durationMs, 0);
  }
  return line.timeMs + 4000;
}

function renderWords(line: LyricLine, positionMs: number): ReactNode {
  const words = line.words;
  if (!words || !words.length) return null;
  const nodes: ReactNode[] = [];
  words.forEach((word, index) => {
    if (index > 0 && needsSpace(words[index - 1].text, word.text)) {
      nodes.push(" ");
    }
    const fill =
      word.durationMs > 0
        ? clamp01((positionMs - word.startMs) / word.durationMs)
        : positionMs >= word.startMs
          ? 1
          : 0;
    nodes.push(
      <span key={index} style={karaokeStyle(fill)}>
        {word.text}
      </span>,
    );
  });
  return nodes;
}

export default function LyricsPanel({
  lines,
  loading,
  positionMs,
  onSeek,
}: LyricsPanelProps) {
  const [mode, setMode] = useState<LyricMode>("NONE");
  const containerRef = useRef<HTMLDivElement | null>(null);
  const lineRefs = useRef<Array<HTMLButtonElement | null>>([]);

  const activeIndex = useMemo(() => {
    let index = -1;
    for (let i = 0; i < lines.length; i += 1) {
      if (lines[i].timeMs <= positionMs) index = i;
      else break;
    }
    return index;
  }, [lines, positionMs]);

  const hasTranslation = useMemo(
    () => lines.some((line) => Boolean(line.translation)),
    [lines],
  );
  const hasRomaji = useMemo(
    () => lines.some((line) => Boolean(line.romaji)),
    [lines],
  );
  const showToggle = hasTranslation || hasRomaji;

  useEffect(() => {
    setMode((current) => {
      if (current === "TRANSLATION" && !hasTranslation) return "NONE";
      if (current === "ROMAJI" && !hasRomaji) return "NONE";
      return current;
    });
  }, [hasTranslation, hasRomaji]);

  useEffect(() => {
    if (activeIndex < 0) return;
    const container = containerRef.current;
    const element = lineRefs.current[activeIndex];
    if (!container || !element) return;
    const target =
      element.offsetTop - container.clientHeight / 2 + element.clientHeight / 2;
    container.scrollTo({ top: Math.max(0, target), behavior: "smooth" });
  }, [activeIndex]);

  const cycleMode = () => {
    const order: LyricMode[] = ["NONE"];
    if (hasTranslation) order.push("TRANSLATION");
    if (hasRomaji) order.push("ROMAJI");
    const index = order.indexOf(mode);
    setMode(order[(index + 1) % order.length]);
  };

  if (loading && !lines.length) {
    return (
      <div className="flex items-center justify-center gap-2 py-16 text-sm text-white/45">
        <Spinner />
        正在加载歌词…
      </div>
    );
  }

  if (!lines.length) {
    return (
      <EmptyState
        icon={<MicVocal className="h-5 w-5" />}
        title="暂无歌词"
        hint="这首歌暂时没有提供歌词。"
      />
    );
  }

  return (
    <div className="flex h-full min-h-0 flex-col">
      {showToggle ? (
        <div className="flex items-center justify-end px-4 pt-3">
          <button
            type="button"
            onClick={cycleMode}
            title="切换 原文 / 翻译 / 罗马音"
            className={
              "grid h-7 w-9 place-items-center rounded-full text-[11px] font-semibold transition " +
              (mode === "NONE"
                ? "bg-white/[0.06] text-white/55 hover:bg-white/[0.12] hover:text-white"
                : "bg-[#A99BFF]/20 text-[#A99BFF]")
            }
          >
            文A
          </button>
        </div>
      ) : null}

      <div
        ref={containerRef}
        className="relative min-h-0 flex-1 overflow-y-auto px-5 pb-16 pt-8"
      >
        <div className="flex flex-col gap-2">
          {lines.map((line, index) => {
            const active = index === activeIndex;
            const past = index < activeIndex;
            const words = line.words;
            const hasWords = Boolean(words && words.length);
            const end = lineEnd(lines, index);
            return (
              <button
                key={index}
                type="button"
                ref={(element) => {
                  lineRefs.current[index] = element;
                }}
                onClick={() => onSeek(line.timeMs)}
                className={
                  "flex flex-col items-start gap-1 rounded-lg px-2 py-1.5 text-left transition-colors duration-300 " +
                  (active
                    ? "text-white"
                    : past
                      ? "text-white/30 hover:text-white/60"
                      : "text-white/45 hover:text-white/75")
                }
              >
                <span
                  className={
                    (active
                      ? "text-lg font-bold leading-snug"
                      : "text-sm font-medium leading-snug") +
                    " transition-all duration-300"
                  }
                >
                  {active
                    ? hasWords
                      ? renderWords(line, positionMs)
                      : (
                        <span
                          style={karaokeStyle(
                            (positionMs - line.timeMs) /
                              Math.max(1, end - line.timeMs),
                          )}
                        >
                          {line.text}
                        </span>
                      )
                    : line.text}
                </span>
                {mode !== "NONE" ? (
                  <span className="text-xs leading-relaxed text-white/50">
                    {mode === "TRANSLATION"
                      ? (line.translation ?? "")
                      : (line.romaji ?? "")}
                  </span>
                ) : null}
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}
