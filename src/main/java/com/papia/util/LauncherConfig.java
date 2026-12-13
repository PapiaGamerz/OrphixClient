package com.papia.util;

import java.awt.Desktop;
import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;

public final class LauncherConfig {
    private LauncherConfig() {}

    /**
     * Launcher version. Written into orphix-version.properties at build time: every commit
     * pushed to GitHub is built as 2.0.<build number> (see .github/workflows/release.yml).
     */
    public static final String VERSION = readVersion();

    private static String readVersion() {
        try (var in = LauncherConfig.class.getResourceAsStream("/orphix-version.properties")) {
            if (in != null) {
                var p = new java.util.Properties();
                p.load(in);
                String v = p.getProperty("version", "").trim();
                if (!v.isEmpty() && !v.startsWith("$")) return v;
            }
        } catch (Exception ignored) { }
        return "2.0.4";
    }
    /** GitHub repository whose Releases deliver launcher updates (see manager/Updater). */
    public static final String UPDATE_REPO = "papiagamerz/OrphixClient";

    // ── URLs ──────────────────────────────────────────────────────────────────
    /** Official ORPHIX Discord server ("OrphixClient"). Members get the free ORPHIX cape. */
    public static final String DISCORD_URL = "https://discord.gg/2SSs3aBMWQ";
    /** TODO: put your store URL here */
    public static final String STORE_URL   = "";
    /**
     * Base URL of the deployed ORPHIX backend (orphix-backend), e.g. "https://api.orphix.gg".
     * Empty = online features (Discord link, cape, friends) show as unavailable.
     * Can be overridden per install in Settings or with -Dorphix.api=...
     */
    public static final String SERVICES_URL = "https://api.orphix.bond";

    public static final String SKIN_EDIT_URL  =
        "https://www.minecraft.net/en-us/msaprofile/mygames/editskin";
    public static final String NEWS_URL       =
        "https://launchercontent.mojang.com/v2/javaPatchNotes.json";
    public static final String NEWS_BASE      =
        "https://launchercontent.mojang.com";
    public static final String NEWS_PAGE_URL  =
        "https://www.minecraft.net/en-us/articles";

    // ── Disk ──────────────────────────────────────────────────────────────────
    public static final long LOW_DISK_BYTES = 5L * 1024 * 1024 * 1024;

    // ── Config directory ──────────────────────────────────────────────────────
    /** OrphixClient config folder: %APPDATA%\OrphixClient on Windows,
     *  ~/.orphixclient on Linux/Mac */
    public static final Path CONFIG_DIR = resolveConfigDir();

    private static Path resolveConfigDir() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            String appdata = System.getenv("APPDATA");
            if (appdata != null && !appdata.isBlank())
                return Paths.get(appdata, "OrphixClient");
        }
        if (os.contains("mac")) {
            return Paths.get(
                System.getProperty("user.home"),
                "Library", "Application Support", "OrphixClient");
        }
        // Linux / fallback
        return Paths.get(
            System.getProperty("user.home"), ".orphixclient");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    public static void openUrl(String url) {
        if (url == null || url.isBlank()) return;
        Thread.ofVirtual().start(() -> {
            try {
                if (Desktop.isDesktopSupported()
                        && Desktop.getDesktop().isSupported(
                            Desktop.Action.BROWSE))
                    Desktop.getDesktop().browse(URI.create(url));
            } catch (Exception ignored) {}
        });
    }

    public static void openPath(Path p) {
        Thread.ofVirtual().start(() -> {
            try {
                if (Desktop.isDesktopSupported())
                    Desktop.getDesktop().open(p.toFile());
            } catch (Exception ignored) {}
        });
    }
}