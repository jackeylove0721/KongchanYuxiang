import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { listen } from "@tauri-apps/api/event";
import { open } from "@tauri-apps/plugin-dialog";
import EchoConnectPopover from "./components/EchoConnectPopover";
import MainView from "./components/MainView";
import PlayerBar from "./components/PlayerBar";
import RightPanel from "./components/RightPanel";
import Sidebar from "./components/Sidebar";
import TitleBar from "./components/TitleBar";
import { isFavoriteSong } from "./components/shared";
import { useAudioPlayer } from "./hooks/useAudioPlayer";
import {
  echoConnectGetState,
  echoConnectManualPeer,
  echoConnectPullFromPeer,
  echoConnectRefresh,
  echoConnectSelectPeer,
  echoConnectSendCommand,
  echoConnectSetEnabled,
  echoConnectTransferToPeer,
  fetchLyrics,
  getPlatformAccounts,
  getSettings,
  isTauriRuntime,
  loadHeartbeatSongs,
  loadHomeFeed,
  loadNetEaseUserPlaylists,
  loadPlaylistDetail,
  scanLocalFolder,
  searchSongs,
  setPlaybackPriority,
  toMessage,
  toggleFavorite,
} from "./api";
import {
  PLATFORM_ORDER,
  SEARCH_CATEGORIES,
  findAccount,
  isSameSong,
  songKey,
} from "./types";
import type {
  DesktopSettings,
  EchoConnectUiState,
  HomeFeed,
  LyricLine,
  NavEntry,
  OnlinePlaylist,
  PlatformAccount,
  PlaybackSourcePriority,
  RightTab,
  SearchCategory,
  Song,
  ViewId,
} from "./types";

interface NavState {
  stack: NavEntry[];
  index: number;
}

const HOME_ENTRY: NavEntry = { view: "home", playlist: null };

export default function App() {
  const player = useAudioPlayer();
  const { currentSong, isPlaying } = player;

  const [nav, setNav] = useState<NavState>({
    stack: [HOME_ENTRY],
    index: 0,
  });
  const entry = nav.stack[nav.index] ?? HOME_ENTRY;

  const [homeFeed, setHomeFeed] = useState<HomeFeed | null>(null);
  const [homeLoading, setHomeLoading] = useState(true);

  const [searchQuery, setSearchQuery] = useState("");
  const [searchCategory, setSearchCategory] = useState<SearchCategory>("ALL");
  const [searchResults, setSearchResults] = useState<Song[]>([]);
  const [searchLoading, setSearchLoading] = useState(false);
  const [searchNonce, setSearchNonce] = useState(0);

  const [playlist, setPlaylist] = useState<OnlinePlaylist | null>(null);
  const [playlistSongs, setPlaylistSongs] = useState<Song[]>([]);
  const [playlistLoading, setPlaylistLoading] = useState(false);

  const [settings, setSettings] = useState<DesktopSettings | null>(null);
  const [favorites, setFavorites] = useState<Song[]>([]);
  const [accounts, setAccounts] = useState<Record<string, PlatformAccount>>({});
  const [userPlaylists, setUserPlaylists] = useState<OnlinePlaylist[]>([]);
  const [userPlaylistsLoading, setUserPlaylistsLoading] = useState(false);

  const [localFolders, setLocalFolders] = useState<string[]>([]);
  const [localSongs, setLocalSongs] = useState<Song[]>([]);
  const [localLoading, setLocalLoading] = useState(false);

  const [lyrics, setLyrics] = useState<LyricLine[]>([]);
  const [lyricsLoading, setLyricsLoading] = useState(false);

  const [echoState, setEchoState] = useState<EchoConnectUiState | null>(null);
  const [echoOpen, setEchoOpen] = useState(false);
  const [echoBusy, setEchoBusy] = useState(false);

  const [rightOpen, setRightOpen] = useState(() =>
    typeof window !== "undefined" ? window.innerWidth >= 1180 : true,
  );
  const [rightTab, setRightTab] = useState<RightTab>("now");

  const [toast, setToast] = useState<string | null>(null);
  const toastTimerRef = useRef<number | null>(null);

  const notify = useCallback((message: string) => {
    setToast(message);
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
    }
    toastTimerRef.current = window.setTimeout(() => {
      setToast(null);
      toastTimerRef.current = null;
    }, 3200);
  }, []);

  useEffect(() => {
    return () => {
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current);
      }
    };
  }, []);

  /* ---------------- 导航 ---------------- */
  const navigate = useCallback((next: NavEntry) => {
    setNav((prev) => {
      const current = prev.stack[prev.index];
      if (
        current &&
        current.view === next.view &&
        (current.playlist?.id ?? null) === (next.playlist?.id ?? null)
      ) {
        return prev;
      }
      const stack = prev.stack.slice(0, prev.index + 1);
      stack.push(next);
      return { stack, index: stack.length - 1 };
    });
  }, []);

  const openView = useCallback(
    (view: ViewId) => navigate({ view, playlist: null }),
    [navigate],
  );

  const openPlaylist = useCallback(
    (target: OnlinePlaylist) => navigate({ view: "playlist", playlist: target }),
    [navigate],
  );

  const goBack = useCallback(() => {
    setNav((prev) => ({ ...prev, index: Math.max(0, prev.index - 1) }));
  }, []);

  const goForward = useCallback(() => {
    setNav((prev) => ({
      ...prev,
      index: Math.min(prev.stack.length - 1, prev.index + 1),
    }));
  }, []);

  /* ---------------- 数据加载 ---------------- */
  const loadAccounts = useCallback(async () => {
    try {
      setAccounts(await getPlatformAccounts());
    } catch (error) {
      notify("读取账号信息失败：" + toMessage(error));
    }
  }, [notify]);

  const loadSettings = useCallback(async (): Promise<DesktopSettings | null> => {
    try {
      const next = await getSettings();
      setSettings(next);
      setFavorites(next.favorites);
      return next;
    } catch (error) {
      notify("读取设置失败：" + toMessage(error));
      return null;
    }
  }, [notify]);

  const scanFolders = useCallback(async (folders: string[]) => {
    if (!folders.length) {
      setLocalSongs([]);
      return;
    }
    setLocalLoading(true);
    try {
      const lists = await Promise.all(
        folders.map((folder) =>
          scanLocalFolder(folder).catch(() => [] as Song[]),
        ),
      );
      const merged = new Map<string, Song>();
      for (const list of lists) {
        for (const song of list) merged.set(songKey(song), song);
      }
      setLocalSongs(Array.from(merged.values()));
    } finally {
      setLocalLoading(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    const boot = async () => {
      setHomeLoading(true);
      void loadAccounts();
      const [feed, next] = await Promise.all([
        loadHomeFeed().catch((error: unknown) => {
          notify("加载主页失败：" + toMessage(error));
          return null;
        }),
        loadSettings(),
      ]);
      if (cancelled) return;
      setHomeFeed(feed);
      setHomeLoading(false);
      if (next) {
        setLocalFolders(next.localFolders);
        void scanFolders(next.localFolders);
      }
    };
    void boot();
    return () => {
      cancelled = true;
    };
  }, [loadAccounts, loadSettings, notify, scanFolders]);

  const neteaseAccount = useMemo(
    () => findAccount(accounts, "NETEASE"),
    [accounts],
  );

  const primaryAccount = useMemo(() => {
    for (const platform of PLATFORM_ORDER) {
      const account = findAccount(accounts, platform);
      if (account) return account;
    }
    return null;
  }, [accounts]);

  useEffect(() => {
    if (!neteaseAccount) {
      setUserPlaylists([]);
      setUserPlaylistsLoading(false);
      return;
    }
    let cancelled = false;
    setUserPlaylistsLoading(true);
    void loadNetEaseUserPlaylists()
      .then((list) => {
        if (!cancelled) setUserPlaylists(list);
      })
      .catch(() => {
        if (!cancelled) setUserPlaylists([]);
      })
      .finally(() => {
        if (!cancelled) setUserPlaylistsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [neteaseAccount]);

  /* 搜索：输入 / 切分类 / 回车都会触发（带防抖） */
  useEffect(() => {
    const meta = SEARCH_CATEGORIES.find((item) => item.id === searchCategory);
    if (meta?.platform && !findAccount(accounts, meta.platform)) {
      setSearchCategory("ALL");
    }
  }, [accounts, searchCategory]);

  useEffect(() => {
    if (entry.view !== "search") return;
    const query = searchQuery.trim();
    if (!query) {
      setSearchResults([]);
      setSearchLoading(false);
      return;
    }
    let cancelled = false;
    setSearchLoading(true);
    const timer = window.setTimeout(() => {
      void searchSongs(query, searchCategory)
        .then((songs) => {
          if (!cancelled) setSearchResults(songs);
        })
        .catch((error: unknown) => {
          if (!cancelled) {
            setSearchResults([]);
            notify("搜索失败：" + toMessage(error));
          }
        })
        .finally(() => {
          if (!cancelled) setSearchLoading(false);
        });
    }, 320);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [entry.view, notify, searchCategory, searchNonce, searchQuery]);

  /* 歌单详情 */
  useEffect(() => {
    if (entry.view !== "playlist" || !entry.playlist) return;
    const target = entry.playlist;
    let cancelled = false;
    setPlaylist(target);
    setPlaylistLoading(true);
    void loadPlaylistDetail(target.id)
      .then((payload) => {
        if (cancelled) return;
        setPlaylist(payload.playlist);
        setPlaylistSongs(payload.songs);
      })
      .catch((error: unknown) => {
        if (cancelled) return;
        setPlaylistSongs([]);
        notify("加载歌单失败：" + toMessage(error));
      })
      .finally(() => {
        if (!cancelled) setPlaylistLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [entry, notify]);

  /* 歌词 */
  useEffect(() => {
    if (!currentSong) {
      setLyrics([]);
      setLyricsLoading(false);
      return;
    }
    let cancelled = false;
    setLyricsLoading(true);
    void fetchLyrics(currentSong)
      .then((lines) => {
        if (!cancelled) setLyrics(lines);
      })
      .catch(() => {
        if (!cancelled) setLyrics([]);
      })
      .finally(() => {
        if (!cancelled) setLyricsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [currentSong]);

  /* ---------------- 局域网互联 ---------------- */
  useEffect(() => {
    let cancelled = false;
    void echoConnectGetState()
      .then((state) => {
        if (!cancelled) setEchoState(state);
      })
      .catch(() => undefined);

    if (!isTauriRuntime()) {
      return () => {
        cancelled = true;
      };
    }

    let unlisten: (() => void) | null = null;
    void listen<EchoConnectUiState>("echo-connect-state", (event) => {
      setEchoState(event.payload);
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
  }, []);

  const runEchoState = useCallback(
    async (action: () => Promise<EchoConnectUiState>, success?: string) => {
      setEchoBusy(true);
      try {
        const next = await action();
        setEchoState(next);
        if (success) notify(success);
      } catch (error) {
        notify("操作失败：" + toMessage(error));
      } finally {
        setEchoBusy(false);
      }
    },
    [notify],
  );

  const handleToggleEchoEnabled = useCallback(
    (enabled: boolean) => {
      void runEchoState(
        () => echoConnectSetEnabled(enabled),
        enabled ? "局域网互联已开启" : "局域网互联已关闭",
      );
    },
    [runEchoState],
  );

  const handleRefreshEcho = useCallback(() => {
    void runEchoState(() => echoConnectRefresh());
  }, [runEchoState]);

  const handleManualPeer = useCallback(
    (address: string) => {
      void runEchoState(
        () => echoConnectManualPeer(address),
        "已添加设备 " + address,
      );
    },
    [runEchoState],
  );

  const handleSelectPeer = useCallback(
    (peerId: string) => {
      void runEchoState(() => echoConnectSelectPeer(peerId));
    },
    [runEchoState],
  );

  const handleTransfer = useCallback(
    async (peerId: string) => {
      setEchoBusy(true);
      try {
        const next = await echoConnectTransferToPeer(
          peerId,
          player.getSnapshot(),
        );
        setEchoState(next);
        player.pause();
        notify("已切换到该设备播放");
      } catch (error) {
        notify("切换设备失败：" + toMessage(error));
      } finally {
        setEchoBusy(false);
      }
    },
    [notify, player],
  );

  const handlePull = useCallback(
    async (peerId: string) => {
      setEchoBusy(true);
      try {
        const status = await echoConnectPullFromPeer(peerId);
        player.handoff(
          status.queue ?? [],
          status.currentIndex,
          status.positionMs,
          status.isPlaying,
        );
        notify("已拉回电脑播放");
      } catch (error) {
        notify("拉回失败：" + toMessage(error));
      } finally {
        setEchoBusy(false);
      }
    },
    [notify, player],
  );

  const handleSendCommand = useCallback(
    async (
      peerId: string,
      action: string,
      positionMs: number | null = null,
      volume: number | null = null,
    ) => {
      try {
        const status = await echoConnectSendCommand(
          peerId,
          action,
          positionMs,
          volume,
        );
        setEchoState((prev) =>
          prev ? { ...prev, activePeerStatus: status } : prev,
        );
      } catch (error) {
        notify("遥控失败：" + toMessage(error));
      }
    },
    [notify],
  );

  /* ---------------- 播放与收藏 ---------------- */
  const handlePlaySongs = useCallback(
    (songs: Song[], startIndex: number) => {
      if (!songs.length) {
        notify("这里没有可播放的歌曲");
        return;
      }
      player.playQueue(songs, startIndex, true);
    },
    [notify, player],
  );

  const handleHeartbeat = useCallback(
    async (seed?: Song) => {
      const base = seed ?? player.currentSong ?? homeFeed?.dailyPicks[0];
      if (!base) {
        notify("先选一首歌曲作为心动模式的种子");
        return;
      }
      player.setPlayMode("HEARTBEAT");
      try {
        const similar = await loadHeartbeatSongs(base);
        const merged = [
          base,
          ...similar.filter((song) => !isSameSong(song, base)),
        ];
        player.playQueue(merged, 0, true);
        notify("心动模式已开启");
      } catch (error) {
        notify("心动模式加载失败：" + toMessage(error));
      }
    },
    [homeFeed, notify, player],
  );

  const handleToggleFavorite = useCallback(
    async (song: Song) => {
      try {
        setFavorites(await toggleFavorite(song));
      } catch (error) {
        notify("更新喜欢失败：" + toMessage(error));
      }
    },
    [notify],
  );

  const handlePriorityChange = useCallback(
    async (priority: PlaybackSourcePriority) => {
      try {
        await setPlaybackPriority(priority);
        setSettings((prev) =>
          prev
            ? { ...prev, playbackSourcePriority: priority }
            : {
                playbackSourcePriority: priority,
                localFolders,
                favorites,
              },
        );
        notify("播放音源优先级已更新");
      } catch (error) {
        notify("保存设置失败：" + toMessage(error));
      }
    },
    [favorites, localFolders, notify],
  );

  const handleAddLocalFolder = useCallback(async () => {
    if (!isTauriRuntime()) {
      notify("浏览器预览模式下无法打开文件夹选择器");
      return;
    }
    try {
      const picked = await open({ directory: true, multiple: false });
      if (!picked) return;
      setLocalLoading(true);
      await scanLocalFolder(picked);
      const next = await getSettings();
      const folders = next.localFolders.includes(picked)
        ? next.localFolders
        : [...next.localFolders, picked];
      setSettings(next);
      setLocalFolders(folders);
      await scanFolders(folders);
      notify("已添加文件夹：" + picked);
    } catch (error) {
      notify("扫描文件夹失败：" + toMessage(error));
    } finally {
      setLocalLoading(false);
    }
  }, [notify, scanFolders]);

  const handleRescanLocal = useCallback(() => {
    void scanFolders(localFolders);
  }, [localFolders, scanFolders]);

  const handleSubmitSearch = useCallback(
    (value: string) => {
      setSearchQuery(value);
      setSearchNonce((nonce) => nonce + 1);
      openView("search");
    },
    [openView],
  );

  const closeEcho = useCallback(() => {
    setEchoOpen(false);
  }, []);

  const handleToggleLyrics = useCallback(() => {
    if (rightOpen && rightTab === "lyrics") {
      setRightOpen(false);
      return;
    }
    setRightTab("lyrics");
    setRightOpen(true);
  }, [rightOpen, rightTab]);

  const handleToggleQueue = useCallback(() => {
    if (rightOpen && rightTab === "queue") {
      setRightOpen(false);
      return;
    }
    setRightTab("queue");
    setRightOpen(true);
  }, [rightOpen, rightTab]);

  useEffect(() => {
    if (!player.error) return;
    notify(player.error);
    player.clearError();
  }, [notify, player]);

  const echoConnected = Boolean(
    echoState && (echoState.peers.length > 0 || echoState.activePeerId),
  );

  return (
    <div className="flex h-screen w-screen flex-col overflow-hidden bg-[#0A0C10] text-[#F2F4F8]">
      <TitleBar
        canGoBack={nav.index > 0}
        canGoForward={nav.index < nav.stack.length - 1}
        onBack={goBack}
        onForward={goForward}
        query={searchQuery}
        onQueryChange={setSearchQuery}
        onSubmitSearch={handleSubmitSearch}
        onHeartbeat={() => {
          void handleHeartbeat();
        }}
        heartbeatActive={player.playMode === "HEARTBEAT"}
        account={primaryAccount}
        onOpenAccounts={() => openView("settings")}
      />

      <div className="flex min-h-0 flex-1 gap-2 px-2">
        <Sidebar
          activeView={entry.view}
          activePlaylistId={entry.view === "playlist" ? entry.playlist?.id ?? null : null}
          onNavigate={openView}
          favoritesCount={favorites.length}
          localCount={localSongs.length}
          userPlaylists={userPlaylists}
          userPlaylistsLoading={userPlaylistsLoading}
          neteaseLoggedIn={neteaseAccount !== null}
          onOpenPlaylist={openPlaylist}
        />

        <MainView
          entry={entry}
          isPlaying={isPlaying}
          currentSong={currentSong}
          favorites={favorites}
          homeFeed={homeFeed}
          homeLoading={homeLoading}
          onPlaySongs={handlePlaySongs}
          onHeartbeat={(seed) => {
            void handleHeartbeat(seed);
          }}
          onOpenPlaylist={openPlaylist}
          onToggleFavorite={(song) => {
            void handleToggleFavorite(song);
          }}
          searchQuery={searchQuery}
          searchCategory={searchCategory}
          searchResults={searchResults}
          searchLoading={searchLoading}
          accounts={accounts}
          onSearchCategoryChange={setSearchCategory}
          onSearchQueryChange={setSearchQuery}
          playlist={playlist}
          playlistSongs={playlistSongs}
          playlistLoading={playlistLoading}
          localFolders={localFolders}
          localSongs={localSongs}
          localLoading={localLoading}
          onAddLocalFolder={() => {
            void handleAddLocalFolder();
          }}
          onRescanLocal={handleRescanLocal}
          settings={settings}
          echoState={echoState}
          onAccountsChanged={() => {
            void loadAccounts();
          }}
          onPriorityChange={(priority) => {
            void handlePriorityChange(priority);
          }}
          onNotify={notify}
        />

        {rightOpen ? (
          <RightPanel
            tab={rightTab}
            onTabChange={setRightTab}
            onClose={() => setRightOpen(false)}
            currentSong={currentSong}
            isPlaying={isPlaying}
            positionMs={player.positionMs}
            queue={player.queue}
            currentIndex={player.currentIndex}
            lyrics={lyrics}
            lyricsLoading={lyricsLoading}
            favorites={favorites}
            onToggleFavorite={(song) => {
              void handleToggleFavorite(song);
            }}
            onSeek={player.seek}
            onPlayAt={player.playAt}
          />
        ) : null}
      </div>

      <PlayerBar
        song={currentSong}
        isPlaying={isPlaying}
        isLoading={player.isLoading}
        positionMs={player.positionMs}
        durationMs={player.durationMs}
        volume={player.volume}
        playMode={player.playMode}
        favorite={isFavoriteSong(favorites, currentSong)}
        echoConnected={echoConnected}
        echoOpen={echoOpen}
        rightOpen={rightOpen}
        rightTab={rightTab}
        onTogglePlay={player.togglePlay}
        onNext={player.next}
        onPrevious={player.previous}
        onSeek={player.seek}
        onVolume={player.setVolume}
        onCyclePlayMode={player.cyclePlayMode}
        onToggleFavorite={() => {
          if (currentSong) void handleToggleFavorite(currentSong);
        }}
        onToggleEcho={() => setEchoOpen((open) => !open)}
        onToggleLyrics={handleToggleLyrics}
        onToggleQueue={handleToggleQueue}
      />

      <EchoConnectPopover
        open={echoOpen}
        onClose={closeEcho}
        state={echoState}
        busy={echoBusy}
        onToggleEnabled={handleToggleEchoEnabled}
        onRefresh={handleRefreshEcho}
        onManualPeer={handleManualPeer}
        onSelectPeer={handleSelectPeer}
        onTransfer={(peerId) => {
          void handleTransfer(peerId);
        }}
        onPull={(peerId) => {
          void handlePull(peerId);
        }}
        onSendCommand={(peerId, action, positionMs, volume) => {
          void handleSendCommand(peerId, action, positionMs, volume);
        }}
      />

      {toast ? (
        <div className="pointer-events-none fixed bottom-[100px] left-1/2 z-50 -translate-x-1/2 rounded-full border border-white/10 bg-[#171B26]/95 px-4 py-2 text-xs text-white shadow-2xl backdrop-blur">
          {toast}
        </div>
      ) : null}
    </div>
  );
}
