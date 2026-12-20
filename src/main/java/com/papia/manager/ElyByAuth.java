package com.papia.manager;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/**
 * Ely.by account authentication.
 *
 * <p>Ely.by speaks the Yggdrasil protocol that Minecraft itself used before Microsoft accounts,
 * so authentication is a plain JSON exchange with {@code authserver.ely.by} and needs no
 * registered application or client secret. The password is sent once, over TLS, to obtain a
 * token pair and is never written to disk: only the access and client tokens are kept, and
 * those are refreshed without it.
 *
 * <p>The token this returns is only meaningful to Ely.by's own session server, not Mojang's.
 * For an online server to accept the session, the game has to be started with the
 * authlib-injector agent pointed at Ely.by — see {@link AuthlibInjector}.
 */
public final class ElyByAuth {

    private static final String BASE = "https://authserver.ely.by/auth";

    /** Ely.by tokens are valid far longer than Microsoft's, but refresh well before the edge. */
    private static final long LIFETIME_MS = 24L * 60 * 60 * 1000;

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private ElyByAuth() {}

    /** What a successful sign-in or refresh yields. Holds no password. */
    public record Result(String username, String uuid, String accessToken,
                         String clientToken, long expiresAt) {}

    /** Ely.by refused the request; {@code getMessage()} is safe to show to the user. */
    public static class AuthException extends IOException {
        public AuthException(String m) { super(m); }
    }

    /**
     * Signs in with an Ely.by account name or e-mail plus password.
     *
     * @param twoFactorCode the TOTP code, appended to the password as Ely.by expects, or blank
     */
    public static Result authenticate(String login, String password, String twoFactorCode)
            throws IOException, InterruptedException {
        if (login == null || login.isBlank())
            throw new AuthException("Enter your Ely.by username or e-mail.");
        if (password == null || password.isEmpty())
            throw new AuthException("Enter your Ely.by password. An Ely.by account cannot be "
                + "signed in with a username alone.");

        String clientToken = UUID.randomUUID().toString();
        String secret = twoFactorCode == null || twoFactorCode.isBlank()
            ? password : password + ":" + twoFactorCode.trim();

        JsonObject agent = new JsonObject();
        agent.addProperty("name", "Minecraft");
        agent.addProperty("version", 1);

        JsonObject body = new JsonObject();
        body.add("agent", agent);
        body.addProperty("username", login.trim());
        body.addProperty("password", secret);
        body.addProperty("clientToken", clientToken);
        body.addProperty("requestUser", true);

        JsonObject json = post("/authenticate", body);
        return read(json, clientToken);
    }

    /**
     * Exchanges a stored token pair for a fresh one. Ely.by invalidates the old access token,
     * so the caller must persist what comes back.
     */
    public static Result refresh(String accessToken, String clientToken)
            throws IOException, InterruptedException {
        if (accessToken == null || accessToken.isBlank() || clientToken == null || clientToken.isBlank())
            throw new AuthException("Your Ely.by session is incomplete. Sign in again.");

        JsonObject body = new JsonObject();
        body.addProperty("accessToken", accessToken);
        body.addProperty("clientToken", clientToken);
        body.addProperty("requestUser", true);

        return read(post("/refresh", body), clientToken);
    }

    /** True when the token is still accepted, so a refresh can be skipped. */
    public static boolean validate(String accessToken, String clientToken) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("accessToken", accessToken);
            if (clientToken != null && !clientToken.isBlank())
                body.addProperty("clientToken", clientToken);
            post("/validate", body);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Signs the token out at Ely.by, so a removed account leaves no live session behind. */
    public static void invalidate(String accessToken, String clientToken) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("accessToken", accessToken);
            body.addProperty("clientToken", clientToken);
            post("/invalidate", body);
        } catch (Exception ignored) {
            // signing out is best effort: the token expires on its own
        }
    }

    /** The skin and cape Ely.by holds for a profile, as a texture URL, or null. */
    public static String skinUrl(String uuid) {
        if (uuid == null || uuid.isBlank()) return null;
        return "https://skinsystem.ely.by/skins/" + uuid + ".png";
    }

    // ── wire ──────────────────────────────────────────────────────────────

    private static JsonObject post(String path, JsonObject body)
            throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + path))
            .timeout(Duration.ofSeconds(25))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "ORPHIX-Launcher")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
            .build();

        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        String text = res.body() == null ? "" : res.body().trim();

        JsonObject json = null;
        if (!text.isEmpty()) {
            try {
                var parsed = JsonParser.parseString(text);
                if (parsed.isJsonObject()) json = parsed.getAsJsonObject();
            } catch (Exception ignored) { }
        }

        if (res.statusCode() == 200 || res.statusCode() == 204)
            return json == null ? new JsonObject() : json;

        throw new AuthException(message(res.statusCode(), json));
    }

    /** Turns Ely.by's error payload into something a person can act on. */
    private static String message(int status, JsonObject json) {
        String error = json != null && json.has("error") ? json.get("error").getAsString() : "";
        String detail = json != null && json.has("errorMessage")
            ? json.get("errorMessage").getAsString() : "";

        if ("ForbiddenOperationException".equals(error)) {
            if (detail.toLowerCase().contains("two factor") || detail.toLowerCase().contains("totp"))
                return "This Ely.by account uses two-factor authentication. Enter the code from "
                    + "your authenticator app as well.";
            return detail.isBlank()
                ? "Ely.by rejected those details. Check the username and password."
                : detail;
        }
        if ("IllegalArgumentException".equals(error) && !detail.isBlank()) return detail;
        if (status == 429) return "Ely.by is rate-limiting sign-ins. Wait a minute and try again.";
        if (status >= 500) return "Ely.by is not responding right now (HTTP " + status + "). Try again shortly.";
        if (!detail.isBlank()) return detail;
        return "Ely.by sign-in failed (HTTP " + status + ").";
    }

    /** Reads the selectedProfile out of an authenticate/refresh response. */
    private static Result read(JsonObject json, String clientToken) throws AuthException {
        if (json == null || !json.has("accessToken"))
            throw new AuthException("Ely.by did not return a session. Sign in again.");

        String access = json.get("accessToken").getAsString();
        String client = json.has("clientToken") ? json.get("clientToken").getAsString() : clientToken;

        if (!json.has("selectedProfile") || !json.get("selectedProfile").isJsonObject())
            throw new AuthException("This Ely.by account has no Minecraft profile attached.");

        JsonObject profile = json.getAsJsonObject("selectedProfile");
        String name = profile.has("name") ? profile.get("name").getAsString() : "";
        String rawId = profile.has("id") ? profile.get("id").getAsString() : "";
        if (name.isBlank() || rawId.isBlank())
            throw new AuthException("Ely.by returned an incomplete profile. Sign in again.");

        return new Result(name, dashed(rawId), access, client,
            System.currentTimeMillis() + LIFETIME_MS);
    }

    /** Yggdrasil sends UUIDs without dashes; the game wants them dashed. */
    static String dashed(String id) {
        String hex = id.replace("-", "");
        if (hex.length() != 32) return id;
        return hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16)
            + "-" + hex.substring(16, 20) + "-" + hex.substring(20);
    }
}
