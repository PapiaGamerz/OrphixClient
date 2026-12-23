package com.papia.util;

import java.awt.Desktop;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Single place that knows which operating system and CPU this launcher is running on.
 *
 * <p>Everything platform-shaped goes through here instead of sprinkling
 * {@code os.name.contains("win")} checks around the codebase: the per-OS data folder,
 * the Java runtime to download, the natives Minecraft needs, the update asset to fetch,
 * how to open a folder in the file manager, and where Discord puts its IPC socket.
 *
 * <p>Supported targets: Windows x64, macOS Apple Silicon (aarch64), macOS Intel (x64)
 * and Linux x64/aarch64. The two Mac builds are separate downloads on purpose - an
 * Intel build under Rosetta works but is slow, and an Apple Silicon build does not
 * start at all on an Intel Mac, so the website asks for the chip before downloading.
 */
public final class Os {

    public enum Kind { WINDOWS, MACOS, LINUX }
    public enum Arch { X64, AARCH64 }

    private static final Kind KIND = detectKind();
    private static final Arch ARCH = detectArch();

    private Os() {}

    private static Kind detectKind() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) return Kind.WINDOWS;
        if (os.contains("mac") || os.contains("darwin")) return Kind.MACOS;
        return Kind.LINUX;
    }

    private static Arch detectArch() {
        String arch = System.getProperty("os.arch", "").toLowerCase();
        return arch.contains("aarch64") || arch.contains("arm64") ? Arch.AARCH64 : Arch.X64;
    }

    public static Kind kind() { return KIND; }
    public static Arch arch() { return ARCH; }
    public static boolean isWindows() { return KIND == Kind.WINDOWS; }
    public static boolean isMac() { return KIND == Kind.MACOS; }
    public static boolean isLinux() { return KIND == Kind.LINUX; }
    public static boolean isAppleSilicon() { return isMac() && ARCH == Arch.AARCH64; }
    public static boolean isIntelMac() { return isMac() && ARCH == Arch.X64; }

    /** Short human label for Settings / About, e.g. "macOS (Apple Silicon)". */
    public static String displayName() {
        return switch (KIND) {
            case WINDOWS -> "Windows";
            case MACOS -> isAppleSilicon() ? "macOS (Apple Silicon)" : "macOS (Intel)";
            case LINUX -> "Linux";
        };
    }

    /**
     * Per-user data folder:
     * Windows {@code %APPDATA%\OrphixClient},
     * macOS {@code ~/Library/Application Support/OrphixClient},
     * Linux {@code ~/.orphixclient}.
     */
    public static Path dataDir() {
        String home = System.getProperty("user.home");
        return switch (KIND) {
            case WINDOWS -> {
                String appdata = System.getenv("APPDATA");
                yield appdata != null && !appdata.isBlank()
                    ? Paths.get(appdata, "OrphixClient")
                    : Paths.get(home, "AppData", "Roaming", "OrphixClient");
            }
            case MACOS -> Paths.get(home, "Library", "Application Support", "OrphixClient");
            case LINUX -> Paths.get(home, ".orphixclient");
        };
    }

    /** Name of the java executable inside a runtime's bin folder. */
    public static String javaExeName() { return isWindows() ? "java.exe" : "java"; }

    /** Adoptium API os segment: windows | mac | linux. */
    public static String adoptiumOs() {
        return switch (KIND) {
            case WINDOWS -> "windows";
            case MACOS -> "mac";
            case LINUX -> "linux";
        };
    }

    /** Adoptium API arch segment: x64 | aarch64. Matches the running chip, never Rosetta. */
    public static String adoptiumArch() { return ARCH == Arch.AARCH64 ? "aarch64" : "x64"; }

    /** OS name Mojang uses in version-json library rules and natives classifiers. */
    public static String minecraftOsName() {
        return switch (KIND) {
            case WINDOWS -> "windows";
            case MACOS -> "osx";
            case LINUX -> "linux";
        };
    }

    /** True when a Mojang rule's os.arch value ("x86", "arm64", ...) matches this CPU. */
    public static boolean minecraftArchMatches(String ruleArch) {
        if (ruleArch == null || ruleArch.isBlank()) return true;
        String a = ruleArch.toLowerCase();
        if (a.contains("arm") || a.contains("aarch")) return ARCH == Arch.AARCH64;
        if (a.contains("x86") || a.contains("amd64")) return ARCH == Arch.X64;
        return true; // unknown spelling: do not hide a library the game may need
    }

    /** JavaFX platform classifier for this OS/arch (win, mac, mac-aarch64, linux, linux-aarch64). */
    public static String javafxClassifier() {
        return switch (KIND) {
            case WINDOWS -> "win";
            case MACOS -> isAppleSilicon() ? "mac-aarch64" : "mac";
            case LINUX -> ARCH == Arch.AARCH64 ? "linux-aarch64" : "linux";
        };
    }

    /**
     * GitHub Release asset that updates this install, or null when this platform has no
     * packaged download yet. The Mac names are fixed by the website's chip picker:
     * ORPHIX-Launcher-macOS-AppleSilicon.dmg and ORPHIX-Launcher-macOS-Intel.dmg.
     */
    public static String updateAssetName(String version) {
        return switch (KIND) {
            case WINDOWS -> "ORPHIX-Launcher-" + version + "-windows.zip";
            case MACOS -> isAppleSilicon()
                ? "ORPHIX-Launcher-macOS-AppleSilicon.dmg"
                : "ORPHIX-Launcher-macOS-Intel.dmg";
            case LINUX -> null;
        };
    }

    /** Opens a folder/file in Explorer, Finder or the Linux file manager. Best effort. */
    public static void openInFileManager(Path p) {
        if (p == null) return;
        try {
            if (isWindows()) {
                new ProcessBuilder("explorer.exe", p.toAbsolutePath().toString()).start();
            } else if (isMac()) {
                new ProcessBuilder("open", p.toAbsolutePath().toString()).start();
            } else {
                new ProcessBuilder("xdg-open", p.toAbsolutePath().toString()).start();
            }
        } catch (Exception e) {
            try {
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(p.toFile());
            } catch (Exception ignored) { }
        }
    }

    /** Brings another process (the running game) to the front. Best effort, per OS. */
    public static void bringProcessToFront(long pid) {
        try {
            if (isWindows()) {
                new ProcessBuilder("powershell", "-NoProfile", "-Command",
                    "(New-Object -ComObject WScript.Shell).AppActivate(" + pid + ")")
                    .redirectErrorStream(true).start();
            } else if (isMac()) {
                new ProcessBuilder("osascript", "-e",
                    "tell application \"System Events\" to set frontmost of "
                    + "(first process whose unix id is " + pid + ") to true")
                    .redirectErrorStream(true).start();
            }
            // Linux has no portable way to raise another app's window; leave it to the WM.
        } catch (Exception ignored) { }
    }

    /**
     * Directories Discord may put its discord-ipc-N unix socket in (macOS/Linux).
     * On macOS Discord uses $TMPDIR; the Snap/Flatpak subfolders only exist on Linux.
     */
    public static List<String> discordIpcDirs() {
        List<String> dirs = new ArrayList<>();
        for (String env : new String[]{"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
            String v = System.getenv(env);
            if (v != null && !v.isBlank() && !dirs.contains(v)) dirs.add(v);
        }
        if (dirs.isEmpty()) dirs.add("/tmp");
        if (isLinux()) {
            String base = dirs.get(0);
            dirs.add(base + "/snap.discord");
            dirs.add(base + "/app/com.discordapp.Discord");
        }
        return dirs;
    }
}
