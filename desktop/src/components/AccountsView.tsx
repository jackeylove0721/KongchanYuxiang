import { useCallback, useEffect, useState } from "react";
import { Check, Cookie, LogOut, QrCode, RefreshCw, UserRound } from "lucide-react";
import { toDataURL } from "qrcode";
import {
  createNetEaseQrKey,
  loginPlatformCookie,
  logoutPlatform,
  pollNetEaseQrStatus,
  toMessage,
} from "../api";
import { PLATFORM_LABELS, PLATFORM_ORDER, findAccount } from "../types";
import type { MusicPlatform, PlatformAccount } from "../types";
import { CoverArt } from "./shared";

interface AccountsViewProps {
  accounts: Record<string, PlatformAccount>;
  onChanged: () => void;
  onNotify: (message: string) => void;
}

function qrMessage(code: number, fallback: string): string {
  if (code === 800) return "二维码已过期，请重新获取";
  if (code === 801) return "请使用网易云音乐 App 扫描二维码";
  if (code === 802) return "扫码成功，请在手机上确认登录";
  if (code === 803) return "登录成功";
  return fallback || "等待扫码";
}

interface NetEaseQrLoginProps {
  onSuccess: () => void;
  onNotify: (message: string) => void;
}

function NetEaseQrLogin({ onSuccess, onNotify }: NetEaseQrLoginProps) {
  const [qrKey, setQrKey] = useState<string | null>(null);
  const [qrImage, setQrImage] = useState<string | null>(null);
  const [status, setStatus] = useState("");
  const [busy, setBusy] = useState(false);

  const start = useCallback(async () => {
    setBusy(true);
    try {
      const key = await createNetEaseQrKey();
      const url = "https://music.163.com/login?codekey=" + key;
      const image = await toDataURL(url, {
        width: 208,
        margin: 1,
        color: { dark: "#0A0C10", light: "#FFFFFF" },
      });
      setQrImage(image);
      setQrKey(key);
      setStatus("请使用网易云音乐 App 扫描二维码");
    } catch (error) {
      setStatus("获取二维码失败：" + toMessage(error));
    } finally {
      setBusy(false);
    }
  }, []);

  useEffect(() => {
    if (!qrKey) return;
    let cancelled = false;
    let finished = false;

    const timer = window.setInterval(() => {
      void pollNetEaseQrStatus(qrKey)
        .then((result) => {
          if (cancelled || finished) return;
          setStatus(qrMessage(result.code, result.message));
          if (result.code === 803) {
            finished = true;
            window.clearInterval(timer);
            setQrKey(null);
            setQrImage(null);
            onNotify("网易云音乐登录成功");
            onSuccess();
          } else if (result.code === 800) {
            finished = true;
            window.clearInterval(timer);
            setQrKey(null);
          }
        })
        .catch(() => undefined);
    }, 2000);

    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [qrKey, onNotify, onSuccess]);

  return (
    <div className="flex flex-col items-start gap-3 rounded-xl border border-white/[0.06] bg-[#0A0C10]/40 p-4 sm:flex-row sm:items-center">
      <div className="grid h-[208px] w-[208px] shrink-0 place-items-center rounded-xl bg-white p-2">
        {qrImage ? (
          <img
            src={qrImage}
            alt="网易云音乐登录二维码"
            className="h-full w-full"
          />
        ) : (
          <QrCode className="h-10 w-10 text-[#0A0C10]/30" />
        )}
      </div>
      <div className="flex min-w-0 flex-col gap-2">
        <p className="text-sm font-medium text-white">扫码登录网易云音乐</p>
        <p className="text-xs leading-relaxed text-white/50">
          {status || "点击下方按钮生成二维码，然后使用网易云音乐 App 扫码登录。"}
        </p>
        <button
          type="button"
          onClick={() => {
            void start();
          }}
          disabled={busy}
          className="inline-flex w-fit items-center gap-1.5 rounded-full bg-[#A99BFF] px-3.5 py-2 text-xs font-semibold text-[#0A0C10] transition hover:brightness-110 disabled:opacity-50"
        >
          <RefreshCw
            className={"h-3.5 w-3.5 " + (busy ? "animate-spin" : "")}
          />
          {qrImage ? "重新获取二维码" : "获取二维码"}
        </button>
      </div>
    </div>
  );
}

interface PlatformCardProps {
  platform: MusicPlatform;
  account: PlatformAccount | null;
  onChanged: () => void;
  onNotify: (message: string) => void;
}

function PlatformCard({
  platform,
  account,
  onChanged,
  onNotify,
}: PlatformCardProps) {
  const [cookie, setCookie] = useState("");
  const [nickname, setNickname] = useState("");
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<string | null>(null);
  const [showCookie, setShowCookie] = useState(false);

  const handleLogin = async () => {
    const raw = cookie.trim();
    if (!raw) {
      setNote("请先粘贴 Cookie");
      return;
    }
    setBusy(true);
    setNote(null);
    try {
      const result = await loginPlatformCookie(platform, raw, nickname.trim());
      setCookie("");
      setNickname("");
      setShowCookie(false);
      setNote("登录成功：" + (result.nickname || result.accountId || "已连接"));
      onNotify(PLATFORM_LABELS[platform] + " 登录成功");
      onChanged();
    } catch (error) {
      setNote("登录失败：" + toMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const handleLogout = async () => {
    setBusy(true);
    setNote(null);
    try {
      await logoutPlatform(platform);
      onNotify("已退出 " + PLATFORM_LABELS[platform]);
      onChanged();
    } catch (error) {
      setNote("退出失败：" + toMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const summary = account
    ? (account.nickname || account.accountId || "已登录") +
      (account.statusNote ? " · " + account.statusNote : "")
    : platform === "NETEASE"
      ? "支持扫码登录，也可以粘贴 Cookie"
      : "粘贴 Cookie 即可登录";

  return (
    <div className="flex flex-col gap-3 rounded-xl border border-white/[0.06] bg-[#171B26] p-4">
      <div className="flex items-center gap-3">
        {account?.avatarUrl ? (
          <CoverArt
            src={account.avatarUrl}
            alt={account.nickname}
            seed={account.accountId}
            className="h-10 w-10 rounded-full"
          />
        ) : (
          <span className="grid h-10 w-10 shrink-0 place-items-center rounded-full bg-white/[0.08] text-white/40">
            <UserRound className="h-4 w-4" />
          </span>
        )}

        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-2">
            <p className="truncate text-sm font-semibold text-white">
              {PLATFORM_LABELS[platform]}
            </p>
            <span
              className={
                "inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-medium " +
                (account
                  ? "bg-[#1ED760]/15 text-[#1ED760]"
                  : "bg-white/[0.08] text-white/45")
              }
            >
              {account ? <Check className="h-2.5 w-2.5" /> : null}
              {account ? "已登录" : "未登录"}
            </span>
          </div>
          <p className="mt-0.5 truncate text-xs text-white/45">{summary}</p>
        </div>

        {account ? (
          <button
            type="button"
            onClick={() => {
              void handleLogout();
            }}
            disabled={busy}
            className="inline-flex items-center gap-1.5 rounded-full bg-white/[0.08] px-3 py-1.5 text-xs text-white/75 transition hover:bg-[#E5484D]/20 hover:text-white disabled:opacity-50"
          >
            <LogOut className="h-3.5 w-3.5" />
            退出
          </button>
        ) : (
          <button
            type="button"
            onClick={() => setShowCookie((value) => !value)}
            className="inline-flex items-center gap-1.5 rounded-full bg-white/[0.08] px-3 py-1.5 text-xs text-white/75 transition hover:bg-white/[0.14] hover:text-white"
          >
            <Cookie className="h-3.5 w-3.5" />
            Cookie 登录
          </button>
        )}
      </div>

      {platform === "NETEASE" && !account ? (
        <NetEaseQrLogin onSuccess={onChanged} onNotify={onNotify} />
      ) : null}

      {!account && showCookie ? (
        <div className="flex flex-col gap-2">
          <textarea
            value={cookie}
            onChange={(event) => setCookie(event.target.value)}
            rows={3}
            spellCheck={false}
            placeholder="在此粘贴该平台的 Cookie（例如 MUSIC_U=...; __csrf=...）"
            className="w-full resize-none rounded-lg bg-[#0A0C10]/60 p-3 text-xs text-white ring-1 ring-inset ring-white/[0.08] transition placeholder:text-white/30 focus:ring-[#A99BFF]/60"
          />
          <div className="flex flex-wrap items-center gap-2">
            <input
              value={nickname}
              onChange={(event) => setNickname(event.target.value)}
              placeholder="备注昵称（可选）"
              spellCheck={false}
              className="h-8 w-44 rounded-lg bg-[#0A0C10]/60 px-3 text-xs text-white ring-1 ring-inset ring-white/[0.08] transition placeholder:text-white/30 focus:ring-[#A99BFF]/60"
            />
            <button
              type="button"
              onClick={() => {
                void handleLogin();
              }}
              disabled={busy}
              className="inline-flex h-8 items-center gap-1.5 rounded-full bg-[#A99BFF] px-4 text-xs font-semibold text-[#0A0C10] transition hover:brightness-110 disabled:opacity-50"
            >
              {busy ? (
                <RefreshCw className="h-3.5 w-3.5 animate-spin" />
              ) : (
                <Check className="h-3.5 w-3.5" />
              )}
              登录
            </button>
          </div>
        </div>
      ) : null}

      {note ? <p className="text-xs text-white/55">{note}</p> : null}
    </div>
  );
}

export default function AccountsView({
  accounts,
  onChanged,
  onNotify,
}: AccountsViewProps) {
  return (
    <div className="flex flex-col gap-3">
      {PLATFORM_ORDER.map((platform) => (
        <PlatformCard
          key={platform}
          platform={platform}
          account={findAccount(accounts, platform)}
          onChanged={onChanged}
          onNotify={onNotify}
        />
      ))}
    </div>
  );
}
