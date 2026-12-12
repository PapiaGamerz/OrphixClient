// ORPHIX Client Setup: one exe that unpacks the full ORPHIX app (launcher + Java runtime +
// packages) and starts the ORPHIX Setup wizard (terms -> folder -> install -> finish).
//  - Offline build: the app zip is embedded as the resource "payload.zip" (like Prism Launcher's
//    Setup.exe, nothing is downloaded).
//  - Web build (no resource): downloads the newest release zip from GitHub and verifies it.
//
// Built with the C# compiler that ships with Windows (.NET Framework 4.x), see
// scripts\package-windows.ps1. C# 5 syntax only.
//
//   ORPHIX-Client-Setup.exe                 newest release of papiagamerz/OrphixClient
//   ORPHIX-Client-Setup.exe --source <url>  a specific zip (testing / mirrors)
using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Security.Cryptography;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;

[assembly: System.Reflection.AssemblyTitle("ORPHIX Client Setup")]
[assembly: System.Reflection.AssemblyProduct("ORPHIX Client")]
[assembly: System.Reflection.AssemblyCompany("PapiaGamerzYT")]
[assembly: System.Reflection.AssemblyCopyright("Copyright (c) PapiaGamerzYT")]
[assembly: System.Reflection.AssemblyDescription("ORPHIX Client Setup")]
[assembly: System.Reflection.AssemblyVersion("1.0.0.0")]

static class OrphixSetup
{
    const string Repo = "papiagamerz/OrphixClient";
    const string ExeName = "ORPHIX Launcher.exe";

    static Form form;
    static Label status;
    static ProgressBar bar;
    static Button button;

    [STAThread]
    static void Main(string[] args)
    {
        Application.EnableVisualStyles();
        string source = null;
        for (int i = 0; i + 1 < args.Length; i++)
            if (args[i] == "--source") source = args[i + 1];

        form = new Form();
        form.Text = "ORPHIX Client Setup";
        form.ClientSize = new Size(460, 170);
        form.FormBorderStyle = FormBorderStyle.FixedDialog;
        form.MaximizeBox = false;
        form.StartPosition = FormStartPosition.CenterScreen;
        form.BackColor = Color.FromArgb(17, 17, 20);
        try { form.Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }

        Label title = new Label();
        title.Text = "ORPHIX Client";
        title.ForeColor = Color.White;
        title.Font = new Font("Segoe UI", 16f, FontStyle.Bold);
        title.SetBounds(20, 14, 420, 34);

        status = new Label();
        status.Text = "Getting ready...";
        status.ForeColor = Color.FromArgb(139, 139, 154);
        status.Font = new Font("Segoe UI", 9.5f);
        status.SetBounds(20, 56, 420, 40);

        bar = new ProgressBar();
        bar.SetBounds(20, 98, 420, 14);
        bar.Maximum = 1000;

        button = new Button();
        button.Text = "Cancel";
        button.SetBounds(340, 126, 100, 30);
        button.FlatStyle = FlatStyle.Flat;
        button.ForeColor = Color.White;
        button.BackColor = Color.FromArgb(30, 30, 38);
        button.Click += delegate { Environment.Exit(1); };

        form.Controls.Add(title);
        form.Controls.Add(status);
        form.Controls.Add(bar);
        form.Controls.Add(button);

        string src = source;
        form.Shown += delegate
        {
            Thread t = new Thread(delegate () { Run(src); });
            t.IsBackground = true;
            t.Start();
        };
        Application.Run(form);
    }

    static void Ui(Action a)
    {
        try { form.BeginInvoke(a); } catch { }
    }

    static void Say(string text) { Ui(delegate { status.Text = text; }); }

    static void Progress(double p)
    {
        int v = (int)Math.Max(0, Math.Min(1000, p * 1000));
        Ui(delegate { bar.Value = v; });
    }

    static void Run(string source)
    {
        try
        {
            string work = WorkDir();
            CleanOld(work);
            Stream payload = typeof(OrphixSetup).Assembly.GetManifestResourceStream("payload.zip");
            if (payload != null && source == null)
            {
                string odir = Path.Combine(work, "offline-" + DateTime.Now.Ticks);
                Say("Preparing ORPHIX Client Setup...");
                string ounpacked = Path.Combine(odir, "app");
                using (payload)
                using (ZipArchive za = new ZipArchive(payload, ZipArchiveMode.Read))
                {
                    int n = 0, total = za.Entries.Count;
                    foreach (ZipArchiveEntry en in za.Entries)
                    {
                        string dest = Path.GetFullPath(Path.Combine(ounpacked, en.FullName));
                        if (!dest.StartsWith(Path.GetFullPath(ounpacked), StringComparison.OrdinalIgnoreCase))
                            throw new Exception("Damaged setup file.");
                        if (en.FullName.EndsWith("/") || en.FullName.EndsWith("\\")) { Directory.CreateDirectory(dest); continue; }
                        Directory.CreateDirectory(Path.GetDirectoryName(dest));
                        en.ExtractToFile(dest, true);
                        Progress((double)(++n) / total);
                    }
                }
                StartWizard(ounpacked);
                return;
            }

            ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
            string zipUrl = source, shaUrl = null, version = "latest";
            if (zipUrl == null)
            {
                Say("Looking for the newest ORPHIX Client...");
                string json = Get("https://api.github.com/repos/" + Repo + "/releases/latest");
                Match tag = Regex.Match(json, "\"tag_name\"\\s*:\\s*\"v?([^\"]+)\"");
                if (tag.Success) version = tag.Groups[1].Value;
                Match zip = Regex.Match(json, "\"browser_download_url\"\\s*:\\s*\"([^\"]+-windows\\.zip)\"");
                if (!zip.Success) throw new Exception("No Windows download was found in the latest ORPHIX release.");
                zipUrl = zip.Groups[1].Value;
                Match sha = Regex.Match(json, "\"browser_download_url\"\\s*:\\s*\"([^\"]+-windows\\.zip\\.sha256)\"");
                if (sha.Success) shaUrl = sha.Groups[1].Value;
            }

            string dir = Path.Combine(work, version + "-" + DateTime.Now.Ticks);
            Directory.CreateDirectory(dir);
            string zipFile = Path.Combine(dir, "orphix.zip");

            Say("Downloading ORPHIX Client " + (version == "latest" ? "" : version) + "...");
            Download(zipUrl, zipFile);

            if (shaUrl != null)
            {
                Say("Checking the download...");
                string expected = Get(shaUrl).Trim().Split(' ', '\t')[0].ToLowerInvariant();
                if (expected != Sha256(zipFile))
                    throw new Exception("The download is damaged (checksum mismatch). Please run Setup again.");
            }

            Say("Unpacking...");
            Progress(1);
            string unpacked = Path.Combine(dir, "app");
            ZipFile.ExtractToDirectory(zipFile, unpacked);
            File.Delete(zipFile);
            StartWizard(unpacked);
        }
        catch (Exception e)
        {
            Ui(delegate
            {
                status.ForeColor = Color.FromArgb(255, 107, 107);
                status.Text = "Setup could not finish: " + e.Message;
                button.Text = "Close";
            });
        }
    }

    static void StartWizard(string unpacked)
    {
        string[] found = Directory.GetFiles(unpacked, ExeName, SearchOption.AllDirectories);
        if (found.Length == 0) throw new Exception("The setup does not contain " + ExeName + ".");
        Say("Starting ORPHIX Client Setup...");
        ProcessStartInfo psi = new ProcessStartInfo(found[0]);
        psi.WorkingDirectory = Path.GetDirectoryName(found[0]);
        Process.Start(psi);
        Thread.Sleep(1500);
        Ui(delegate { Application.Exit(); });
    }

    /** Temp folder for unpacking; next to the Setup file when the temp drive is almost full. */
    static string WorkDir()
    {
        string temp = Path.Combine(Path.GetTempPath(), "ORPHIX-Setup");
        try
        {
            DriveInfo d = new DriveInfo(Path.GetPathRoot(Path.GetFullPath(Path.GetTempPath())));
            if (d.AvailableFreeSpace > 400L * 1024 * 1024) return temp;
            string beside = Path.Combine(Path.GetDirectoryName(Application.ExecutablePath), "ORPHIX-Setup-files");
            DriveInfo d2 = new DriveInfo(Path.GetPathRoot(beside));
            if (d2.AvailableFreeSpace > d.AvailableFreeSpace) return beside;
        }
        catch { }
        return temp;
    }

    static WebClient Client()
    {
        WebClient c = new WebClient();
        c.Headers[HttpRequestHeader.UserAgent] = "ORPHIX-Client-Setup";
        return c;
    }

    static string Get(string url)
    {
        using (WebClient c = Client()) return c.DownloadString(url);
    }

    static void Download(string url, string file)
    {
        using (WebClient c = Client())
        {
            Exception error = null;
            ManualResetEvent done = new ManualResetEvent(false);
            c.DownloadProgressChanged += delegate (object s, DownloadProgressChangedEventArgs e)
            {
                if (e.TotalBytesToReceive > 0)
                {
                    Progress((double)e.BytesReceived / e.TotalBytesToReceive);
                    Say(string.Format("Downloading ORPHIX Client...  {0} / {1} MB",
                        e.BytesReceived >> 20, e.TotalBytesToReceive >> 20));
                }
            };
            c.DownloadFileCompleted += delegate (object s, System.ComponentModel.AsyncCompletedEventArgs e)
            {
                error = e.Error;
                done.Set();
            };
            c.DownloadFileAsync(new Uri(url), file);
            done.WaitOne();
            if (error != null) throw new Exception("Download failed: " + error.Message);
        }
    }

    static string Sha256(string file)
    {
        using (SHA256 sha = SHA256.Create())
        using (FileStream fs = File.OpenRead(file))
            return BitConverter.ToString(sha.ComputeHash(fs)).Replace("-", "").ToLowerInvariant();
    }

    /** Removes unpacked copies from earlier runs (older than one day). */
    static void CleanOld(string work)
    {
        try
        {
            if (!Directory.Exists(work)) return;
            foreach (string d in Directory.GetDirectories(work))
                if (Directory.GetCreationTime(d) < DateTime.Now.AddDays(-1))
                    try { Directory.Delete(d, true); } catch { }
        }
        catch { }
    }
}
