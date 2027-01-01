import { convertFileSrc, invoke } from "@tauri-apps/api/core";
import { isSameSong } from "./types";
import type {
  DesktopSettings,
  EchoConnectStatus,
  EchoConnectUiState,
  HomeFeed,
  LocalPlaybackSnapshot,
  LyricLine,
  MusicPlatform,
  NetEaseQrStatus,
  OnlinePlaylist,
  PlatformAccount,
  PlaylistDetailPayload,
  PlaybackSourcePriority,
  SearchCategory,
  Song,
} from "./types";

/* ------------------------------------------------------------------ */
/* 运行环境检测 + URL 工具                                              */
/* ------------------------------------------------------------------ */

export function isTauriRuntime(): boolean {
  if (typeof window === "undefined") return false;
  return "__TAURI_INTERNALS__" in (window as unknown as Record<string, unknown>);
}

export function toMessage(error: unknown): string {
  if (error instanceof Error) return error.message;
  if (typeof error === "string") return error;
  return String(error);
}

/** 把 Rust 返回的地址转换成 <audio> 可播放的地址（本地磁盘路径走 asset 协议）。 */
export function toPlayableUrl(raw: string): string {
  const trimmed = raw.trim();
  if (!trimmed) return trimmed;
  if (/^(https?:|blob:|data:|asset:|tauri:)/i.test(trimmed)) return trimmed;
  const withoutScheme = trimmed.startsWith("file://")
    ? trimmed.slice("file://".length)
    : trimmed;
  return isTauriRuntime() ? convertFileSrc(withoutScheme) : withoutScheme;
}

export function isHlsUrl(url: string): boolean {
  return /\.m3u8(\?|$)/i.test(url) || url.includes("m3u8");
}

/* ------------------------------------------------------------------ */
/* 浏览器预览用假数据（仅在非 Tauri 环境下生效，保证 UI 不崩溃）           */
/* ------------------------------------------------------------------ */

function previewSong(
  id: string,
  title: string,
  artist: string,
  album: string,
  durationMs: number,
  source = "NETEASE",
): Song {
  return {
    id,
    title,
    artist,
    album,
    coverUrl: "",
    durationMs,
    source,
    audioUrl: null,
  };
}

const PREVIEW_SONGS: Song[] = [
  previewSong("p-1", "空蝉", "Utsusemi", "余响 Vol.1", 214000),
  previewSong("p-2", "夏夜的风铃", "星野", "风铃物语", 189000),
  previewSong("p-3", "月下独白", "白鹭", "夜航船", 242000),
  previewSong("p-4", "潮汐信号", "Nagi", "信号", 205000),
  previewSong("p-5", "雨后便利店", "七里香", "城市切片", 227000),
  previewSong("p-6", "远行", "北岛", "海岸线", 251000),
  previewSong("p-7", "纸飞机", "苏打", "午后", 176000),
  previewSong("p-8", "萤火", "林深", "萤火之森", 233000),
];

const PREVIEW_PLAYLISTS: OnlinePlaylist[] = [
  {
    id: "pl-1",
    name: "每日甄选",
    coverUrl: "",
    playCount: 1280000,
    trackCount: 30,
    description: "每天为你更新的精选好歌",
    updateFrequency: "每日更新",
    specialType: 0,
  },
  {
    id: "pl-2",
    name: "深夜代码电台",
    coverUrl: "",
    playCount: 864000,
    trackCount: 42,
    description: "写代码时的专注伴侣",
    updateFrequency: "每周更新",
    specialType: 0,
  },
  {
    id: "pl-3",
    name: "城市漫游指南",
    coverUrl: "",
    playCount: 512000,
    trackCount: 28,
    description: "戴上耳机，去城市里走走",
    updateFrequency: "每周更新",
    specialType: 0,
  },
  {
    id: "pl-4",
    name: "纯音乐 · 专注",
    coverUrl: "",
    playCount: 334000,
    trackCount: 60,
    description: "无人声，沉浸式工作",
    updateFrequency: "每月更新",
    specialType: 0,
  },
  {
    id: "pl-5",
    name: "华语独立精选",
    coverUrl: "",
    playCount: 219000,
    trackCount: 36,
    description: "独立音乐人的声音",
    updateFrequency: "每周更新",
    specialType: 0,
  },
  {
    id: "pl-6",
    name: "空蝉余响 · 官方精选",
    coverUrl: "",
    playCount: 98000,
    trackCount: 24,
    description: "空蝉余响团队人工挑选",
    updateFrequency: "每日更新",
    specialType: 5,
  },
];

function withWords(line: LyricLine, stepMs: number): LyricLine {
  const chars = Array.from(line.text);
  return {
    ...line,
    words: chars.map((ch, index) => ({
      startMs: line.timeMs + index * stepMs,
      durationMs: stepMs,
      text: ch,
    })),
  };
}

const PREVIEW_LYRICS: LyricLine[] = [
  {
    timeMs: 0,
    text: "空蝉余响 · 浏览器预览",
    translation: "Utsusemi Echo · browser preview",
    romaji: "Utsusemi yo hibiki",
  },
  withWords(
    {
      timeMs: 4000,
      text: "夏日的蝉鸣渐渐远去",
      translation: "The cicadas of summer slowly fade away",
      romaji: "Natsu no semi no koe ga toozakaru",
    },
    320,
  ),
  withWords(
    {
      timeMs: 9000,
      text: "余响还在风里回荡",
      translation: "The echo still lingers in the wind",
      romaji: "Yo hibiki wa kaze ni nokoru",
    },
    300,
  ),
  withWords(
    {
      timeMs: 14000,
      text: "我们把夏天折成纸飞机",
      translation: "We fold the summer into a paper plane",
      romaji: "Bokura wa natsu wo kamihikouki ni",
    },
    280,
  ),
  {
    timeMs: 19000,
    text: "轻轻放飞",
    translation: "and let it fly",
    romaji: "sotto tobasu",
  },
];

const PREVIEW_ECHO: EchoConnectUiState = {
  enabled: false,
  localDeviceName: "浏览器预览设备",
  localIpAddress: "127.0.0.1",
  localHttpPort: 38922,
  peers: [],
  activePeerId: null,
  activePeerStatus: null,
  isBusy: false,
  statusMessage: "浏览器预览模式：局域网互联不可用",
};

let previewFavorites: Song[] = [PREVIEW_SONGS[0]];
let previewPriority: PlaybackSourcePriority = "OFFICIAL_FIRST";

function previewHomeFeed(): HomeFeed {
  return {
    dailyPicks: PREVIEW_SONGS.slice(0, 6),
    featuredPlaylists: PREVIEW_PLAYLISTS,
    quickListenSongs: PREVIEW_SONGS.slice(2, 8),
    openRadioStations: [
      previewSong("r-1", "空蝉余响 · 24H 音乐电台", "空蝉余响", "直播电台", 0, "RADIO"),
      previewSong("r-2", "深夜代码电台", "空蝉余响", "直播电台", 0, "RADIO"),
      previewSong("r-3", "城市漫游电台", "空蝉余响", "直播电台", 0, "RADIO"),
      previewSong("r-4", "纯音乐专注电台", "空蝉余响", "直播电台", 0, "RADIO"),
    ],
  };
}

function previewStatus(): EchoConnectStatus {
  return {
    proto: "utsusemi-echo/1",
    deviceId: "preview-peer",
    deviceName: "预览设备",
    deviceType: "phone",
    httpPort: 38922,
    isPlaying: false,
    positionMs: 0,
    durationMs: 0,
    volume: 80,
    playMode: "ORDER",
    currentIndex: -1,
    currentSong: null,
    queue: [],
  };
}

/* ------------------------------------------------------------------ */
/* 内容与搜索                                                          */
/* ------------------------------------------------------------------ */

export async function loadHomeFeed(): Promise<HomeFeed> {
  if (!isTauriRuntime()) return previewHomeFeed();
  return await invoke<HomeFeed>("load_home_feed");
}

export async function searchSongs(
  query: string,
  category: SearchCategory,
): Promise<Song[]> {
  if (!isTauriRuntime()) {
    const q = query.trim().toLowerCase();
    if (!q) return PREVIEW_SONGS;
    return PREVIEW_SONGS.filter(
      (song) =>
        song.title.toLowerCase().includes(q) ||
        song.artist.toLowerCase().includes(q) ||
        song.album.toLowerCase().includes(q),
    );
  }
  return await invoke<Song[]>("search_songs", { query, category });
}

export async function loadPlaylistDetail(
  playlistId: string,
): Promise<PlaylistDetailPayload> {
  if (!isTauriRuntime()) {
    const playlist =
      PREVIEW_PLAYLISTS.find((item) => item.id === playlistId) ??
      PREVIEW_PLAYLISTS[0];
    return { playlist, songs: PREVIEW_SONGS };
  }
  return await invoke<PlaylistDetailPayload>("load_playlist_detail", { playlistId });
}

export async function resolveAudioUrl(song: Song): Promise<string | null> {
  if (!isTauriRuntime()) return null;
  return await invoke<string | null>("resolve_audio_url", { song });
}

export async function fetchLyrics(song: Song): Promise<LyricLine[]> {
  if (!isTauriRuntime()) return PREVIEW_LYRICS;
  return await invoke<LyricLine[]>("fetch_lyrics", { song });
}

export async function loadHeartbeatSongs(seedSong: Song): Promise<Song[]> {
  if (!isTauriRuntime()) {
    return PREVIEW_SONGS.filter((song) => !isSameSong(song, seedSong));
  }
  return await invoke<Song[]>("load_heartbeat_songs", { seedSong });
}

/* ------------------------------------------------------------------ */
/* 平台账号                                                            */
/* ------------------------------------------------------------------ */

export async function getPlatformAccounts(): Promise<
  Record<string, PlatformAccount>
> {
  if (!isTauriRuntime()) return {};
  return await invoke<Record<string, PlatformAccount>>("get_platform_accounts");
}

export async function createNetEaseQrKey(): Promise<string> {
  if (!isTauriRuntime()) return "preview-unikey";
  return await invoke<string>("create_netease_qr_key");
}

export async function pollNetEaseQrStatus(
  unikey: string,
): Promise<NetEaseQrStatus> {
  if (!isTauriRuntime()) {
    return {
      code: 801,
      message: "等待扫码（浏览器预览模式）",
      cookie: "",
      nickname: "",
      avatarUrl: "",
    };
  }
  return await invoke<NetEaseQrStatus>("poll_netease_qr_status", { unikey });
}

export async function loginPlatformCookie(
  platform: MusicPlatform,
  rawCookie: string,
  customNickname: string,
): Promise<PlatformAccount> {
  if (!isTauriRuntime()) {
    return {
      platform,
      accountId: "preview",
      nickname: customNickname || "预览账号",
      avatarUrl: "",
      cookie: "",
      updatedAtMs: Date.now(),
      statusNote: "浏览器预览模式",
    };
  }
  return await invoke<PlatformAccount>("login_platform_cookie", {
    platform,
    rawCookie,
    customNickname,
  });
}

export async function logoutPlatform(platform: MusicPlatform): Promise<void> {
  if (!isTauriRuntime()) return;
  await invoke<void>("logout_platform", { platform });
}

export async function loadNetEaseUserPlaylists(): Promise<OnlinePlaylist[]> {
  if (!isTauriRuntime()) return PREVIEW_PLAYLISTS.slice(0, 4);
  return await invoke<OnlinePlaylist[]>("load_netease_user_playlists");
}

/* ------------------------------------------------------------------ */
/* 本地音乐与设置                                                      */
/* ------------------------------------------------------------------ */

export async function scanLocalFolder(folderPath: string): Promise<Song[]> {
  if (!isTauriRuntime()) return [];
  return await invoke<Song[]>("scan_local_folder", { folderPath });
}

export async function getSettings(): Promise<DesktopSettings> {
  if (!isTauriRuntime()) {
    return {
      playbackSourcePriority: previewPriority,
      localFolders: [],
      favorites: previewFavorites,
    };
  }
  return await invoke<DesktopSettings>("get_settings");
}

export async function setPlaybackPriority(
  priority: PlaybackSourcePriority,
): Promise<void> {
  if (!isTauriRuntime()) {
    previewPriority = priority;
    return;
  }
  await invoke<void>("set_playback_priority", { priority });
}

export async function toggleFavorite(song: Song): Promise<Song[]> {
  if (!isTauriRuntime()) {
    const exists = previewFavorites.some((item) => isSameSong(item, song));
    previewFavorites = exists
      ? previewFavorites.filter((item) => !isSameSong(item, song))
      : [...previewFavorites, song];
    return previewFavorites;
  }
  return await invoke<Song[]>("toggle_favorite", { song });
}

/* ------------------------------------------------------------------ */
/* 空蝉余响 · 局域网互联（Echo Connect）                                */
/* ------------------------------------------------------------------ */

export async function echoConnectGetState(): Promise<EchoConnectUiState> {
  if (!isTauriRuntime()) return PREVIEW_ECHO;
  return await invoke<EchoConnectUiState>("echo_connect_get_state");
}

export async function echoConnectSetEnabled(
  enabled: boolean,
): Promise<EchoConnectUiState> {
  if (!isTauriRuntime()) return { ...PREVIEW_ECHO, enabled };
  return await invoke<EchoConnectUiState>("echo_connect_set_enabled", { enabled });
}

export async function echoConnectRefresh(): Promise<EchoConnectUiState> {
  if (!isTauriRuntime()) return PREVIEW_ECHO;
  return await invoke<EchoConnectUiState>("echo_connect_refresh");
}

export async function echoConnectManualPeer(
  address: string,
): Promise<EchoConnectUiState> {
  if (!isTauriRuntime()) return PREVIEW_ECHO;
  return await invoke<EchoConnectUiState>("echo_connect_manual_peer", { address });
}

export async function echoConnectSelectPeer(
  peerId: string,
): Promise<EchoConnectUiState> {
  if (!isTauriRuntime()) return PREVIEW_ECHO;
  return await invoke<EchoConnectUiState>("echo_connect_select_peer", { peerId });
}

export async function echoConnectTransferToPeer(
  peerId: string,
  snapshot: LocalPlaybackSnapshot,
): Promise<EchoConnectUiState> {
  if (!isTauriRuntime()) return PREVIEW_ECHO;
  return await invoke<EchoConnectUiState>("echo_connect_transfer_to_peer", {
    peerId,
    snapshot,
  });
}

export async function echoConnectPullFromPeer(
  peerId: string,
): Promise<EchoConnectStatus> {
  if (!isTauriRuntime()) return previewStatus();
  return await invoke<EchoConnectStatus>("echo_connect_pull_from_peer", { peerId });
}

export async function echoConnectSendCommand(
  peerId: string,
  action: string,
  positionMs: number | null = null,
  volume: number | null = null,
): Promise<EchoConnectStatus> {
  if (!isTauriRuntime()) return previewStatus();
  try {
    return await invoke<EchoConnectStatus>("echo_connect_send_command", {
      peerId,
      action,
      positionMs,
      volume,
    });
  } catch (error) {
    // 兼容把可选参数声明成缺省参数的实现：退回只传必填字段，仍失败则抛出原始错误。
    try {
      return await invoke<EchoConnectStatus>("echo_connect_send_command", {
        peerId,
        action,
      });
    } catch {
      throw error;
    }
  }
}

export async function echoConnectUpdateLocalState(
  snapshot: LocalPlaybackSnapshot,
): Promise<void> {
  if (!isTauriRuntime()) return;
  await invoke<void>("echo_connect_update_local_state", { snapshot });
}
