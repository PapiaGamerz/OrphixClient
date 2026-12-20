package com.papia.manager;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Ely.by's skin system, used to show a connected account's current skin.
 *
 * <p>Reads the documented {@code /textures/{nickname}} endpoint rather than the plain
 * {@code /skins/{nickname}.png} redirect, because it also reports whether the model is slim,
 * which the preview needs to draw the arms correctly.
 *
 * <p>Ely.by caches textures, so a skin changed on the website does not always appear on the
 * next request. Callers ask for a fresh read, which defeats the cache with a changing query.
 */
public final class ElyBySkins {

    private static final String TEXTURES = "https://skinsystem.ely.by/textures/";
    private static final String SKIN = "https://skinsystem.ely.by/skins/";

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(12))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private ElyBySkins() {}

    /**
     * What Ely.by holds for a player.
     *
     * @param skinUrl the texture, or null when the account has no skin set
     * @param capeUrl the cape, or null
     * @param slim    true for the 3-pixel-arm model
     */
    public record Textures(String skinUrl, String capeUrl, boolean slim) {}

    /**
     * Reads the current textures for a nickname.
     *
     * @param bustCache true after the user has changed their skin, to get past Ely.by's cache
     * @return the textures, or null when the account has none (Ely.by answers 204 or 404)
     */
    public static Textures fetch(String nickname, boolean bustCache)
            throws IOException, InterruptedException {
        if (nickname == null || nickname.isBlank()) return null;

        String url = TEXTURES + URLEncoder.encode(nickname, StandardCharsets.UTF_8)
            + (bustCache ? "?orphix=" + System.currentTimeMillis() : "");

        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(20))
            .header("Accept", "application/json")
            .header("User-Agent", "ORPHIX-Launcher")
            .header("Cache-Control", bustCache ? "no-cache" : "max-age=60")
            .GET().build();

        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());

        // 204 means the account exists but has no textures; 404 means no such account. Neither
        // is an error worth showing: the preview just keeps the default skin.
        if (res.statusCode() == 204 || res.statusCode() == 404) return null;
        if (res.statusCode() != 200)
            throw new IOException("Ely.by skin service returned HTTP " + res.statusCode() + ".");

        JsonObject o;
        try {
            var parsed = JsonParser.parseString(res.body() == null ? "" : res.body());
            if (!parsed.isJsonObject()) return null;
            o = parsed.getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
        if (o.size() == 0) return null;

        String skin = null, cape = null;
        boolean slim = false;

        if (o.has("SKIN") && o.get("SKIN").isJsonObject()) {
            JsonObject sk = o.getAsJsonObject("SKIN");
            skin = str(sk, "url");
            // Ely.by reports the slim model the same way Mojang does.
            if (sk.has("metadata") && sk.get("metadata").isJsonObject())
                slim = "slim".equalsIgnoreCase(str(sk.getAsJsonObject("metadata"), "model"));
        }
        if (o.has("CAPE") && o.get("CAPE").isJsonObject())
            cape = str(o.getAsJsonObject("CAPE"), "url");

        return skin == null && cape == null ? null : new Textures(skin, cape, slim);
    }

    /** The direct skin image, which is enough when the model does not matter. */
    public static String skinUrl(String nickname) {
        if (nickname == null || nickname.isBlank()) return null;
        return SKIN + URLEncoder.encode(nickname, StandardCharsets.UTF_8) + ".png";
    }

    /** The page where a player manages their Ely.by skin, used when no profileLink is stored. */
    public static String profileFallback(String nickname) {
        return "https://ely.by/skins";
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }
}
