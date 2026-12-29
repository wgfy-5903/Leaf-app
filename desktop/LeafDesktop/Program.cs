using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Net.Http;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;
using Windows.Data.Xml.Dom;
using Windows.UI.Notifications;

namespace LeafDesktop;

internal static class Program
{
    [STAThread]
    static void Main()
    {
        ApplicationConfiguration.Initialize();
        Application.Run(new MainForm());
    }
}

internal sealed class MainForm : Form
{
    private readonly WebView2 _webView = new();

    private static readonly string LocalDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Leaf-app");
    private static readonly string RoamingDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Leaf-app");
    private static readonly string WebOverrideDir = Path.Combine(LocalDir, "web");
    private static readonly string WindowStateFile = Path.Combine(RoamingDir, "window.json");
    private static readonly string LegacyWindowStateFile = Path.Combine(LocalDir, "window.json");
    private static readonly string UpdateSourceFile = Path.Combine(RoamingDir, "update-source.json");
    private static readonly string LegacyUpdateSourceFile = Path.Combine(LocalDir, "update-source.json");

    private const string ManifestDefault =
        "https://raw.githubusercontent.com/wgfy-5903/Leaf-app/main/releases/leaf-update.json";
    private const string ReleasesLatest =
        "https://api.github.com/repos/wgfy-5903/Leaf-app/releases/latest";

    private readonly List<string> _tileItems = new();
    private int _tileIndex = 0;
    private System.Threading.Timer? _tileTimer;

    public MainForm()
    {
        // WinForms 窗体未显式指定 Icon 时会用内置默认灰黑方块图标，
        // 覆盖任务栏与标题栏；这里显式加载 Leaf 自己的多尺寸 ICO
        try
        {
            using var iconStream = typeof(MainForm).Assembly.GetManifestResourceStream("LeafDesktop.leaf-icon.ico");
            if (iconStream != null) Icon = new Icon(iconStream);
        }
        catch { }
        Text = "Leaf.";
        MinimumSize = new Size(960, 640);
        BackColor = System.Drawing.Color.FromArgb(245, 243, 238);
        LoadWindowState();
        Controls.Add(_webView);
        _webView.Dock = DockStyle.Fill;
        Shown += MainForm_Shown;
    }

    /* ---------- 窗口尺寸记忆 ---------- */
    private static string ReadConfig(string preferred, string legacy)
    {
        if (File.Exists(preferred)) return File.ReadAllText(preferred);
        if (File.Exists(legacy))
        {
            var text = File.ReadAllText(legacy);
            try { Directory.CreateDirectory(RoamingDir); File.WriteAllText(preferred, text); } catch { }
            return text;
        }
        return "";
    }

    private void LoadWindowState()
    {
        try
        {
            var cfg = ReadConfig(WindowStateFile, LegacyWindowStateFile);
            if (!string.IsNullOrEmpty(cfg))
            {
                using var doc = JsonDocument.Parse(cfg);
                var r = doc.RootElement;
                int defaultsVersion = r.TryGetProperty("defaultsVersion", out var dv) ? dv.GetInt32() : 1;
                if (defaultsVersion >= 3)
                {
                    int w = r.GetProperty("width").GetInt32();
                    int h = r.GetProperty("height").GetInt32();
                    int x = r.GetProperty("x").GetInt32();
                    int y = r.GetProperty("y").GetInt32();
                    bool maximized = r.TryGetProperty("maximized", out var mx) && mx.GetBoolean();
                    var area = Screen.FromPoint(new Point(x + 40, y + 40)).WorkingArea;
                    if (w >= 960 && h >= 640 && area.Width >= 960 && area.Height >= 640)
                    {
                        w = Math.Min(w, area.Width); h = Math.Min(h, area.Height);
                        x = Math.Max(area.Left, Math.Min(x, area.Right - w));
                        y = Math.Max(area.Top, Math.Min(y, area.Bottom - h));
                        StartPosition = FormStartPosition.Manual;
                        Location = new Point(x, y); Size = new Size(w, h);
                        if (maximized) WindowState = FormWindowState.Maximized;
                        return;
                    }
                }
            }
        }
        catch { }
        // 默认 1440×900：与 MD2 桌面设计稿一致，仍为非全屏；小于屏幕时收敛到工作区
        var work = Screen.PrimaryScreen?.WorkingArea ?? new Rectangle(0, 0, 1440, 900);
        StartPosition = FormStartPosition.CenterScreen;
        Size = new Size(Math.Min(1440, work.Width), Math.Min(900, work.Height));
    }

    protected override void OnClosed(EventArgs e)
    {
        try
        {
            var rect = WindowState == FormWindowState.Normal ? Bounds : RestoreBounds;
            Directory.CreateDirectory(RoamingDir);
            var state = new { defaultsVersion = 3, width = rect.Width, height = rect.Height,
                              x = rect.X, y = rect.Y, maximized = WindowState == FormWindowState.Maximized };
            File.WriteAllText(WindowStateFile, JsonSerializer.Serialize(state));
        }
        catch { }
        _tileTimer?.Dispose();
        base.OnClosed(e);
    }

    /* ---------- WebView2 宿主 ---------- */
    private string AppDir => AppContext.BaseDirectory;
    private string WebRoot => File.Exists(Path.Combine(WebOverrideDir, "index.html"))
        ? WebOverrideDir : Path.Combine(AppDir, "app");

    private async void MainForm_Shown(object? sender, EventArgs e)
    {
        try
        {
            var userData = Path.Combine(LocalDir, "WebView2Data");
            Directory.CreateDirectory(userData);
            var env = await CoreWebView2Environment.CreateAsync(userDataFolder: userData);
            await _webView.EnsureCoreWebView2Async(env);
            // 注入原生应用版本，页面在版本落款下显示「应用版本 x.y.z」；Web 端无此注入故隐藏
            await _webView.CoreWebView2.AddScriptToExecuteOnDocumentCreatedAsync(
                "window.__LEAF_APP__=" + JsonSerializer.Serialize(new { platform = "Windows", version = AssemblyVersion().ToString() }) + ";");
            _webView.CoreWebView2.Settings.AreDevToolsEnabled = false;
            _webView.CoreWebView2.Settings.AreDefaultContextMenusEnabled = false;

            var index = Path.Combine(WebRoot, "index.html");
            if (!File.Exists(index))
            {
                MessageBox.Show($"找不到应用资源：\n{index}", "Leaf.", MessageBoxButtons.OK, MessageBoxIcon.Error);
                Close(); return;
            }
            _webView.CoreWebView2.SetVirtualHostNameToFolderMapping("leaf.local", WebRoot,
                CoreWebView2HostResourceAccessKind.Allow);
            _webView.CoreWebView2.WebMessageReceived += CoreWebView2_WebMessageReceived;
            _webView.CoreWebView2.Navigate("https://leaf.local/index.html");
            _tileTimer = new System.Threading.Timer(_ => { try { BeginInvoke(new Action(UpdateLiveTile)); } catch { } },
                null, TimeSpan.FromMinutes(15), TimeSpan.FromMinutes(15));
        }
        catch (Exception ex)
        {
            MessageBox.Show($"启动失败：\n{ex.Message}", "Leaf.", MessageBoxButtons.OK, MessageBoxIcon.Error);
            Close();
        }
    }

    private void Reply(string json)
    {
        try { _webView.CoreWebView2?.PostWebMessageAsString(json); } catch { }
    }

    /* ---------- 动态磁贴：每日回顾，中/宽/大三尺寸，定时轮换 ---------- */
    private static string XmlEsc(string s)
    {
        return System.Security.SecurityElement.Escape(s ?? "") ?? "";
    }

    private void UpdateLiveTile()
    {
        try
        {
            var updater = TileUpdateManager.CreateTileUpdaterForApplication();
            var text = _tileItems.Count > 0
                ? _tileItems[_tileIndex++ % _tileItems.Count]
                : "一叶落地，一念生根。";
            var shortText = text.Length > 92 ? text.Substring(0, 92) + "…" : text;
            var xml =
                "<tile><visual>" +
                "<binding template=\"TileSquare71x71IconWithBadge\"><image id=\"1\" src=\"ms-appx:///app/Tiles/Square71x71Logo.png\" alt=\"Leaf.\"/></binding>" +
                "<binding template=\"TileSquare150x150Text04\" branding=\"name\"><text id=\"1\">" + XmlEsc(shortText) + "</text></binding>" +
                "<binding template=\"TileWide310x150Text04\" branding=\"name\"><text id=\"1\">" + XmlEsc(shortText) + "</text></binding>" +
                "<binding template=\"TileSquare310x310Text09\" branding=\"name\"><text id=\"1\">每日回顾</text><text id=\"2\">" + XmlEsc(text) + "</text></binding>" +
                "</visual></tile>";
            var doc = new XmlDocument();
            doc.LoadXml(xml);
            updater.Update(new TileNotification(doc));
        }
        catch { /* 非 MSIX 环境不支持动态磁贴，静默跳过 */ }
    }

    /* ---------- 宿主消息分派 ---------- */
    private void CoreWebView2_WebMessageReceived(object? sender, CoreWebView2WebMessageReceivedEventArgs e)
    {
        var raw = e.WebMessageAsJson;
        if (string.IsNullOrEmpty(raw)) return;
        JsonDocument doc;
        try { doc = JsonDocument.Parse(raw); } catch { return; }
        using (doc)
        {
            var r = doc.RootElement;
            if (r.ValueKind == JsonValueKind.String && r.GetString() == "checkUpdate")
            {
                _ = CheckUpdateAsync();
                return;
            }
            if (r.ValueKind == JsonValueKind.Object && r.TryGetProperty("type", out var t))
            {
                var kind = t.GetString();
                if (kind == "tileData" && r.TryGetProperty("items", out var items) && items.ValueKind == JsonValueKind.Array)
                {
                    _tileItems.Clear();
                    foreach (var it in items.EnumerateArray())
                    {
                        var s = it.GetString();
                        if (!string.IsNullOrWhiteSpace(s)) _tileItems.Add(s!);
                    }
                    UpdateLiveTile();
                }
            }
        }
    }

    /* ---------- 双线更新：APP 版本 + Web Core 版本各自独立判断 ---------- */
    private static Version AssemblyVersion()
    {
        var v = typeof(MainForm).Assembly.GetName().Version;
        return v == null ? new Version(1, 0, 0) : new Version(v.Major, v.Minor, v.Build);
    }

    private static Version? ParseVersion(string s)
    {
        var m = Regex.Match(s ?? "", @"(\d+)\.(\d+)\.(\d+)");
        return m.Success ? new Version(int.Parse(m.Groups[1].Value), int.Parse(m.Groups[2].Value), int.Parse(m.Groups[3].Value)) : null;
    }

    private Version? CurrentHtmlCore()
    {
        try
        {
            var html = File.ReadAllText(Path.Combine(WebRoot, "index.html"));
            return ParseVersion(Regex.Match(html, @"htmlcore-(\d+\.\d+\.\d+)").Value);
        }
        catch { return null; }
    }

    private string ReleasesUrl()
    {
        var sourceCfg = ReadConfig(UpdateSourceFile, LegacyUpdateSourceFile);
        if (!string.IsNullOrEmpty(sourceCfg))
        {
            try
            {
                using var cfg = JsonDocument.Parse(sourceCfg);
                if (cfg.RootElement.TryGetProperty("api", out var u) &&
                    Uri.IsWellFormedUriString(u.GetString(), UriKind.Absolute)) return u.GetString()!;
            }
            catch { }
        }
        return ReleasesLatest;
    }

    private async Task<HttpResponseMessage> GetAssetAsync(HttpClient http, string? apiUrl, string? browserUrl)
    {
        Exception? last = null;
        foreach (var u in new[] { apiUrl, browserUrl })
        {
            if (string.IsNullOrEmpty(u)) continue;
            try
            {
                using var req = new HttpRequestMessage(HttpMethod.Get, u);
                req.Headers.Accept.Add(new System.Net.Http.Headers.MediaTypeWithQualityHeaderValue("application/octet-stream"));
                var resp = await http.SendAsync(req);
                resp.EnsureSuccessStatusCode();
                return resp;
            }
            catch (Exception ex) { last = ex; }
        }
        throw last ?? new Exception("无法下载更新资产");
    }

    private async Task CheckUpdateAsync()
    {
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(60) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("LeafDesktop/1.0");
            // 全链路只用 api.github.com（避开 raw.githubusercontent.com 与偶发被代理掐断的直链）
            var latestUrl = ReleasesUrl();
            using var rel = JsonDocument.Parse(await http.GetStringAsync(latestUrl));
            var assets = rel.RootElement.TryGetProperty("assets", out var a) ? a : default;
            string? AssetUrl(string name)
            {
                if (assets.ValueKind != JsonValueKind.Array) return null;
                foreach (var it in assets.EnumerateArray())
                    if (it.TryGetProperty("name", out var n) && n.GetString() == name
                        && it.TryGetProperty("browser_download_url", out var u)) return u.GetString();
                return null;
            }
            string? AssetApiUrl(string name)
            {
                if (assets.ValueKind != JsonValueKind.Array) return null;
                foreach (var it in assets.EnumerateArray())
                    if (it.TryGetProperty("name", out var n) && n.GetString() == name
                        && it.TryGetProperty("id", out var id)) return ReleasesUrl().Replace("/releases/latest", "/releases/assets/" + id.GetRawText());
                return null;
            }
            string? manifestApi = AssetApiUrl("leaf-update.json"), manifestWeb = AssetUrl("leaf-update.json");
            if (string.IsNullOrEmpty(manifestApi) && string.IsNullOrEmpty(manifestWeb))
                throw new Exception("最新版本未附带版本清单 leaf-update.json");
            string manifestText;
            using (var r = await GetAssetAsync(http, manifestApi, manifestWeb))
                manifestText = await r.Content.ReadAsStringAsync();
            using var mf = JsonDocument.Parse(manifestText);
            var root = mf.RootElement;
            // 按版本线定位 Release 资产：mobile/web 的 Release 不带 MSIX，desktop 的 Release 不带 APK
            var desktopTag = root.TryGetProperty("desktopTag", out var dt) ? dt.GetString() : null;
            JsonDocument appRel = rel;
            if (!string.IsNullOrEmpty(desktopTag) && latestUrl.Contains("/releases/latest"))
            {
                try
                {
                    var tagUrl = latestUrl.Replace("/releases/latest", "/releases/tags/" + Uri.EscapeDataString(desktopTag));
                    appRel = JsonDocument.Parse(await http.GetStringAsync(tagUrl));
                }
                catch { }
            }
            assets = appRel.RootElement.TryGetProperty("assets", out var a2) ? a2 : assets;
            var appVer = ParseVersion(root.TryGetProperty("desktop", out var d) ? d.GetString() ?? "" : "");
            var coreVer = ParseVersion(root.TryGetProperty("htmlcore", out var c) ? c.GetString() ?? "" : "");
            var curApp = AssemblyVersion();
            var curCore = CurrentHtmlCore();
            var needApp = appVer != null && appVer > curApp;
            var needCore = coreVer != null && (curCore == null || coreVer > curCore);

            if (!needApp && !needCore)
            {
                Reply("{\"type\":\"updateLatest\",\"version\":\"Desktop " + curApp + " / Web Core " + curCore + "\"}");
                return;
            }

            if (needApp)
            {
                string? api = AssetApiUrl("Leaf-app.msix"), web = AssetUrl("Leaf-app.msix");
                if (string.IsNullOrEmpty(api) && string.IsNullOrEmpty(web)) throw new Exception("最新版本未附带 Leaf-app.msix");
                http.Timeout = TimeSpan.FromSeconds(180);
                var temp = Path.Combine(Path.GetTempPath(), "Leaf-app-" + appVer + ".msix");
                using (var resp = await GetAssetAsync(http, api, web))
                using (var fs = File.Create(temp))
                    await resp.Content.CopyToAsync(fs);
                System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(temp) { UseShellExecute = true });
                Reply("{\"type\":\"updateReady\",\"version\":\"Desktop " + appVer +
                      (needCore ? " + Web Core " + coreVer : "") + "\"}");
                return;
            }

            // 仅 Web Core 更新：下载新 index.html 到本机覆盖目录并重载，无需重装 APP
            var coreAsset = root.TryGetProperty("htmlcoreAsset", out var ca) ? ca.GetString() : "leaf-index.html";
            string? coreApi = AssetApiUrl(coreAsset ?? "leaf-index.html"), coreWeb = AssetUrl(coreAsset ?? "leaf-index.html");
            if (string.IsNullOrEmpty(coreApi) && string.IsNullOrEmpty(coreWeb))
                throw new Exception("最新版本未附带 Web Core 资产 " + coreAsset);
            http.Timeout = TimeSpan.FromSeconds(120);
            string newHtml;
            using (var resp = await GetAssetAsync(http, coreApi, coreWeb))
                newHtml = await resp.Content.ReadAsStringAsync();
            if (!newHtml.Contains("leaf-build")) throw new Exception("下载的核心文件无效");
            Directory.CreateDirectory(WebOverrideDir);
            foreach (var f in Directory.GetFiles(Path.Combine(AppDir, "app"), "*", SearchOption.AllDirectories))
            {
                var relPath = Path.GetRelativePath(Path.Combine(AppDir, "app"), f);
                var dst = Path.Combine(WebOverrideDir, relPath);
                if (!File.Exists(dst)) { Directory.CreateDirectory(Path.GetDirectoryName(dst)!); File.Copy(f, dst, true); }
            }
            File.WriteAllText(Path.Combine(WebOverrideDir, "index.html"), newHtml);
            Reply("{\"type\":\"webcoreUpdated\",\"version\":\"Web Core " + coreVer + "\"}");
            _webView.CoreWebView2?.Reload();
        }
        catch (Exception ex)
        {
            var reason = ex.Message.Contains("404") ? "仓库尚未发布正式版本"
                : (ex.Message.Contains("Timeout") || ex.Message.Contains("canceled"))
                    ? "连接更新服务器超时，请检查网络后重试" : ex.Message;
            Reply("{\"type\":\"updateError\",\"message\":\"" +
                  reason.Replace("\\", "\\\\").Replace("\"", "\\\"").Replace("\r", " ").Replace("\n", " ") + "\"}");
        }
    }
}
