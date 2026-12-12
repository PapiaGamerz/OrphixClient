package com.papia.manager;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.papia.util.LauncherConfig;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Modrinth API access and Fabric mod installation (with required dependencies). */
public class ModrinthClient {

    public static final String API = "https://api.modrinth.com/v2";
    private static final String UA = "ORPHIX/" + LauncherConfig.VERSION;

    private final HttpClient http = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(java.time.Duration.ofSeconds(15))
        .build();

    public JsonElement fetchJson(String url) throws Exception {
        HttpRequest r = HttpRequest.newBuilder().uri(URI.create(url))
            .header("User-Agent", UA)
            .timeout(java.time.Duration.ofSeconds(20))
            .GET().build();
        HttpResponse<String> resp = http.send(r, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200)
            throw new RuntimeException("Modrinth returned HTTP " + resp.statusCode());
        return JsonParser.parseString(resp.body());
    }

    public JsonArray fetchVersions(String idOrSlug, String mc) throws Exception {
        String url = API + "/project/" + enc(idOrSlug) + "/version?loaders=" + enc("[\"fabric\"]")
            + (mc != null ? "&game_versions=" + enc("[\"" + mc + "\"]") : "");
        return fetchJson(url).getAsJsonArray();
    }

    /** Installs a Fabric project and its required dependencies into modsDir. */
    public void installProject(String idOrSlug, Path modsDir, String mc,
                               List<String> installed, Consumer<String> status) throws Exception {
        installProject(idOrSlug, modsDir, mc, new HashSet<>(), 0, installed, status);
    }

    private void installProject(String idOrSlug, Path modsDir, String mc,
                                Set<String> visited, int depth,
                                List<String> installed, Consumer<String> status) throws Exception {
        if (depth > 3 || !visited.add(idOrSlug)) return;

        JsonArray versions = fetchVersions(idOrSlug, mc);
        if (versions.isEmpty()) {
            if (depth == 0)
                throw new RuntimeException("No Fabric version for Minecraft " + mc);
            return;
        }
        JsonObject ver = versions.get(0).getAsJsonObject();

        if (ver.has("dependencies") && ver.get("dependencies").isJsonArray()) {
            for (JsonElement de : ver.getAsJsonArray("dependencies")) {
                JsonObject d = de.getAsJsonObject();
                if (!"required".equals(str(d, "dependency_type", ""))) continue;
                String pid = str(d, "project_id", null);
                if (pid == null) continue;
                status.accept("Dependencies...");
                try {
                    installProject(pid, modsDir, mc, visited, depth + 1, installed, status);
                } catch (Exception ignored) { /* a missing dependency must not block the main mod */ }
            }
        }

        JsonArray files = ver.getAsJsonArray("files");
        JsonObject chosen = null;
        for (JsonElement fe : files) {
            JsonObject f = fe.getAsJsonObject();
            if (chosen == null) chosen = f;
            if (f.has("primary") && f.get("primary").getAsBoolean()) { chosen = f; break; }
        }
        if (chosen == null) throw new RuntimeException("No download file found.");

        status.accept("Downloading...");
        String name = download(chosen, modsDir);
        if (name != null) installed.add(name);
    }

    /**
     * Latest Fabric version for each installed file, keyed by the file's SHA-1
     * (files Modrinth does not know are simply absent).
     */
    public JsonObject checkUpdates(List<String> sha1s, String mc) throws Exception {
        JsonObject body = new JsonObject();
        JsonArray hashes = new JsonArray();
        sha1s.forEach(hashes::add);
        body.add("hashes", hashes);
        body.addProperty("algorithm", "sha1");
        JsonArray loaders = new JsonArray();
        loaders.add("fabric");
        body.add("loaders", loaders);
        JsonArray games = new JsonArray();
        games.add(mc);
        body.add("game_versions", games);

        HttpRequest r = HttpRequest.newBuilder().uri(URI.create(API + "/version_files/update"))
            .header("User-Agent", UA)
            .header("Content-Type", "application/json")
            .timeout(java.time.Duration.ofSeconds(20))
            .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        HttpResponse<String> resp = http.send(r, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200)
            throw new RuntimeException("Modrinth returned HTTP " + resp.statusCode());
        return JsonParser.parseString(resp.body()).getAsJsonObject();
    }

    /** The primary file of a Modrinth version object. */
    public static JsonObject primaryFile(JsonObject version) {
        JsonObject chosen = null;
        for (JsonElement fe : version.getAsJsonArray("files")) {
            JsonObject f = fe.getAsJsonObject();
            if (chosen == null) chosen = f;
            if (f.has("primary") && f.get("primary").getAsBoolean()) return f;
        }
        return chosen;
    }

    /** Downloads one version file (SHA-1 checked) into dir; returns its file name, or null if present. */
    public String downloadFile(JsonObject file, Path dir) throws Exception {
        return download(file, dir);
    }

    private String download(JsonObject file, Path dir) throws Exception {
        String url = file.get("url").getAsString();
        String name = Path.of(file.get("filename").getAsString()).getFileName().toString();
        Path dest = dir.resolve(name);
        if (Files.exists(dest)) return null;
        Files.createDirectories(dir);
        Path tmp = dir.resolve(name + ".part");

        HttpRequest rq = HttpRequest.newBuilder().uri(URI.create(url))
            .header("User-Agent", UA).GET().build();
        HttpResponse<InputStream> r = http.send(rq, HttpResponse.BodyHandlers.ofInputStream());
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        try (InputStream in = new DigestInputStream(r.body(), md)) {
            if (r.statusCode() != 200)
                throw new IOException("Download failed: HTTP " + r.statusCode());
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }

        String expected = null;
        if (file.has("hashes") && file.get("hashes").isJsonObject())
            expected = str(file.getAsJsonObject("hashes"), "sha1", null);
        if (expected != null && !HexFormat.of().formatHex(md.digest()).equalsIgnoreCase(expected)) {
            Files.deleteIfExists(tmp);
            throw new IOException("Checksum mismatch for " + name);
        }
        Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        return name;
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static String str(JsonObject o, String key, String def) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? def : e.getAsString();
    }
}
