package com.papia.install;

import com.papia.manager.Updater;
import com.papia.util.LauncherConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * Installs the ORPHIX app folder (launcher + bundled Java + packages) into a folder the user
 * picks, the way a Setup program does: copies the files, adds Start Menu / desktop shortcuts
 * and registers "ORPHIX Client" under Windows Apps (per user, no admin rights) so it can be
 * found in search and uninstalled from Settings.
 *
 * The running exe is "installed" when its folder contains {@link #MARKER}; a downloaded or
 * unzipped copy has no marker, so opening it starts the install wizard instead of the launcher.
 */
public final class SelfInstaller {

    public static final String APP_NAME = "ORPHIX Client";
    public static final String EXE_NAME = "ORPHIX Launcher.exe";
    public static final String MARKER = "orphix-installed.marker";
    public static final String DASHBOARD = "https://orphix.bond";
    /** Publisher shown in Windows Apps and file properties. */
    public static final String PUBLISHER = "PapiaGamerzYT";
    /** Registry key under HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall. */
    static String regKeyName = "ORPHIXClient";
    /** Shortcut file name (without .lnk); tests use a different one so real shortcuts are untouched. */
    static String shortcutName = APP_NAME;

    private SelfInstaller() {}

    static String regKey() { return "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\" + regKeyName; }

    /** Folder of the running packaged app, or null when not started from ORPHIX Launcher.exe. */
    public static Path appDir() {
        Path exe = Updater.appExe();
        return exe == null ? null : exe.getParent();
    }

    /** True when this packaged copy still has to be installed (no marker next to the exe). */
    public static boolean needsInstall() {
        // Windows only: on macOS installing is dragging the .app into Applications,
        // so the Setup wizard must never appear there.
        if (!com.papia.util.Os.isWindows()) return false;
        Path dir = appDir();
        return dir != null && !Files.exists(dir.resolve(MARKER));
    }

    public static Path defaultTarget() {
        String existing = installedLocation();
        if (existing != null && !existing.isBlank()) return Path.of(existing);
        String local = System.getenv("LOCALAPPDATA");
        return Path.of(local == null ? System.getProperty("user.home") : local, "Programs", APP_NAME);
    }

    /** Install folder from the Apps registration, or null when ORPHIX Client is not installed. */
    public static String installedLocation() {
        if (!com.papia.util.Os.isWindows()) return null;   // registry is Windows-only
        try {
            Process p = new ProcessBuilder("reg", "query", regKey(), "/v", "InstallLocation")
                .redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (p.waitFor() != 0) return null;
            for (String line : out.split("\\R")) {
                int i = line.indexOf("REG_SZ");
                if (line.contains("InstallLocation") && i > 0) return line.substring(i + 6).trim();
            }
        } catch (Exception ignored) { }
        return null;
    }

    public static long folderSize(Path dir) throws IOException {
        long[] total = {0};
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                total[0] += a.size();
                return FileVisitResult.CONTINUE;
            }
        });
        return total[0];
    }

    /** Checks the target before anything is written. Returns an error message or null. */
    public static String validateTarget(Path source, Path target) {
        try {
            Path s = source.toAbsolutePath().normalize(), t = target.toAbsolutePath().normalize();
            if (t.getNameCount() == 0) return "Choose a folder, not a whole drive.";
            if (t.startsWith(s) || s.startsWith(t)) return "Choose a folder outside the downloaded ORPHIX folder.";
            if (Files.exists(t) && !Files.isDirectory(t)) return "That path is a file.";
            if (Files.isDirectory(t) && !Files.exists(t.resolve(EXE_NAME))) {
                try (var list = Files.list(t)) {
                    if (list.findAny().isPresent()) return "That folder is not empty. Choose an empty or new folder.";
                }
            }
            Path probe = t;
            while (probe != null && !Files.exists(probe)) probe = probe.getParent();
            if (probe == null) return "That drive does not exist.";
            long need = folderSize(s) + 50L * 1024 * 1024;
            long free = Files.getFileStore(probe).getUsableSpace();
            if (free < need)
                return String.format("Not enough space on that drive: %d MB free, %d MB needed. Choose another drive.",
                    free >> 20, need >> 20);
            return null;
        } catch (IOException e) {
            return "Cannot use that folder: " + e.getMessage();
        }
    }

    /** Copies the app, writes the marker, adds shortcuts and the Apps entry. */
    public static void install(Path source, Path target, boolean desktopShortcut, DoubleConsumer progress)
            throws IOException, InterruptedException {
        Path s = source.toAbsolutePath().normalize(), t = target.toAbsolutePath().normalize();
        long total = Math.max(1, folderSize(s));
        long[] done = {0};
        Files.createDirectories(t);
        List<Path> files = new ArrayList<>();
        try (var walk = Files.walk(s)) { walk.forEach(files::add); }
        byte[] buf = new byte[256 * 1024];
        for (Path p : files) {
            Path rel = s.relativize(p);
            if (rel.toString().endsWith(".jsa") || rel.toString().equals(MARKER)) continue;   // per-install cache
            Path d = t.resolve(rel.toString());
            if (Files.isDirectory(p)) { Files.createDirectories(d); continue; }
            Files.createDirectories(d.getParent());
            Path part = d.resolveSibling(d.getFileName() + ".part");
            try (var in = Files.newInputStream(p); var out = Files.newOutputStream(part)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done[0] += n;
                    progress.accept(Math.min(0.9, done[0] * 0.9 / total));
                }
            }
            Files.move(part, d, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.writeString(t.resolve(MARKER), "ORPHIX Client " + LauncherConfig.VERSION + "\n");

        progress.accept(0.93);
        Path exe = t.resolve(EXE_NAME);
        // reinstall / upgrade: replace old shortcuts instead of adding duplicates
        for (Path old : allShortcuts()) Files.deleteIfExists(old);
        createShortcut(startMenuShortcut(), exe);
        if (desktopShortcut) createShortcut(desktopShortcutPath(), exe);
        progress.accept(0.97);
        register(t, exe, total);
        progress.accept(1.0);
    }

    static Path startMenuShortcut() {
        Path programs = shellFolder("Programs");
        if (programs == null)
            programs = Path.of(System.getenv("APPDATA"), "Microsoft", "Windows", "Start Menu", "Programs");
        return programs.resolve(shortcutName + ".lnk");
    }

    /**
     * The user's real Desktop. Windows can move it (OneDrive "Desktop backup", company
     * redirection), so it is asked from Windows instead of assuming %USERPROFILE%\Desktop.
     */
    static Path desktopShortcutPath() {
        Path desktop = shellFolder("Desktop");
        if (desktop == null) desktop = Path.of(System.getProperty("user.home"), "Desktop");
        return desktop.resolve(shortcutName + ".lnk");
    }

    /** Every place an ORPHIX shortcut may have been put by this or an older version. */
    static java.util.List<Path> allShortcuts() {
        java.util.Set<Path> s = new java.util.LinkedHashSet<>();
        s.add(startMenuShortcut());
        s.add(desktopShortcutPath());
        s.add(Path.of(System.getProperty("user.home"), "Desktop", shortcutName + ".lnk"));
        String od = System.getenv("OneDrive");
        if (od != null && !od.isBlank()) s.add(Path.of(od, "Desktop", shortcutName + ".lnk"));
        return new java.util.ArrayList<>(s);
    }

    private static final java.util.Map<String, Path> FOLDERS = new java.util.concurrent.ConcurrentHashMap<>();

    /** [Environment]::GetFolderPath for a special folder ("Desktop", "Programs"), cached; null on failure. */
    static Path shellFolder(String name) {
        Path cached = FOLDERS.get(name);
        if (cached != null) return cached;
        try {
            Process p = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command",
                "[Environment]::GetFolderPath('" + name + "')").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (p.waitFor() == 0 && !out.isBlank() && Files.isDirectory(Path.of(out))) {
                Path dir = Path.of(out);
                FOLDERS.put(name, dir);
                return dir;
            }
        } catch (Exception ignored) { }
        return null;
    }

    static void createShortcut(Path lnk, Path exe) throws IOException, InterruptedException {
        Files.createDirectories(lnk.getParent());
        String ps = "$s=(New-Object -ComObject WScript.Shell).CreateShortcut('" + esc(lnk) + "');"
            + "$s.TargetPath='" + esc(exe) + "';$s.WorkingDirectory='" + esc(exe.getParent()) + "';"
            + "$s.IconLocation='" + esc(exe) + ",0';$s.Description='" + APP_NAME + "';$s.Save()";
        run("powershell", "-NoProfile", "-NonInteractive", "-Command", ps);
    }

    static void register(Path dir, Path exe, long bytes) throws IOException, InterruptedException {
        String k = regKey();
        String[][] values = {
            {"DisplayName", "REG_SZ", APP_NAME},
            {"DisplayVersion", "REG_SZ", LauncherConfig.VERSION},
            {"Publisher", "REG_SZ", PUBLISHER},
            {"DisplayIcon", "REG_SZ", exe.toString()},
            {"InstallLocation", "REG_SZ", dir.toString()},
            {"URLInfoAbout", "REG_SZ", DASHBOARD},
            // \" survives Windows argument parsing as a literal quote inside the value
            {"UninstallString", "REG_SZ", "\\\"" + exe + "\\\" --uninstall"},
            {"NoModify", "REG_DWORD", "1"},
            {"NoRepair", "REG_DWORD", "1"},
            {"EstimatedSize", "REG_DWORD", String.valueOf(bytes / 1024)},
        };
        for (String[] v : values) run("reg", "add", k, "/v", v[0], "/t", v[1], "/d", v[2], "/f");
    }

    /**
     * Removes shortcuts and the Apps entry, then deletes the app folder once this process exits.
     * Game data (profiles, worlds, accounts) is deleted only when removeData is true.
     */
    public static void uninstall(boolean removeData, Path dataRoot) throws IOException, InterruptedException {
        Path dir = appDir();
        for (Path lnk : allShortcuts()) Files.deleteIfExists(lnk);
        try { run("reg", "delete", regKey(), "/f"); } catch (IOException alreadyGone) { }
        if (dir == null) return;
        StringBuilder ps = new StringBuilder()
            .append("try { Wait-Process -Id ").append(ProcessHandle.current().pid()).append(" -Timeout 60 } catch {};")
            .append("Start-Sleep -Milliseconds 500;")
            .append("Remove-Item -LiteralPath '").append(esc(dir)).append("' -Recurse -Force -ErrorAction SilentlyContinue;");
        if (removeData && dataRoot != null)
            ps.append("Remove-Item -LiteralPath '").append(esc(dataRoot)).append("' -Recurse -Force -ErrorAction SilentlyContinue;");
        new ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", ps.toString())
            .directory(Path.of(System.getProperty("java.io.tmpdir")).toFile()).start();
    }

    private static String esc(Path p) { return p.toAbsolutePath().toString().replace("'", "''"); }

    private static void run(String... cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) throw new IOException(cmd[0] + " failed: " + out.trim());
    }
}
