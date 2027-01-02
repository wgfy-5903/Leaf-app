# Leaf-app

> Leaf. 的原生应用线。**独立于 Web 主仓**（`wgfy-5903/Leaf.` / `wgfy-5903/leaf`），单独开坑。

一叶落地，一念生根。 —— Leaf. 的原生形态，从这里开始。

## 这是啥

把 Leaf.（无 AI、零付费、开源的文青卡片式 Markdown 笔记）从浏览器里请出来，做成能**跑在本地**的原生应用。

- **Android**：纯原生 Kotlin + Compose 应用（SQLite + 零依赖 Markdown 解析，无 WebView，离线可用）
- **Windows 桌面**：轻量化 Desktop 应用，**MSIX / UWP 优先**，只做 Windows，Mac / Linux 不管
- **不是 PWA**：不是套个浏览器快捷方式，是真正的本地可执行程序

## 佛系开发宣言

一人一 Buddy，主打**佛系开发 + 佛系运营**。

- 想到啥就加啥，灵感爆满了就猛 commit —— 目标像 1.0.2 那样，commit 次数最多、更新内容最多
- 没灵感就搁着，不赶进度、不立 flag
- 三条底线照旧：**不接 AI、零付费、离线零依赖**（铁律继承 Web 主仓）

## 路线图

- [x] Android APK（Capacitor / WebView 宿主，完整源码）
- [x] Android 端原生化（Kotlin + Compose，首启零跳页）
- [x] Windows 桌面端可行性调研（MSIX / UWP / WebView2 / Tauri / Electron）
- [x] Windows 桌面应用落地
- [x] 轻量打包与发布
- [x] macOS 设计稿落地（1440×900 · MD2 骨架 + Leaf 皮肤 · 系统菜单栏与交通灯）
- [ ] macOS 原生应用落地（Swift + WKWebView · arm64 · ad-hoc 签名与自托管更新）

## 署名

对外统一署名 **5903.**（Web 主仓同一口径）。

## License

继承 Leaf. 主仓协议（见 Web 主仓 LICENSE）。

---

![leaf-logo.png](leaf-logo.png)


---


# Leaf-app

> The native application line of Leaf. **Independent from the Web main repositories** (`wgfy-5903/Leaf.` / `wgfy-5903/leaf`), started as its own project.

*"A falling leaf, a growing thought."* — Leaf.'s native form begins here.

---

**What this is**

Bring Leaf. (an AI-free, paywall-free, open-source, sentimental card-style Markdown notebook) out of the browser and onto your device as a **real local application**.

- **Android**: fully native Kotlin + Compose app (SQLite + zero-dependency Markdown parser, no WebView, fully offline)
- **Windows Desktop**: lightweight Desktop app, **MSIX / UWP first**, Windows only — no Mac / Linux
- **Not a PWA**: not a browser shortcut, a genuine local executable

---

**The laid-back manifesto**

One person and one Buddy, built **casually and maintained casually**.

- Add whatever comes to mind; when inspiration hits, commit freely — like 1.0.2, the release with the most commits and the most changes
- No inspiration? Leave it alone. No rush, no deadlines, no flags
- Three bottom lines unchanged: **no AI, no paywall, offline with zero external dependencies** (inherited from the Web main repo)

---

**Roadmap**

- [x] Android APK (Capacitor / WebView host, full source)
- [x] Native Android rewrite (Kotlin + Compose, zero splash jump on cold start)
- [x] Windows desktop feasibility research (MSIX / UWP / WebView2 / Tauri / Electron)
- [x] Windows desktop app shipped
- [x] Lightweight packaging and release (MSIX + Portable.zip + PATH-ready launcher.exe)
- [x] macOS design screen shipped (1440×900, MD2 skeleton + Leaf skin, native menu bar & traffic lights)
- [ ] macOS native app (Swift + WKWebView, arm64, ad-hoc signing & self-hosted updates)

---

**Signature**

Unified external signature **5903.** (same as the Web main repo).

---

**License**

Inherits the Leaf. main repository license (see the Web main repo LICENSE).

𝓫𝔂 𝓶.𝔁. 🌕
