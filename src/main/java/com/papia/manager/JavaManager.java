package com.papia.manager;

import com.papia.util.HttpUtil;

import java.io.*;
import java.nio.file.*;
import java.util.function.Consumer;

/**
 * Finds a suitable Java 17+ JRE.
 * Order: system "java" → previously downloaded JRE → download from Adoptium.
 */
public class JavaManager {

    private static final int REQUIRED = 17;
    private static final String ADOPTIUM =
        "https://api.adoptium.net/v3/binary/latest/%d/ga/%s/%s/jre/hotspot/normal/eclipse";

    private final Path runtimeDir;

    public JavaManager(Path runtimeDir) {
        this.runtimeDir = runtimeDir;
    }

    /**
     * Returns the path to a valid java executable.
     * onStatus: called with status messages for the splash screen.
     */
    public String ensureJava(Consumer<String> onStatus) throws Exception {
        onStatus.accept("Checking Java...");

        // 1. System java
        int sys = majorVersion("java");
        if (sys >= REQUIRED) { onStatus.accept("Java " + sys + " found!"); return "java"; }

        // 2. Previously downloaded
        Path local = runtimeDir.resolve("java");
        String localBin = findBin(local);
        if (localBin != null) {
            int v = majorVersion(localBin);
            if (v >= REQUIRED) { onStatus.accept("Java " + v + " found (local)!"); return localBin; }
        }

        // 3. Download
        return downloadJava(onStatus);
    }

    private static final java.util.Map<String, Integer> VERSION_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Returns a java executable whose major version is exactly the one a Minecraft
     * version declares (javaVersion.majorVersion), downloading a Temurin runtime into
     * runtime/java-&lt;major&gt; when none is installed. For Java 16+ a newer LTS is
     * accepted when the exact build cannot be downloaded; Java 8 has no substitute.
     */
    public synchronized String ensureJava(int major, Consumer<String> onStatus) throws Exception {
        if (major <= 0) major = 8;
        onStatus.accept("Checking Java " + major + "...");

        if (cachedMajor("java") == major) return "java";
        String bin = findBin(runtimeDir.resolve("java-" + major));
        if (bin != null && cachedMajor(bin) == major) return bin;
        String legacy = findBin(runtimeDir.resolve("java"));
        if (legacy != null && cachedMajor(legacy) == major) return legacy;

        try {
            return downloadJava(major, runtimeDir.resolve("java-" + major), onStatus);
        } catch (Exception e) {
            if (major < 16) throw new IOException("Could not download Java " + major
                + " (required by this Minecraft version): " + e.getMessage(), e);
            for (int lts : new int[]{17, 21, 25}) {
                if (lts <= major) continue;
                String alt = findBin(runtimeDir.resolve("java-" + lts));
                if (alt != null && cachedMajor(alt) == lts) return alt;
                try { return downloadJava(lts, runtimeDir.resolve("java-" + lts), onStatus); }
                catch (Exception ignored) { }
            }
            throw new IOException("Could not download Java " + major + ": " + e.getMessage(), e);
        }
    }

    /** Like {@link #majorVersion} but remembers the answer for this session. */
    public static int cachedMajor(String javaBin) {
        return VERSION_CACHE.computeIfAbsent(javaBin, JavaManager::majorVersion);
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private String downloadJava(Consumer<String> onStatus) throws Exception {
        return downloadJava(REQUIRED, runtimeDir.resolve("java"), onStatus);
    }

    private String downloadJava(int major, Path target, Consumer<String> onStatus) throws Exception {
        String os   = osName();
        String arch = archName();
        boolean zip = System.getProperty("os.name").toLowerCase().contains("win");

        Files.createDirectories(runtimeDir);
        Path archive = runtimeDir.resolve("java-" + major + (zip ? ".zip" : ".tar.gz"));

        onStatus.accept("Downloading Java " + major + "...");
        try {
            HttpUtil.download(String.format(ADOPTIUM, major, os, arch), archive, p ->
                onStatus.accept(String.format("Downloading Java %d... %d%%", major, (int)(p * 100))));
        } catch (IOException noJre) {
            // some Temurin releases only ship a JDK image
            HttpUtil.download(String.format(ADOPTIUM.replace("/jre/", "/jdk/"), major, os, arch), archive, p ->
                onStatus.accept(String.format("Downloading Java %d... %d%%", major, (int)(p * 100))));
        }

        onStatus.accept("Installing Java " + major + "...");
        deleteDir(target);
        Files.createDirectories(target);

        // Extract
        if (zip) {
            runCommand("tar", "-xf", archive.toString(), "-C", target.toString());
        } else {
            runCommand("tar", "-xzf", archive.toString(), "-C", target.toString());
        }
        Files.deleteIfExists(archive);

        String bin = findBin(target);
        if (bin == null) throw new IOException("Java installed but executable not found in " + target);
        if (!zip) runCommand("chmod", "+x", bin);

        VERSION_CACHE.remove(bin);
        onStatus.accept("Java " + major + " is ready!");
        return bin;
    }

    /**
     * Returns major version of given java binary, or 0 on failure.
     *
     * <p>Bounded by a timeout on purpose: a JVM whose temp directory is full or unwritable can
     * hang on startup, and an unbounded waitFor() here left the launcher sitting on
     * "Preparing... 0%" forever with no error and no download ever starting.
     */
    public static int majorVersion(String javaBin) {
        Process p = null;
        try {
            p = new ProcessBuilder(javaBin, "-version")
                    .redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes());
            if (!p.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return 0;                       // treat an unresponsive JVM as unusable
            }
            // e.g. 'version "17.0.9"' or 'version "1.8.0_392"'
            var m = java.util.regex.Pattern
                    .compile("version \"(\\d+)(?:\\.(\\d+))?")
                    .matcher(out);
            if (!m.find()) return 0;
            int major = Integer.parseInt(m.group(1));
            if (major == 1 && m.group(2) != null) major = Integer.parseInt(m.group(2));
            return major;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Search dir recursively for a java executable inside a "bin" folder. */
    public static String findBin(Path dir) {
        if (!Files.exists(dir)) return null;
        String exe = System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java";
        try {
            return Files.walk(dir)
                    .filter(p -> p.getFileName().toString().equals(exe)
                                 && p.getParent() != null
                                 && p.getParent().getFileName().toString().equals("bin"))
                    .map(Path::toString)
                    .findFirst().orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static String osName() {
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win"))   return "windows";
        if (os.contains("mac"))   return "mac";
        return "linux";
    }

    private static String archName() {
        String arch = System.getProperty("os.arch").toLowerCase();
        return arch.contains("aarch64") || arch.contains("arm64") ? "aarch64" : "x64";
    }

    private static void runCommand(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        // Same reasoning as majorVersion: never block the launch thread without a bound.
        if (!p.waitFor(10, java.util.concurrent.TimeUnit.MINUTES)) {
            p.destroyForcibly();
            throw new java.io.IOException("Command timed out: " + String.join(" ", cmd));
        }
    }

    private static void deleteDir(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        Files.walk(dir)
             .sorted(java.util.Comparator.reverseOrder())
             .forEach(p -> { try { Files.delete(p); } catch (IOException ignored) {} });
    }
}
