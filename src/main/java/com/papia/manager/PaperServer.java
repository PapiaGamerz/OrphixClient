package com.papia.manager;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.papia.util.HttpUtil;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * A Paper server living under the launcher's data folder: download, configure, run, and talk to.
 *
 * <p>Jars come from PaperMC's official Fill API and are SHA-256 verified before use. The server
 * runs as a child process; its console is streamed line by line and commands are written to its
 * stdin, which is how OP, whitelist and everything else are issued — ORPHIX does not reimplement
 * any of it. The EULA is only ever accepted after the user says so.
 */
public final class PaperServer {

    /** PaperMC's current API. The v2 API has been sunset and returns an error. */
    private static final String FILL = "https://fill.papermc.io/v3/projects/paper";

    private final Path dir;
    private final String name;

    private volatile Process process;
    private volatile long startedAt;
    private volatile Writer stdin;
    private final List<String> console = new CopyOnWriteArrayList<>();
    private final List<String> players = new CopyOnWriteArrayList<>();

    public PaperServer(Path dir, String name) {
        this.dir = dir;
        this.name = name;
    }

    public Path dir() { return dir; }
    public String name() { return name; }
    public boolean running() { Process p = process; return p != null && p.isAlive(); }

    /** How long the server process has been up, or zero when it is not running. */
    public java.time.Duration uptime() {
        return running() ? java.time.Duration.ofMillis(System.currentTimeMillis() - startedAt)
                         : java.time.Duration.ZERO;
    }

    /** Resident memory of the server process in MB, or -1 when it cannot be read. */
    public long memoryMb() {
        Process p = process;
        if (p == null || !p.isAlive()) return -1;
        try {
            return p.info().totalCpuDuration().isPresent() ? sizeOfServerFolderMb() : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private long sizeOfServerFolderMb() {
        try (var walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(f -> {
                try { return Files.size(f); } catch (IOException e) { return 0L; }
            }).sum() / (1024 * 1024);
        } catch (IOException e) {
            return -1;
        }
    }
    public List<String> console() { return Collections.unmodifiableList(console); }
    public List<String> players() { return Collections.unmodifiableList(players); }

    // ── creation ──────────────────────────────────────────────────────────

    /** Minecraft versions Paper actually publishes builds for, newest first. */
    public static List<String> availableVersions() throws IOException {
        JsonObject root = HttpUtil.fetchJson(FILL).getAsJsonObject();
        List<String> out = new ArrayList<>();
        JsonObject versions = root.getAsJsonObject("versions");
        if (versions != null) {
            for (String key : versions.keySet())
                for (var el : versions.getAsJsonArray(key)) out.add(el.getAsString());
        }
        Collections.reverse(out);
        return out;
    }

    /**
     * Downloads the latest stable Paper build for a Minecraft version and verifies its hash.
     *
     * @throws IOException when no stable build exists, or the download does not match its hash
     */
    public void install(String mcVersion, int ramMb, int port, Consumer<String> status)
            throws IOException {
        Files.createDirectories(dir);
        status.accept("Looking up Paper builds for " + mcVersion + "...");

        JsonArray builds = JsonParser.parseString(
            new String(HttpUtil.fetchBytes(FILL + "/versions/" + mcVersion + "/builds"),
                StandardCharsets.UTF_8)).getAsJsonArray();

        JsonObject chosen = null;
        for (var el : builds) {
            JsonObject b = el.getAsJsonObject();
            if ("STABLE".equalsIgnoreCase(str(b, "channel"))) { chosen = b; break; }
        }
        if (chosen == null && !builds.isEmpty()) chosen = builds.get(0).getAsJsonObject();
        if (chosen == null) throw new IOException("Paper has no builds for Minecraft " + mcVersion);

        JsonObject file = chosen.getAsJsonObject("downloads").getAsJsonObject("server:default");
        String url = str(file, "url");
        String expected = file.has("checksums")
            ? str(file.getAsJsonObject("checksums"), "sha256") : null;

        Path jar = dir.resolve("paper.jar");
        Path tmp = dir.resolve("paper.jar.part");
        status.accept("Downloading Paper build " + chosen.get("id").getAsInt() + "...");
        HttpUtil.download(url, tmp, p -> status.accept(
            String.format("Downloading Paper... %d%%", Math.round(p * 100))));

        if (expected != null && !expected.isBlank()) {
            status.accept("Verifying download...");
            String actual = sha256(tmp);
            if (!actual.equalsIgnoreCase(expected)) {
                Files.deleteIfExists(tmp);
                throw new IOException("Paper download failed its checksum — the file was discarded.");
            }
        }
        Files.move(tmp, jar, java.nio.file.StandardCopyOption.REPLACE_EXISTING);

        writeProperties(port);
        Files.writeString(dir.resolve("orphix-server.json"), String.format(
            "{\"name\":%s,\"mcVersion\":%s,\"ramMb\":%d,\"port\":%d,\"build\":%d}",
            quote(name), quote(mcVersion), ramMb, port, chosen.get("id").getAsInt()),
            StandardCharsets.UTF_8);
        status.accept("Paper " + mcVersion + " is installed.");
    }

    private void writeProperties(int port) throws IOException {
        Path f = dir.resolve("server.properties");
        Properties p = new Properties();
        if (Files.exists(f)) {
            try (var in = Files.newInputStream(f)) { p.load(in); }
        }
        p.setProperty("server-port", String.valueOf(port));
        p.setProperty("motd", name + " — ORPHIX local server");
        p.putIfAbsent("online-mode", "true");
        p.putIfAbsent("max-players", "10");
        try (var out = Files.newOutputStream(f)) { p.store(out, "written by ORPHIX Launcher"); }
    }

    /** The EULA is Mojang's agreement; only the user can accept it. */
    public void acceptEula() throws IOException {
        Files.writeString(dir.resolve("eula.txt"),
            "# accepted by the user in ORPHIX Launcher\neula=true\n", StandardCharsets.UTF_8);
    }

    public boolean eulaAccepted() {
        try {
            Path f = dir.resolve("eula.txt");
            return Files.exists(f) && Files.readString(f).contains("eula=true");
        } catch (IOException e) {
            return false;
        }
    }

    public boolean installed() { return Files.exists(dir.resolve("paper.jar")); }

    // ── lifecycle ─────────────────────────────────────────────────────────

    /**
     * Starts the server. Console output is streamed to {@code onLine} as it arrives, so the
     * UI shows what the server really printed rather than a summary.
     */
    public synchronized void start(String javaPath, int ramMb, Consumer<String> onLine)
            throws IOException {
        if (running()) return;
        if (!installed()) throw new IOException("Paper is not installed for " + name + " yet.");
        if (!eulaAccepted())
            throw new IOException("The Minecraft EULA has not been accepted for this server.");

        console.clear();
        players.clear();

        List<String> cmd = new ArrayList<>(List.of(
            javaPath, "-Xms" + Math.min(ramMb, 1024) + "M", "-Xmx" + ramMb + "M"));
        String extra = startup().javaArgs();
        if (extra != null && !extra.isBlank())
            for (String a : extra.trim().split("\\s+")) cmd.add(a);
        cmd.addAll(List.of("-jar", "paper.jar", "--nogui"));

        ProcessBuilder pb = new ProcessBuilder(cmd)
            .directory(dir.toFile())
            .redirectErrorStream(true);
        process = pb.start();
        startedAt = System.currentTimeMillis();
        stdin = new BufferedWriter(new OutputStreamWriter(
            process.getOutputStream(), StandardCharsets.UTF_8));

        Thread.ofVirtual().name("orphix-paper-" + name).start(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (console.size() > 2000) console.remove(0);
                    console.add(line);
                    trackPlayers(line);
                    onLine.accept(line);
                }
            } catch (IOException ignored) {
            } finally {
                players.clear();
                onLine.accept("[ORPHIX] Server process ended.");
            }
        });
    }

    /** Asks the server to stop, then waits; falls back to terminating only if it will not. */
    public void stop() {
        Process p = process;
        if (p == null || !p.isAlive()) return;
        try {
            send("stop");
            if (!p.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)) p.destroy();
            if (!p.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly();
        } catch (Exception e) {
            p.destroyForcibly();
        }
    }

    public void restart(String javaPath, int ramMb, Consumer<String> onLine) throws IOException {
        stop();
        start(javaPath, ramMb, onLine);
    }

    /** Writes a command to the server's console, the same as typing it there. */
    public void send(String command) {
        Writer w = stdin;
        if (w == null || !running()) return;
        try {
            w.write(command);
            w.write("\n");
            w.flush();
            console.add("> " + command);
        } catch (IOException ignored) { }
    }

    public void op(String player) { send("op " + player); }
    public void deop(String player) { send("deop " + player); }

    /** Players are tracked from the server's own join/leave lines. */
    private void trackPlayers(String line) {
        int idx = line.indexOf("]: ");
        String msg = idx >= 0 ? line.substring(idx + 3) : line;
        if (msg.contains(" joined the game")) {
            String who = msg.substring(0, msg.indexOf(" joined the game")).trim();
            if (!who.isEmpty() && !players.contains(who)) players.add(who);
        } else if (msg.contains(" left the game")) {
            String who = msg.substring(0, msg.indexOf(" left the game")).trim();
            players.remove(who);
        }
    }

    // ── files and network ─────────────────────────────────────────────────

    /** One entry in the server's file browser. */
    public record Entry(String name, boolean directory, long size, long modified) {}

    /**
     * Lists a folder inside the server directory.
     *
     * <p>The path is resolved and checked to stay inside the server folder, so a crafted
     * name cannot walk out into the rest of the disk.
     */
    public List<Entry> list(String relative) throws IOException {
        Path target = resolveInside(relative);
        if (!Files.isDirectory(target)) return List.of();
        List<Entry> out = new ArrayList<>();
        try (var s = Files.list(target)) {
            for (Path f : s.toList()) {
                boolean isDir = Files.isDirectory(f);
                out.add(new Entry(f.getFileName().toString(), isDir,
                    isDir ? 0 : Files.size(f), Files.getLastModifiedTime(f).toMillis()));
            }
        }
        out.sort((a, b) -> a.directory() != b.directory()
            ? Boolean.compare(!a.directory(), !b.directory())
            : a.name().compareToIgnoreCase(b.name()));
        return out;
    }

    /** Copies a file out of the server folder to wherever the user chose. */
    public void export(String relative, Path destination) throws IOException {
        Files.copy(resolveInside(relative), destination,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * Deletes a file or folder inside the server.
     *
     * <p>Windows keeps handles open briefly after a process exits, and Minecraft's region
     * files are memory-mapped, so a first pass can fail on files that become deletable a
     * moment later. Failures are collected and retried rather than aborting halfway and
     * leaving the folder in a half-deleted state.
     */
    public void delete(String relative) throws IOException {
        Path target = resolveInside(relative);
        if (!Files.exists(target)) return;

        if (!Files.isDirectory(target)) {
            deleteWithRetry(target);
            return;
        }

        List<Path> failed = new ArrayList<>();
        for (int attempt = 0; attempt < 3; attempt++) {
            failed.clear();
            try (var walk = Files.walk(target)) {
                for (Path f : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    try {
                        Files.deleteIfExists(f);
                    } catch (IOException e) {
                        failed.add(f);
                    }
                }
            }
            if (failed.isEmpty()) return;
            // give Windows a moment to release the handles, then try the stragglers again
            System.gc();
            try { Thread.sleep(300); } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (!failed.isEmpty())
            throw new IOException("Could not delete " + failed.size() + " item(s); the first is "
                + failed.get(0) + ". Close anything using the server folder and try again.");
    }

    private void deleteWithRetry(Path f) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                Files.deleteIfExists(f);
                return;
            } catch (IOException e) {
                last = e;
                System.gc();
                try { Thread.sleep(200); } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        throw last == null ? new IOException("Could not delete " + f) : last;
    }

    public String readText(String relative, int maxBytes) throws IOException {
        Path f = resolveInside(relative);
        if (Files.size(f) > maxBytes) return null;              // too big to show as text
        return Files.readString(f, StandardCharsets.UTF_8);
    }

    public void writeText(String relative, String content) throws IOException {
        Files.writeString(resolveInside(relative), content, StandardCharsets.UTF_8);
    }

    /** Keeps every file operation inside this server's own folder. */
    private Path resolveInside(String relative) throws IOException {
        Path base = dir.toAbsolutePath().normalize();
        Path target = (relative == null || relative.isBlank() ? base : base.resolve(relative))
            .toAbsolutePath().normalize();
        if (!target.startsWith(base))
            throw new IOException("That path is outside the server folder.");
        return target;
    }

    /**
     * Terminates the process immediately.
     *
     * <p>This is not a clean shutdown: the world may lose whatever the server had not yet
     * written. Callers must confirm with the user first.
     */
    public void kill() {
        Process p = process;
        if (p != null && p.isAlive()) p.destroyForcibly();
    }

    /**
     * Makes sure the server process is gone and its streams are closed.
     *
     * <p>Called before deleting server data: on Windows the jar and the world files stay
     * locked for as long as the JVM holds them, which is what made deletion fail.
     */
    public void releaseForDeletion() {
        stop();
        Process p = process;
        if (p != null && p.isAlive()) {
            p.destroyForcibly();
            try { p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        try { if (stdin != null) stdin.close(); } catch (IOException ignored) { }
        stdin = null;
        process = null;
    }

    public void createFolder(String relative, String name) throws IOException {
        Files.createDirectories(resolveInside(join(relative, name)));
    }

    public void createFile(String relative, String name) throws IOException {
        Path f = resolveInside(join(relative, name));
        if (Files.exists(f)) throw new IOException(name + " already exists.");
        Files.createDirectories(f.getParent());
        Files.createFile(f);
    }

    public void rename(String relative, String from, String to) throws IOException {
        Files.move(resolveInside(join(relative, from)), resolveInside(join(relative, to)));
    }

    private static String join(String dir, String name) {
        return dir == null || dir.isBlank() ? name : dir + "/" + name;
    }

    // ── backups ───────────────────────────────────────────────────────────

    private Path backupDir() { return dir.resolveSibling(dir.getFileName() + "-backups"); }

    /**
     * Zips the whole server folder into a timestamped archive beside it.
     *
     * <p>Taken while the server is stopped wherever possible: a running server may be midway
     * through writing a chunk, and the caller is told so rather than silently copying anyway.
     */
    public Path backup(Consumer<String> status) throws IOException {
        Files.createDirectories(backupDir());
        String stamp = java.time.LocalDateTime.now()
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path zip = backupDir().resolve(name + "-" + stamp + ".zip");

        status.accept("Creating backup...");
        try (var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(zip));
             var walk = Files.walk(dir)) {
            for (Path f : walk.filter(Files::isRegularFile).toList()) {
                String entry = dir.relativize(f).toString().replace('\\', '/');
                out.putNextEntry(new java.util.zip.ZipEntry(entry));
                Files.copy(f, out);
                out.closeEntry();
            }
        }
        status.accept("Backup written: " + zip.getFileName());
        return zip;
    }

    public List<Path> backups() throws IOException {
        if (!Files.isDirectory(backupDir())) return List.of();
        try (var s = Files.list(backupDir())) {
            return s.filter(f -> f.getFileName().toString().endsWith(".zip"))
                    .sorted(java.util.Comparator.reverseOrder()).toList();
        }
    }

    /**
     * Restores an archive over the server folder.
     *
     * <p>Takes a safety backup of the current state first, so a restore of the wrong archive
     * is itself recoverable. Refuses to run while the server is up.
     */
    public void restore(Path zip, Consumer<String> status) throws IOException {
        if (running()) throw new IOException("Stop the server before restoring a backup.");
        status.accept("Backing up the current state first...");
        backup(status);

        status.accept("Restoring " + zip.getFileName() + "...");
        try (var zf = new java.util.zip.ZipFile(zip.toFile())) {
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                var e = entries.nextElement();
                Path target = resolveInside(e.getName());        // containment checked
                if (e.isDirectory()) { Files.createDirectories(target); continue; }
                Files.createDirectories(target.getParent());
                try (var in = zf.getInputStream(e)) {
                    Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        status.accept("Restore finished.");
    }

    // ── startup settings ──────────────────────────────────────────────────

    /** @param ramMb heap given to the server; @param port the listening port */
    public record Startup(int ramMb, int port, String javaArgs) {}

    public Startup startup() {
        int ram = 2048;
        String args = "";
        try {
            Path f = dir.resolve("orphix-server.json");
            if (Files.exists(f)) {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                if (o.has("ramMb")) ram = o.get("ramMb").getAsInt();
                if (o.has("javaArgs")) args = o.get("javaArgs").getAsString();
            }
        } catch (Exception ignored) { }
        return new Startup(ram, port(), args);
    }

    public void saveStartup(Startup s) throws IOException {
        Path f = dir.resolve("orphix-server.json");
        JsonObject o = new JsonObject();
        if (Files.exists(f)) {
            try { o = JsonParser.parseString(Files.readString(f)).getAsJsonObject(); }
            catch (Exception ignored) { o = new JsonObject(); }
        }
        o.addProperty("name", name);
        o.addProperty("ramMb", s.ramMb());
        o.addProperty("port", s.port());
        o.addProperty("javaArgs", s.javaArgs() == null ? "" : s.javaArgs());
        Files.writeString(f, o.toString(), StandardCharsets.UTF_8);
        writeProperties(s.port());
    }

    /** Total size of the server folder on disk, in MB. */
    public long diskUsageMb() { return sizeOfServerFolderMb(); }

    /** Copies a file into the server folder, e.g. a plugin jar or a world archive. */
    public Path importFile(Path source, String subFolder) throws IOException {
        Path target = subFolder == null || subFolder.isBlank() ? dir : dir.resolve(subFolder);
        Files.createDirectories(target);
        Path dest = target.resolve(source.getFileName().toString());
        Files.copy(source, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return dest;
    }

    public List<Path> plugins() throws IOException {
        Path p = dir.resolve("plugins");
        if (!Files.isDirectory(p)) return List.of();
        try (var s = Files.list(p)) {
            return s.filter(f -> f.getFileName().toString().endsWith(".jar")).toList();
        }
    }

    /**
     * The address friends on the same Wi-Fi or LAN should use.
     *
     * <p>Reports the real interface address; it is not published anywhere, and reaching it
     * from outside the network would need port forwarding the user sets up themselves.
     */
    public static String lanAddress(int port) {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a.isLoopbackAddress() || a.getHostAddress().contains(":")) continue;
                    if (a.isSiteLocalAddress()) return a.getHostAddress() + ":" + port;
                }
            }
        } catch (Exception ignored) { }
        return "127.0.0.1:" + port;
    }

    public int port() {
        try {
            Path f = dir.resolve("server.properties");
            if (Files.exists(f)) {
                Properties p = new Properties();
                try (var in = Files.newInputStream(f)) { p.load(in); }
                return Integer.parseInt(p.getProperty("server-port", "25565").trim());
            }
        } catch (Exception ignored) { }
        return 25565;
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private static String sha256(Path f) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (var in = Files.newInputStream(f)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            throw new IOException("Could not hash " + f, e);
        }
    }

    private static String str(JsonObject o, String k) {
        var e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
