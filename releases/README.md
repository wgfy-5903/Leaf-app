# Leaf-app 可执行文件交付

> 构建产物随仓库一并提供，电脑上所有 agent / 设备可直接取用。已正式落地，离线可用、零 AI、零外部服务依赖。

## 版本矩阵（三线独立发版）

| 产品线 | 版本 | git tag | 对应产物 |
|---|---|---|---|
| **HTMLCore**（Web 主仓 `Leaf.` / 子仓 `leaf`） | `1.0.17` | `V1017` | `index.html` / `manifest.webmanifest` |
| **Desktop**（Windows exe + MSIX） | `1.0.20`（MSIX `1.0.20.0`） | `desktop-v1.0.20` | `Leaf-app.msix`、`launcher.exe`、`Portable.zip`、`LeafDesktop-portable/` |
| **Mobile**（Android APK） | `2.0.2`（versionCode 18） | `mobile-v2.0.2` | `Leaf-app.apk` |

三线版本号各自独立递增，无需对齐；HTMLCore 随 Web 仓发布，Desktop / Mobile 随本仓产物发布，本地应用可把若干 debug 合并成一个新版本号。

| 文件 | 平台 | 大小 | 安装方式 |
|---|---|---|---|
| `Leaf-app.apk` | Android 8+ | 17.5MB | **纯原生 Kotlin + Compose**（零 WebView / 零 Capacitor，SQLite 本地存储，首启零跳页；设置中可手动从旧版 IndexedDB 迁移笔记，崩溃时通知栏直接显示堆栈）；debug 签名与旧版一致可直接覆盖安装，包名 `com.wgfuying.leaf`，versionName 2.0.2 / versionCode 18 |
| `Leaf-app.msix` | Windows 10/11 | 11.76MB | **已签名**（CN=5903，签名链验证通过），本机双击即可安装；默认 1440×900 并记忆窗口尺寸；支持小/中/宽/大磁贴与动态磁贴每日回顾；设置内「检查更新」可手动应用内升级；换机需先在管理员 PowerShell 导入 `Leaf-app-signing.cer` 到 `LocalMachine\TrustedPeople` |
| `launcher.exe` | Windows 10/11 | 11.6MB | **图形化安装程序**（单文件，内嵌完整应用载荷）：双击后可选安装路径、勾选是否添加到 PATH、是否创建桌面/开始菜单快捷方式（含卸载入口），安装完可立即启动；需 .NET 10 Desktop Runtime + WebView2 Runtime |
| `Portable.zip` | Windows 10/11 | 11.5MB | 免安装便携包，解压后双击 `LeafDesktop.exe` 即跑；内容与 `launcher.exe` 内嵌载荷一致 |
| `LeafDesktop-portable/LeafDesktop.exe` | Windows 10/11 | 2.8MB（整目录） | 免安装目录版，双击即跑；数据放 `LocalAppData\Leaf-app` |

## 技术路线

- **Android**：原生 Kotlin + Jetpack Compose（Material 3）+ SQLiteOpenHelper + 零依赖 Markdown 解析器，Activity 直接渲染暖米纸底、无 SplashScreen / 无 WebView，首启无跳页；源码见 `../android-native/`
- **Windows**：WinForms 薄壳 + WebView2（`SetVirtualHostNameToFolderMapping` 离线加载本地 index.html），MSIX 用 NuGet `Microsoft.Windows.SDK.BuildTools` 里的 makeappx 打包、signtool 签名
- **不是 PWA**：真·本地可执行程序

## 备注

- 源码与构建脚本见 `../desktop/LeafDesktop/`（桌面壳）与 `../desktop/LeafLauncher/`（图形安装器，构建前用 `releases/LeafDesktop-portable/` 生成 `payload.zip`）
- 签名与侧载细节见 `../desktop/SIGNING.md`
- UWP 未产出（调研后选 WebView2 + MSIX 路线，更轻、工具链更省）
- 以后版本迭代时，新产物直接覆盖本目录即可；桌面与移动端的「检查更新」读取 `releases/leaf-update.json` 清单，**按 APP 版本与 Web Core 版本分别判断**：APP 有新版则下载安装包升级，仅 Web Core 有新版则桌面端热重载 `index.html`（无需重装）。**发新版时必须同步更新 `leaf-update.json`（含 `desktopTag`/`mobileTag`），Release 资产按标题决定**：标题含 Desktop → 附 `Leaf-app.msix` + `Portable.zip` + `launcher.exe` + `leaf-update.json` + `leaf-index.html`（同时标 Mobile 才再加 `Leaf-app.apk`）；只标 Mobile/Web → 仅 APK + 清单 + Web Core 资产，不混放桌面安装包
- 动态磁贴：MSIX 声明了 71×71 / 150×150 / 310×150 / 310×310 四档磁贴资产，开始菜单可切换小/中/宽/大；中、宽、大尺寸绑定「每日回顾」，由应用每 15 分钟轮换一条卡片内容（via WinRT `TileUpdateManager`）
- 应用版本显示：原生壳（Windows / Android）把当前应用版本号注入页面，侧栏底部在 `Leaf. Version x.y.z` 下另显示「应用版本 x.y.z」；Web 端无注入故不显示该行
- 桌面端数据位置：窗口尺寸与更新源偏好存 `%AppData%\Leaf-app`（Roaming），WebView2 笔记数据缓存存 `%LocalAppData%\Leaf-app\WebView2Data`（Local）；1.0.4 的旧偏好会自动迁移到 Roaming
