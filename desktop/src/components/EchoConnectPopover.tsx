import { useEffect, useRef, useState } from "react";
import {
  ArrowRightLeft,
  Download,
  Laptop,
  Monitor,
  MonitorSmartphone,
  Pause,
  Play,
  RefreshCw,
  SkipBack,
  SkipForward,
  Smartphone,
  Tablet,
  Wifi,
  X,
} from "lucide-react";
import { CoverArt, ProgressBar, Spinner, formatTime } from "./shared";
import type {
  EchoConnectPeer,
  EchoConnectStatus,
  EchoConnectUiState,
} from "../types";

interface EchoConnectPopoverProps {
  open: boolean;
  onClose: () => void;
  state: EchoConnectUiState | null;
  busy: boolean;
  onToggleEnabled: (enabled: boolean) => void;
  onRefresh: () => void;
  onManualPeer: (address: string) => void;
  onSelectPeer: (peerId: string) => void;
  onTransfer: (peerId: string) => void;
  onPull: (peerId: string) => void;
  onSendCommand: (
    peerId: string,
    action: string,
    positionMs?: number | null,
    volume?: number | null,
  ) => void;
}

function DeviceIcon({ type }: { type: string }) {
  const normalized = type.toLowerCase();
  if (
    normalized.includes("phone") ||
    normalized.includes("android") ||
    normalized.includes("ios")
  ) {
    return <Smartphone className="h-4 w-4" />;
  }
  if (normalized.includes("tablet")) return <Tablet className="h-4 w-4" />;
  if (
    normalized.includes("desktop") ||
    normalized.includes("pc") ||
    normalized.includes("windows")
  ) {
    return <Monitor className="h-4 w-4" />;
  }
  return <Laptop className="h-4 w-4" />;
}

interface RemoteCardProps {
  status: EchoConnectStatus;
  busy: boolean;
  onSendCommand: (
    action: string,
    positionMs?: number | null,
    volume?: number | null,
  ) => void;
  onPull: () => void;
}

function RemoteCard({
  status,
  busy,
  onSendCommand,
  onPull,
}: RemoteCardProps) {
  const [volume, setVolume] = useState(status.volume);

  useEffect(() => {
    setVolume(status.volume);
  }, [status.volume]);

  const song = status.currentSong;

  return (
    <div className="flex flex-col gap-3 rounded-xl border border-[#1ED760]/30 bg-[#1ED760]/[0.07] p-3">
      <div className="flex items-center gap-3">
        <CoverArt
          src={song?.coverUrl}
          alt={song?.title ?? ""}
          seed={song?.id ?? "remote"}
          className="h-11 w-11 shrink-0 rounded-lg"
        />
        <div className="min-w-0 flex-1">
          <p className="truncate text-xs font-semibold text-white">
            {song?.title ?? "未在播放"}
          </p>
          <p className="truncate text-[11px] text-white/55">
            {song?.artist ?? status.deviceName}
          </p>
          <p className="mt-0.5 text-[10px] tabular-nums text-white/40">
            {formatTime(status.positionMs)} / {formatTime(status.durationMs)}
          </p>
        </div>
      </div>

      <div className="flex items-center justify-center gap-4">
        <button
          type="button"
          onClick={() => onSendCommand("previous")}
          aria-label="上一首"
          className="grid h-8 w-8 place-items-center rounded-full text-white/70 transition hover:bg-white/10 hover:text-white"
        >
          <SkipBack className="h-4 w-4 fill-current" />
        </button>
        <button
          type="button"
          onClick={() => onSendCommand("toggle_play")}
          aria-label={status.isPlaying ? "暂停" : "播放"}
          className="grid h-9 w-9 place-items-center rounded-full bg-white text-[#0A0C10] transition hover:scale-105"
        >
          {status.isPlaying ? (
            <Pause className="h-4 w-4 fill-current" />
          ) : (
            <Play className="h-4 w-4 translate-x-[1px] fill-current" />
          )}
        </button>
        <button
          type="button"
          onClick={() => onSendCommand("next")}
          aria-label="下一首"
          className="grid h-8 w-8 place-items-center rounded-full text-white/70 transition hover:bg-white/10 hover:text-white"
        >
          <SkipForward className="h-4 w-4 fill-current" />
        </button>
      </div>

      <div className="flex items-center gap-2">
        <span className="text-[11px] text-white/45">音量</span>
        <ProgressBar
          value={volume}
          max={100}
          onScrub={setVolume}
          onCommit={(value) => {
            setVolume(value);
            onSendCommand("set_volume", null, Math.round(value));
          }}
          label="远程音量"
          className="flex-1"
        />
        <span className="w-8 text-right text-[11px] tabular-nums text-white/45">
          {Math.round(volume)}%
        </span>
      </div>

      <button
        type="button"
        onClick={onPull}
        disabled={busy}
        className="inline-flex items-center justify-center gap-1.5 rounded-full bg-white/[0.1] px-3 py-2 text-xs font-medium text-white transition hover:bg-white/[0.18] disabled:opacity-50"
      >
        <Download className="h-3.5 w-3.5" />
        拉回电脑播放
      </button>
    </div>
  );
}

interface PeerRowProps {
  peer: EchoConnectPeer;
  active: boolean;
  busy: boolean;
  onTransfer: () => void;
  onPull: () => void;
  onSelect: () => void;
}

function PeerRow({
  peer,
  active,
  busy,
  onTransfer,
  onPull,
  onSelect,
}: PeerRowProps) {
  return (
    <div
      className={
        "flex flex-col gap-2 rounded-xl border p-3 transition " +
        (active
          ? "border-[#1ED760]/40 bg-[#1ED760]/[0.06]"
          : "border-white/[0.06] bg-[#171B26]")
      }
    >
      <div className="flex items-center gap-3">
        <span
          className={
            "grid h-9 w-9 shrink-0 place-items-center rounded-full " +
            (active
              ? "bg-[#1ED760]/20 text-[#1ED760]"
              : "bg-white/[0.08] text-white/60")
          }
        >
          <DeviceIcon type={peer.deviceType} />
        </span>
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-1.5">
            <p className="truncate text-xs font-semibold text-white">
              {peer.deviceName}
            </p>
            {peer.isManual ? (
              <span className="rounded-full bg-white/[0.08] px-1.5 py-0.5 text-[10px] text-white/45">
                手动
              </span>
            ) : null}
          </div>
          <p className="truncate text-[11px] text-white/45">
            {peer.host + ":" + String(peer.httpPort)}
          </p>
          <p className="truncate text-[11px] text-white/55">
            {peer.isPlaying
              ? "正在播放：" + (peer.nowPlayingTitle || "未知歌曲")
              : "空闲"}
          </p>
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-1.5">
        <button
          type="button"
          onClick={onTransfer}
          disabled={busy}
          className="inline-flex items-center gap-1 rounded-full bg-white/[0.1] px-2.5 py-1 text-[11px] font-medium text-white transition hover:bg-white/[0.18] disabled:opacity-50"
        >
          <ArrowRightLeft className="h-3 w-3" />
          切到此设备
        </button>
        <button
          type="button"
          onClick={onPull}
          disabled={busy}
          className="inline-flex items-center gap-1 rounded-full bg-white/[0.1] px-2.5 py-1 text-[11px] font-medium text-white transition hover:bg-white/[0.18] disabled:opacity-50"
        >
          <Download className="h-3 w-3" />
          拉回电脑
        </button>
        <button
          type="button"
          onClick={onSelect}
          disabled={busy}
          className={
            "inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-[11px] font-medium transition disabled:opacity-50 " +
            (active
              ? "bg-[#1ED760] text-[#0A0C10]"
              : "bg-white/[0.1] text-white hover:bg-white/[0.18]")
          }
        >
          <MonitorSmartphone className="h-3 w-3" />
          遥控
        </button>
      </div>
    </div>
  );
}

export default function EchoConnectPopover({
  open,
  onClose,
  state,
  busy,
  onToggleEnabled,
  onRefresh,
  onManualPeer,
  onSelectPeer,
  onTransfer,
  onPull,
  onSendCommand,
}: EchoConnectPopoverProps) {
  const panelRef = useRef<HTMLDivElement | null>(null);
  const [showManual, setShowManual] = useState(false);
  const [address, setAddress] = useState("");

  useEffect(() => {
    if (!open) return;
    const handlePointerDown = (event: PointerEvent) => {
      const element = panelRef.current;
      const target = event.target;
      if (!element) return;
      if (target instanceof Node && element.contains(target)) return;
      if (target instanceof Element && target.closest("[data-echo-trigger]")) {
        return;
      }
      onClose();
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    document.addEventListener("pointerdown", handlePointerDown);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("pointerdown", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [open, onClose]);

  if (!open) return null;

  const enabled = state?.enabled ?? false;
  const peers = state?.peers ?? [];
  const activeStatus = state?.activePeerStatus ?? null;

  return (
    <div
      ref={panelRef}
      className="fixed bottom-[96px] right-4 z-50 flex w-[380px] max-w-[calc(100vw-2rem)] flex-col gap-3 rounded-2xl border border-white/[0.08] bg-[#12151E]/95 p-4 shadow-2xl backdrop-blur-xl"
    >
      <div className="flex items-center gap-2">
        <MonitorSmartphone className="h-4 w-4 text-[#1ED760]" />
        <p className="flex-1 text-sm font-semibold text-white">局域网互联</p>
        <button
          type="button"
          onClick={onRefresh}
          aria-label="刷新设备"
          className="grid h-7 w-7 place-items-center rounded-lg text-white/50 transition hover:bg-white/[0.08] hover:text-white"
        >
          <RefreshCw
            className={"h-3.5 w-3.5 " + (busy ? "animate-spin" : "")}
          />
        </button>
        <button
          type="button"
          onClick={onClose}
          aria-label="关闭"
          className="grid h-7 w-7 place-items-center rounded-lg text-white/50 transition hover:bg-white/[0.08] hover:text-white"
        >
          <X className="h-4 w-4" />
        </button>
      </div>

      <div className="flex items-center gap-3 rounded-xl border border-white/[0.06] bg-[#171B26] p-3">
        <span className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-white/[0.08] text-white/60">
          <Laptop className="h-4 w-4" />
        </span>
        <div className="min-w-0 flex-1">
          <p className="truncate text-xs font-semibold text-white">
            {state?.localDeviceName ?? "这台电脑"}
          </p>
          <p className="truncate text-[11px] text-white/45">
            {state
              ? state.localIpAddress + ":" + String(state.localHttpPort)
              : "—"}
          </p>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={enabled}
          aria-label="局域网发现"
          onClick={() => onToggleEnabled(!enabled)}
          className={
            "relative h-6 w-11 shrink-0 rounded-full transition " +
            (enabled ? "bg-[#1ED760]" : "bg-white/15")
          }
        >
          <span
            className={
              "absolute top-0.5 h-5 w-5 rounded-full bg-white shadow transition-all " +
              (enabled ? "left-[22px]" : "left-0.5")
            }
          />
        </button>
      </div>

      {state?.statusMessage ? (
        <p className="text-[11px] text-white/45">{state.statusMessage}</p>
      ) : null}

      {activeStatus ? (
        <RemoteCard
          status={activeStatus}
          busy={busy}
          onSendCommand={(action, positionMs, volume) =>
            onSendCommand(activeStatus.deviceId, action, positionMs, volume)
          }
          onPull={() => onPull(activeStatus.deviceId)}
        />
      ) : null}

      <div className="flex max-h-[260px] min-h-0 flex-col gap-2 overflow-y-auto pr-1">
        {busy ? (
          <div className="flex items-center gap-2 px-1 text-[11px] text-white/45">
            <Spinner />
            正在同步设备状态…
          </div>
        ) : null}

        {peers.length === 0 ? (
          <div className="flex flex-col items-center gap-1 rounded-xl border border-dashed border-white/10 px-4 py-6 text-center">
            <Wifi className="h-5 w-5 text-white/25" />
            <p className="text-xs text-white/45">没有发现局域网设备</p>
            <p className="text-[11px] text-white/30">
              确保手机与电脑在同一局域网，并已打开空蝉余响 App。
            </p>
          </div>
        ) : (
          peers.map((peer) => (
            <PeerRow
              key={peer.deviceId}
              peer={peer}
              active={state?.activePeerId === peer.deviceId}
              busy={busy}
              onTransfer={() => onTransfer(peer.deviceId)}
              onPull={() => onPull(peer.deviceId)}
              onSelect={() => onSelectPeer(peer.deviceId)}
            />
          ))
        )}
      </div>

      <div>
        <button
          type="button"
          onClick={() => setShowManual((value) => !value)}
          className="flex w-full items-center justify-between rounded-lg px-1 py-1.5 text-xs text-white/55 transition hover:text-white"
        >
          <span>手动输入 IP 连接</span>
          <span className="text-[11px]">{showManual ? "收起" : "展开"}</span>
        </button>
        {showManual ? (
          <form
            onSubmit={(event) => {
              event.preventDefault();
              const value = address.trim();
              if (!value) return;
              onManualPeer(value);
              setAddress("");
            }}
            className="mt-2 flex items-center gap-2"
          >
            <input
              value={address}
              onChange={(event) => setAddress(event.target.value)}
              placeholder="192.168.1.10:38922"
              spellCheck={false}
              className="h-8 flex-1 rounded-lg bg-[#0A0C10]/60 px-3 text-xs text-white ring-1 ring-inset ring-white/[0.08] transition placeholder:text-white/30 focus:ring-[#A99BFF]/60"
            />
            <button
              type="submit"
              disabled={busy || !address.trim()}
              className="h-8 shrink-0 rounded-full bg-white/[0.1] px-3 text-xs font-medium text-white transition hover:bg-white/[0.18] disabled:opacity-40"
            >
              连接
            </button>
          </form>
        ) : null}
      </div>
    </div>
  );
}
