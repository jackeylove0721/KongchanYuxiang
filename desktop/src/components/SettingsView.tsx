import { Check, Wifi } from "lucide-react";
import AccountsView from "./AccountsView";
import { SectionHeader } from "./shared";
import type {
  DesktopSettings,
  EchoConnectUiState,
  PlatformAccount,
  PlaybackSourcePriority,
} from "../types";

interface SettingsViewProps {
  accounts: Record<string, PlatformAccount>;
  settings: DesktopSettings | null;
  echoState: EchoConnectUiState | null;
  onAccountsChanged: () => void;
  onPriorityChange: (priority: PlaybackSourcePriority) => void;
  onNotify: (message: string) => void;
}

const PRIORITIES: {
  id: PlaybackSourcePriority;
  title: string;
  description: string;
}[] = [
  {
    id: "OFFICIAL_FIRST",
    title: "官方与开放源优先",
    description: "优先使用官方与开放源，解析失败时再回退到自定义音源。",
  },
  {
    id: "CUSTOM_FIRST",
    title: "自定义音源优先",
    description: "优先使用自定义音源，解析失败时再回退到官方与开放源。",
  },
  {
    id: "OFFICIAL_ONLY",
    title: "仅使用官方与开放源",
    description: "只使用官方与开放源，不加载任何自定义音源。",
  },
];

export default function SettingsView({
  accounts,
  settings,
  echoState,
  onAccountsChanged,
  onPriorityChange,
  onNotify,
}: SettingsViewProps) {
  const address = echoState
    ? echoState.localIpAddress + ":" + String(echoState.localHttpPort)
    : "—";

  return (
    <div className="flex flex-col gap-8">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-white">
          账号与设置
        </h1>
        <p className="mt-1 text-sm text-white/55">
          管理六个音乐平台的登录状态，以及播放音源的优先级。
        </p>
      </div>

      <section>
        <SectionHeader
          title="平台账号"
          subtitle="网易云支持扫码登录，其余平台粘贴 Cookie 即可"
        />
        <AccountsView
          accounts={accounts}
          onChanged={onAccountsChanged}
          onNotify={onNotify}
        />
      </section>

      <section>
        <SectionHeader
          title="播放音源优先级"
          subtitle="决定解析播放地址时的尝试顺序"
        />
        <div className="grid gap-3 sm:grid-cols-3">
          {PRIORITIES.map((item) => {
            const active = settings?.playbackSourcePriority === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onPriorityChange(item.id)}
                className={
                  "flex flex-col gap-2 rounded-xl border p-4 text-left transition " +
                  (active
                    ? "border-[#A99BFF] bg-[#A99BFF]/10"
                    : "border-white/[0.06] bg-[#171B26] hover:border-white/15")
                }
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-semibold text-white">
                    {item.title}
                  </span>
                  <span
                    className={
                      "grid h-5 w-5 shrink-0 place-items-center rounded-full " +
                      (active
                        ? "bg-[#A99BFF] text-[#0A0C10]"
                        : "border border-white/20 text-transparent")
                    }
                  >
                    <Check className="h-3 w-3" />
                  </span>
                </div>
                <p className="text-xs leading-relaxed text-white/50">
                  {item.description}
                </p>
              </button>
            );
          })}
        </div>
      </section>

      <section>
        <SectionHeader title="局域网互联" subtitle="空蝉余响 · Echo Connect" />
        <div className="flex flex-wrap items-center gap-x-6 gap-y-2 rounded-xl border border-white/[0.06] bg-[#171B26] p-4 text-xs text-white/60">
          <span className="inline-flex items-center gap-1.5">
            <Wifi className="h-3.5 w-3.5 text-[#1ED760]" />
            本机：{echoState?.localDeviceName ?? "—"}
          </span>
          <span>地址：{address}</span>
          <span>已发现设备：{echoState?.peers.length ?? 0} 台</span>
          <span>状态：{echoState?.enabled ? "已开启" : "未开启"}</span>
        </div>
      </section>
    </div>
  );
}
