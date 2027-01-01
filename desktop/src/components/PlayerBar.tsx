import { useState } from "react";
import {
  Heart,
  HeartPulse,
  ListMusic,
  LoaderCircle,
  MicVocal,
  MonitorSmartphone,
  Music2,
  Pause,
  Play,
  Repeat,
  Repeat1,
  Shuffle,
  SkipBack,
  SkipForward,
  Volume1,
  Volume2,
  VolumeX,
} from "lucide-react";
import { CoverArt, ProgressBar, formatTime } from "./shared";
import { PLAY_MODE_LABELS } from "../types";
import type { PlayMode, RightTab, Song } from "../types";

interface PlayerBarProps {
  song: Song | null;
  isPlaying: boolean;
  isLoading: boolean;
  positionMs: number;
  durationMs: number;
  volume: number;
  playMode: PlayMode;
  favorite: boolean;
  echoConnected: boolean;
  echoOpen: boolean;
  rightOpen: boolean;
  rightTab: RightTab;
  onTogglePlay: () => void;
  onNext: () => void;
  onPrevious: () => void;
  onSeek: (positionMs: number) => void;
  onVolume: (volume: number) => void;
  onCyclePlayMode: () => void;
  onToggleFavorite: () => void;
  onToggleEcho: () => void;
  onToggleLyrics: () => void;
  onToggleQueue: () => void;
}

function PlayModeIcon({ mode }: { mode: PlayMode }) {
  if (mode === "REPEAT_ONE") return <Repeat1 className="h-4 w-4" />;
  if (mode === "SHUFFLE") return <Shuffle className="h-4 w-4" />;
  if (mode === "HEARTBEAT") return <HeartPulse className="h-4 w-4" />;
  return <Repeat className="h-4 w-4" />;
}

function VolumeIcon({ volume }: { volume: number }) {
  if (volume <= 0) return <VolumeX className="h-4 w-4" />;
  if (volume < 0.5) return <Volume1 className="h-4 w-4" />;
  return <Volume2 className="h-4 w-4" />;
}

export default function PlayerBar({
  song,
  isPlaying,
  isLoading,
  positionMs,
  durationMs,
  volume,
  playMode,
  favorite,
  echoConnected,
  echoOpen,
  rightOpen,
  rightTab,
  onTogglePlay,
  onNext,
  onPrevious,
  onSeek,
  onVolume,
  onCyclePlayMode,
  onToggleFavorite,
  onToggleEcho,
  onToggleLyrics,
  onToggleQueue,
}: PlayerBarProps) {
  const [scrubMs, setScrubMs] = useState<number | null>(null);
  const shownPosition = scrubMs ?? positionMs;
  const lyricsActive = rightOpen && rightTab === "lyrics";
  const queueActive = rightOpen && rightTab === "queue";

  return (
    <footer className="flex h-[84px] shrink-0 items-center gap-4 px-4">
      {/* 左 30%：封面 + 标题 + 红心 */}
      <div className="flex w-[30%] min-w-0 items-center gap-3">
        {song ? (
          <>
            <CoverArt
              src={song.coverUrl}
              alt={song.title}
              seed={song.id}
              className="h-14 w-14 shrink-0 rounded-lg shadow-md ring-1 ring-white/10"
            />
            <div className="min-w-0">
              <p className="truncate text-sm font-semibold text-white">
                {song.title}
              </p>
              <p className="truncate text-xs text-white/55">{song.artist}</p>
            </div>
            <button
              type="button"
              onClick={onToggleFavorite}
              aria-label={favorite ? "取消喜欢" : "喜欢"}
              className="grid h-8 w-8 shrink-0 place-items-center rounded-full text-white/45 transition hover:bg-white/[0.08] hover:text-white"
            >
              <Heart
                className={
                  "h-4 w-4 " + (favorite ? "fill-[#A99BFF] text-[#A99BFF]" : "")
                }
              />
            </button>
          </>
        ) : (
          <div className="flex items-center gap-3 text-xs text-white/35">
            <span className="grid h-14 w-14 shrink-0 place-items-center rounded-lg bg-white/[0.05]">
              <Music2 className="h-5 w-5" />
            </span>
            <span>选择一首歌曲开始播放</span>
          </div>
        )}
      </div>

      {/* 中 40%：传输控制 + 进度条 */}
      <div className="flex w-[40%] flex-col items-center gap-1">
        <div className="flex items-center gap-4">
          <button
            type="button"
            onClick={onCyclePlayMode}
            title={PLAY_MODE_LABELS[playMode]}
            aria-label={PLAY_MODE_LABELS[playMode]}
            className={
              "grid h-8 w-8 place-items-center rounded-full transition " +
              (playMode === "HEARTBEAT"
                ? "text-[#A99BFF]"
                : "text-white/60 hover:text-white")
            }
          >
            <PlayModeIcon mode={playMode} />
          </button>

          <button
            type="button"
            onClick={onPrevious}
            aria-label="上一首"
            className="grid h-8 w-8 place-items-center rounded-full text-white/70 transition hover:text-white"
          >
            <SkipBack className="h-4 w-4 fill-current" />
          </button>

          <button
            type="button"
            onClick={onTogglePlay}
            aria-label={isPlaying ? "暂停" : "播放"}
            className="grid h-10 w-10 place-items-center rounded-full bg-white text-[#0A0C10] shadow-md transition hover:scale-105"
          >
            {isLoading && !isPlaying ? (
              <LoaderCircle className="h-4 w-4 animate-spin" />
            ) : isPlaying ? (
              <Pause className="h-4 w-4 fill-current" />
            ) : (
              <Play className="h-4 w-4 translate-x-[1px] fill-current" />
            )}
          </button>

          <button
            type="button"
            onClick={onNext}
            aria-label="下一首"
            className="grid h-8 w-8 place-items-center rounded-full text-white/70 transition hover:text-white"
          >
            <SkipForward className="h-4 w-4 fill-current" />
          </button>

          <span className="h-8 w-8" aria-hidden="true" />
        </div>

        <div className="flex w-full max-w-[540px] items-center gap-3">
          <span className="w-10 text-right text-[11px] tabular-nums text-white/45">
            {formatTime(shownPosition)}
          </span>
          <ProgressBar
            value={shownPosition}
            max={durationMs > 0 ? durationMs : 1}
            onScrub={setScrubMs}
            onCommit={(value) => {
              setScrubMs(null);
              onSeek(value);
            }}
            label="播放进度"
            className="flex-1"
          />
          <span className="w-10 text-[11px] tabular-nums text-white/45">
            {formatTime(durationMs)}
          </span>
        </div>
      </div>

      {/* 右 30%：局域网设备 / 歌词 / 队列 / 音量 */}
      <div className="flex w-[30%] items-center justify-end gap-1.5">
        <button
          type="button"
          data-echo-trigger="true"
          onClick={onToggleEcho}
          aria-label="局域网设备"
          title="空蝉余响 · 局域网互联"
          className={
            "relative grid h-8 w-8 place-items-center rounded-full transition " +
            (echoConnected
              ? "text-[#1ED760] hover:bg-[#1ED760]/15"
              : "text-white/60 hover:bg-white/[0.08] hover:text-white") +
            (echoOpen ? " bg-white/[0.1]" : "")
          }
        >
          {echoConnected ? (
            <span className="connect-pulse absolute inset-0 rounded-full bg-[#1ED760]/35" />
          ) : null}
          <MonitorSmartphone className="relative h-4 w-4" />
          {echoConnected ? (
            <span className="absolute right-1 top-1 h-1.5 w-1.5 rounded-full bg-[#1ED760]" />
          ) : null}
        </button>

        <button
          type="button"
          onClick={onToggleLyrics}
          aria-label="歌词面板"
          className={
            "grid h-8 w-8 place-items-center rounded-full transition " +
            (lyricsActive
              ? "bg-white/[0.1] text-[#A99BFF]"
              : "text-white/60 hover:bg-white/[0.08] hover:text-white")
          }
        >
          <MicVocal className="h-4 w-4" />
        </button>

        <button
          type="button"
          onClick={onToggleQueue}
          aria-label="播放队列"
          className={
            "grid h-8 w-8 place-items-center rounded-full transition " +
            (queueActive
              ? "bg-white/[0.1] text-[#A99BFF]"
              : "text-white/60 hover:bg-white/[0.08] hover:text-white")
          }
        >
          <ListMusic className="h-4 w-4" />
        </button>

        <div className="flex items-center gap-2 pl-1">
          <button
            type="button"
            onClick={() => onVolume(volume > 0 ? 0 : 0.8)}
            aria-label={volume > 0 ? "静音" : "取消静音"}
            className="grid h-8 w-8 place-items-center rounded-full text-white/60 transition hover:bg-white/[0.08] hover:text-white"
          >
            <VolumeIcon volume={volume} />
          </button>
          <ProgressBar
            value={volume}
            max={1}
            onCommit={onVolume}
            label="音量"
            className="w-24"
          />
          <span className="w-8 text-right text-[11px] tabular-nums text-white/45">
            {Math.round(volume * 100)}%
          </span>
        </div>
      </div>
    </footer>
  );
}
