package com.papia.manager;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * The authlib-injector agent, which is what makes an Ely.by session work in game.
 *
 * <p>An Ely.by access token means nothing to Mojang's session server, so a server would reject
 * the login. authlib-injector is a Java agent that redirects the game's authentication and skin
 * lookups to another Yggdrasil provider; started with {@code -javaagent:<jar>=ely.by} the game
 * verifies sessions against Ely.by instead, and Ely.by skins and capes load by themselves.
 *
 * <p>The jar is fetched once into the launcher's own directory and verified against the SHA-256
 * published next to it, so a corrupted or substituted download is refused rather than injected
 * into the game's JVM.
 */
public final class AuthlibInjector {

    /**
     * The project's own distribution endpoint, which publishes the current version, its download
     * URL and its SHA-256 in one document. Taking all three from the same place is what makes
     * the checksum check meaningful: the launcher never guesses a URL or a version.
     */
    private static final String LATEST_URL = "https://authlib-injector.yushi.moe/artifact/latest.json";

    /** Used when the endpoint cannot be reached; GitHub serves the same artifact. */
    private static final String FALLBACK_VERSION = "1.2.8";
    private static final String FALLBACK_URL =
        "https://github.com/yushijinhun/authlib-injector/releases/download/v"
            + FALLBACK_VERSION + "/authlib-injector-" + FALLBACK_VERSION + ".jar";
    private static final String FALLBACK_SHA256 =
        "9c7f4343e6c82034958ffb48c14a2cb0c85928be7283103ce17da00c6d5a7b10";

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private AuthlibInjector() {}

    /** Where the agent lives, next to the launcher's other data. */
    public static Path jarPath() {
        return agentDir().resolve("authlib-injector.jar");
    }

    private static Path agentDir() {
        return Path.of(System.getProperty("user.home"), ".orphix-client", "agents");
    }

    /** True when a plausible agent jar is already on disk. */
    public static boolean installed() {
        Path p = jarPath();
        try {
            return Files.isRegularFile(p) && Files.size(p) > 100_000;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Makes sure the agent is present, downloading and verifying it when it is not.
     *
     * @return the path to the verified jar
     * @throws IOException when it cannot be downloaded or fails verification
     */
    public static synchronized Path ensure() throws IOException, InterruptedException {
        Path jar = jarPath();
        if (installed()) return jar;

        Files.createDirectories(jar.getParent());
        Path tmp = jar.resolveSibling(jar.getFileName() + ".part");

        String url = FALLBACK_URL, expected = FALLBACK_SHA256;
        JsonObject latest = latest();
        if (latest != null && latest.has("download_url") && latest.has("checksums")) {
            JsonObject sums = latest.getAsJsonObject("checksums");
            if (sums.has("sha256")) {
                url = latest.get("download_url").getAsString();
                expected = sums.get("sha256").getAsString();
            }
        }

        byte[] body = get(url);
        if (body.length < 100_000)
            throw new IOException("The authlib-injector download was too small to be the agent.");

        // The checksum is never optional: an agent runs inside the game's JVM, so an unverified
        // download is refused rather than installed.
        String actual = sha256(body);
        if (!expected.equalsIgnoreCase(actual))
            throw new IOException("authlib-injector failed its checksum check; it was not installed.");

        Files.write(tmp, body);
        Files.move(tmp, jar, StandardCopyOption.REPLACE_EXISTING);
        return jar;
    }

    /**
     * The JVM argument that points the game at Ely.by, or null when the agent is missing.
     * Callers add this before the main class, never after it.
     */
    public static String jvmArg(Path jar) {
        return jar == null ? null : "-javaagent:" + jar.toAbsolutePath() + "=ely.by";
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private static byte[] get(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(2))
            .header("User-Agent", "ORPHIX-Launcher")
            .GET().build();
        HttpResponse<byte[]> res = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() != 200)
            throw new IOException("Could not download authlib-injector (HTTP " + res.statusCode() + ").");
        return res.body();
    }

    /** The upstream release document, or null when it cannot be read. */
    private static JsonObject latest() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(LATEST_URL))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("User-Agent", "ORPHIX-Launcher")
                .GET().build();
            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return null;
            var parsed = JsonParser.parseString(res.body());
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception e) {
            return "";
        }
    }
}
