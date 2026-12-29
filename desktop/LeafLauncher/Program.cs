using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace LeafLauncher
{
    internal static class Program
    {
        [STAThread]
        static void Main(string[] args)
        {
            if (args.Length > 0 && args[0].Equals("--uninstall", StringComparison.OrdinalIgnoreCase))
            {
                Uninstall();
                return;
            }
            ApplicationConfiguration.Initialize();
            Application.Run(new InstallerForm());
        }

        [DllImport("user32.dll", CharSet = CharSet.Auto)]
        private static extern IntPtr SendMessageTimeout(IntPtr hWnd, uint Msg, IntPtr wParam,
            string lParam, uint fuFlags, uint uTimeout, out IntPtr lpdwResult);

        private static void BroadcastEnvironment()
        {
            SendMessageTimeout(new IntPtr(0xffff), 0x001A, IntPtr.Zero, "Environment", 2, 2000, out _);
        }

        private static void AddToPath(string dir)
        {
            var raw = Environment.GetEnvironmentVariable("Path", EnvironmentVariableTarget.User) ?? "";
            var parts = raw.Split(new[] { ';' }, StringSplitOptions.RemoveEmptyEntries);
            foreach (var p in parts)
                if (string.Equals(p.TrimEnd('\\'), dir.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase)) return;
            var list = new System.Collections.Generic.List<string>(parts);
            list.Add(dir);
            Environment.SetEnvironmentVariable("Path", string.Join(";", list), EnvironmentVariableTarget.User);
            BroadcastEnvironment();
        }

        private static void RemoveFromPath(string dir)
        {
            var raw = Environment.GetEnvironmentVariable("Path", EnvironmentVariableTarget.User) ?? "";
            var parts = raw.Split(new[] { ';' }, StringSplitOptions.RemoveEmptyEntries);
            var kept = new System.Collections.Generic.List<string>();
            foreach (var p in parts)
                if (!string.Equals(p.TrimEnd('\\'), dir.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase))
                    kept.Add(p);
            Environment.SetEnvironmentVariable("Path", string.Join(";", kept), EnvironmentVariableTarget.User);
            BroadcastEnvironment();
        }

        private static void CreateShortcut(string lnkPath, string targetExe, string workDir)
        {
            Type t = Type.GetTypeFromProgID("WScript.Shell");
            if (t == null) return;
            dynamic shell = Activator.CreateInstance(t);
            dynamic lnk = shell.CreateShortcut(lnkPath);
            lnk.TargetPath = targetExe;
            lnk.WorkingDirectory = workDir;
            lnk.IconLocation = targetExe + ",0";
            lnk.Description = "Leaf. — 一叶落地，一念生根";
            lnk.Save();
        }

        internal static void Install(string dir, bool addPath, bool desktop, bool startMenu, Action<string> progress)
        {
            progress("正在解压 Leaf. …");
            using (var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("LeafLauncher.payload.zip"))
            {
                if (stream == null) throw new Exception("安装包缺少应用载荷");
                Directory.CreateDirectory(dir);
                using (var ms = new MemoryStream())
                {
                    stream.CopyTo(ms);
                    ms.Position = 0;
                    using (var zip = new ZipArchive(ms, ZipArchiveMode.Read))
                    {
                        int idx = 0, total = zip.Entries.Count;
                        foreach (var entry in zip.Entries)
                        {
                            var dest = Path.GetFullPath(Path.Combine(dir, entry.FullName));
                            if (!dest.StartsWith(Path.GetFullPath(dir) + Path.DirectorySeparatorChar,
                                StringComparison.OrdinalIgnoreCase) &&
                                !string.Equals(dest, Path.GetFullPath(dir), StringComparison.OrdinalIgnoreCase))
                                throw new Exception("压缩包包含非法路径");
                            if (entry.FullName.EndsWith("/") || entry.FullName.EndsWith("\\"))
                                Directory.CreateDirectory(dest);
                            else
                            {
                                Directory.CreateDirectory(Path.GetDirectoryName(dest)!);
                                entry.ExtractToFile(dest, true);
                            }
                            idx++;
                            if (idx % 5 == 0 || idx == total)
                                progress("正在解压 Leaf. … " + idx + " / " + total);
                        }
                    }
                }
            }
            var exe = Path.Combine(dir, "LeafDesktop.exe");
            if (!File.Exists(exe)) throw new Exception("解压后未找到 LeafDesktop.exe");

            if (addPath)
            {
                progress("正在添加到 PATH …");
                AddToPath(dir);
            }
            if (desktop)
            {
                progress("正在创建桌面快捷方式 …");
                var desktopDir = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
                CreateShortcut(Path.Combine(desktopDir, "Leaf..lnk"), exe, dir);
            }
            if (startMenu)
            {
                progress("正在创建开始菜单快捷方式 …");
                var menuDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), "Leaf.");
                Directory.CreateDirectory(menuDir);
                CreateShortcut(Path.Combine(menuDir, "Leaf..lnk"), exe, dir);
                CreateShortcut(Path.Combine(menuDir, "卸载 Leaf..lnk"),
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.System), "cmd.exe"),
                    dir);
                // 卸载快捷方式改为直接调用 launcher --uninstall
                Type t = Type.GetTypeFromProgID("WScript.Shell");
                if (t != null)
                {
                    dynamic shell = Activator.CreateInstance(t);
                    dynamic lnk = shell.CreateShortcut(Path.Combine(menuDir, "卸载 Leaf..lnk"));
                    lnk.TargetPath = Process.GetCurrentProcess().MainModule?.FileName ?? exe;
                    lnk.Arguments = "--uninstall --dir \"" + dir + "\"";
                    lnk.WorkingDirectory = dir;
                    lnk.Description = "卸载 Leaf.";
                    lnk.Save();
                }
            }
            progress("安装完成");
        }

        private static void Uninstall(string dir = null, Action<string> progress = null)
        {
            var args = Environment.GetCommandLineArgs();
            for (int i = 0; i < args.Length - 1; i++)
                if (args[i] == "--dir") dir = args[i + 1];
            if (string.IsNullOrEmpty(dir))
                dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Leaf-app");
            bool ok = true;
            try { RemoveFromPath(dir); } catch { ok = false; }
            try
            {
                var desktopDir = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
                var f = Path.Combine(desktopDir, "Leaf..lnk");
                if (File.Exists(f)) File.Delete(f);
                var menuDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), "Leaf.");
                if (Directory.Exists(menuDir)) Directory.Delete(menuDir, true);
            }
            catch { ok = false; }
            try
            {
                if (Directory.Exists(dir)) Directory.Delete(dir, true);
            }
            catch { ok = false; }
            MessageBox.Show(ok ? "Leaf. 已卸载。" : "Leaf. 已卸载，但部分文件可能正被占用，请手动删除：" + dir,
                "Leaf. 卸载", MessageBoxButtons.OK, MessageBoxIcon.Information);
        }
    }

    internal sealed class InstallerForm : Form
    {
        private readonly TextBox _dirBox;
        private readonly CheckBox _pathBox, _desktopBox, _menuBox, _launchBox;
        private readonly Button _browseBtn, _installBtn, _cancelBtn;
        private readonly Label _status;
        private readonly ProgressBar _bar;
        private bool _busy, _done;

        public InstallerForm()
        {
            try
            {
                using var s = typeof(InstallerForm).Assembly.GetManifestResourceStream("LeafLauncher.leaf-icon.ico");
                if (s != null) Icon = new Icon(s);
            }
            catch { }
            Text = "安装 Leaf.";
            Size = new Size(520, 400);
            MinimumSize = Size;
            MaximumSize = Size;
            StartPosition = FormStartPosition.CenterScreen;
            FormBorderStyle = FormBorderStyle.FixedDialog;
            BackColor = Color.FromArgb(0xF5, 0xF3, 0xEE);
            Font = new Font("Noto Serif SC", 10F, FontStyle.Regular, GraphicsUnit.Point);
            ForeColor = Color.FromArgb(0x30, 0x2C, 0x24);

            var title = new Label { Text = "安装 Leaf.", Font = new Font("Noto Serif SC", 20F, FontStyle.Regular),
                ForeColor = Color.FromArgb(0x2F, 0x9E, 0x9E), Location = new Point(30, 24), AutoSize = true };
            var sub = new Label { Text = "一叶落地，一念生根 · 离线卡片式 Markdown 笔记",
                Font = new Font("Noto Serif SC", 9F), ForeColor = Color.FromArgb(0x8B, 0x88, 0x7F),
                Location = new Point(30, 60), AutoSize = true };
            var sep = new Panel { BackColor = Color.FromArgb(0xDD, 0xD8, 0xCD),
                Location = new Point(30, 88), Size = new Size(460, 1) };

            var pathLabel = new Label { Text = "安装位置", Location = new Point(30, 108), AutoSize = true };
            _dirBox = new TextBox { Location = new Point(30, 132), Size = new Size(360, 28),
                Text = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Leaf-app"),
                BackColor = Color.White, BorderStyle = BorderStyle.FixedSingle };
            _browseBtn = new Button { Text = "浏览…", Location = new Point(398, 132), Size = new Size(92, 28),
                FlatStyle = FlatStyle.Flat, BackColor = Color.White };
            _browseBtn.FlatAppearance.BorderColor = Color.FromArgb(0xDD, 0xD8, 0xCD);
            _browseBtn.Click += (s, e) => { using var dlg = new FolderBrowserDialog { Description = "选择 Leaf. 安装位置" };
                if (dlg.ShowDialog(this) == DialogResult.OK) _dirBox.Text = dlg.SelectedPath; };

            _pathBox = new CheckBox { Text = "添加到 PATH（可在命令行或运行框启动 launcher）",
                Location = new Point(30, 178), Size = new Size(460, 24), Checked = true };
            _desktopBox = new CheckBox { Text = "创建桌面快捷方式",
                Location = new Point(30, 206), Size = new Size(460, 24), Checked = true };
            _menuBox = new CheckBox { Text = "创建开始菜单快捷方式（含卸载入口）",
                Location = new Point(30, 234), Size = new Size(460, 24), Checked = true };
            _launchBox = new CheckBox { Text = "安装完成后立即启动 Leaf.",
                Location = new Point(30, 262), Size = new Size(460, 24), Checked = true, Visible = false };

            _status = new Label { Text = "", Location = new Point(30, 296), Size = new Size(460, 20),
                ForeColor = Color.FromArgb(0x8B, 0x88, 0x7F), AutoEllipsis = true };
            _bar = new ProgressBar { Location = new Point(30, 320), Size = new Size(460, 6),
                Minimum = 0, Maximum = 100, Value = 0, Style = ProgressBarStyle.Continuous,
                ForeColor = Color.FromArgb(0x2F, 0x9E, 0x9E) };

            _installBtn = new Button { Text = "安装", Location = new Point(330, 342), Size = new Size(92, 34),
                FlatStyle = FlatStyle.Flat, BackColor = Color.FromArgb(0x2F, 0x9E, 0x9E), ForeColor = Color.White };
            _installBtn.FlatAppearance.BorderSize = 0;
            _installBtn.Click += InstallBtn_Click;
            _cancelBtn = new Button { Text = "取消", Location = new Point(430, 342), Size = new Size(60, 34),
                FlatStyle = FlatStyle.Flat, BackColor = Color.White };
            _cancelBtn.FlatAppearance.BorderColor = Color.FromArgb(0xDD, 0xD8, 0xCD);
            _cancelBtn.Click += (s, e) => Close();

            Controls.AddRange(new Control[] { title, sub, sep, pathLabel, _dirBox, _browseBtn,
                _pathBox, _desktopBox, _menuBox, _launchBox, _status, _bar, _installBtn, _cancelBtn });
        }

        private void SetBusy(bool b)
        {
            _busy = b;
            _dirBox.Enabled = _browseBtn.Enabled = _pathBox.Enabled = _desktopBox.Enabled = _menuBox.Enabled = !b;
            _installBtn.Enabled = !b;
            _cancelBtn.Text = b ? "关闭" : "取消";
        }

        private async void InstallBtn_Click(object sender, EventArgs e)
        {
            if (_done) { Close(); return; }
            if (_busy) { Close(); return; }
            var dir = _dirBox.Text.Trim();
            if (string.IsNullOrEmpty(dir)) { MessageBox.Show("请选择安装位置"); return; }
            SetBusy(true);
            try
            {
                await Task.Run(() => LeafLauncher.Program.Install(dir, _pathBox.Checked, _desktopBox.Checked,
                    _menuBox.Checked, msg => BeginInvoke(new Action(() => { _status.Text = msg; _bar.Value = Math.Min(95, _bar.Value + 12); }))));
                _bar.Value = 100;
                _status.Text = "安装完成：" + dir;
                _installBtn.Text = "完成";
                _launchBox.Visible = true;
                _done = true;
                _installBtn.Enabled = true;
                _cancelBtn.Enabled = true;
            }
            catch (Exception ex)
            {
                _status.Text = "安装失败";
                MessageBox.Show("安装失败：" + ex.Message, "Leaf. 安装", MessageBoxButtons.OK, MessageBoxIcon.Error);
                SetBusy(false);
            }
        }

        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            if (_done && _launchBox.Checked)
            {
                try
                {
                    System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(
                        Path.Combine(_dirBox.Text.Trim(), "LeafDesktop.exe")) { UseShellExecute = true });
                }
                catch { }
            }
            base.OnFormClosing(e);
        }
    }
}
