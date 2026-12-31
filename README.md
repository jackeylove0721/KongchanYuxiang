# 空蝉余响 · Utsusemi Echo

[![License: MITNC-1.1](https://img.shields.io/badge/License-MITNC--1.1-red.svg)](https://github.com/the-shop/mitnc/blob/v1.1/LICENSE)

一款基于 **Kotlin + Jetpack Compose + Media3** 打造的 Android 原生音乐播放器，采用深色毛玻璃视觉风格，支持 Material You 动态取色、自定义洛雪（LX Music）`.js` 音源、网易云账号联动、ColorOS 流体云实时歌词与 GitHub Releases 应用内自动更新。

---

## 核心功能

- **沉浸式界面与交互**：深色毛玻璃风格，支持 Android 12+ 壁纸动态取色（Material You）；液态玻璃底部悬浮导航栏支持按住左右丝滑拖动实时切换「主页 / 歌单 / 设置」。
- **播放与居中滚动歌词**：基于 Media3（ExoPlayer + `MediaSessionService`）后台播放与媒体通知栏控制；全屏播放页支持双语实时歌词在视口中部自动居中滚动、点击单句跳转，左下角集成「顺序 / 单曲 / 随机 / 心动」四档播放规律切换器。
- **自定义音源引擎**：支持导入洛雪（LX Music）`.js` 脚本音源（内置无头 WebView + OkHttp 桥接）与 JSON/HTTP 模板音源，启用后自动优先解析。
- **网易云音乐联动与心动模式**：支持扫码登录 / 网页登录 / Cookie 登录与个人歌单同步；心动模式融合官方心动流、相似单曲与相似歌单协同过滤，智能推荐同风格音乐。
- **全安卓系统实况与状态栏歌词**：同时适配 **小米澎湃 OS 超级岛**（`miui.focus.param.media`）、**OPPO/一加 ColorOS 流体云**（`lyricInfo`）、**魅族 Flyme / 第三方状态栏歌词**（`tickerText`）以及 **OriginOS / MagicOS / 原生安卓锁屏与蓝牙车机**，自动识别当前机型并支持媒体卡片实时切歌与封面同步。
- **个性扩展**：支持导入本地相册或网络图片替换单曲/整张专辑封面；支持点击歌曲中的歌手名称直达歌手主页查看热门单曲与专辑。
- **应用内更新**：自动检测 `jackeylove0721/KongchanYuxiang` 的 GitHub Releases 新版本，支持应用内进度下载（可配加速镜像）与一键覆盖安装。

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
