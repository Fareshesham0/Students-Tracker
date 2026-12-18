using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace StudentRenewalSetup
{
    static class Program
    {
        [STAThread]
        static void Main()
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new SetupForm());
        }
    }

    public sealed class SetupForm : Form
    {
        private const string AppName = "Students Tracker";
        private const string AppVer = "3.1";
        private const string RepoZipUrl = "https://github.com/Fareshesham0/Students-Tracker/archive/refs/heads/main.zip";

        private readonly string baseDir;
        private readonly Label statusLabel;
        private readonly ProgressBar progressBar;
        private readonly TextBox logBox;
        private readonly CheckBox updateCheck;
        private readonly CheckBox shortcutCheck;
        private readonly Button primaryBtn;
        private readonly Button folderBtn;
        private readonly Button closeBtn;

        private bool running = false;
        private bool completed = false;
        private string installedExe = "";
        private string installedFolder = "";

        public SetupForm()
        {
            baseDir = AppDomain.CurrentDomain.BaseDirectory.TrimEnd('\\', '/');

            Text = AppName + " — Setup";
            ClientSize = new Size(560, 380);
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Color.FromArgb(24, 31, 38);
            ForeColor = Color.FromArgb(234, 241, 248);
            Font = new Font("Segoe UI", 9.5f);

            try
            {
                string ico = Path.Combine(baseDir, "assets", "logo.ico");
                if (File.Exists(ico)) Icon = new Icon(ico);
            }
            catch { }

            var title = new Label
            {
                Text = AppName,
                Font = new Font("Segoe UI", 16f, FontStyle.Bold),
                ForeColor = Color.White,
                Location = new Point(22, 18),
                AutoSize = true
            };

            var subtitle = new Label
            {
                Text = "Pulls the latest update from GitHub (when online), installs Java 21 if needed, and sets up the app here.",
                Font = new Font("Segoe UI", 9f),
                ForeColor = Color.FromArgb(159, 176, 189),
                Location = new Point(24, 52),
                Size = new Size(512, 34)
            };

            statusLabel = new Label
            {
                Text = "Ready to set up " + AppName + " in this folder.",
                Font = new Font("Segoe UI", 9.5f, FontStyle.Bold),
                ForeColor = Color.FromArgb(125, 188, 208),
                Location = new Point(24, 94),
                Size = new Size(512, 22)
            };

            progressBar = new ProgressBar
            {
                Location = new Point(24, 120),
                Size = new Size(512, 16),
                Style = ProgressBarStyle.Continuous,
                Minimum = 0,
                Maximum = 100,
                Value = 0
            };

            logBox = new TextBox
            {
                Location = new Point(24, 148),
                Size = new Size(512, 144),
                Multiline = true,
                ReadOnly = true,
                ScrollBars = ScrollBars.Vertical,
                BackColor = Color.FromArgb(16, 22, 28),
                ForeColor = Color.FromArgb(186, 202, 216),
                BorderStyle = BorderStyle.FixedSingle,
                Font = new Font("Consolas", 8.5f)
            };

            updateCheck = new CheckBox
            {
                Text = "Download latest update from GitHub (if online)",
                Checked = false,
                ForeColor = Color.FromArgb(220, 230, 240),
                Location = new Point(24, 304),
                AutoSize = true
            };

            shortcutCheck = new CheckBox
            {
                Text = "Create Desktop shortcut",
                Checked = true,
                ForeColor = Color.FromArgb(220, 230, 240),
                Location = new Point(352, 304),
                AutoSize = true
            };

            primaryBtn = new Button
            {
                Text = "Start Setup",
                Location = new Point(24, 334),
                Size = new Size(160, 32),
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(63, 122, 140),
                ForeColor = Color.White,
                Font = new Font("Segoe UI", 9.5f, FontStyle.Bold),
                Cursor = Cursors.Hand
            };
            primaryBtn.FlatAppearance.BorderSize = 0;
            primaryBtn.Click += async (s, e) => await OnPrimaryClick();

            folderBtn = new Button
            {
                Text = "Open App Folder",
                Location = new Point(196, 334),
                Size = new Size(138, 32),
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(44, 56, 68),
                ForeColor = Color.White,
                Visible = false,
                Cursor = Cursors.Hand
            };
            folderBtn.FlatAppearance.BorderSize = 0;
            folderBtn.Click += (s, e) =>
            {
                if (Directory.Exists(installedFolder))
                    Process.Start("explorer.exe", "\"" + installedFolder + "\"");
            };

            closeBtn = new Button
            {
                Text = "Close",
                Location = new Point(448, 334),
                Size = new Size(88, 32),
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(44, 56, 68),
                ForeColor = Color.White,
                Cursor = Cursors.Hand
            };
            closeBtn.FlatAppearance.BorderSize = 0;
            closeBtn.Click += (s, e) => Close();

            Controls.AddRange(new Control[]
            {
                title, subtitle, statusLabel, progressBar, logBox,
                updateCheck, shortcutCheck, primaryBtn, folderBtn, closeBtn
            });

            FormClosing += (s, e) =>
            {
                if (running)
                {
                    MessageBox.Show(this, "Setup is still running. Please wait a moment for it to finish.",
                        AppName + " — Setup", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    e.Cancel = true;
                }
            };
        }

        private async Task OnPrimaryClick()
        {
            if (completed)
            {
                if (File.Exists(installedExe))
                {
                    Process.Start(new ProcessStartInfo(installedExe) { UseShellExecute = true });
                    Close();
                }
                return;
            }
            if (running) return;
            await RunSetupAsync();
        }

        private void SetStatus(string text, int pct)
        {
            if (InvokeRequired) { BeginInvoke((Action)(() => SetStatus(text, pct))); return; }
            statusLabel.Text = text;
            if (pct >= 0 && pct <= 100) progressBar.Value = pct;
        }

        private void Log(string line)
        {
            if (InvokeRequired) { BeginInvoke((Action)(() => Log(line))); return; }
            if (!string.IsNullOrEmpty(line))
            {
                logBox.AppendText(line + Environment.NewLine);
            }
        }

        private async Task RunSetupAsync()
        {
            running = true;
            primaryBtn.Enabled = false;
            updateCheck.Enabled = false;
            shortcutCheck.Enabled = false;
            closeBtn.Enabled = false;
            logBox.Clear();

            string tempWork = Path.Combine(Path.GetTempPath(), "srr_setup_" + Guid.NewGuid().ToString("N").Substring(0, 8));
            bool pullLatest = updateCheck.Checked;
            bool makeShortcut = shortcutCheck.Checked;

            try
            {
                await Task.Run(() =>
                {
                    // 1. Optional GitHub auto-update (safe offline fallback)
                    if (pullLatest)
                    {
                        SetStatus("Step 1/5: Checking GitHub for latest update...", 8);
                        TryPullFromGitHub(tempWork);
                    }

                    string srcDir = Path.Combine(baseDir, "src", "rr");
                    if (!Directory.Exists(srcDir))
                    {
                        throw new Exception("Could not find the 'src\\rr' folder next to Setup.exe.\nConnect to the internet so Setup.exe can download it, or extract the full ZIP file first.");
                    }

                    // 2. Find or install JDK 21
                    SetStatus("Step 2/5: Checking for Java 21...", 20);
                    string jdkHome = FindJdk();
                    if (string.IsNullOrEmpty(jdkHome))
                    {
                        Log("Java JDK 21 was not found on this laptop. Downloading and installing Temurin JDK 21...");
                        SetStatus("Step 2/5: Downloading Java 21 (this may take 1–2 minutes)...", 28);
                        int wcode = RunTool("winget",
                            "install --id EclipseAdoptium.Temurin.21.JDK -e --accept-package-agreements --accept-source-agreements --silent",
                            baseDir);
                        jdkHome = FindJdk();
                        if (string.IsNullOrEmpty(jdkHome))
                        {
                            throw new Exception("Java 21 could not be installed automatically (exit " + wcode + ").\nPlease install 'Temurin JDK 21' from https://adoptium.net and run Setup.exe again.");
                        }
                    }
                    Log("Using Java JDK: " + jdkHome);
                    string binDir = Path.Combine(jdkHome, "bin");
                    string javacExe = Path.Combine(binDir, "javac.exe");
                    string jarExe = Path.Combine(binDir, "jar.exe");
                    string jpackageExe = Path.Combine(binDir, "jpackage.exe");

                    // 3. Compile Java sources + resources into temp folder
                    SetStatus("Step 3/5: Compiling application...", 48);
                    string classesDir = Path.Combine(tempWork, "classes");
                    string inputDir = Path.Combine(tempWork, "input");
                    Directory.CreateDirectory(classesDir);
                    Directory.CreateDirectory(inputDir);

                    var javaFiles = Directory.GetFiles(srcDir, "*.java");
                    string sourcesList = Path.Combine(tempWork, "sources.txt");
                    File.WriteAllLines(sourcesList, javaFiles.Select(f => "\"" + f.Replace("\\", "/") + "\""));

                    Log("Compiling " + javaFiles.Length + " Java files...");
                    int cErr = RunTool(javacExe, "-encoding UTF-8 -Xlint:none -d \"" + classesDir + "\" @\"" + sourcesList + "\"", baseDir);
                    if (cErr != 0) throw new Exception("Compilation failed (exit " + cErr + ").");

                    string resDir = Path.Combine(baseDir, "src", "resources");
                    if (Directory.Exists(resDir))
                    {
                        Log("Bundling offline globe & country resources...");
                        CopyDirectory(resDir, classesDir);
                    }

                    string jarPath = Path.Combine(inputDir, "RenewalReminder.jar");
                    int jErr = RunTool(jarExe, "--create --file \"" + jarPath + "\" --main-class rr.Main -C \"" + classesDir + "\" .", baseDir);
                    if (jErr != 0) throw new Exception("Packaging JAR failed (exit " + jErr + ").");

                    // 4. Place Students Tracker.exe directly in the main folder
                    SetStatus("Step 4/5: Setting up '" + AppName + ".exe' in this folder...", 72);
                    StopRunningApp();

                    string stageDest = Path.Combine(tempWork, "out");
                    Directory.CreateDirectory(stageDest);

                    string iconArg = "";
                    string iconPath = Path.Combine(baseDir, "assets", "logo.ico");
                    if (File.Exists(iconPath)) iconArg = " --icon \"" + iconPath + "\"";

                    Log("Building standalone Windows app (includes Java runtime)...");
                    int pErr = RunTool(jpackageExe,
                        "--type app-image --name \"" + AppName + "\" --app-version " + AppVer
                        + " --input \"" + inputDir + "\" --main-jar RenewalReminder.jar --main-class rr.Main"
                        + iconArg + " --dest \"" + stageDest + "\" --java-options \"-Dfile.encoding=UTF-8\"",
                        baseDir);
                    if (pErr != 0) throw new Exception("App packaging failed (exit " + pErr + ").");

                    string builtApp = Path.Combine(stageDest, AppName);
                    string mainAppSub = Path.Combine(baseDir, "app");
                    string mainRuntimeSub = Path.Combine(baseDir, "runtime");
                    string mainExe = Path.Combine(baseDir, AppName + ".exe");

                    // Stop again right before replacing files, and wait briefly for Windows to release handles
                    StopRunningApp();
                    System.Threading.Thread.Sleep(500);

                    SafeDeleteFile(mainExe + ".old");
                    SafeDeleteFile(Path.Combine(baseDir, "Student Renewal Reminders.exe"));
                    // Only delete app/ and runtime/ if they belong to this jpackage app (never delete unrelated folders)
                    if (File.Exists(Path.Combine(mainAppSub, "RenewalReminder.jar")) || File.Exists(Path.Combine(mainAppSub, ".jpackage.xml")) || File.Exists(Path.Combine(mainAppSub, AppName + ".cfg")))
                        SafeDeleteDir(mainAppSub);
                    if (File.Exists(Path.Combine(mainRuntimeSub, "release")) && File.Exists(Path.Combine(mainRuntimeSub, "bin", "java.exe")))
                        SafeDeleteDir(mainRuntimeSub);
                    SafeReplaceFile(Path.Combine(builtApp, AppName + ".exe"), mainExe);

                    CopyDirectory(Path.Combine(builtApp, "app"), mainAppSub);
                    CopyDirectory(Path.Combine(builtApp, "runtime"), mainRuntimeSub);

                    // Keep support folders hidden so only the main app .exe stands out
                    TryHideDir(mainAppSub);
                    TryHideDir(mainRuntimeSub);

                    try { File.Delete(Path.Combine(baseDir, "build_log.txt")); } catch { }

                    installedFolder = baseDir;
                    installedExe = mainExe;
                    Log("App ready right in main folder: " + installedExe);

                    // 5. Optional Desktop shortcut
                    SetStatus("Step 5/5: Finishing up...", 92);
                    if (makeShortcut && File.Exists(installedExe))
                    {
                        CreateDesktopShortcut(installedExe, baseDir);
                        Log("Desktop shortcut created.");
                    }
                });

                completed = true;
                SetStatus("Setup complete! '" + AppName + ".exe' is ready in this folder.", 100);
                primaryBtn.Text = "Open App";
                primaryBtn.BackColor = Color.FromArgb(62, 148, 98);
                primaryBtn.Enabled = true;
                folderBtn.Visible = true;
                closeBtn.Enabled = true;
            }
            catch (Exception ex)
            {
                Log("ERROR: " + ex.Message);
                SetStatus("Setup did not finish.", 0);
                MessageBox.Show(this, ex.Message, AppName + " — Setup", MessageBoxButtons.OK, MessageBoxIcon.Error);
                primaryBtn.Enabled = true;
                updateCheck.Enabled = true;
                shortcutCheck.Enabled = true;
                closeBtn.Enabled = true;
            }
            finally
            {
                running = false;
                try { if (Directory.Exists(tempWork)) Directory.Delete(tempWork, true); } catch { }
            }
        }

        private void TryPullFromGitHub(string tempWork)
        {
            string dstRr = Path.Combine(baseDir, "src", "rr");
            string prevRr = Path.Combine(tempWork, "prev_rr");
            bool swapped = false;
            try
            {
                // Enforce TLS 1.2+ only (no TLS 1.0/1.1)
                ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072;
                Directory.CreateDirectory(tempWork);
                string zipPath = Path.Combine(tempWork, "latest.zip");
                string extractDir = Path.Combine(tempWork, "gh");

                Log("Downloading latest update from GitHub...");
                using (var wc = new WebClient())
                {
                    wc.Headers.Add("User-Agent", "StudentsTracker-Setup");
                    wc.DownloadFile(RepoZipUrl, zipPath);
                }

                ZipFile.ExtractToDirectory(zipPath, extractDir);
                string[] topDirs = Directory.GetDirectories(extractDir);
                if (topDirs.Length == 0)
                {
                    Log("GitHub archive was empty — keeping local files.");
                    return;
                }
                string repoRoot = topDirs[0];
                string newRr = Path.Combine(repoRoot, "src", "rr");
                if (!Directory.Exists(newRr) || Directory.GetFiles(newRr, "*.java").Length == 0)
                {
                    Log("Downloaded archive did not contain valid src\\rr — keeping local files.");
                    return;
                }

                // Back up existing src\rr before swapping so a mid-copy failure can roll back cleanly
                if (Directory.Exists(dstRr)) CopyDirectory(dstRr, prevRr);
                swapped = true;
                SafeDeleteDir(dstRr);
                CopyDirectory(newRr, dstRr);

                string newRes = Path.Combine(repoRoot, "src", "resources");
                if (Directory.Exists(newRes)) CopyDirectory(newRes, Path.Combine(baseDir, "src", "resources"));
                string newAssets = Path.Combine(repoRoot, "assets");
                if (Directory.Exists(newAssets)) CopyDirectory(newAssets, Path.Combine(baseDir, "assets"));
                string newDocs = Path.Combine(repoRoot, "docs");
                if (Directory.Exists(newDocs)) CopyDirectory(newDocs, Path.Combine(baseDir, "docs"));
                string newReadme = Path.Combine(repoRoot, "README.md");
                if (File.Exists(newReadme))
                {
                    try { File.Copy(newReadme, Path.Combine(baseDir, "README.md"), true); } catch { }
                }

                Log("Updated to the latest version from GitHub.");
            }
            catch (Exception ex)
            {
                if (swapped && Directory.Exists(prevRr))
                {
                    try { SafeDeleteDir(dstRr); CopyDirectory(prevRr, dstRr); } catch { }
                }
                Log("Could not reach GitHub (" + ex.Message + ") — continuing with local files.");
            }
        }

        private static string System32(string exe)
        {
            string sys = Environment.GetFolderPath(Environment.SpecialFolder.System);
            return Path.Combine(string.IsNullOrEmpty(sys) ? @"C:\Windows\System32" : sys, exe);
        }

        private bool IsJdk21(string home)
        {
            string javac = Path.Combine(home, "bin", "javac.exe");
            string jpkg = Path.Combine(home, "bin", "jpackage.exe");
            if (!File.Exists(javac) || !File.Exists(jpkg)) return false;
            try
            {
                var psi = new ProcessStartInfo
                {
                    FileName = javac,
                    Arguments = "-version",
                    UseShellExecute = false,
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    CreateNoWindow = true
                };
                using (var p = Process.Start(psi))
                {
                    string outTxt = p.StandardOutput.ReadToEnd() + " " + p.StandardError.ReadToEnd();
                    p.WaitForExit(5000);
                    return outTxt.Contains(" 21.") || outTxt.Contains(" 21\r") || outTxt.Contains(" 21\n");
                }
            }
            catch { return false; }
        }

        private string FindJdk()
        {
            var candidates = new List<string>();
            string envHome = Environment.GetEnvironmentVariable("JAVA_HOME");
            if (!string.IsNullOrEmpty(envHome)) candidates.Add(envHome);

            string pf = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
            string local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            string[] roots = {
                Path.Combine(pf, "Eclipse Adoptium"),
                Path.Combine(pf, "Java"),
                Path.Combine(pf, "Microsoft"),
                Path.Combine(pf, "Zulu"),
                Path.Combine(local, "Programs", "Eclipse Adoptium")
            };
            foreach (string root in roots)
            {
                if (!Directory.Exists(root)) continue;
                try
                {
                    foreach (string dir in Directory.GetDirectories(root, "jdk-21*")) candidates.Add(dir);
                    foreach (string dir in Directory.GetDirectories(root, "zulu-21*")) candidates.Add(dir);
                }
                catch { }
            }

            foreach (string c in candidates)
            {
                if (IsJdk21(c)) return c;
            }

            // Fallback: check PATH for JDK 21
            string pathEnv = Environment.GetEnvironmentVariable("PATH") ?? "";
            foreach (string p in pathEnv.Split(';'))
            {
                string trimmed = p.Trim();
                if (trimmed.Length == 0) continue;
                if (File.Exists(Path.Combine(trimmed, "jpackage.exe")) && File.Exists(Path.Combine(trimmed, "javac.exe")))
                {
                    DirectoryInfo parent = Directory.GetParent(trimmed);
                    if (parent != null && IsJdk21(parent.FullName)) return parent.FullName;
                }
            }
            return null;
        }

        private void StopRunningApp()
        {
            try
            {
                foreach (var proc in Process.GetProcessesByName(AppName))
                {
                    try { proc.Kill(); proc.WaitForExit(3000); } catch { }
                }
                RunTool(System32("taskkill.exe"), "/f /im \"" + AppName + ".exe\"", baseDir, true);
            }
            catch { }
        }

        private int RunTool(string fileName, string arguments, string workingDir, bool silent = false)
        {
            var psi = new ProcessStartInfo
            {
                FileName = fileName,
                Arguments = arguments,
                WorkingDirectory = workingDir,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                CreateNoWindow = true
            };
            using (var p = new Process { StartInfo = psi })
            {
                p.OutputDataReceived += (s, e) => { if (!silent && e.Data != null) Log(e.Data); };
                p.ErrorDataReceived += (s, e) => { if (!silent && e.Data != null) Log(e.Data); };
                p.Start();
                p.BeginOutputReadLine();
                p.BeginErrorReadLine();
                p.WaitForExit();
                return p.ExitCode;
            }
        }

        private static void SafeDeleteFile(string path)
        {
            if (!File.Exists(path)) return;
            try
            {
                File.SetAttributes(path, FileAttributes.Normal);
                File.Delete(path);
            }
            catch { }
        }

        private static void SafeReplaceFile(string src, string dst)
        {
            if (File.Exists(dst))
            {
                try
                {
                    File.SetAttributes(dst, FileAttributes.Normal);
                    File.Delete(dst);
                }
                catch
                {
                    // Windows allows renaming a locked .exe so the fresh copy can take its place
                    string backup = dst + ".old";
                    SafeDeleteFile(backup);
                    File.Move(dst, backup);
                }
            }
            File.Copy(src, dst, true);
            try { File.SetAttributes(dst, FileAttributes.Normal); } catch { }
        }

        private static void SafeDeleteDir(string path)
        {
            if (!Directory.Exists(path)) return;
            try
            {
                foreach (string f in Directory.GetFiles(path, "*", SearchOption.AllDirectories))
                {
                    try { File.SetAttributes(f, FileAttributes.Normal); } catch { }
                }
                var di = new DirectoryInfo(path);
                di.Attributes = FileAttributes.Normal;
                Directory.Delete(path, true);
            }
            catch { }
        }

        private static void TryHideDir(string path)
        {
            try
            {
                if (Directory.Exists(path))
                    File.SetAttributes(path, File.GetAttributes(path) | FileAttributes.Hidden);
            }
            catch { }
        }

        private static void CopyDirectory(string src, string dst)
        {
            Directory.CreateDirectory(dst);
            foreach (string file in Directory.GetFiles(src))
            {
                string target = Path.Combine(dst, Path.GetFileName(file));
                if (File.Exists(target))
                {
                    try { File.SetAttributes(target, FileAttributes.Normal); } catch { }
                }
                try { File.Copy(file, target, true); }
                catch
                {
                    // Only skip overwriting an already-present locked shared runtime DLL; fail loudly on app files
                    bool isDll = target.EndsWith(".dll", StringComparison.OrdinalIgnoreCase);
                    if (!isDll || !File.Exists(target)) throw;
                }
            }
            foreach (string dir in Directory.GetDirectories(src))
                CopyDirectory(dir, Path.Combine(dst, Path.GetFileName(dir)));
        }

        private void CreateDesktopShortcut(string exePath, string workDir)
        {
            try
            {
                string desktop = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
                string lnk = Path.Combine(desktop, AppName + ".lnk");
                var psi = new ProcessStartInfo
                {
                    FileName = System32(@"WindowsPowerShell\v1.0\powershell.exe"),
                    Arguments = "-NoProfile -NonInteractive -WindowStyle Hidden -Command \"$ws = New-Object -ComObject WScript.Shell; $s = $ws.CreateShortcut($env:ST_LNK); $s.TargetPath = $env:ST_TARGET; $s.WorkingDirectory = $env:ST_WORK; $s.Description = 'Track international student visa renewals and reminder emails'; $s.Save()\"",
                    WorkingDirectory = baseDir,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                psi.EnvironmentVariables["ST_LNK"] = lnk;
                psi.EnvironmentVariables["ST_TARGET"] = exePath;
                psi.EnvironmentVariables["ST_WORK"] = workDir;
                using (var p = Process.Start(psi)) { p.WaitForExit(10000); }
            }
            catch (Exception ex) { Log("Note: could not create desktop shortcut (" + ex.Message + ")."); }
        }
    }
}
