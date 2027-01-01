import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { listen } from "@tauri-apps/api/event";
import Hls from "hls.js";
import {
  echoConnectUpdateLocalState,
  isHlsUrl,
  isTauriRuntime,
  loadHeartbeatSongs,
  resolveAudioUrl,
  toMessage,
  toPlayableUrl,
} from "../api";
import { PLAY_MODE_ORDER, isSameSong, songKey } from "../types";
import type {
  EchoConnectCommand,
  LocalPlaybackSnapshot,
  PlayMode,
  Song,
} from "../types";

export interface AudioPlayerState {
  queue: Song[];
  currentIndex: number;
  currentSong: Song | null;
  isPlaying: boolean;
  positionMs: number;
  durationMs: number;
  /** 0..1 */
  volume: number;
  playMode: PlayMode;
  isLoading: boolean;
  error: string | null;
}

export interface AudioPlayerControls {
  playQueue: (songs: Song[], startIndex?: number, autoPlay?: boolean) => void;
  playAt: (index: number) => void;
  appendToQueue: (songs: Song[]) => void;
  togglePlay: () => void;
  play: () => void;
  pause: () => void;
  next: () => void;
  previous: () => void;
  seek: (positionMs: number) => void;
  setVolume: (volume: number) => void;
  cyclePlayMode: () => void;
  setPlayMode: (mode: PlayMode) => void;
  handoff: (
    queue: Song[],
    startIndex: number,
    positionMs: number,
    autoPlay: boolean,
  ) => void;
  getSnapshot: () => LocalPlaybackSnapshot;
  clearError: () => void;
}

export type AudioPlayer = AudioPlayerState & AudioPlayerControls;

const HEARTBEAT_LIMIT = 8;
const DEFAULT_VOLUME = 0.8;

async function resolveSongUrl(song: Song): Promise<string | null> {
  // 本地文件：audioUrl 是磁盘路径，交给 toPlayableUrl 转成 asset 协议地址。
  if (song.source === "local" && song.audioUrl) return song.audioUrl;
  if (song.audioUrl && /^https?:\/\//i.test(song.audioUrl)) return song.audioUrl;
  return await resolveAudioUrl(song);
}

export function useAudioPlayer(): AudioPlayer {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const hlsRef = useRef<Hls | null>(null);
  const queueRef = useRef<Song[]>([]);
  const indexRef = useRef(-1);
  const modeRef = useRef<PlayMode>("ORDER");
  const volumeRef = useRef(DEFAULT_VOLUME);
  const playingRef = useRef(false);
  const positionRef = useRef(0);
  const durationRef = useRef(0);
  const loadTokenRef = useRef(0);
  const pendingSeekRef = useRef<number | null>(null);
  const pendingAutoPlayRef = useRef(false);

  const [queue, setQueue] = useState<Song[]>([]);
  const [currentIndex, setCurrentIndex] = useState(-1);
  const [isPlaying, setIsPlaying] = useState(false);
  const [positionMs, setPositionMs] = useState(0);
  const [durationMs, setDurationMs] = useState(0);
  const [volume, setVolumeState] = useState(DEFAULT_VOLUME);
  const [playMode, setPlayModeState] = useState<PlayMode>("ORDER");
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const setQueueState = useCallback((songs: Song[]) => {
    queueRef.current = songs;
    setQueue(songs);
  }, []);

  const detachHls = useCallback(() => {
    if (hlsRef.current) {
      hlsRef.current.destroy();
      hlsRef.current = null;
    }
  }, []);

  const resetAudioElement = useCallback(() => {
    const audio = audioRef.current;
    if (!audio) return;
    detachHls();
    audio.pause();
    audio.removeAttribute("src");
    audio.load();
  }, [detachHls]);

  /** 元数据就绪后应用挂起的跳转与自动播放（原生源与 HLS 都走这里）。 */
  const startPendingPlayback = useCallback(() => {
    const audio = audioRef.current;
    if (!audio) return;
    const pendingSeek = pendingSeekRef.current;
    if (pendingSeek !== null) {
      pendingSeekRef.current = null;
      const target = pendingSeek / 1000;
      const duration = audio.duration;
      try {
        if (!Number.isFinite(duration) || duration <= 0 || target < duration) {
          audio.currentTime = target;
        }
      } catch {
        // 部分流不支持立即跳转，忽略即可。
      }
    }
    if (pendingAutoPlayRef.current) {
      pendingAutoPlayRef.current = false;
      void audio.play().catch(() => {
        setError("播放被浏览器拦截，请手动点击播放");
      });
    }
  }, []);

  const loadSong = useCallback(
    async (
      song: Song,
      index: number,
      autoPlay: boolean,
      startPositionMs: number,
    ) => {
      const token = ++loadTokenRef.current;
      indexRef.current = index;
      setCurrentIndex(index);
      positionRef.current = startPositionMs;
      setPositionMs(startPositionMs);
      durationRef.current = song.durationMs || 0;
      setDurationMs(song.durationMs || 0);
      pendingSeekRef.current = startPositionMs > 0 ? startPositionMs : null;
      pendingAutoPlayRef.current = autoPlay;
      setIsLoading(true);
      setError(null);

      resetAudioElement();

      let url: string | null = null;
      let failure: string | null = null;
      try {
        url = await resolveSongUrl(song);
      } catch (e) {
        failure = "解析播放地址失败：" + toMessage(e);
      }

      if (token !== loadTokenRef.current) return;

      const audio = audioRef.current;
      if (!url || !audio) {
        setIsLoading(false);
        pendingAutoPlayRef.current = false;
        pendingSeekRef.current = null;
        playingRef.current = false;
        setIsPlaying(false);
        setError(failure ?? "无法解析该歌曲的播放地址");
        return;
      }

      const playable = toPlayableUrl(url);
      if (isHlsUrl(playable) && Hls.isSupported()) {
        const hls = new Hls({ enableWorker: true });
        hls.on(Hls.Events.ERROR, (_event, data) => {
          if (data.fatal) {
            setIsLoading(false);
            setError("流媒体加载失败：" + String(data.details));
          }
        });
        hls.loadSource(playable);
        hls.attachMedia(audio);
        hlsRef.current = hls;
      } else {
        audio.src = playable;
        audio.load();
      }
    },
    [resetAudioElement],
  );

  const playQueue = useCallback(
    (songs: Song[], startIndex = 0, autoPlay = true) => {
      if (!songs.length) {
        setQueueState([]);
        indexRef.current = -1;
        setCurrentIndex(-1);
        return;
      }
      const index = Math.min(Math.max(0, startIndex), songs.length - 1);
      setQueueState(songs);
      void loadSong(songs[index], index, autoPlay, 0);
    },
    [loadSong, setQueueState],
  );

  const playAt = useCallback(
    (index: number) => {
      const songs = queueRef.current;
      if (index < 0 || index >= songs.length) return;
      void loadSong(songs[index], index, true, 0);
    },
    [loadSong],
  );

  const appendToQueue = useCallback(
    (songs: Song[]) => {
      if (!songs.length) return;
      const existing = queueRef.current;
      const merged = [...existing];
      const seen = new Set(existing.map(songKey));
      for (const song of songs) {
        const key = songKey(song);
        if (!seen.has(key)) {
          seen.add(key);
          merged.push(song);
        }
      }
      if (!existing.length) {
        playQueue(merged, 0, true);
        return;
      }
      setQueueState(merged);
    },
    [playQueue, setQueueState],
  );

  const play = useCallback(() => {
    const audio = audioRef.current;
    if (!audio) return;
    if (!audio.src) {
      // 还在解析地址：记住意图，解析完成后自动开始。
      if (queueRef.current[indexRef.current]) pendingAutoPlayRef.current = true;
      return;
    }
    void audio.play().catch((e: unknown) => {
      setError("播放失败：" + toMessage(e));
    });
  }, []);

  const pause = useCallback(() => {
    audioRef.current?.pause();
  }, []);

  const togglePlay = useCallback(() => {
    const audio = audioRef.current;
    if (!audio) return;
    if (audio.paused) play();
    else pause();
  }, [pause, play]);

  const seek = useCallback((positionMs: number) => {
    const clamped = Math.max(0, positionMs);
    positionRef.current = clamped;
    setPositionMs(clamped);
    const audio = audioRef.current;
    if (!audio) return;
    try {
      audio.currentTime = clamped / 1000;
    } catch {
      // 忽略部分流无法跳转的情况。
    }
  }, []);

  const setVolume = useCallback((value: number) => {
    const clamped = Math.min(1, Math.max(0, value));
    volumeRef.current = clamped;
    setVolumeState(clamped);
    if (audioRef.current) audioRef.current.volume = clamped;
  }, []);

  const setPlayMode = useCallback((mode: PlayMode) => {
    modeRef.current = mode;
    setPlayModeState(mode);
  }, []);

  const cyclePlayMode = useCallback(() => {
    const index = PLAY_MODE_ORDER.indexOf(modeRef.current);
    const nextMode = PLAY_MODE_ORDER[(index + 1) % PLAY_MODE_ORDER.length];
    setPlayMode(nextMode);
  }, [setPlayMode]);

  const advance = useCallback(
    (auto: boolean) => {
      const songs = queueRef.current;
      if (!songs.length) return;
      const current = indexRef.current;
      const mode = modeRef.current;

      if (auto && mode === "REPEAT_ONE" && songs[current]) {
        void loadSong(songs[current], current, true, 0);
        return;
      }

      let target = current + 1;
      if (mode === "SHUFFLE" || mode === "HEARTBEAT") {
        if (songs.length === 1) {
          target = 0;
        } else {
          do {
            target = Math.floor(Math.random() * songs.length);
          } while (target === current);
        }
      } else if (target >= songs.length) {
        target = 0;
      }
      void loadSong(songs[target], target, true, 0);
    },
    [loadSong],
  );

  const next = useCallback(() => {
    advance(false);
  }, [advance]);

  const previous = useCallback(() => {
    const songs = queueRef.current;
    if (!songs.length) return;
    if (positionRef.current > 3000) {
      seek(0);
      return;
    }
    const current = indexRef.current;
    const target = current - 1 < 0 ? songs.length - 1 : current - 1;
    void loadSong(songs[target], target, true, 0);
  }, [loadSong, seek]);

  /** 心动模式：向 Rust 索取与当前歌曲相似的曲目，插到队列尾部并播放其中一首。 */
  const playHeartbeat = useCallback(async () => {
    const songs = queueRef.current;
    const seed = songs[indexRef.current];
    if (!seed) {
      advance(true);
      return;
    }
    try {
      const similar = await loadHeartbeatSongs(seed);
      const fresh = similar
        .filter((song) => !isSameSong(song, seed))
        .slice(0, HEARTBEAT_LIMIT);
      if (!fresh.length) {
        advance(true);
        return;
      }
      const pickIndex = Math.floor(Math.random() * fresh.length);
      const pick = fresh[pickIndex];
      const rest = fresh.filter((_, index) => index !== pickIndex);
      const merged = [...songs, pick, ...rest];
      setQueueState(merged);
      void loadSong(pick, songs.length, true, 0);
    } catch {
      advance(true);
    }
  }, [advance, loadSong, setQueueState]);

  const handoff = useCallback(
    (
      songs: Song[],
      startIndex: number,
      startPositionMs: number,
      autoPlay: boolean,
    ) => {
      if (!songs.length) {
        resetAudioElement();
        setQueueState([]);
        indexRef.current = -1;
        setCurrentIndex(-1);
        positionRef.current = 0;
        setPositionMs(0);
        durationRef.current = 0;
        setDurationMs(0);
        playingRef.current = false;
        setIsPlaying(false);
        setIsLoading(false);
        return;
      }
      const index = Math.min(Math.max(0, startIndex), songs.length - 1);
      setQueueState(songs);
      void loadSong(songs[index], index, autoPlay, Math.max(0, startPositionMs));
    },
    [loadSong, resetAudioElement, setQueueState],
  );

  const getSnapshot = useCallback((): LocalPlaybackSnapshot => {
    return {
      isPlaying: playingRef.current,
      positionMs: Math.round(positionRef.current),
      durationMs: Math.round(durationRef.current),
      volume: Math.round(volumeRef.current * 100),
      playMode: modeRef.current,
      currentIndex: indexRef.current,
      currentSong: queueRef.current[indexRef.current] ?? null,
      queue: queueRef.current,
    };
  }, []);

  const clearError = useCallback(() => {
    setError(null);
  }, []);

  const currentSong = useMemo(
    () => queue[currentIndex] ?? null,
    [queue, currentIndex],
  );

  /* ---------------- <audio> 生命周期 ---------------- */
  useEffect(() => {
    const audio = new Audio();
    audio.preload = "auto";
    audio.volume = volumeRef.current;
    audioRef.current = audio;

    const handleTimeUpdate = () => {
      const ms = audio.currentTime * 1000;
      positionRef.current = ms;
      setPositionMs(ms);
    };
    const handleDuration = () => {
      const duration = audio.duration;
      if (Number.isFinite(duration) && duration > 0) {
        durationRef.current = duration * 1000;
        setDurationMs(duration * 1000);
      }
    };
    const handleLoadedMetadata = () => {
      handleDuration();
      startPendingPlayback();
    };
    const handlePlay = () => {
      playingRef.current = true;
      setIsPlaying(true);
    };
    const handlePause = () => {
      playingRef.current = false;
      setIsPlaying(false);
    };
    const handleWaiting = () => {
      setIsLoading(true);
    };
    const handlePlaying = () => {
      setIsLoading(false);
      setError(null);
    };
    const handleCanPlay = () => {
      setIsLoading(false);
      startPendingPlayback();
    };
    const handleEnded = () => {
      if (modeRef.current === "HEARTBEAT") {
        void playHeartbeat();
        return;
      }
      advance(true);
    };
    const handleError = () => {
      if (!audio.currentSrc && !hlsRef.current) return;
      setIsLoading(false);
      const mediaError = audio.error;
      setError(
        mediaError
          ? "音频加载失败（code " + String(mediaError.code) + "）"
          : "音频加载失败",
      );
    };

    audio.addEventListener("timeupdate", handleTimeUpdate);
    audio.addEventListener("loadedmetadata", handleLoadedMetadata);
    audio.addEventListener("durationchange", handleDuration);
    audio.addEventListener("play", handlePlay);
    audio.addEventListener("pause", handlePause);
    audio.addEventListener("waiting", handleWaiting);
    audio.addEventListener("playing", handlePlaying);
    audio.addEventListener("canplay", handleCanPlay);
    audio.addEventListener("ended", handleEnded);
    audio.addEventListener("error", handleError);

    return () => {
      audio.pause();
      audio.removeEventListener("timeupdate", handleTimeUpdate);
      audio.removeEventListener("loadedmetadata", handleLoadedMetadata);
      audio.removeEventListener("durationchange", handleDuration);
      audio.removeEventListener("play", handlePlay);
      audio.removeEventListener("pause", handlePause);
      audio.removeEventListener("waiting", handleWaiting);
      audio.removeEventListener("playing", handlePlaying);
      audio.removeEventListener("canplay", handleCanPlay);
      audio.removeEventListener("ended", handleEnded);
      audio.removeEventListener("error", handleError);
      detachHls();
      audioRef.current = null;
    };
  }, [advance, detachHls, playHeartbeat, startPendingPlayback]);

  /* ---------------- Windows SMTC / 系统媒体控制 ---------------- */
  useEffect(() => {
    if (typeof navigator === "undefined" || !("mediaSession" in navigator)) return;
    const session = navigator.mediaSession;
    // 个别平台不支持全部 action，setActionHandler 会抛异常，这里统一兜底。
    const register = (
      action: MediaSessionAction,
      handler: MediaSessionActionHandler | null,
    ) => {
      try {
        session.setActionHandler(action, handler);
      } catch {
        // 忽略不支持的 action
      }
    };
    register("play", () => play());
    register("pause", () => pause());
    register("previoustrack", () => previous());
    register("nexttrack", () => next());
    register("seekto", (details) => {
      if (typeof details.seekTime === "number") seek(details.seekTime * 1000);
    });
    return () => {
      register("play", null);
      register("pause", null);
      register("previoustrack", null);
      register("nexttrack", null);
      register("seekto", null);
    };
  }, [next, pause, play, previous, seek]);

  useEffect(() => {
    if (typeof navigator === "undefined" || !("mediaSession" in navigator)) return;
    if (!currentSong) {
      navigator.mediaSession.metadata = null;
      return;
    }
    const artwork: MediaImage[] = [];
    if (currentSong.coverUrl) {
      artwork.push({
        src: currentSong.coverUrl,
        sizes: "512x512",
        type: "image/jpeg",
      });
    }
    navigator.mediaSession.metadata = new MediaMetadata({
      title: currentSong.title,
      artist: currentSong.artist,
      album: currentSong.album,
      artwork,
    });
  }, [currentSong]);

  useEffect(() => {
    if (typeof navigator === "undefined" || !("mediaSession" in navigator)) return;
    navigator.mediaSession.playbackState = isPlaying ? "playing" : "paused";
  }, [isPlaying]);

  /* ---------------- 向 Rust 推送本机播放快照 ---------------- */
  useEffect(() => {
    if (!isTauriRuntime()) return;
    void echoConnectUpdateLocalState(getSnapshot()).catch(() => undefined);
  }, [queue, currentIndex, isPlaying, volume, playMode, getSnapshot]);

  useEffect(() => {
    if (!isTauriRuntime() || !isPlaying) return;
    const timer = window.setInterval(() => {
      void echoConnectUpdateLocalState(getSnapshot()).catch(() => undefined);
    }, 1000);
    return () => window.clearInterval(timer);
  }, [isPlaying, getSnapshot]);

  /* ---------------- 响应手机端下发的遥控指令 ---------------- */
  useEffect(() => {
    if (!isTauriRuntime()) return;
    let unlisten: (() => void) | null = null;
    let cancelled = false;

    void listen<EchoConnectCommand>("echo-connect-command", (event) => {
      const command = event.payload;
      if (!command || typeof command.action !== "string") return;
      switch (command.action) {
        case "toggle_play":
          togglePlay();
          break;
        case "play":
          play();
          break;
        case "pause":
          pause();
          break;
        case "next":
          next();
          break;
        case "previous":
          previous();
          break;
        case "seek":
          seek(command.positionMs ?? 0);
          break;
        case "set_volume": {
          const raw = command.volume ?? 0;
          setVolume(raw > 1 ? raw / 100 : raw);
          break;
        }
        case "handoff":
          handoff(
            command.queue ?? [],
            command.startIndex ?? 0,
            command.positionMs ?? 0,
            command.autoPlay ?? true,
          );
          break;
        default:
          break;
      }
    })
      .then((fn) => {
        if (cancelled) fn();
        else unlisten = fn;
      })
      .catch(() => undefined);

    return () => {
      cancelled = true;
      if (unlisten) unlisten();
    };
  }, [handoff, next, pause, play, previous, seek, setVolume, togglePlay]);

  return {
    queue,
    currentIndex,
    currentSong,
    isPlaying,
    positionMs,
    durationMs,
    volume,
    playMode,
    isLoading,
    error,
    playQueue,
    playAt,
    appendToQueue,
    togglePlay,
    play,
    pause,
    next,
    previous,
    seek,
    setVolume,
    cyclePlayMode,
    setPlayMode,
    handoff,
    getSnapshot,
    clearError,
  };
}
