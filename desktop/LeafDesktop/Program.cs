using System;
using System.Drawing;
using System.IO;
using System.Net.Http;
using System.Text.Json;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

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

    // 偏好（窗口尺寸/更新源）放 Roaming，随用户配置文件漫游；WebView2 数据缓存放 Local
    private static readonly string LocalDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Leaf-app");
    private static readonly string RoamingDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Leaf-app");
    private static readonly string WindowStateFile = Path.Combine(RoamingDir, "window.json");
    private static readonly string LegacyWindowStateFile = Path.Combine(LocalDir, "window.json");
    private static readonly string UpdateSourceFile = Path.Combine(RoamingDir, "update-source.json");
    private static readonly string LegacyUpdateSourceFile = Path.Combine(LocalDir, "update-source.json");

    // 优先读 Roaming；若是 1.0.4 留在 Local 的旧配置，自动迁移到 Roaming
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
    private static readonly string ApiDefault = "https://api.github.com/repos/wgfy-5903/Leaf-app/releases/latest";

    public MainForm()
    {
        Text = "Leaf.";
        MinimumSize = new Size(960, 640);
        BackColor = System.Drawing.Color.FromArgb(245, 243, 238); // 暖米纸底
        LoadWindowState();

        Controls.Add(_webView);
        _webView.Dock = DockStyle.Fill;

        Shown += MainForm_Shown;
    }

    /* ---------- 窗口尺寸记忆 ---------- */
    private void LoadWindowState()
    {
        try
        {
            var cfg = ReadConfig(WindowStateFile, LegacyWindowStateFile);
            if (!string.IsNullOrEmpty(cfg))
            {
                using var doc = JsonDocument.Parse(cfg);
                var r = doc.RootElement;
                // 默认尺寸代次：旧版（无此字段）记录的 1280×800 不再套用，避免升级后窗口仍显小
                int defaultsVersion = r.TryGetProperty("defaultsVersion", out var dv) ? dv.GetInt32() : 1;
                if (defaultsVersion < 2) throw new FormatException("outdated defaults");
                int w = r.GetProperty("width").GetInt32();
                int h = r.GetProperty("height").GetInt32();
                int x = r.GetProperty("x").GetInt32();
                int y = r.GetProperty("y").GetInt32();
                bool maximized = r.TryGetProperty("maximized", out var mx) && mx.GetBoolean();
                var area = Screen.FromPoint(new Point(x + 40, y + 40)).WorkingArea;
                if (w >= 960 && h >= 640 && area.Width >= 960 && area.Height >= 640)
                {
                    w = Math.Min(w, area.Width);
                    h = Math.Min(h, area.Height);
                    x = Math.Max(area.Left, Math.Min(x, area.Right - w));
                    y = Math.Max(area.Top, Math.Min(y, area.Bottom - h));
                    StartPosition = FormStartPosition.Manual;
                    Location = new Point(x, y);
                    Size = new Size(w, h);
                    if (maximized) WindowState = FormWindowState.Maximized;
                    return;
                }
            }
        }
        catch { /* 配置损坏则回默认，不影响启动 */ }

        // 默认 1600×960：适配 1920×1080 等大屏，仍为非全屏；小于屏幕时收敛到工作区
        var work = Screen.PrimaryScreen?.WorkingArea ?? new Rectangle(0, 0, 1600, 960);
        int dw = Math.Min(1600, work.Width), dh = Math.Min(960, work.Height);
        StartPosition = FormStartPosition.CenterScreen;
        Size = new Size(dw, dh);
    }

    protected override void OnClosed(EventArgs e)
    {
        try
        {
            var rect = WindowState == FormWindowState.Normal ? Bounds : RestoreBounds;
            Directory.CreateDirectory(RoamingDir);
            var state = new { defaultsVersion = 2, width = rect.Width, height = rect.Height, x = rect.X, y = rect.Y,
                              maximized = WindowState == FormWindowState.Maximized };
            File.WriteAllText(WindowStateFile, JsonSerializer.Serialize(state));
        }
        catch { /* 写不进去就算了，绝不阻塞退出 */ }
        base.OnClosed(e);
    }

    /* ---------- WebView2 宿主 ---------- */
    private async void MainForm_Shown(object? sender, EventArgs e)
    {
        try
        {
            var userData = Path.Combine(LocalDir, "WebView2Data");
            Directory.CreateDirectory(userData);

            var env = await CoreWebView2Environment.CreateAsync(userDataFolder: userData);
            await _webView.EnsureCoreWebView2Async(env);

            _webView.CoreWebView2.Settings.AreDevToolsEnabled = false;
            _webView.CoreWebView2.Settings.AreDefaultContextMenusEnabled = false;

            var appDir = AppContext.BaseDirectory;
            var index = Path.Combine(appDir, "app", "index.html");
            if (!File.Exists(index))
            {
                MessageBox.Show($"找不到应用资源：\n{index}", "Leaf.",
                    MessageBoxButtons.OK, MessageBoxIcon.Error);
                Close();
                return;
            }

            _webView.CoreWebView2.SetVirtualHostNameToFolderMapping(
                "leaf.local", Path.Combine(appDir, "app"),
                CoreWebView2HostResourceAccessKind.Allow);

            _webView.CoreWebView2.WebMessageReceived += CoreWebView2_WebMessageReceived;
            _webView.CoreWebView2.Navigate("https://leaf.local/index.html");
        }
        catch (Exception ex)
        {
            MessageBox.Show($"启动失败：\n{ex.Message}", "Leaf.",
                MessageBoxButtons.OK, MessageBoxIcon.Error);
            Close();
        }
    }

    private void Reply(string json)
    {
        try { _webView.CoreWebView2?.PostWebMessageAsString(json); } catch { }
    }

    /* ---------- 应用内手动检查更新（不点不联网） ---------- */
    private async void CoreWebView2_WebMessageReceived(object? sender, CoreWebView2WebMessageReceivedEventArgs e)
    {
        var raw = e.WebMessageAsJson;
        if (string.IsNullOrEmpty(raw)) return;
        var msg = raw;
        try
        {
            using var parsed = JsonDocument.Parse(raw);
            if (parsed.RootElement.ValueKind == JsonValueKind.String)
                msg = parsed.RootElement.GetString() ?? "";
        }
        catch { }
        if (msg != "checkUpdate") return;
        try
        {
            var current = AssemblyVersion();
            var api = ApiDefault;
            var sourceCfg = ReadConfig(UpdateSourceFile, LegacyUpdateSourceFile);
            if (!string.IsNullOrEmpty(sourceCfg))
            {
                using var cfg = JsonDocument.Parse(sourceCfg);
                if (cfg.RootElement.TryGetProperty("api", out var u) && Uri.IsWellFormedUriString(u.GetString(), UriKind.Absolute))
                    api = u.GetString()!;
            }

            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("LeafDesktop/1.0");
            var json = await http.GetStringAsync(api);
            using var rel = JsonDocument.Parse(json);
            var root = rel.RootElement;
            var tag = root.TryGetProperty("tag_name", out var t) ? t.GetString() ?? "" : "";
            var latest = ParseVersion(tag);
            if (latest == null || latest <= current)
            {
                Reply("{\"type\":\"updateLatest\",\"version\":\"" + current + "\"}");
                return;
            }

            string? url = null;
            if (root.TryGetProperty("assets", out var assets) && assets.ValueKind == JsonValueKind.Array)
            {
                foreach (var a in assets.EnumerateArray())
                {
                    if (a.TryGetProperty("name", out var n) && n.GetString() == "Leaf-app.msix"
                        && a.TryGetProperty("browser_download_url", out var d))
                    { url = d.GetString(); break; }
                }
            }
            if (string.IsNullOrEmpty(url))
            {
                Reply("{\"type\":\"updateError\",\"message\":\"最新版本未附带 Leaf-app.msix 安装包\"}");
                return;
            }

            var temp = Path.Combine(Path.GetTempPath(), "Leaf-app-" + latest + ".msix");
            // API 请求 10s 快速失败；安装包下载放宽到 180s，兼容慢速网络
            http.Timeout = TimeSpan.FromSeconds(180);
            using (var resp = await http.GetAsync(url))
            {
                resp.EnsureSuccessStatusCode();
                using var fs = File.Create(temp);
                await resp.Content.CopyToAsync(fs);
            }
            // 走本机 App Installer（与双击安装同一路径，证书已信任即可一键升级）
            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(temp)
            { UseShellExecute = true });
            Reply("{\"type\":\"updateReady\",\"version\":\"" + latest + "\"}");
        }
        catch (Exception ex)
        {
            var reason = ex.Message.Contains("404") ? "仓库尚未发布正式 Release" : ex.Message;
            Reply("{\"type\":\"updateError\",\"message\":\"" +
                  reason.Replace("\\", "\\\\").Replace("\"", "\\\"").Replace("\r", " ").Replace("\n", " ") +
                  "\"}");
        }
    }

    private static Version AssemblyVersion()
    {
        var v = typeof(MainForm).Assembly.GetName().Version;
        return v == null ? new Version(1, 0, 0) : new Version(v.Major, v.Minor, v.Build);
    }

    private static Version? ParseVersion(string tag)
    {
        var m = System.Text.RegularExpressions.Regex.Match(tag, @"(\d+)\.(\d+)\.(\d+)");
        if (!m.Success) return null;
        return new Version(int.Parse(m.Groups[1].Value), int.Parse(m.Groups[2].Value), int.Parse(m.Groups[3].Value));
    }
}
