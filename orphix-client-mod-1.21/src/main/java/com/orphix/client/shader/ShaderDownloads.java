package com.orphix.client.shader;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

/**
 * Downloading shader packs from inside the game.
 *
 * <p>Modrinth needs no API key, so this works from the client with nothing secret shipped in the
 * jar. Results are filtered to the Minecraft version actually running, the download is checked
 * against the SHA-1 Modrinth publishes, and the archive has to contain the {@code shaders}
 * folder that Iris loads before it is kept - anything else is deleted rather than left behind as
 * a broken entry in the shader list.
 *
 * <p>Every method here blocks on the network, so the screen calls them from a worker thread and
 * hops back to the client thread itself.
 */
public final class ShaderDownloads {

    private static final String API = "https://api.modrinth.com/v2";

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private ShaderDownloads() {}

    /** One shader pack as the list shows it. */
    public record Pack(String id, String slug, String title, String author,
                       String description, int downloads) {}

    /** The Minecraft version this client is actually running. */
    public static String mcVersion() {
        return FabricLoader.getInstance().getModContainer("minecraft")
            .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
    }

    /** Where Iris reads shader packs from. */
    public static Path shaderpacks() throws IOException {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("shaderpacks");
        Files.createDirectories(dir);
        return dir;
    }

    /** The packs already installed, by file name. */
    public static List<String> installed() {
        List<String> out = new ArrayList<>();
        try (var s = Files.list(shaderpacks())) {
            s.filter(Files::isRegularFile)
                .map(p -> p.getFileName().toString())
                .filter(n -> n.toLowerCase().endsWith(".zip"))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(out::add);
        } catch (IOException ignored) { }
        return out;
    }

    // -- searching --------------------------------------------------------

    /** Searches Modrinth for shader packs that publish a build for this Minecraft version. */
    public static List<Pack> search(String query, int limit) throws IOException, InterruptedException {
        String facets = "[[\"project_type:shader\"],[\"versions:" + mcVersion() + "\"]]";
        String url = API + "/search?limit=" + Math.max(1, Math.min(50, limit))
            + "&index=" + (query == null || query.isBlank() ? "downloads" : "relevance")
            + "&facets=" + enc(facets)
            + (query == null || query.isBlank() ? "" : "&query=" + enc(query.trim()));

        JsonElement root = getJson(url);
        List<Pack> out = new ArrayList<>();
        if (!root.isJsonObject() || !root.getAsJsonObject().has("hits")) return out;

        for (JsonElement e : root.getAsJsonObject().getAsJsonArray("hits")) {
            JsonObject h = e.getAsJsonObject();
            out.add(new Pack(str(h, "project_id"), str(h, "slug"), str(h, "title"),
                str(h, "author"), str(h, "description"),
                h.has("downloads") && !h.get("downloads").isJsonNull() ? h.get("downloads").getAsInt() : 0));
        }
        return out;
    }

    // -- installing -------------------------------------------------------

    /**
     * Downloads a pack into the shaderpacks folder.
     *
     * @param progress short status lines for the screen; may be null
     * @return the file name written
     */
    public static String install(Pack pack, Consumer<String> progress)
            throws IOException, InterruptedException {
        String mc = mcVersion();
        JsonObject version = bestVersion(pack.slug(), mc);
        if (version == null)
            throw new IOException(pack.title() + " has no release for Minecraft " + mc + ".");

        JsonObject file = primaryFile(version);
        if (file == null) throw new IOException("That release has no downloadable file.");

        String fileName = Path.of(file.get("filename").getAsString()).getFileName().toString();
        Path dir = shaderpacks().toAbsolutePath().normalize();
        Path dest = dir.resolve(fileName).normalize();
        if (!dest.getParent().equals(dir))
            throw new IOException("Invalid shader pack file name.");
        if (Files.exists(dest)) {
            note(progress, fileName + " is already installed.");
            return fileName;
        }

        note(progress, "Downloading " + pack.title() + "...");
        byte[] body = getBytes(file.get("url").getAsString());

        String expected = null;
        if (file.has("hashes") && file.get("hashes").isJsonObject()) {
            JsonObject h = file.getAsJsonObject("hashes");
            if (h.has("sha1")) expected = h.get("sha1").getAsString();
        }
        if (expected != null && !expected.equalsIgnoreCase(sha1(body)))
            throw new IOException("The download failed its checksum check; nothing was installed.");

        Path tmp = dir.resolve(fileName + ".part");
        Files.write(tmp, body);

        if (!isShaderPack(tmp)) {
            Files.deleteIfExists(tmp);
            throw new IOException("That archive is not a shader pack, so it was not installed.");
        }
        Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);

        note(progress, "Installed " + fileName);
        OrphixClient.LOG.info("Installed shader pack {}", fileName);
        return fileName;
    }

    /** Removes an installed pack, never a path outside the shaderpacks folder. */
    public static void remove(String fileName) throws IOException {
        Path dir = shaderpacks().toAbsolutePath().normalize();
        Path f = dir.resolve(fileName).normalize();
        if (!f.startsWith(dir) || f.equals(dir))
            throw new IOException("Refusing to remove a file outside the shaderpacks folder.");
        Files.deleteIfExists(f);
    }

    /** True when the zip holds the {@code shaders} folder Iris loads. */
    static boolean isShaderPack(Path zip) {
        if (!Files.isRegularFile(zip)) return false;
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                String n = entries.nextElement().getName().replace('\\', '/');
                if (n.startsWith("shaders/")) return true;
                int slash = n.indexOf('/');
                if (slash > 0 && n.startsWith("shaders/", slash + 1)) return true;
            }
            return false;
        } catch (IOException e) {
            return false;
        }
    }

    // -- wire -------------------------------------------------------------

    private static JsonObject bestVersion(String slug, String mc) throws IOException, InterruptedException {
        JsonElement root = getJson(API + "/project/" + enc(slug) + "/version");
        if (!root.isJsonArray()) return null;
        for (JsonElement e : root.getAsJsonArray()) {
            JsonObject v = e.getAsJsonObject();
            if (!v.has("game_versions")) continue;
            for (JsonElement gv : v.getAsJsonArray("game_versions"))
                if (gv.getAsString().equals(mc)) return v;
        }
        return null;
    }

    private static JsonObject primaryFile(JsonObject version) {
        if (!version.has("files")) return null;
        JsonArray files = version.getAsJsonArray("files");
        JsonObject first = null;
        for (JsonElement e : files) {
            JsonObject f = e.getAsJsonObject();
            if (first == null) first = f;
            if (f.has("primary") && f.get("primary").getAsBoolean()) return f;
        }
        return first;
    }

    private static JsonElement getJson(String url) throws IOException, InterruptedException {
        HttpRequest r = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(25))
            .header("Accept", "application/json")
            .header("User-Agent", "ORPHIX-Client")
            .GET().build();
        HttpResponse<String> res = HTTP.send(r, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200)
            throw new IOException("Modrinth returned HTTP " + res.statusCode() + ".");
        return JsonParser.parseString(res.body());
    }

    private static byte[] getBytes(String url) throws IOException, InterruptedException {
        HttpRequest r = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(3))
            .header("User-Agent", "ORPHIX-Client")
            .GET().build();
        HttpResponse<byte[]> res = HTTP.send(r, HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() != 200)
            throw new IOException("Download failed (HTTP " + res.statusCode() + ").");
        return res.body();
    }

    private static String sha1(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
        } catch (Exception e) {
            return "";
        }
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static void note(Consumer<String> c, String msg) { if (c != null) c.accept(msg); }
}
