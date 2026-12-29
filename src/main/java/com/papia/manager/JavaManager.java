package com.papia.manager;

import com.papia.util.HttpUtil;
import com.papia.util.Os;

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

        // 1. System java (a 32-bit JVM cannot give Minecraft a usable heap)
        JavaInfo sys = probe("java");
        if (sys.major() >= REQUIRED && sys.bits() != 32) {
            onStatus.accept("Java " + sys.major() + " found!"); return "java";
        }

        // 2. Previously downloaded
        Path local = runtimeDir.resolve("java");
        String localBin = findBin(local);
        if (localBin != null) {
            JavaInfo v = probe(localBin);
            if (v.major() >= REQUIRED && v.bits() != 32) {
                onStatus.accept("Java " + v.major() + " found (local)!"); return localBin;
            }
        }

        // 3. Download
        return downloadJava(onStatus);
    }

    private static final java.util.Map<String, JavaInfo> PROBE_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /** What running {@code java -version} told us. bits is 64, 32, or 0 when the JVM did not say. */
    public record JavaInfo(int major, int bits, String output) {
        public boolean usable() { return major > 0; }
    }

    /**
     * Returns a java executable whose major version is exactly the one a Minecraft
     * version declares (javaVersion.majorVersion), downloading a Temurin runtime into
     * runtime/java-&lt;major&gt; when none is installed. For Java 16+ a newer LTS is
     * accepted when the exact build cannot be downloaded; Java 8 has no substitute.
     */
    public synchronized String ensureJava(int major, Consumer<String> onStatus) throws Exception {
        if (major <= 0) major = 8;
        onStatus.accept("Checking Java " + major + "...");

        if (isUsable("java", major)) return "java";
        String bin = findBin(runtimeDir.resolve("java-" + major));
        if (bin != null && isUsable(bin, major)) return bin;
        String legacy = findBin(runtimeDir.resolve("java"));
        if (legacy != null && isUsable(legacy, major)) return legacy;

        try {
            return downloadJava(major, runtimeDir.resolve("java-" + major), onStatus);
        } catch (Exception e) {
            if (major < 16) throw new IOException("Could not download Java " + major
                + " (required by this Minecraft version): " + e.getMessage(), e);
            for (int lts : new int[]{17, 21, 25}) {
                if (lts <= major) continue;
                String alt = findBin(runtimeDir.resolve("java-" + lts));
                if (alt != null && isUsable(alt, lts)) return alt;
                try { return downloadJava(lts, runtimeDir.resolve("java-" + lts), onStatus); }
                catch (Exception ignored) { }
            }
            throw new IOException("Could not download Java " + major + ": " + e.getMessage(), e);
        }
    }

    /** Like {@link #majorVersion} but remembers the answer for this session. */
    public static int cachedMajor(String javaBin) {
        return probe(javaBin).major();
    }

    /** Cached {@code java -version} probe (major version + 32/64-bit). */
    public static JavaInfo probe(String javaBin) {
        if (javaBin == null || javaBin.isBlank()) return new JavaInfo(0, 0, "");
        return PROBE_CACHE.computeIfAbsent(javaBin, JavaManager::probeUncached);
    }

    /**
     * True when this executable exists, runs, is exactly the required major
     * version and is not a 32-bit JVM. Used both to pick a runtime and to
     * decide, before any download starts, whether one has to be downloaded.
     */
    public static boolean isUsable(String javaBin, int requiredMajor) {
        if (javaBin == null || javaBin.isBlank()) return false;
        if (looksLikePath(javaBin) && !Files.isRegularFile(Path.of(javaBin))) return false;
        JavaInfo info = probe(javaBin);
        return info.major() == requiredMajor && info.bits() != 32;
    }

    /** True when a runtime for this major version is already installed (no download needed). */
    public boolean hasUsable(int major) {
        if (isUsable("java", major)) return true;
        String bin = findBin(runtimeDir.resolve("java-" + major));
        if (bin != null && isUsable(bin, major)) return true;
        String legacy = findBin(runtimeDir.resolve("java"));
        return legacy != null && isUsable(legacy, major);
    }

    /**
     * Resolves what the user typed as a Java path to an executable: the file
     * itself, or bin/java(.exe) inside it when they pointed at a JDK/JRE home
     * folder. Returns the trimmed input unchanged when nothing matches, so
     * {@link #describeProblem} can explain exactly what is wrong with it.
     */
    public static String resolveExecutable(String custom) {
        if (custom == null || custom.isBlank()) return custom;
        String trimmed = custom.trim();
        Path p = Path.of(trimmed);
        if (Files.isDirectory(p)) {
            Path inBin = p.resolve("bin").resolve(Os.javaExeName());
            if (Files.isRegularFile(inBin)) return inBin.toString();
            Path direct = p.resolve(Os.javaExeName());
            if (Files.isRegularFile(direct)) return direct.toString();
        }
        return trimmed;
    }

    /**
     * Why this executable cannot run a Minecraft version needing the given
     * Java major, or null when it can. A newer major is accepted for
     * Java 17+ versions (matching the launch rule); anything older, a missing
     * file, a non-Java file or a 32-bit JVM gets a specific reason.
     */
    public static String describeProblem(String javaBin, int requiredMajor) {
        if (javaBin == null || javaBin.isBlank()) return "no Java path is set";
        if (looksLikePath(javaBin)) {
            Path p = Path.of(javaBin);
            if (!Files.exists(p)) return "the file does not exist: " + javaBin;
            if (Files.isDirectory(p))
                return javaBin + " is a folder, not a Java executable (point it at bin/"
                    + Os.javaExeName() + " inside that folder)";
            if (!Files.isRegularFile(p)) return javaBin + " is not a regular file";
            if (!Files.isExecutable(p)) return javaBin + " is not executable";
        }
        JavaInfo info = probe(javaBin);
        if (!info.usable())
            return javaBin + " did not run as Java (\"java -version\" produced no version); "
                + "it may be the wrong file or a broken install";
        if (info.bits() == 32)
            return javaBin + " is a 32-bit Java " + info.major()
                + "; Minecraft needs a 64-bit Java " + requiredMajor;
        if (info.major() != requiredMajor && !(requiredMajor >= 17 && info.major() > requiredMajor))
            return javaBin + " is Java " + info.major()
                + ", but this Minecraft version needs Java " + requiredMajor;
        return null;
    }

    private static boolean looksLikePath(String javaBin) {
        return javaBin.contains("/") || javaBin.contains("\\")
            || javaBin.toLowerCase().endsWith(".exe");
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private String downloadJava(Consumer<String> onStatus) throws Exception {
        return downloadJava(REQUIRED, runtimeDir.resolve("java"), onStatus);
    }

    private String downloadJava(int major, Path target, Consumer<String> onStatus) throws Exception {
        String os   = osName();
        String arch = archName();
        boolean zip = Os.isWindows();   // Adoptium ships .zip on Windows, .tar.gz on macOS/Linux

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
        if (bin == null) throw new IOException("Java " + major
            + " was downloaded but no " + Os.javaExeName() + " was found under " + target
            + ". Delete that folder and try again.");
        if (!zip) runCommand("chmod", "+x", bin);

        // Verify what actually landed on disk instead of trusting the download:
        // a truncated archive can extract a java.exe that cannot start.
        PROBE_CACHE.remove(bin);
        String problem = describeProblem(bin, major);
        if (problem != null) throw new IOException("Downloaded Java " + major
            + " is not usable: " + problem + ". Delete " + target + " and try again.");
        onStatus.accept("Java " + major + " is ready!");
        return bin;
    }

    /** Returns major version of given java binary, or 0 on failure. */
    public static int majorVersion(String javaBin) {
        return probeUncached(javaBin).major();
    }

    /**
     * Runs {@code java -version} and parses the major version and bitness.
     *
     * <p>Bounded by a timeout on purpose: a JVM whose temp directory is full or unwritable can
     * hang on startup, and an unbounded wait here left the launcher sitting on
     * "Preparing... 0%" forever with no error and no download ever starting. The output is
     * drained on another thread because reading it inline blocks until the process exits,
     * which would make the timeout unreachable exactly when it is needed.
     */
    private static JavaInfo probeUncached(String javaBin) {
        Process p = null;
        try {
            p = new ProcessBuilder(javaBin, "-version")
                    .redirectErrorStream(true).start();
            Process proc = p;
            var output = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return new String(proc.getInputStream().readAllBytes());
                } catch (IOException e) {
                    return "";
                }
            });
            if (!p.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return new JavaInfo(0, 0, "");   // treat an unresponsive JVM as unusable
            }
            String out = output.get(5, java.util.concurrent.TimeUnit.SECONDS);
            if (p.exitValue() != 0) return new JavaInfo(0, 0, out);
            // e.g. 'version "17.0.9"' or 'version "1.8.0_392"'
            var m = java.util.regex.Pattern
                    .compile("version \"(\\d+)(?:\\.(\\d+))?")
                    .matcher(out);
            if (!m.find()) return new JavaInfo(0, 0, out);
            int major = Integer.parseInt(m.group(1));
            if (major == 1 && m.group(2) != null) major = Integer.parseInt(m.group(2));
            int bits = 0;
            String lower = out.toLowerCase();
            if (lower.contains("64-bit")) bits = 64;
            else if (lower.contains("32-bit") || out.contains("Client VM")) bits = 32;
            return new JavaInfo(major, bits, out);
        } catch (Exception e) {
            if (p != null) p.destroyForcibly();
            return new JavaInfo(0, 0, "");
        }
    }

    /** Search dir recursively for a java executable inside a "bin" folder. */
    public static String findBin(Path dir) {
        if (!Files.exists(dir)) return null;
        String exe = Os.javaExeName();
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

    // Adoptium os/arch for this exact machine: Apple Silicon is mac/aarch64, so the
    // game never runs an Intel runtime under Rosetta.
    private static String osName() { return Os.adoptiumOs(); }
    private static String archName() { return Os.adoptiumArch(); }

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
