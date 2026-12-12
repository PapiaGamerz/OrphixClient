package com.orphix.backend;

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
import java.util.Map;
import java.util.stream.Collectors;

/** Calls to Discord (OAuth2 + user API) and to Mojang's session server. */
public final class Remote {

    /** Discord OAuth tokens (stored encrypted). */
    public record Tokens(String access, String refresh, long expiresAt) {
        JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("access", access);
            o.addProperty("refresh", refresh);
            o.addProperty("expiresAt", expiresAt);
            return o;
        }
        static Tokens fromJson(String s) {
            JsonObject o = JsonParser.parseString(s).getAsJsonObject();
            return new Tokens(o.get("access").getAsString(), o.get("refresh").getAsString(), o.get("expiresAt").getAsLong());
        }
    }

    public record DiscordUser(String id, String username, String avatar) {}

    private final Config cfg;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public Remote(Config cfg) { this.cfg = cfg; }

    /** Scopes: identify (who you are) + guilds.members.read (are you in the ORPHIX server). */
    public String authorizeUrl(String state) {
        return cfg.discordAuthorizeUrl() + "?" + form(Map.of(
            "response_type", "code",
            "client_id", cfg.discordClientId(),
            "scope", "identify guilds.members.read",
            "redirect_uri", cfg.redirectUri(),
            "state", state,
            "prompt", "none"));
    }

    public Tokens exchangeCode(String code) throws IOException {
        return tokenRequest(Map.of("grant_type", "authorization_code", "code", code, "redirect_uri", cfg.redirectUri()));
    }

    public Tokens refresh(Tokens t) throws IOException {
        return tokenRequest(Map.of("grant_type", "refresh_token", "refresh_token", t.refresh()));
    }

    private Tokens tokenRequest(Map<String, String> params) throws IOException {
        java.util.HashMap<String, String> all = new java.util.HashMap<>(params);
        all.put("client_id", cfg.discordClientId());
        all.put("client_secret", cfg.discordClientSecret());
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(cfg.discordApi() + "/oauth2/token"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form(all))));
        if (r.statusCode() != 200) throw new IOException("Discord token request failed (HTTP " + r.statusCode() + ")");
        JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
        return new Tokens(o.get("access_token").getAsString(),
            o.has("refresh_token") ? o.get("refresh_token").getAsString() : "",
            System.currentTimeMillis() + o.get("expires_in").getAsLong() * 1000);
    }

    public DiscordUser me(Tokens t) throws IOException {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(cfg.discordApi() + "/users/@me"))
            .header("Authorization", "Bearer " + t.access()).GET());
        if (r.statusCode() != 200) throw new IOException("Discord user request failed (HTTP " + r.statusCode() + ")");
        JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
        String name = o.has("username") ? o.get("username").getAsString() : "user";
        String avatar = o.has("avatar") && !o.get("avatar").isJsonNull() ? o.get("avatar").getAsString() : null;
        return new DiscordUser(o.get("id").getAsString(), name, avatar);
    }

    /** True when the user is a member of the ORPHIX Discord server. */
    public boolean isMember(Tokens t) throws IOException {
        HttpResponse<String> r = send(HttpRequest.newBuilder(
                URI.create(cfg.discordApi() + "/users/@me/guilds/" + cfg.discordGuildId() + "/member"))
            .header("Authorization", "Bearer " + t.access()).GET());
        if (r.statusCode() == 200) return true;
        if (r.statusCode() == 404 || r.statusCode() == 403) return false;
        throw new IOException("Discord membership check failed (HTTP " + r.statusCode() + ")");
    }

    /**
     * Mojang hasJoined: returns the dash-less UUID when the named player really joined
     * with this serverId (proves Microsoft account ownership), otherwise null.
     */
    public String hasJoined(String username, String serverId) throws IOException {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(cfg.mojangSessionApi()
                + "/session/minecraft/hasJoined?" + form(Map.of("username", username, "serverId", serverId)))).GET());
        if (r.statusCode() == 204) return null;
        if (r.statusCode() != 200) throw new IOException("Mojang session check failed (HTTP " + r.statusCode() + ")");
        JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
        return o.get("id").getAsString();
    }

    private HttpResponse<String> send(HttpRequest.Builder b) throws IOException {
        try {
            return http.send(b.timeout(Duration.ofSeconds(15)).header("User-Agent", "ORPHIX-Backend/1.0").build(),
                HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    static String form(Map<String, String> m) {
        return m.entrySet().stream()
            .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    }
}
