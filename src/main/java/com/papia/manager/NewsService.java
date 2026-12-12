package com.papia.manager;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.papia.util.HttpUtil;
import com.papia.util.LauncherConfig;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class NewsService {
    private NewsService() {}

    public record NewsItem(String title, String type, String version, String date,
                           String imageUrl, String link) {}

    public static List<NewsItem> fetch(int limit) throws IOException {
        JsonObject root = HttpUtil.fetchJson(LauncherConfig.NEWS_URL).getAsJsonObject();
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