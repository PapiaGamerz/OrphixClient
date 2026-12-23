package com.papia.manager;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.papia.util.LauncherConfig;
import com.papia.util.Os;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.Consumer;

/**
 * Launcher self-update from GitHub Releases (LauncherConfig.UPDATE_REPO).
 *
 * A release is used when its tag (e.g. "v2.0.1") is newer than LauncherConfig.VERSION and it has
 * a Windows asset named "ORPHIX-Launcher-<version>-windows.zip" (the folder built by
 * scripts/package-windows.ps1). When the release also has "<asset>.sha256", the download is
 * checked against it. Installing replaces the app folder after the launcher exits, then
 * starts it again. Only the packaged app (ORPHIX Launcher.exe) can install updates.
 */
public final class Updater {

    public record Release(String version, String notes, String pageUrl, String zipUrl, String shaUrl, long size, String exeUrl, long exeSize, String dmgUrl, long dmgSize) {
        public Release(String version, String notes, String pageUrl, String zipUrl, String shaUrl, long size) {
            this(version, notes, pageUrl, zipUrl, shaUrl, size, null, 0, null, 0);
        }
        /** True when this release has a download for the OS/chip we are running on. */
        public boolean hasPlatformAsset() { return zipUrl != null || exeUrl != null || dmgUrl != null; }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private Updater() {}

    /** Path of the running "ORPHIX Launcher.exe", or null when not started from the packaged app. */
    public static Path appExe() {
        String p = System.getProperty("jpackage.app-path");
        return p == null || p.isBlank() ? null : Path.of(p);
    }

    public static boolean canSelfUpdate() { return appExe() != null; }

    /** Newest release if it is newer than this launcher, else null. Network call: not on the FX thread. */
    public static Release check() throws IOException, InterruptedException {
        String repo = LauncherConfig.UPDATE_REPO;
        if (repo == null || repo.isBlank()) return null;
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + repo + "/releases/latest"))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ORPHIX-Launcher/" + LauncherConfig.VERSION)
            .timeout(Duration.ofSeconds(15)).GET().build();
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() == 404) return null;                    // no release published yet
        if (res.statusCode() != 200) throw new IOException("GitHub answered HTTP " + res.statusCode());
        JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
        if (o.has("draft") && o.get("draft").getAsBoolean()) return null;
        if (o.has("prerelease") && o.get("prerelease").getAsBoolean()) return null;
        String version = o.get("tag_name").getAsString().replaceFirst("^[vV]", "");
        // Only ever move within our own release series. The launcher moved from the 3.x
        // numbering to the 0.x series, and the old v2.x / v3.x tags are still published:
        // comparing across series would read those as newer and downgrade in a loop.
        if (!sameSeries(version, LauncherConfig.VERSION)) return null;
        if (compare(version, LauncherConfig.VERSION) <= 0) return null;

        // Only ever offer the download for this OS and chip: a Mac must never be
        // handed the Windows zip, and an Intel Mac must never get the Apple Silicon dmg.
        String zipName = Os.isWindows() ? Os.updateAssetName(version) : null;
        String dmgName = Os.isMac() ? Os.updateAssetName(version) : null;
        String zipUrl = null, shaUrl = null;
        long size = 0;
        String exeUrl = null;
        long exeSize = 0;
        String dmgUrl = null;
        long dmgSize = 0;
        for (JsonElement el : o.getAsJsonArray("assets")) {
            JsonObject a = el.getAsJsonObject();
            String name = a.get("name").getAsString();
            if (zipName != null && name.equalsIgnoreCase(zipName)) {
                zipUrl = a.get("browser_download_url").getAsString();
                size = a.get("size").getAsLong();
            } else if (dmgName != null && name.equalsIgnoreCase(dmgName)) {
                dmgUrl = a.get("browser_download_url").getAsString();
                dmgSize = a.get("size").getAsLong();
            } else if ((zipName != null && name.equalsIgnoreCase(zipName + ".sha256"))
                    || (dmgName != null && name.equalsIgnoreCase(dmgName + ".sha256"))) {
                shaUrl = a.get("browser_download_url").getAsString();
            } else if (Os.isWindows() && name.toLowerCase().endsWith(".exe")) {
                exeUrl = a.get("browser_download_url").getAsString();
                exeSize = a.get("size").getAsLong();
            }
        }
        String notes = o.has("body") && !o.get("body").isJsonNull() ? o.get("body").getAsString() : "";
        return new Release(version, notes, o.get("html_url").getAsString(), zipUrl, shaUrl, size, exeUrl, exeSize, dmgUrl, dmgSize);
    }

    /** Compares dotted versions numerically ("2.0.10" > "2.0.9"). */
    /** True when both versions share a leading component, e.g. 0.20 and 0.21. */
    static boolean sameSeries(String a, String b) {
        return major(a) == major(b);
    }

    private static int major(String v) {
        String[] parts = v.split("[.\\-+]");
        return parts.length == 0 ? 0 : num(parts[0]);
    }

    public static int compare(String a, String b) {
        String[] x = a.split("[.\\-+]"), y = b.split("[.\\-+]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.replaceAll("\\D", "")); } catch (NumberFormatException e) { return 0; }
    }

    /**
     * Downloads the release, verifies it, and starts a helper that installs it once this process
     * exits and then reopens the launcher. The caller must exit the launcher afterwards.
     */
    public static void downloadAndStage(Release r, Path workDir, Consumer<String> status) throws Exception {
        if (Os.isMac()) { downloadDmgAndOpen(r, workDir, status); return; }
        Path exe = appExe();
        if (exe == null) throw new IOException("Updates install only in the packaged ORPHIX Launcher app.");
        if (r.zipUrl() == null) throw new IOException("This release has no Windows download yet.");
        Path appDir = exe.getParent();
        Files.createDirectories(workDir);
        Path zip = workDir.resolve("ORPHIX-Launcher-" + r.version() + "-windows.zip");
        Path part = workDir.resolve(zip.getFileName() + ".part");

        HttpRequest req = HttpRequest.newBuilder(URI.create(r.zipUrl()))
            .header("User-Agent", "ORPHIX-Launcher/" + LauncherConfig.VERSION).GET().build();
        HttpResponse<InputStream> res = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) throw new IOException("Download failed (HTTP " + res.statusCode() + ")");
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        long total = r.size() > 0 ? r.size() : res.headers().firstValueAsLong("Content-Length").orElse(-1);
        try (InputStream in = res.body(); var out = Files.newOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            long done = 0; int n, lastPct = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                sha.update(buf, 0, n);
                done += n;
                if (total > 0) {
                    int pct = (int) (done * 100 / total);
                    if (pct != lastPct) { lastPct = pct; status.accept("Downloading update... " + pct + "%"); }
                }
            }
            if (total > 0 && done != total) throw new IOException("The download was incomplete. Try again.");
        }
        String got = HexFormat.of().formatHex(sha.digest());
        if (r.shaUrl() != null) {
            String expected = HTTP.send(HttpRequest.newBuilder(URI.create(r.shaUrl()))
                    .header("User-Agent", "ORPHIX-Launcher").GET().build(), HttpResponse.BodyHandlers.ofString())
                .body().trim().split("\\s+")[0].toLowerCase();
            if (!expected.equals(got)) {
                Files.deleteIfExists(part);
                throw new IOException("The update file failed its checksum. Nothing was changed.");
            }
        }
        Files.move(part, zip, StandardCopyOption.REPLACE_EXISTING);

        // The helper waits for this launcher to close, swaps the app folder, and reopens it.
        status.accept("Installing update...");
        Path script = workDir.resolve("apply-update.ps1");
        String ps = """
            $ErrorActionPreference = 'Stop'
            $pidToWait = %d
            $zip = '%s'
            $app = '%s'
            $exe = '%s'
            $log = Join-Path (Split-Path $zip) 'update.log'
            $backup = Join-Path (Split-Path $zip) 'backup'
            try {
              try { Wait-Process -Id $pidToWait -Timeout 60 } catch {}
              $tmp = Join-Path (Split-Path $zip) 'staged'
              if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
              Expand-Archive -Path $zip -DestinationPath $tmp -Force
              $src = Get-ChildItem $tmp -Directory | Where-Object { Test-Path (Join-Path $_.FullName 'ORPHIX Launcher.exe') } | Select-Object -First 1
              if (-not $src) { if (Test-Path (Join-Path $tmp 'ORPHIX Launcher.exe')) { $src = Get-Item $tmp } else { throw 'ORPHIX Launcher.exe not found in the update' } }
              # signed builds only accept updates signed by the same publisher
              $cur = Get-AuthenticodeSignature $exe
              if ($cur.Status -eq 'Valid') {
                $new = Get-AuthenticodeSignature (Join-Path $src.FullName 'ORPHIX Launcher.exe')
                if ($new.Status -ne 'Valid' -or $new.SignerCertificate.Subject -ne $cur.SignerCertificate.Subject) {
                  throw "the update is not signed by $($cur.SignerCertificate.Subject)"
                }
              }
              # backup of the current version, used to roll back if the copy fails
              robocopy $app $backup /MIR /XF *.jsa /R:2 /W:1 /NFL /NDL /NJH /NJS | Out-Null
              if ($LASTEXITCODE -ge 8) { throw "backup failed ($LASTEXITCODE)" }
              robocopy $src.FullName $app /MIR /XF orphix-installed.marker *.jsa /R:3 /W:1 /NFL /NDL /NJH /NJS | Out-Null
              if ($LASTEXITCODE -ge 8 -or -not (Test-Path $exe)) {
                robocopy $backup $app /MIR /XF *.jsa /R:3 /W:1 /NFL /NDL /NJH /NJS | Out-Null
                throw "copy failed, the previous version was restored"
              }
              Remove-Item $tmp -Recurse -Force
              Remove-Item $zip -Force
              "updated $(Get-Date)" | Out-File $log
            } catch { "update failed: $_" | Out-File $log }
            Start-Process -FilePath $exe
            """.formatted(ProcessHandle.current().pid(), q(zip), q(appDir), q(exe));
        Files.writeString(script, ps, StandardCharsets.UTF_8);
        new ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass",
            "-WindowStyle", "Hidden", "-File", script.toString())
            .redirectErrorStream(true).redirectOutput(workDir.resolve("update-helper.log").toFile()).start();
    }

    /**
     * macOS update: downloads the dmg for this chip, verifies its checksum when the
     * release publishes one, and opens it. The user drags the new app over the old one
     * in Applications - a Mac app cannot silently replace itself like the Windows
     * build does, and pretending otherwise would break code signing.
     */
    private static void downloadDmgAndOpen(Release r, Path workDir, Consumer<String> status) throws Exception {
        if (r.dmgUrl() == null) throw new IOException("This release has no macOS download for your chip yet.");
        Files.createDirectories(workDir);
        Path dmg = workDir.resolve(Os.updateAssetName(r.version()));
        Path part = workDir.resolve(dmg.getFileName() + ".part");
        HttpRequest req = HttpRequest.newBuilder(URI.create(r.dmgUrl()))
            .header("User-Agent", "ORPHIX-Launcher/" + LauncherConfig.VERSION).GET().build();
        HttpResponse<InputStream> res = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) throw new IOException("Download failed (HTTP " + res.statusCode() + ")");
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        long total = r.dmgSize() > 0 ? r.dmgSize() : res.headers().firstValueAsLong("Content-Length").orElse(-1);
        try (InputStream in = res.body(); var out = Files.newOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            long done = 0; int n, lastPct = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                sha.update(buf, 0, n);
                done += n;
                if (total > 0) {
                    int pct = (int) (done * 100 / total);
                    if (pct != lastPct) { lastPct = pct; status.accept("Downloading update... " + pct + "%"); }
                }
            }
            if (total > 0 && done != total) throw new IOException("The download was incomplete. Try again.");
        }
        if (r.shaUrl() != null) {
            String got = HexFormat.of().formatHex(sha.digest());
            String expected = HTTP.send(HttpRequest.newBuilder(URI.create(r.shaUrl()))
                    .header("User-Agent", "ORPHIX-Launcher").GET().build(), HttpResponse.BodyHandlers.ofString())
                .body().trim().split("\\s+")[0].toLowerCase();
            if (!expected.equals(got)) {
                Files.deleteIfExists(part);
                throw new IOException("The update file failed its checksum. Nothing was changed.");
            }
        }
        Files.move(part, dmg, StandardCopyOption.REPLACE_EXISTING);
        status.accept("Opening the update - drag ORPHIX Launcher into Applications to finish.");
        new ProcessBuilder("open", dmg.toAbsolutePath().toString()).start();
    }

    /**
     * Downloads just the exe from the release and stages it via a PowerShell helper
     * that swaps the running exe after this process exits.
     */
    public static void downloadAndStageExe(Release r, Path workDir, Consumer<String> status) throws Exception {
        Path exe = appExe();
        if (exe == null) throw new IOException("Updates install only in the packaged ORPHIX Launcher app.");
        if (r.exeUrl() == null) throw new IOException("This release has no exe download.");
        Files.createDirectories(workDir);
        Path dl = workDir.resolve("ORPHIX-Launcher-" + r.version() + ".exe");
        Path part = workDir.resolve(dl.getFileName() + ".part");

        HttpRequest req = HttpRequest.newBuilder(URI.create(r.exeUrl()))
            .header("User-Agent", "ORPHIX-Launcher/" + LauncherConfig.VERSION).GET().build();
        HttpResponse<InputStream> res = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) throw new IOException("Download failed (HTTP " + res.statusCode() + ")");
        long total = r.exeSize() > 0 ? r.exeSize() : res.headers().firstValueAsLong("Content-Length").orElse(-1);
        try (InputStream in = res.body(); var out = Files.newOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            long done = 0; int n, lastPct = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    int pct = (int) (done * 100 / total);
                    if (pct != lastPct) { lastPct = pct; status.accept("Downloading update... " + pct + "%"); }
                }
            }
            if (total > 0 && done != total) throw new IOException("The download was incomplete. Try again.");
        }
        Files.move(part, dl, StandardCopyOption.REPLACE_EXISTING);

        status.accept("Installing update...");
        Path script = workDir.resolve("apply-update.ps1");
        String ps = """
            $ErrorActionPreference = 'Stop'
            $pidToWait = %d
            $newExe = '%s'
            $curExe = '%s'
            $log = Join-Path (Split-Path $newExe) 'update.log'
            try {
              try { Wait-Process -Id $pidToWait -Timeout 60 } catch {}
              $backup = $curExe + '.bak'
              if (Test-Path $backup) { Remove-Item $backup -Force }
              Rename-Item $curExe $backup -Force
              Copy-Item $newExe $curExe -Force
              Remove-Item $newExe -Force
              "updated $(Get-Date)" | Out-File $log
            } catch { "update failed: $_" | Out-File $log; if (Test-Path ($curExe + '.bak')) { Rename-Item ($curExe + '.bak') $curExe -Force } }
            Start-Process -FilePath $curExe
            """.formatted(ProcessHandle.current().pid(), q(dl), q(exe));
        Files.writeString(script, ps, StandardCharsets.UTF_8);
        new ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass",
            "-WindowStyle", "Hidden", "-File", script.toString())
            .redirectErrorStream(true).redirectOutput(workDir.resolve("update-helper.log").toFile()).start();
    }

    private static String q(Path p) { return p.toAbsolutePath().toString().replace("'", "''"); }
}
