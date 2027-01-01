export interface ArtistRef {
  id: string;
  name: string;
}

export interface Song {
  id: string;
  title: string;
  artist: string;
  album: string;
  coverUrl: string;
  durationMs: number;
  source: string;
  audioUrl?: string | null;
  artists?: ArtistRef[];
  albumId?: string;
  mvId?: string;
}

export interface LyricWord {
  startMs: number;
  durationMs: number;
  text: string;
}

export interface LyricLine {
  timeMs: number;
  text: string;
  translation?: string | null;
  romaji?: string | null;
  words?: LyricWord[];
}

export interface OnlinePlaylist {
  id: string;
  name: string;
  coverUrl: string;
  playCount: number;
  trackCount: number;
  description: string;
  updateFrequency: string;
  specialType: number;
}

export interface HomeFeed {
  dailyPicks: Song[];
  featuredPlaylists: OnlinePlaylist[];
  quickListenSongs: Song[];
  openRadioStations: Song[];
}

export interface PlaylistDetailPayload {
  playlist: OnlinePlaylist;
  songs: Song[];
}

export type SearchCategory =
  | "ALL"
  | "NETEASE"
  | "QQ"
  | "KUGOU"
  | "KUWO"
  | "INSTRUMENTAL"
  | "RADIO";

export type MusicPlatform =
  | "NETEASE"
  | "QQ"
  | "KUWO"
  | "KUGOU"
  | "KUGOU_CONCEPT"
  | "QISHUI";

export interface PlatformAccount {
  platform: MusicPlatform;
  accountId: string;
  nickname: string;
  avatarUrl: string;
  cookie: string;
  updatedAtMs: number;
  statusNote: string;
}

export interface NetEaseQrStatus {
  code: number;
  message: string;
  cookie: string;
  nickname: string;
  avatarUrl: string;
}

export type PlaybackSourcePriority =
  | "OFFICIAL_FIRST"
  | "CUSTOM_FIRST"
  | "OFFICIAL_ONLY";

export interface DesktopSettings {
  playbackSourcePriority: PlaybackSourcePriority;
  localFolders: string[];
  favorites: Song[];
}

export interface EchoConnectPeer {
  deviceId: string;
  deviceName: string;
  deviceType: string;
  host: string;
  httpPort: number;
  isPlaying: boolean;
  nowPlayingTitle: string;
  nowPlayingArtist: string;
  lastSeenMs: number;
  isManual: boolean;
  baseUrl: string;
}

export interface EchoConnectStatus {
  proto: string;
  deviceId: string;
  deviceName: string;
  deviceType: string;
  httpPort: number;
  isPlaying: boolean;
  positionMs: number;
  durationMs: number;
  volume: number;
  playMode: string;
  currentIndex: number;
  currentSong: Song | null;
  queue: Song[];
}

export interface EchoConnectCommand {
  proto: string;
  action: string;
  positionMs?: number | null;
  volume?: number | null;
  queue?: Song[];
  startIndex?: number;
  autoPlay?: boolean;
}

export interface EchoConnectUiState {
  enabled: boolean;
  localDeviceName: string;
  localIpAddress: string;
  localHttpPort: number;
  peers: EchoConnectPeer[];
  activePeerId: string | null;
  activePeerStatus: EchoConnectStatus | null;
  isBusy: boolean;
  statusMessage: string | null;
}

export interface LocalPlaybackSnapshot {
  isPlaying: boolean;
  positionMs: number;
  durationMs: number;
  volume: number;
  playMode: string;
  currentIndex: number;
  currentSong: Song | null;
  queue: Song[];
}

/* ------------------------------------------------------------------ */
/* UI 侧类型（仅前端使用，不参与 Tauri IPC）                              */
/* ------------------------------------------------------------------ */

export type ViewId = "home" | "search" | "local" | "settings" | "playlist" | "favorites";

export type RightTab = "now" | "lyrics" | "queue";

export type PlayMode = "ORDER" | "REPEAT_ONE" | "SHUFFLE" | "HEARTBEAT";

export type LyricMode = "NONE" | "TRANSLATION" | "ROMAJI";

export interface NavEntry {
  view: ViewId;
  playlist: OnlinePlaylist | null;
}

export const PLAY_MODE_ORDER: PlayMode[] = ["ORDER", "REPEAT_ONE", "SHUFFLE", "HEARTBEAT"];

export const PLAY_MODE_LABELS: Record<PlayMode, string> = {
  ORDER: "顺序播放",
  REPEAT_ONE: "单曲循环",
  SHUFFLE: "随机播放",
  HEARTBEAT: "心动模式",
};

export const PLATFORM_LABELS: Record<MusicPlatform, string> = {
  NETEASE: "网易云音乐",
  QQ: "QQ 音乐",
  KUWO: "酷我音乐",
  KUGOU: "酷狗音乐",
  KUGOU_CONCEPT: "酷狗音乐概念版",
  QISHUI: "汽水音乐",
};

export const PLATFORM_ORDER: MusicPlatform[] = [
  "NETEASE",
  "QQ",
  "KUWO",
  "KUGOU",
  "KUGOU_CONCEPT",
  "QISHUI",
];

export interface SearchCategoryMeta {
  id: SearchCategory;
  label: string;
  color: string;
  platform: MusicPlatform | null;
}

export const SEARCH_CATEGORIES: SearchCategoryMeta[] = [
  { id: "ALL", label: "综合", color: "#A99BFF", platform: null },
  { id: "NETEASE", label: "网易云", color: "#E5484D", platform: "NETEASE" },
  { id: "KUGOU", label: "酷狗", color: "#3AA0FF", platform: "KUGOU" },
  { id: "KUWO", label: "酷我", color: "#FF9F1C", platform: "KUWO" },
  { id: "QQ", label: "QQ音乐", color: "#31C27C", platform: "QQ" },
  { id: "INSTRUMENTAL", label: "纯音乐", color: "#5EC8F2", platform: null },
  { id: "RADIO", label: "音乐电台", color: "#F5C451", platform: null },
];

/* ------------------------------------------------------------------ */
/* 纯函数小工具                                                         */
/* ------------------------------------------------------------------ */

export function songKey(song: Song): string {
  return song.source + "::" + song.id;
}

export function isSameSong(
  a: Song | null | undefined,
  b: Song | null | undefined,
): boolean {
  if (!a || !b) return false;
  return a.id === b.id && a.source === b.source;
}

export function findAccount(
  accounts: Record<string, PlatformAccount>,
  platform: MusicPlatform,
): PlatformAccount | null {
  const direct = accounts[platform];
  if (direct) return direct;
  for (const account of Object.values(accounts)) {
    if (account.platform === platform) return account;
  }
  return null;
}
