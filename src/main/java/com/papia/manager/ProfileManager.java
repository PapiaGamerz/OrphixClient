package com.papia.manager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.papia.model.Profile;
import com.papia.model.Settings;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class ProfileManager {

    private static final Gson GSON =
        new GsonBuilder().setPrettyPrinting().create();

    // ── Root directories ──────────────────────────────────────────────────────
    private Path dataRoot;       // NOT final — changeable via setDataRoot()
    private Path profilesDir;
    private Path settingsFile;

    public ProfileManager() {
        // Load settings first to get custom game dir if set
        Path defaultRoot = Path.of(
            System.getProperty("user.home"), ".orphix-client");
        Path defaultSettings = defaultRoot.resolve("settings.json");

        // Try to read saved game dir from settings
        String savedDir = null;
        if (Files.exists(defaultSettings)) {
            try (Reader r = Files.newBufferedReader(defaultSettings)) {
                Settings s = GSON.fromJson(r, Settings.class);
                if (s != null && s.getGameDataDir() != null
                        && !s.getGameDataDir().isBlank()) {
                    savedDir = s.getGameDataDir();
                }
            } catch (Exception ignored) {}
        }

        Path root = (savedDir != null)
            ? Path.of(savedDir) : defaultRoot;
        initPaths(root);
    }

    private void initPaths(Path root) {
        this.dataRoot    = root;
        this.profilesDir = root.resolve("profiles");
        this.settingsFile = root.resolve("settings.json");
        ensureDir(dataRoot);
        ensureDir(profilesDir);
        ensureDir(dataRoot.resolve("assets"));
        ensureDir(dataRoot.resolve("libraries"));
        ensureDir(dataRoot.resolve("versions"));
        ensureDir(dataRoot.resolve("runtime"));
    }

    // ── Paths ─────────────────────────────────────────────────────────────────
    public Path getDataRoot()           { return dataRoot; }
    public Path getProfilesDir()        { return profilesDir; }
    public Path getRuntimeDir()         { return dataRoot.resolve("runtime"); }
    public Path profileDir(String n)    { return profilesDir.resolve(sanitize(n)); }
    public Path profileJson(String n)   { return profileDir(n).resolve("profile.json"); }
    public Path modsDir(String n)       { return profileDir(n).resolve("mods"); }
    public Path gameDir(String n)       { return profileDir(n).resolve("game"); }
    public Path configDir(String n)     { return gameDir(n).resolve("config"); }
    public Path savesDir(String n)      { return gameDir(n).resolve("saves"); }

    /** Change the game data root at runtime (called from SettingsPage). */
    public void setDataRoot(Path newRoot) {
        initPaths(newRoot);
    }

    // ── CRUD ──────────────────────────────────────────────────────────────────

    public List<Profile> listProfiles() {
        if (!Files.exists(profilesDir)) return new ArrayList<>();
        try (Stream<Path> dirs = Files.list(profilesDir)) {
            List<Profile> result = new ArrayList<>();
            for (Path d : (Iterable<Path>) dirs::iterator) {
                if (!Files.isDirectory(d)) continue;
                Profile p = readProfile(d.getFileName().toString());
                if (p != null) result.add(p);
            }
            result.sort(
                Comparator.comparingLong(Profile::getLastPlayed).reversed()
                    .thenComparing(
                        Comparator.comparingLong(Profile::getCreated)
                            .reversed()));
            return result;
        } catch (IOException e) {
            System.err.println(
                "[ProfileManager] Could not list profiles: " + e);
            return new ArrayList<>();
        }
    }

    public Profile readProfile(String name) {
        Path file = profileJson(name);
        if (!Files.exists(file)) return null;
        try (Reader r = Files.newBufferedReader(file)) {
            Profile p = GSON.fromJson(r, Profile.class);
            if (p == null) return null;
            if (p.getName() == null || p.getName().isBlank())
                p.setName(name);
            return p.normalize();
        } catch (Exception e) {
            System.err.println(
                "[ProfileManager] Skipping unreadable profile '"
                + name + "': " + e);
            return null;
        }
    }

    public Profile createProfile(Profile p) throws IOException {
        p.normalize();
        if (Files.exists(profileJson(p.getName())))
            throw new IOException(
                "Profile \"" + p.getName() + "\" already exists.");
        writeProfile(p);
        return p;
    }

    public void updateProfile(Profile p) throws IOException {
        writeProfile(p);
    }

    public void deleteProfile(String name) throws IOException {
        Path dir = profileDir(name);
        if (Files.exists(dir)) deleteRecursive(dir);
    }

    public Profile duplicateProfile(String name) throws IOException {
        Profile src = readProfile(name);
        if (src == null)
            throw new IOException("Profile not found: " + name);

        String newName = src.getName() + " Copy";
        int i = 2;
        while (Files.exists(profileJson(newName)))
            newName = src.getName() + " Copy " + i++;

        Profile copy = new Profile(
            newName, src.getVersion(), src.getVersionType(),
            src.isMods(), src.getFabricLoader(), src.getIcon());
        copy.setProfileType(src.getProfileType());
        copy.setRamMax(src.getRamMax());
        copy.setJvmArgs(src.getJvmArgs());
        copy.setJavaPath(src.getJavaPath());
        writeProfile(copy);

        Path srcMods = modsDir(src.getName());
        Path dstMods = modsDir(newName);
        if (Files.exists(srcMods)) {
            try (Stream<Path> files = Files.list(srcMods)) {
                for (Path f : (Iterable<Path>) files::iterator) {
                    if (!f.toString().endsWith(".jar")) continue;
                    Files.copy(f, dstMods.resolve(f.getFileName()),
                        StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        return copy;
    }

    // ── Mods ──────────────────────────────────────────────────────────────────

    public List<Path> listMods(String name) throws IOException {
        Path dir = modsDir(name);
        ensureDir(dir);
        try (Stream<Path> files = Files.list(dir)) {
            return files
                .filter(f -> f.toString().endsWith(".jar") || f.toString().endsWith(".jar.disabled"))
                .sorted()
                .collect(Collectors.toList());
        }
    }

    /** Enables or disables a mod by renaming x.jar <-> x.jar.disabled; returns the new path. */
    public Path setModEnabled(String profileName, String fileName, boolean enabled) throws IOException {
        Path dir = modsDir(profileName);
        Path src = dir.resolve(fileName);
        String base = fileName.endsWith(".disabled")
            ? fileName.substring(0, fileName.length() - ".disabled".length()) : fileName;
        Path dst = dir.resolve(enabled ? base : base + ".disabled");
        if (src.equals(dst)) return dst;
        return Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
    }

    public void addMod(String name, Path src) throws IOException {
        Path dir = modsDir(name);
        ensureDir(dir);
        Files.copy(src, dir.resolve(src.getFileName()),
            StandardCopyOption.REPLACE_EXISTING);
    }

    public void removeMod(String profileName, String modFileName)
            throws IOException {
        Path f = modsDir(profileName).resolve(modFileName);
        if (Files.exists(f)) Files.delete(f);
    }

    // ── Settings ──────────────────────────────────────────────────────────────

    public Settings loadSettings() {
        if (!Files.exists(settingsFile)) return Settings.withHardwareDefaults();
        try (Reader r = Files.newBufferedReader(settingsFile)) {
            Settings s = GSON.fromJson(r, Settings.class);
            return s != null ? s : new Settings();
        } catch (Exception e) {
            return new Settings();
        }
    }

    public void saveSettings(Settings s) throws IOException {
        // Always save to default location too so game dir is remembered
        Path defaultSettings = Path.of(
            System.getProperty("user.home"),
            ".papia-client", "settings.json");
        ensureDir(defaultSettings.getParent());
        try (Writer w = Files.newBufferedWriter(defaultSettings)) {
            GSON.toJson(s, w);
        }
        // Also save to current dataRoot if different
        if (!settingsFile.equals(defaultSettings)) {
            ensureDir(dataRoot);
            try (Writer w = Files.newBufferedWriter(settingsFile)) {
                GSON.toJson(s, w);
            }
        }
    }

    // ── Microsoft token helpers ───────────────────────────────────────────────

    /**
     * Save Microsoft auth tokens to settings and persist.
     * Call this after a successful Microsoft login.
     */
    public void saveMicrosoftTokens(Settings s,
                                     String accessToken,
                                     String refreshToken,
                                     String uuid,
                                     String username,
                                     long   expiryMs) throws IOException {
        s.setAuthType("microsoft");
        s.setAccessToken(accessToken);
        s.setRefreshToken(refreshToken);
        s.setUuid(uuid);
        s.setUsername(username);
        s.setTokenExpiry(expiryMs);
        saveSettings(s);
    }

    /**
     * Clear Microsoft tokens (sign out).
     */
    public void clearMicrosoftTokens(Settings s) throws IOException {
        s.setAuthType("offline");
        s.setAccessToken("");
        s.setRefreshToken("");
        s.setUuid("");
        s.setTokenExpiry(0);
        saveSettings(s);
    }

    /**
     * Check if the saved Microsoft token is still valid.
     * Returns true if logged in and token not expired.
     */
    public boolean isMicrosoftLoggedIn(Settings s) {
        return s.isMicrosoftLoggedIn();
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private void writeProfile(Profile p) throws IOException {
        p.normalize();
        String name = p.getName();
        ensureDir(profileDir(name));
        ensureDir(modsDir(name));
        ensureDir(gameDir(name));
        ensureDir(configDir(name));
        ensureDir(savesDir(name));

        Path target = profileJson(name);
        Path tmp    = target.resolveSibling("profile.json.tmp");
        try (Writer w = Files.newBufferedWriter(tmp)) {
            GSON.toJson(p, w);
        }
        try {
            Files.move(tmp, target,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String sanitize(String name) {
        String s = (name == null ? "" : name)
            .replaceAll("[^a-zA-Z0-9_\\- ]", "_").trim();
        if (s.isEmpty()) s = "profile";
        if (s.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])"))
            s = s + "_";
        return s;
    }

    private static void ensureDir(Path dir) {
        try { Files.createDirectories(dir); }
        catch (IOException ignored) {}
    }

    private static void deleteRecursive(Path dir) throws IOException {
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(dir)) {
            paths = walk.sorted(Comparator.reverseOrder())
                .collect(Collectors.toList());
        }
        for (Path p : paths) {
            try { Files.delete(p); }
            catch (IOException e) {
                throw new IOException(
                    "Could not delete " + p.getFileName() +
                    " (is the game or a file still open?)", e);
            }
        }
    }
}