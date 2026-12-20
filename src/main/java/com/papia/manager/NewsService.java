package com.papia.manager;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.papia.util.HttpUtil;
import com.papia.util.LauncherConfig;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The launcher's news feed.
 *
 * <p>One network blip used to leave the panel empty. The response is now cached on disk, so a
 * failed refresh falls back to the last good copy instead of showing nothing, and the caller is
 * told whether what it got is live or stale.
 */
public final class NewsService {
    private NewsService() {}

    public record NewsItem(String title, String type, String version, String date,
                           String imageUrl, String link) {}

    /**
     * @param stale    true when the network failed and this came from the cache
     * @param cachedAt when the cached copy was written, or null for a live result
     * @param error    why the live fetch failed, or null when it succeeded
     */
    public record Feed(List<NewsItem> items, boolean stale, Instant cachedAt, String error) {}

    /** How long a cached feed is served without even trying the network. */
    private static final Duration FRESH_FOR = Duration.ofMinutes(30);

    private static Path cacheFile() {
        return Path.of(System.getProperty("user.home"), ".orphix-client", "cache", "news.json");
    }

    /**
     * Fetches the feed, falling back to the cached copy when the network fails.
     * Never throws: the caller gets a {@link Feed} describing what actually happened.
     */
    public static Feed load(int limit, boolean forceRefresh) {
        Path cache = cacheFile();
        if (!forceRefresh) {
            try {
                if (Files.exists(cache)) {
                    Instant at = Files.getLastModifiedTime(cache).toInstant();
                    if (at.isAfter(Instant.now().minus(FRESH_FOR)))
                        return new Feed(parse(JsonParser.parseString(
                            Files.readString(cache, StandardCharsets.UTF_8)).getAsJsonObject(), limit),
                            false, at, null);
                }
            } catch (Exception ignored) { /* a bad cache is simply refetched */ }
        }

        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {           // one quiet retry
            try {
                JsonObject root = HttpUtil.fetchJson(LauncherConfig.NEWS_URL).getAsJsonObject();
                try {
                    Files.createDirectories(cache.getParent());
                    Files.writeString(cache, root.toString(), StandardCharsets.UTF_8);
                } catch (IOException ignored) { /* cache is an optimisation, not a requirement */ }
                return new Feed(parse(root, limit), false, null, null);
            } catch (IOException e) {
                last = e;
            }
        }

        // network failed: serve the last good copy and say that it is stale
        try {
            if (Files.exists(cache)) {
                return new Feed(parse(JsonParser.parseString(
                    Files.readString(cache, StandardCharsets.UTF_8)).getAsJsonObject(), limit),
                    true, Files.getLastModifiedTime(cache).toInstant(),
                    last == null ? "Offline" : last.getMessage());
            }
        } catch (Exception ignored) { }
        return new Feed(List.of(), false, null,
            last == null ? "News is unavailable" : last.getMessage());
    }

    public static List<NewsItem> fetch(int limit) throws IOException {
        JsonObject root = HttpUtil.fetchJson(LauncherConfig.NEWS_URL).getAsJsonObject();
        return parse(root, limit);
    }

    private static List<NewsItem> parse(JsonObject root, int limit) {
        JsonArray arr = root.getAsJsonArray("entries");
        List<NewsItem> out = new ArrayList<>();
        if (arr == null) return out;
        for (JsonElement el : arr) {
            if (out.size() >= limit) break;
            JsonObject o = el.getAsJsonObject();
            String version = str(o, "version");
            String type = str(o, "type");
            String title = str(o, "title");
            if (title.isBlank()) title = "Minecraft " + version;
            String date = str(o, "date");
            if (date.length() >= 10) date = date.substring(0, 10);

            String img = "";
            if (o.has("image") && o.get("image").isJsonObject()) {
                String u = str(o.getAsJsonObject("image"), "url");
                if (!u.isBlank()) img = u.startsWith("http") ? u : LauncherConfig.NEWS_BASE + u;
            }
            String link = "release".equals(type) && !version.isBlank()
                ? "https://www.minecraft.net/en-us/article/minecraft-java-edition-" + version.replace('.', '-')
                : LauncherConfig.NEWS_PAGE_URL;
            out.add(new NewsItem(title, type, version, date, img, link));
        }
        return out;
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }
}