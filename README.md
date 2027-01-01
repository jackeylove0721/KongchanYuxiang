# 空蝉余响 · Utsusemi Echo

[![License: MITNC-1.1](https://img.shields.io/badge/License-MITNC--1.1-red.svg)](https://github.com/the-shop/mitnc/blob/v1.1/LICENSE)

一款基于 **Kotlin + Jetpack Compose + Media3** 打造的 Android 原生音乐播放器，采用深色毛玻璃视觉风格，支持 Material You 动态取色、本地音乐扫描与离线下载、6 平台账号中心与动态搜索切换、自定义洛雪（LX Music）`.js` 音源、全安卓系统实况/状态栏歌词与 GitHub Releases 应用内自动更新。

---

## 核心功能

- **沉浸式界面与交互**：深色毛玻璃风格，支持 Android 12+ 壁纸动态取色（Material You）；液态玻璃底部悬浮导航栏支持按住左右丝滑拖动实时切换「主页 / 歌单 / 设置」；全屏柔边模糊封面页与 60fps 逐字渐进高亮歌词（支持中文翻译与日语罗马音）。
- **本地音乐与离线优先播放**：在「歌单 → 我的歌单」内置「本地音乐」入口，支持扫描手机本地音频与单曲离线下载（同步缓存封面与歌词）；播放引擎默认离线优先，支持「允许与其他应用同时播放」（不抢占音频焦点，可与视频/游戏同播）。
- **6 平台账号中心与动态搜索**：统一管理 **网易云音乐、QQ 音乐、酷我音乐、酷狗音乐、酷狗音乐概念版、汽水音乐** 账号；搜索栏常驻「综合 / 纯音乐 / 音乐电台」，每登录一个平台即自动点亮对应平台实时搜索标签，并内置免 Key 合规开放曲库与 HLS 直播音乐电台。
- **播放音源优先级与自定义音源**：支持导入洛雪（LX Music）`.js` 脚本音源与 JSON/HTTP 模板音源，并在设置页提供「官方与开放源优先 / 自定义音源优先 / 仅使用官方与开放源」三档可切换路由策略。
- **网易云联动、心动模式与 MV 播放**：网易云支持扫码 / 网页 / Cookie 登录、个人歌单同步、同风格心动推荐与内置 ExoPlayer 原生 MV 播放。
- **全安卓系统实况与状态栏歌词**：同时适配 **小米澎湃 OS 超级岛**（`miui.focus.param.media`）、**OPPO/一加 ColorOS 流体云**（`lyricInfo`）、**魅族 Flyme / 第三方状态栏歌词**（`tickerText`）以及 **OriginOS / MagicOS / 原生安卓锁屏与蓝牙车机**，自动识别当前机型并支持媒体卡片实时切歌与封面同步。
- **个性扩展与应用内更新**：支持本地/网络自定义专辑封面、直达歌手主页；接入 GitHub Releases 自动检查更新（支持正式版与测试版通道、可选加速镜像与一键覆盖安装）。

---

## 技术栈

- **语言与构建**：Kotlin 2.3.20 / AGP 9.0.1 / JVM 17 / `minSdk 26` / `targetSdk 35`
- **UI 与导航**：Jetpack Compose / Material 3 / Navigation 3 / Coil
- **媒体与网络**：Media3（ExoPlayer + Session）/ OkHttp / Retrofit / `kotlinx-serialization-json`
- **本地存储与工具**：DataStore Preferences / ZXing Core

---

## 本地构建

```powershell
# 运行单元测试
.\gradlew.bat :app:testDebugUnitTest --console=plain

# 打 Debug 安装包（输出位于 app/build/outputs/apk/debug/app-debug.apk）
.\gradlew.bat :app:assembleDebug --console=plain
```

> 说明：项目默认不包含内置在线版权音源，可在 **设置 → 自定义音源管理** 中自行导入 `.js` 或 `.json` 音源配置后使用。
