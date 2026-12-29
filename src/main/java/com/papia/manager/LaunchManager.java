package com.papia.manager;

import com.google.gson.*;
import com.papia.model.Profile;
import com.papia.model.Settings;
import com.papia.util.HttpUtil;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

/**
 * Downloads Minecraft assets/libraries/jar and launches the game process.
 * Supports Vanilla and Fabric profiles.
 */
public class LaunchManager {

    private static final String VERSION_MANIFEST =
        "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String FABRIC_META =
        "https://meta.fabricmc.net/v2/versions/loader";
    private static final String RESOURCES_URL =
        "https://resources.download.minecraft.net/";

    private final ProfileManager pm;

    // Callback: (stage, message, percent 0-100 or -1)
    public interface StatusCallback {
        void update(String stage, String message, int percent);
    }

    /**
     * Detailed download statistics (for the launch progress panel).
     * phase: "Preparing" | "Game files" | "Libraries" | "Assets" | "Fabric"
     * totalBytes is 0 while the total is not known yet (or nothing needs downloading).
     */
    public record DownloadStats(String phase, String detail,
                                long doneBytes, long totalBytes,
                                double bytesPerSec,
                                int filesDone, int filesTotal) {}

    public interface StatsCallback {
        void update(DownloadStats stats);
    }

    public LaunchManager(ProfileManager pm) {
        this.pm = pm;
    }

    // ── Version list ──────────────────────────────────────────────────────────

    public List<VersionEntry> fetchVersions(boolean releasesOnly) throws IOException {
        JsonObject manifest = HttpUtil.fetchJson(VERSION_MANIFEST).getAsJsonObject();
        JsonArray arr = manifest.getAsJsonArray("versions");
        List<VersionEntry> list = new ArrayList<>();
        for (JsonElement el : arr) {
            JsonObject v = el.getAsJsonObject();
            String id   = v.get("id").getAsString();
            String type = v.get("type").getAsString();
            String url  = v.get("url").getAsString();
            if (releasesOnly && !type.equals("release")) continue;
            if (!isSupported(id)) continue;
            list.add(new VersionEntry(id, type, url));
            if (list.size() >= 80) break;
        }
        return list;
    }

    /**
     * True for a Minecraft version ORPHIX actually supports: 1.20 and newer.
     *
     * <p>ORPHIX Client is built against modern rendering and mod APIs, so offering 1.16 or
     * 1.7.10 in the list would be offering something that cannot work. The upper end is open:
     * Mojang's manifest is read live, so a new release inside the supported range appears on
     * its own without a launcher update.
     *
     * <p>Mojang changed the numbering after 1.21 - the releases after it are 26.1, 26.2 and
     * so on - so anything that is not a 1.x release is treated as newer than 1.21.
     */
    public static boolean isSupported(String id) {
        if (id == null || id.isBlank()) return false;
        // Pre-releases and release candidates carry the next version's number, so a plain
        // numeric check would let "1.21.2-pre1" through as a stable release.
        if (id.contains("-") || id.contains(" ") || id.contains("w")) return false;
        String[] parts = id.split("\\.");
        int major;
        try {
            major = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return false;   // not a plain release number
        }
        if (major != 1) return major >= 26;      // the 26.x line and anything after it
        if (parts.length < 2) return false;
        try {
            return Integer.parseInt(parts[1]) >= 20;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public List<FabricEntry> fetchFabricLoaders(String mcVersion) {
        try {
            JsonArray arr = HttpUtil.fetchJson(FABRIC_META + "/" + mcVersion).getAsJsonArray();
            List<FabricEntry> result = new ArrayList<>();
            for (int i = 0; i < Math.min(arr.size(), 5); i++) {
                JsonObject entry  = arr.get(i).getAsJsonObject();
                JsonObject loader = entry.getAsJsonObject("loader");
                result.add(new FabricEntry(
                    loader.get("version").getAsString(),
                    loader.get("stable").getAsBoolean()
                ));
            }
            return result;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    // ── Launch ────────────────────────────────────────────────────────────────

    /**
     * Downloads all required files and launches Minecraft with the Java version the
     * Minecraft version requires. Returns the running Process so the caller can monitor it.
     * statsCb (optional) receives byte-based progress: speed, MB done/total, ETA data.
     */
    public Process launch(Profile profile, Settings settings,
                          StatusCallback cb, StatsCallback statsCb) throws Exception {
        return launch(profile, settings, cb, statsCb, null);
    }

    /** Same, and joins a multiplayer server ("host[:port]") as soon as the game starts. */
    public Process launch(Profile profile, Settings settings,
                          StatusCallback cb, StatsCallback statsCb,
                          String joinServer) throws Exception {

        // Refused here rather than in the UI alone: a profile saved before the version rules
        // existed, or edited by hand, would otherwise download a client ORPHIX cannot run.
        VersionSupport.Status support = VersionSupport.of(profile.getVersion());
        if (!support.playable())
            throw new IllegalStateException("ORPHIX cannot launch Minecraft "
                + profile.getVersion() + ". " + support.reason());

        Tracker tracker = new Tracker(statsCb);

        Path root     = pm.getDataRoot();
        Path gameDir  = pm.gameDir(profile.getName());
        Path modsDir  = pm.modsDir(profile.getName());
        Path verDir   = root.resolve("versions").resolve(profile.getVersion());
        Path nativesDir = verDir.resolve("natives");
        Path assetsDir  = root.resolve("assets");
        Path libsDir    = root.resolve("libraries");

        // 0. RAM first, before touching the disk or downloading anything: an
        // invalid saved value (too small, min > max, more than this PC can
        // give) must fail with a clear message, never be silently clamped.
        String ramError = Settings.validateRam(
            effectiveRamMax(profile, settings), settings.getRamMin());
        if (ramError != null) throw new IllegalStateException(ramError);

        Files.createDirectories(gameDir);
        Files.createDirectories(modsDir);
        Files.createDirectories(verDir);
        Files.createDirectories(nativesDir);
        Files.createDirectories(assetsDir);
        Files.createDirectories(libsDir);

        // 1. Fetch version JSON (small; checked against the working margin so
        // an already-installed version still launches on a nearly full disk)
        cb.update("download", "Fetching version info...", 5);
        tracker.phase("Preparing", "Version info");
        Path versionJsonPath = verDir.resolve(profile.getVersion() + ".json");
        JsonObject versionJson;
        if (!Files.exists(versionJsonPath)) {
            requireDiskSpace(root, SMALL_JSON_ESTIMATE_BYTES, "the version info download");
            String versionUrl = getVersionUrl(profile.getVersion());
            HttpUtil.download(versionUrl, versionJsonPath, null);
        }
        try (Reader r = Files.newBufferedReader(versionJsonPath)) {
            versionJson = JsonParser.parseReader(r).getAsJsonObject();
        }

        // 1a. Java runtime required by this Minecraft version
        int requiredJava = versionJson.has("javaVersion")
            ? versionJson.getAsJsonObject("javaVersion").get("majorVersion").getAsInt() : 8;

        // 1b. Asset index (small file) + work out how many bytes we still need.
        // The disk check is operation-aware: only files that are actually
        // missing (or the wrong size, i.e. corrupt) count, plus a small
        // working margin - an installed version needs no download space at all.
        tracker.phase("Preparing", "Checking files");
        JsonObject assetIndexMeta = versionJson.getAsJsonObject("assetIndex");
        Path assetIndexFile = assetsDir.resolve("indexes")
            .resolve(assetIndexMeta.get("id").getAsString() + ".json");
        if (!Files.exists(assetIndexFile)) {
            long indexBytes = assetIndexMeta.has("size")
                ? assetIndexMeta.get("size").getAsLong() : SMALL_JSON_ESTIMATE_BYTES;
            requireDiskSpace(root, indexBytes, "the asset index download");
        }
        JsonObject assetObjects = loadAssetObjects(versionJson, assetsDir);

        Path clientJar = verDir.resolve(profile.getVersion() + ".jar");
        JsonObject clientDl = versionJson.getAsJsonObject("downloads").getAsJsonObject("client");
        long clientSize = clientDl.has("size") ? clientDl.get("size").getAsLong() : 0;
        JsonArray libs = versionJson.getAsJsonArray("libraries");

        long needBytes = 0;
        int needFiles = 0;
        Set<Path> counted = new HashSet<>();
        if (needsDownload(clientJar, clientSize) && counted.add(clientJar)) {
            needBytes += clientSize; needFiles++;
        }
        for (JsonElement libEl : libs) {
            JsonObject lib = libEl.getAsJsonObject();
            JsonObject nat = nativesOf(lib);
            if (nat != null) {
                Path dest = libsDir.resolve(nat.get("path").getAsString());
                long size = nat.has("size") ? nat.get("size").getAsLong() : 0;
                if (needsDownload(dest, size) && counted.add(dest)) {
                    needBytes += size; needFiles++;
                }
            }
            JsonObject artifact = artifactOf(lib);
            if (artifact == null) continue;
            Path dest = libsDir.resolve(artifact.get("path").getAsString());
            long size = artifact.has("size") ? artifact.get("size").getAsLong() : 0;
            if (needsDownload(dest, size) && counted.add(dest)) {
                needBytes += size; needFiles++;
            }
        }
        for (Map.Entry<String, JsonElement> entry : assetObjects.entrySet()) {
            JsonObject o = entry.getValue().getAsJsonObject();
            String hash = o.get("hash").getAsString();
            Path dest = assetsDir.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
            long size = o.has("size") ? o.get("size").getAsLong() : 0;
            if (needsDownload(dest, size) && counted.add(dest)) {
                needBytes += size; needFiles++;
            }
        }

        // Java and Fabric sizes are not in the version JSON, so they are
        // estimated - but only when they actually have to be downloaded.
        boolean javaDownload = javaDownloadNeeded(profile, settings, requiredJava);
        long fabricBytes = fabricEstimateBytes(profile, libsDir);
        long missingBytes = needBytes
            + (javaDownload ? JAVA_RUNTIME_ESTIMATE_BYTES : 0) + fabricBytes;
        List<String> parts = new ArrayList<>();
        if (needBytes > 0) parts.add("game files " + ceilMb(needBytes) + " MB");
        if (javaDownload) parts.add("Java " + requiredJava + " runtime download ~"
            + ceilMb(JAVA_RUNTIME_ESTIMATE_BYTES) + " MB");
        if (fabricBytes > 0) parts.add("Fabric libraries ~" + ceilMb(fabricBytes) + " MB");
        requireDiskSpace(root, missingBytes,
            parts.isEmpty() ? "no downloads needed" : String.join(", ", parts));
        tracker.setTotals(needBytes, needFiles);

        // 1c. Pick (or download, now that space is verified) the Java runtime,
        // then verify the exact executable that will be launched.
        tracker.phase("Preparing", "Java " + requiredJava);
        String javaPath = pickJava(profile, settings, requiredJava, cb, tracker);
        String javaProblem = JavaManager.describeProblem(javaPath, requiredJava);
        if (javaProblem != null)
            throw new IOException("Java " + requiredJava + " is required by Minecraft "
                + profile.getVersion() + ", but the selected Java cannot be used: "
                + javaProblem + ". Set a valid 64-bit Java " + requiredJava
                + " path in Settings or the profile, or clear the custom path to use "
                + "the managed runtime.");

        // 2. Download client jar
        cb.update("download", "Downloading Minecraft " + profile.getVersion() + "...", 10);
        if (needsDownload(clientJar, clientSize)) {
            tracker.phase("Game files", "Minecraft " + profile.getVersion());
            String jarUrl = clientDl.get("url").getAsString();
            final long cs = clientSize;
            HttpUtil.download(jarUrl, clientJar,
                p -> {
                    cb.update("download", "Minecraft jar " + (int)(p*100) + "%", 10 + (int)(p*20));
                    tracker.fileProgress(p * cs);
                });
            tracker.fileDone(Files.size(clientJar));
        }

        // 3. Download libraries
        cb.update("download", "Downloading libraries...", 30);
        tracker.phase("Libraries", "");
        List<Path> classpath = new ArrayList<>();
        classpath.add(clientJar);
        int libIdx = 0;
        for (JsonElement libEl : libs) {
            libIdx++;
            JsonObject nat = nativesOf(libEl.getAsJsonObject());
            if (nat != null) {
                Path dest = libsDir.resolve(nat.get("path").getAsString());
                long natSize = nat.has("size") ? nat.get("size").getAsLong() : 0;
                if (needsDownload(dest, natSize)) {
                    tracker.detail(fileName(dest.toString()));
                    Files.createDirectories(dest.getParent());
                    HttpUtil.download(nat.get("url").getAsString(), dest, null);
                    tracker.fileDone(Files.size(dest));   // counted in the totals above
                }
                extractNatives(dest, nativesDir);
            }
            JsonObject artifact = artifactOf(libEl.getAsJsonObject());
            if (artifact == null) continue;
            String path  = artifact.get("path").getAsString();
            String url   = artifact.get("url").getAsString();
            Path dest    = libsDir.resolve(path);
            long libSize = artifact.has("size") ? artifact.get("size").getAsLong() : 0;
            if (needsDownload(dest, libSize)) {
                tracker.detail(fileName(path));
                Files.createDirectories(dest.getParent());
                HttpUtil.download(url, dest, null);
                tracker.fileDone(Files.size(dest));
            }
            classpath.add(dest);
            int pct = 30 + (int)((double) libIdx / libs.size() * 20);
            cb.update("download", "Library " + libIdx + "/" + libs.size(), pct);
        }

        // 4. Download assets
        cb.update("download", "Downloading assets...", 50);
        downloadAssets(assetObjects, assetsDir, cb, tracker);

        // 5. Fabric (if enabled)
        if (profile.isMods() && profile.getFabricLoader() != null) {
            cb.update("download", "Installing Fabric...", 80);
            tracker.phase("Fabric", "");
            installFabric(profile, libsDir, classpath, cb, tracker);
            // keep the bundled ORPHIX Client up to date (a disabled copy stays disabled)
            if (!"vanilla".equals(profile.getProfileType())) {
                try { OrphixMod.ensure(profile.getVersion(), modsDir); }
                catch (IOException e) { cb.update("download", "Could not update ORPHIX Client: " + e.getMessage(), 90); }
            }
        }
        tracker.finish();

        // 6. Build launch command
        cb.update("launch", "Starting Minecraft...", 95);
        String assetIndex = versionJson.getAsJsonObject("assetIndex").get("id").getAsString();
        String mainClass  = profile.isMods() && profile.getFabricLoader() != null
                ? "net.fabricmc.loader.impl.launch.knot.KnotClient"
                : versionJson.get("mainClass").getAsString();

        List<String> cmd = buildCommand(
            javaPath, settings, profile, classpath,
            gameDir, assetsDir, nativesDir, assetIndex, mainClass, versionJson
        );
        if (joinServer != null && !joinServer.isBlank()) {
            if (versionJson.toString().contains("quickPlayMultiplayer")) {
                cmd.add("--quickPlayMultiplayer"); cmd.add(joinServer.trim());
            } else {
                var addr = com.papia.util.ServerPinger.parse(joinServer);
                cmd.add("--server"); cmd.add(addr.host());
                cmd.add("--port");   cmd.add(String.valueOf(addr.port()));
            }
        }

        cb.update("running", "Minecraft is running!", 100);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(gameDir.toFile());
        pb.redirectErrorStream(true);
        return pb.start();
    }

    // ── Asset download ────────────────────────────────────────────────────────

    /** Downloads the (small) asset index if needed and returns its "objects" map. */
    private JsonObject loadAssetObjects(JsonObject versionJson, Path assetsDir) throws Exception {
        JsonObject assetIndexMeta = versionJson.getAsJsonObject("assetIndex");
        String indexId  = assetIndexMeta.get("id").getAsString();
        String indexUrl = assetIndexMeta.get("url").getAsString();

        Path indexDir  = assetsDir.resolve("indexes");
        Path indexFile = indexDir.resolve(indexId + ".json");
        Files.createDirectories(indexDir);
        if (!Files.exists(indexFile)) {
            HttpUtil.download(indexUrl, indexFile, null);
        }

        try (Reader r = Files.newBufferedReader(indexFile)) {
            return JsonParser.parseReader(r).getAsJsonObject().getAsJsonObject("objects");
        }
    }

    private void downloadAssets(JsonObject objects, Path assetsDir,
                                StatusCallback cb, Tracker tracker) throws Exception {
        Path objectsDir = assetsDir.resolve("objects");
        Files.createDirectories(objectsDir);
        tracker.phase("Assets", "");
        int total = objects.size(), done = 0;
        for (Map.Entry<String, JsonElement> entry : objects.entrySet()) {
            JsonObject o = entry.getValue().getAsJsonObject();
            String hash = o.get("hash").getAsString();
            String prefix = hash.substring(0, 2);
            Path dest = objectsDir.resolve(prefix).resolve(hash);
            long size = o.has("size") ? o.get("size").getAsLong() : 0;
            if (needsDownload(dest, size)) {
                tracker.detail(fileName(entry.getKey()));
                Files.createDirectories(dest.getParent());
                HttpUtil.download(RESOURCES_URL + prefix + "/" + hash, dest, null);
                tracker.fileDone(Files.size(dest));
            }
            done++;
            if (done % 50 == 0) {
                cb.update("download", "Assets " + done + "/" + total,
                          50 + (int)((double) done / total * 20));
            }
        }
    }

    // ── Fabric install ────────────────────────────────────────────────────────

    private void installFabric(Profile profile, Path libsDir,
                               List<Path> classpath, StatusCallback cb,
                               Tracker tracker) throws Exception {
        String fabricVersion = profile.getFabricLoader();
        String mcVersion     = profile.getVersion();
        String metaUrl = String.format(
            "https://meta.fabricmc.net/v2/versions/loader/%s/%s/profile/json",
            mcVersion, fabricVersion);

        Path fabricJson = libsDir.resolve("fabric-" + mcVersion + "-" + fabricVersion + ".json");
        if (!Files.exists(fabricJson)) {
            HttpUtil.download(metaUrl, fabricJson, null);
        }

        JsonObject fabricProfile;
        try (Reader r = Files.newBufferedReader(fabricJson)) {
            fabricProfile = JsonParser.parseReader(r).getAsJsonObject();
        }

        JsonArray libs = fabricProfile.getAsJsonArray("libraries");
        int idx = 0;
        for (JsonElement libEl : libs) {
            idx++;
            JsonObject lib = libEl.getAsJsonObject();
            String name = lib.get("name").getAsString();
            String url  = lib.has("url") ? lib.get("url").getAsString()
                                         : "https://repo1.maven.org/maven2/";
            Path dest = mavenPath(libsDir, name);
            if (!Files.exists(dest)) {
                tracker.detail(fileName(mavenRelPath(name)));
                Files.createDirectories(dest.getParent());
                String downloadUrl = url + mavenRelPath(name);
                HttpUtil.download(downloadUrl, dest, null);
                tracker.fileDoneExtra(Files.size(dest));   // size was not known in advance
            }
            classpath.add(dest);
            cb.update("download", "Fabric lib " + idx + "/" + libs.size(), 80 + (int)((double) idx / libs.size() * 10));
        }
    }

    private Path mavenPath(Path base, String name) {
        return base.resolve(mavenRelPath(name));
    }

    private String mavenRelPath(String name) {
        // name = "group:artifact:version"
        String[] parts = name.split(":");
        String group   = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version  = parts[2];
        return group + "/" + artifact + "/" + version + "/" + artifact + "-" + version + ".jar";
    }

    // ── Command builder ───────────────────────────────────────────────────────

    private List<String> buildCommand(String javaPath, Settings settings,
                                      Profile profile, List<Path> classpath,
                                      Path gameDir, Path assetsDir, Path nativesDir,
                                      String assetIndex, String mainClass,
                                      JsonObject versionJson) {
        List<String> cmd = new ArrayList<>();
        cmd.add(javaPath);
        // LWJGL/GLFW on macOS must own the first thread or the game window never opens.
        if (com.papia.util.Os.isMac()) cmd.add("-XstartOnFirstThread");

        // Memory: the profile override wins. launch() already validated this
        // pair; re-checking here keeps buildCommand honest for any other
        // caller instead of silently clamping min to max or inventing a size.
        String max = effectiveRamMax(profile, settings);
        String ramError = Settings.validateRam(max, settings.getRamMin());
        if (ramError != null) throw new IllegalStateException(ramError);
        long maxMb = Settings.parseRamMb(max);
        long minMb = Settings.parseRamMb(settings.getRamMin());
        cmd.add("-Xms" + minMb + "M");
        cmd.add("-Xmx" + maxMb + "M");

        // Mojang launcher's default G1 settings (safe on low-memory machines)
        cmd.add("-XX:+UnlockExperimentalVMOptions");
        cmd.add("-XX:+UseG1GC");
        cmd.add("-XX:G1NewSizePercent=20");
        cmd.add("-XX:G1ReservePercent=20");
        cmd.add("-XX:MaxGCPauseMillis=50");
        cmd.add("-XX:G1HeapRegionSize=32M");

        // Natives
        cmd.add("-Djava.library.path=" + nativesDir.toAbsolutePath());
        cmd.add("-Dminecraft.launcher.brand=ORPHIX");
        cmd.add("-Dminecraft.launcher.version=" + com.papia.util.LauncherConfig.VERSION);
        cmd.add("-Dorphix.profile=" + profile.getName());
        // Native libraries (JNA, LWJGL) unpack into a temp folder: keep it next to the game data
        // instead of the Windows temp folder on C:, so a full system drive cannot crash the game.
        try {
            Path tmp = pm.getDataRoot().resolve("temp");
            Files.createDirectories(tmp);
            String t = tmp.toAbsolutePath().toString();
            cmd.add("-Djava.io.tmpdir=" + t);
            cmd.add("-Djna.tmpdir=" + t);
            cmd.add("-Dorg.lwjgl.system.SharedLibraryExtractPath=" + t);
        } catch (IOException ignored) { }
        // The profile keeps its mods next to the game folder (profiles/<name>/mods), not in
        // gameDir/mods where Fabric looks by default: point Fabric at the profile's mods folder.
        if (profile.isMods() && profile.getFabricLoader() != null)
            cmd.add("-Dfabric.modsFolder=" + pm.modsDir(profile.getName()).toAbsolutePath());

        // Ely.by sessions are verified by Ely.by, not Mojang, so the game has to run with the
        // authlib-injector agent: without it an online server rejects the login. The agent is
        // added only for an Ely.by account, and a failure here is not fatal - the game still
        // starts, it just cannot join online servers, which is what the log line explains.
        if (settings.isElyByLoggedIn()) {
            try {
                String agent = AuthlibInjector.jvmArg(AuthlibInjector.ensure());
                if (agent != null) cmd.add(agent);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                System.out.println("[ORPHIX] authlib-injector could not be prepared, so this "
                    + "Ely.by session will not be accepted by online servers: " + e.getMessage());
            }
        }

        // Extra JVM args: launcher-wide first, then the profile's own
        for (String extra : new String[]{settings.getJvmArgs(), profile.getJvmArgs()}) {
            if (extra == null || extra.isBlank()) continue;
            for (String arg : extra.trim().split("\\s+")) cmd.add(arg);
        }

        // Classpath
        cmd.add("-cp");
        StringBuilder cp = new StringBuilder();
        String sep = System.getProperty("path.separator");
        for (Path p : classpath) {
            if (cp.length() > 0) cp.append(sep);
            cp.append(p.toAbsolutePath());
        }
        cmd.add(cp.toString());

        // Main class
        cmd.add(mainClass);

        // Game arguments
        cmd.add("--username");     cmd.add(settings.getUsername());
        cmd.add("--version");      cmd.add(profile.getVersion());
        cmd.add("--gameDir");      cmd.add(gameDir.toAbsolutePath().toString());
        cmd.add("--assetsDir");    cmd.add(assetsDir.toAbsolutePath().toString());
        cmd.add("--assetIndex");   cmd.add(assetIndex);

        // Auth. An authenticated account - Microsoft or Ely.by - passes its real token and
        // UUID; only a genuinely offline account falls back to a derived UUID and a dummy
        // token, so a name typed into the offline box can never look like a signed-in account.
        boolean authed = settings.isAuthenticated();
        String token = authed ? settings.getAccessToken() : "0";
        String userUuid = authed && settings.getUuid() != null && !settings.getUuid().isBlank()
            ? settings.getUuid() : offlineUuid(settings.getUsername());
        cmd.add("--accessToken"); cmd.add(token);
        cmd.add("--uuid");        cmd.add(userUuid);
        // "msa" is Microsoft's own account type; Ely.by speaks Yggdrasil, which the game calls
        // "mojang" and treats as a verifiable session once authlib-injector has redirected it.
        cmd.add("--userType");
        cmd.add(settings.isMicrosoftLoggedIn() ? "msa"
            : settings.isElyByLoggedIn() ? "mojang" : "legacy");

        // 1.7.10 – 1.12 refuse to start without this argument
        if (versionJson.has("minecraftArguments")
                && versionJson.get("minecraftArguments").getAsString().contains("${user_properties}")) {
            cmd.add("--userProperties"); cmd.add("{}");
        }

        // Resolution
        if (settings.getResolution() != null && settings.getResolution().contains("x")) {
            String[] res = settings.getResolution().split("x");
            cmd.add("--width");  cmd.add(res[0]);
            cmd.add("--height"); cmd.add(res[1]);
        }

        return cmd;
    }

    // ── Java / natives / identity helpers ─────────────────────────────────────

    /**
     * A custom Java path (profile first, then launcher-wide) is used only when it
     * can run this Minecraft version; otherwise the managed runtime for the
     * required major version is used (downloaded once if missing).
     */
    private String pickJava(Profile profile, Settings settings, int required,
                            StatusCallback cb, Tracker tracker) throws Exception {
        String custom = profile.getJavaPath() != null && !profile.getJavaPath().isBlank()
            ? profile.getJavaPath() : settings.getJavaPath();
        if (custom != null && !custom.isBlank()) {
            String resolved = JavaManager.resolveExecutable(custom);
            String problem = JavaManager.describeProblem(resolved, required);
            if (problem == null) return resolved;
            cb.update("download", "Custom Java cannot be used (" + problem
                + ") - using managed Java " + required, 5);
        }
        // The Java runtime is a ~180 MB download. JavaManager reports its real percentage in
        // the message, so map it onto the first slice of the bar instead of pinning it at 5:
        // pinning it was why the launcher sat on "Preparing... 0%" for minutes on end.
        return new JavaManager(pm.getRuntimeDir())
            .ensureJava(required, msg -> {
                tracker.phase("Preparing", msg);
                cb.update("download", msg, javaStagePercent(msg));
            });
    }

    /** True when no usable Java for this version exists yet, so one must be downloaded. */
    private boolean javaDownloadNeeded(Profile profile, Settings settings, int required) {
        String custom = profile.getJavaPath() != null && !profile.getJavaPath().isBlank()
            ? profile.getJavaPath() : settings.getJavaPath();
        if (custom != null && !custom.isBlank()
                && JavaManager.describeProblem(
                       JavaManager.resolveExecutable(custom), required) == null)
            return false;
        return !new JavaManager(pm.getRuntimeDir()).hasUsable(required);
    }

    /** The RAM maximum that applies: the profile override wins over Settings. */
    private static String effectiveRamMax(Profile profile, Settings settings) {
        return profile.getRamMax() != null && !profile.getRamMax().isBlank()
            ? profile.getRamMax() : settings.getRamMax();
    }

    /**
     * Estimated bytes still to download for Fabric, or 0 when it is installed.
     * Maven library sizes are not in the Fabric profile JSON, so a missing
     * install is estimated as one lump rather than guessed per file.
     */
    private long fabricEstimateBytes(Profile profile, Path libsDir) {
        if (!profile.isMods() || profile.getFabricLoader() == null) return 0;
        Path fabricJson = libsDir.resolve(
            "fabric-" + profile.getVersion() + "-" + profile.getFabricLoader() + ".json");
        if (!Files.exists(fabricJson)) return FABRIC_ESTIMATE_BYTES;
        try (Reader r = Files.newBufferedReader(fabricJson)) {
            JsonArray libs = JsonParser.parseReader(r).getAsJsonObject()
                .getAsJsonArray("libraries");
            for (JsonElement libEl : libs) {
                String name = libEl.getAsJsonObject().get("name").getAsString();
                if (!Files.exists(mavenPath(libsDir, name))) return FABRIC_ESTIMATE_BYTES;
            }
            return 0;
        } catch (Exception e) {
            return FABRIC_ESTIMATE_BYTES;   // unreadable profile: assume a reinstall
        }
    }

    /** Java-runtime messages occupy 2–15% of the overall bar; everything else follows after. */
    private static int javaStagePercent(String msg) {
        java.util.regex.Matcher m = JAVA_PERCENT.matcher(msg == null ? "" : msg);
        if (!m.find()) return 5;
        try {
            int pct = Integer.parseInt(m.group(1));
            return 2 + Math.round(pct * 0.13f);
        } catch (NumberFormatException e) {
            return 5;
        }
    }

    private static final java.util.regex.Pattern JAVA_PERCENT =
        java.util.regex.Pattern.compile("(\\d{1,3})%");

    /** The natives classifier download of a legacy (pre-1.19) library for this OS, or null. */
    private JsonObject nativesOf(JsonObject lib) {
        if (!lib.has("natives") || !isLibAllowed(lib) || !lib.has("downloads")) return null;
        JsonObject natives = lib.getAsJsonObject("natives");
        if (!natives.has(currentOs())) return null;
        String bits = System.getProperty("os.arch").contains("64") ? "64" : "32";
        String key = natives.get(currentOs()).getAsString().replace("${arch}", bits);
        JsonObject downloads = lib.getAsJsonObject("downloads");
        if (!downloads.has("classifiers")) return null;
        JsonObject cls = downloads.getAsJsonObject("classifiers");
        return cls.has(key) ? cls.getAsJsonObject(key) : null;
    }

    private static void extractNatives(Path jar, Path nativesDir) throws IOException {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var e = entries.nextElement();
                if (e.isDirectory() || e.getName().startsWith("META-INF")) continue;
                Path out = nativesDir.resolve(Path.of(e.getName()).getFileName().toString());
                if (Files.exists(out)) continue;
                try (InputStream in = zip.getInputStream(e)) {
                    Files.copy(in, out);
                }
            }
        }
    }

    /** The UUID offline-mode servers assign to a name, so worlds keep the same player. */
    static String offlineUuid(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + (name == null ? "" : name))
            .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString().replace("-", "");
    }

    /** "4G" / "1.5G" / "1536M" / "2048" -> megabytes, or def when unparsable. */
    static long toMb(String size, long def) {
        long mb = Settings.parseRamMb(size);
        return mb < 0 ? def : mb;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Working space kept free for logs, temp extraction and world saves. */
    private static final long OPERATIONAL_MARGIN_BYTES = 64L * 1024 * 1024;
    /** Version/asset-index JSON downloads (their exact size is not always declared). */
    private static final long SMALL_JSON_ESTIMATE_BYTES = 1024L * 1024;
    /**
     * Peak space for a managed Java runtime: the Adoptium archive plus the
     * extracted runtime exist side by side until the archive is deleted.
     */
    private static final long JAVA_RUNTIME_ESTIMATE_BYTES = 256L * 1024 * 1024;
    /** Fabric loader + libraries when any of them still has to be downloaded. */
    private static final long FABRIC_ESTIMATE_BYTES = 16L * 1024 * 1024;

    /** True when a file is absent, or present at the wrong size (corrupt/partial). */
    private static boolean needsDownload(Path dest, long expectedSize) {
        try {
            if (!Files.isRegularFile(dest)) return true;
            return expectedSize > 0 && Files.size(dest) != expectedSize;
        } catch (IOException e) {
            return true;
        }
    }

    private static long ceilMb(long bytes) {
        return (bytes + 1024L * 1024 - 1) / (1024L * 1024);
    }

    /**
     * Operation-aware disk check: the bytes this launch actually has to
     * download, plus {@link #OPERATIONAL_MARGIN_BYTES} of working space.
     * An already-installed version therefore launches with only the margin
     * free. When space is short, ORPHIX's own stale partial downloads are
     * removed first and the check is retried before failing.
     */
    private static void requireDiskSpace(Path root, long downloadBytes, String detail)
            throws IOException {
        long required = downloadBytes + OPERATIONAL_MARGIN_BYTES;
        long free = freeBytes(root);
        if (free < 0 || free >= required) {
            requireTempSpace(root);
            return;
        }
        long freed = cleanupOwnPartials(root);
        free = freeBytes(root);
        if (free < 0 || free >= required) {
            requireTempSpace(root);
            return;
        }
        throw new IOException(String.format(
            "Not enough disk space in the ORPHIX game folder (%s): this launch needs about "
                + "%d MB (%s, plus %d MB working space for logs and temp files) but only "
                + "%d MB is free%s. Free at least %d MB more, or point the game folder at "
                + "another drive in Settings.",
            root, ceilMb(required), detail, ceilMb(OPERATIONAL_MARGIN_BYTES),
            free / (1024 * 1024),
            freed > 0 ? " (after removing " + ceilMb(freed)
                + " MB of ORPHIX's own incomplete downloads)" : "",
            ceilMb(required - free)));
    }

    /**
     * The game itself uses a temp folder inside the game data, but the
     * launcher JVM and the Java probe use the system temp folder; a completely
     * full system drive can hang those. Only the working margin is required
     * there, and only when it is a different drive from the game folder.
     */
    private static void requireTempSpace(Path root) throws IOException {
        try {
            Path tmp = Path.of(System.getProperty("java.io.tmpdir", "."));
            Path rootStore = existingAncestor(root);
            Path tmpStore = existingAncestor(tmp);
            if (rootStore == null || tmpStore == null) return;
            // FileStore has no value equality, so compare store names
            // (the drive/mount path) to tell "same drive" from "other drive".
            if (Files.getFileStore(rootStore).name()
                    .equals(Files.getFileStore(tmpStore).name())) return;
            long free = Files.getFileStore(tmpStore).getUsableSpace();
            if (free < OPERATIONAL_MARGIN_BYTES)
                throw new IOException(String.format(
                    "Not enough disk space in the system temp folder (%s): only %d MB is "
                        + "free and at least %d MB of working space is needed. "
                        + "Free some space on that drive and try again.",
                    tmp, free / (1024 * 1024), ceilMb(OPERATIONAL_MARGIN_BYTES)));
        } catch (java.nio.file.FileSystemException e) {
            // cannot read the file store: let the launch continue rather than block it
        }
    }

    private static Path existingAncestor(Path path) {
        Path probe = path;
        while (probe != null && !Files.exists(probe)) probe = probe.getParent();
        return probe;
    }

    /** Usable bytes on the drive holding path, or -1 when it cannot be read. */
    private static long freeBytes(Path path) {
        try {
            Path probe = existingAncestor(path);
            if (probe == null) return -1;
            return Files.getFileStore(probe).getUsableSpace();
        } catch (IOException e) {
            return -1;   // unknown: do not block a launch we cannot measure
        }
    }

    /**
     * Deletes ORPHIX's own incomplete downloads: the {@code .part} files
     * HttpUtil writes before moving a finished download into place. Only the
     * download areas (versions, libraries, assets, runtime) are touched -
     * never profiles, worlds, mods or any other user data - and a .part file
     * modified in the last two minutes is left alone in case another launcher
     * instance is downloading right now. Returns bytes freed.
     */
    private static long cleanupOwnPartials(Path root) {
        long freed = 0;
        long cutoff = System.currentTimeMillis() - 2 * 60 * 1000L;
        for (String area : new String[]{"versions", "libraries", "assets", "runtime"}) {
            Path dir = root.resolve(area);
            if (!Files.isDirectory(dir)) continue;
            try (var walk = Files.walk(dir)) {
                for (Path p : walk.filter(f -> f.getFileName().toString().endsWith(".part"))
                        .toList()) {
                    try {
                        if (!Files.isRegularFile(p)) continue;
                        if (Files.getLastModifiedTime(p).toMillis() > cutoff) continue;
                        long size = Files.size(p);
                        if (Files.deleteIfExists(p)) freed += size;
                    } catch (IOException ignored) { }
                }
            } catch (IOException ignored) { }
        }
        return freed;
    }

    private String getVersionUrl(String versionId) throws IOException {
        JsonObject manifest = HttpUtil.fetchJson(VERSION_MANIFEST).getAsJsonObject();
        for (JsonElement el : manifest.getAsJsonArray("versions")) {
            JsonObject v = el.getAsJsonObject();
            if (v.get("id").getAsString().equals(versionId)) {
                return v.get("url").getAsString();
            }
        }
        throw new IOException("Version not found in manifest: " + versionId);
    }

    /** The downloadable artifact of a library, or null if it is not needed on this OS. */
    private JsonObject artifactOf(JsonObject lib) {
        if (!isLibAllowed(lib)) return null;
        if (!lib.has("downloads")) return null;
        JsonObject downloads = lib.getAsJsonObject("downloads");
        if (!downloads.has("artifact")) return null;
        return downloads.getAsJsonObject("artifact");
    }

    private static String fileName(String path) {
        int i = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return i >= 0 ? path.substring(i + 1) : path;
    }

    private boolean isLibAllowed(JsonObject lib) {
        if (!lib.has("rules")) return true;
        for (JsonElement ruleEl : lib.getAsJsonArray("rules")) {
            JsonObject rule = ruleEl.getAsJsonObject();
            String action = rule.get("action").getAsString();
            if (rule.has("os")) {
                JsonObject osRule = rule.getAsJsonObject("os");
                String os = osRule.get("name").getAsString();
                String current = currentOs();
                // Match the CPU too: on Apple Silicon the arm64 LWJGL natives are a
                // different library entry from the x64 ones, and picking x64 crashes.
                String ruleArch = osRule.has("arch") ? osRule.get("arch").getAsString() : null;
                boolean matches = os.equals(current)
                    && com.papia.util.Os.minecraftArchMatches(ruleArch);
                if ("allow".equals(action) && !matches) return false;
                if ("disallow".equals(action) && matches) return false;
            }
        }
        return true;
    }

    private static String currentOs() { return com.papia.util.Os.minecraftOsName(); }

    // ── Download statistics tracker ───────────────────────────────────────────

    /** Counts bytes, measures speed over a 3 second window, throttles callbacks. */
    private static final class Tracker {
        private final StatsCallback cb;
        private long total, completed;
        private double inFlight;
        private int filesTotal, filesDone;
        private String phase = "Preparing", detail = "";
        private final ArrayDeque<long[]> samples = new ArrayDeque<>();
        private long lastEmit;

        Tracker(StatsCallback cb) { this.cb = cb; }

        synchronized void setTotals(long bytes, int files) {
            total = bytes;
            filesTotal = files;
            emit(true);
        }

        synchronized void phase(String p, String d) {
            phase = p;
            detail = d;
            emit(true);
        }

        synchronized void detail(String d) { detail = d; }

        /** Bytes of the file currently downloading (when a progress callback exists). */
        synchronized void fileProgress(double bytesSoFar) {
            inFlight = bytesSoFar;
            emit(false);
        }

        synchronized void fileDone(long size) {
            completed += size;
            inFlight = 0;
            filesDone++;
            emit(false);
        }

        /** A file whose size was not known in advance (adds to the total as well). */
        synchronized void fileDoneExtra(long size) {
            total += size;
            filesTotal++;
            fileDone(size);
        }

        synchronized void finish() { emit(true); }

        private void emit(boolean force) {
            if (cb == null) return;
            long now = System.currentTimeMillis();
            if (!force && now - lastEmit < 120) return;
            lastEmit = now;

            long done = completed + (long) inFlight;
            samples.addLast(new long[]{now, done});
            while (samples.size() > 1 && now - samples.peekFirst()[0] > 3000) samples.removeFirst();

            double speed = 0;
            if (samples.size() > 1) {
                long[] a = samples.peekFirst(), b = samples.peekLast();
                long dt = b[0] - a[0];
                if (dt > 0) speed = Math.max(0, (b[1] - a[1]) * 1000.0 / dt);
            }
            cb.update(new DownloadStats(phase, detail, done, total, speed, filesDone, filesTotal));
        }
    }

    // ── Data classes ──────────────────────────────────────────────────────────

    public record VersionEntry(String id, String type, String url) {}
    public record FabricEntry(String version, boolean stable) {}
}