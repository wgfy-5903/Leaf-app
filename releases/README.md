# Leaf-app 可执行文件交付

> 构建产物随仓库一并提供，电脑上所有 agent / 设备可直接取用。均为 **demo 版**，离线可用、零 AI、零外部服务依赖。

## 版本矩阵（三线独立发版）

| 产品线 | 版本 | git tag | 对应产物 |
|---|---|---|---|
| **HTMLCore**（Web 主仓 `Leaf.` / 子仓 `leaf`） | `1.0.6` | `V106` | `index.html` / `manifest.webmanifest` |
| **Desktop**（Windows exe + MSIX） | `1.0.9`（MSIX `1.0.9.0`） | `desktop-v1.0.9` | `LeafDesktop-portable/`、`Leaf-app.msix` |
| **Mobile**（Android APK） | `1.0.3`（versionCode 4） | `mobile-v1.0.3` | `Leaf-demo-debug.apk` |

三线版本号各自独立递增，无需对齐；HTMLCore 随 Web 仓发布，Desktop / Mobile 随本仓产物发布，本地应用可把若干 debug 合并成一个新版本号。

| 文件 | 平台 | 大小 | 安装方式 |
|---|---|---|---|
| `Leaf-demo-debug.apk` | Android 8+ | 9.5MB | 传手机直接安装（debug 签名），包名 `com.wgfuying.leaf`，versionName 1.0.3 / versionCode 4 |
| `Leaf-app.msix` | Windows 10/11 | 5.58MB | **已签名**（CN=5903，签名链验证通过），本机双击即可安装；默认 1280×800 并记忆用户调整过的窗口尺寸；设置内「检查更新」可手动应用内升级；换机需先在管理员 PowerShell 导入 `Leaf-app-signing.cer` 到 `LocalMachine\TrustedPeople` |
| `LeafDesktop-portable/LeafDesktop.exe` | Windows 10/11 | 2.8MB（整目录） | 免安装，双击即跑；需 .NET 10 Desktop Runtime + WebView2 Runtime（Win11 通常预装）；数据放 `LocalAppData\Leaf-app` |

## 技术路线

- **Android**：Capacitor 9 + WebView2/System WebView 宿主，内置 Leaf-main 完整资源（index.html / 图标 / manifest / sw / About 图）
- **Windows**：WinForms 薄壳 + WebView2（`SetVirtualHostNameToFolderMapping` 离线加载本地 index.html），MSIX 用 NuGet `Microsoft.Windows.SDK.BuildTools` 里的 makeappx 打包、signtool 签名
- **不是 PWA**：真·本地可执行程序

## 备注

- 源码与构建脚本见 `../desktop/LeafDesktop/` 与 `../docs/`
- 签名与侧载细节见 `../desktop/SIGNING.md`
- UWP 未产出（调研后选 WebView2 + MSIX 路线，更轻、工具链更省）
- 以后版本迭代时，新产物直接覆盖本目录即可；桌面与移动端的「检查更新」都读取 GitHub Releases 的 `latest`，**发新版时必须同步创建 Release 并同时附带 `Leaf-app.msix` 与 `Leaf-demo-debug.apk`**，否则应用内更新会 404 或找不到安装包
- 桌面端数据位置：窗口尺寸与更新源偏好存 `%AppData%\Leaf-app`（Roaming），WebView2 笔记数据缓存存 `%LocalAppData%\Leaf-app\WebView2Data`（Local）；1.0.4 的旧偏好会自动迁移到 Roaming
