package com.papia.manager;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.papia.util.LauncherConfig;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Microsoft sign-in the same way the OFFICIAL Minecraft launcher does it:
 *
 *   login.live.com (official Minecraft client id, MBI_SSL scope)
 *     -> Xbox Live  -> XSTS  -> Minecraft services  -> Minecraft profile
 *
 * No Azure app registration and no MSAL needed.
 * The sign-in page opens in a JavaFX WebView; when Microsoft redirects to
 * oauth20_desktop.srf?code=... we grab the code and finish the chain.
 *
 * All callbacks are delivered on the JavaFX Application Thread.
 */
public final class OfficialAuth {

    public static final String CLIENT_ID = "00000000402b5328";
    public static final String REDIRECT  = "https://login.live.com/oauth20_desktop.srf";
    private static final String SCOPE    = "service::user.auth.xboxlive.com::MBI_SSL";

    private static final String AUTH_URL  = "https://login.live.com/oauth20_authorize.srf";
    private static final String TOKEN_URL = "https://login.live.com/oauth20_token.srf";
    private static final String XBL_URL   = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_URL  = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_LOGIN  = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MC_PROFILE = "https://api.minecraftservices.com/minecraft/profile";

    private static final String USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
        + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build();

    private OfficialAuth() {}

    /** Result of a successful sign-in. */
    public record Result(String username, String uuid,
                         String accessToken, String refreshToken, long expiresAt) {}

    private static final class AuthException extends Exception {
        AuthException(String msg) { super(msg); }
    }

    // ── Public entry point ────────────────────────────────────────────────────

    /** Call from the JavaFX thread. */
    public static Handle signIn(Window owner,
                                Consumer<String> status,
                                Consumer<Result> onSuccess,
                                Consumer<String> onError) {
        Handle h = new Handle(buildAuthUrl(), status, onSuccess, onError);
        h.openWebView(owner);
        return h;
    }

    private static String buildAuthUrl() {
        return AUTH_URL
            + "?client_id=" + enc(CLIENT_ID)
            + "&response_type=code"
            + "&redirect_uri=" + enc(REDIRECT)
            + "&scope=" + enc(SCOPE)
            + "&prompt=select_account";
    }

    // ── Handle ────────────────────────────────────────────────────────────────

    public static final class Handle {
        private final String authUrl;
        private final Consumer<String> status;
        private final Consumer<Result> onSuccess;
        private final Consumer<String> onError;
        private final AtomicBoolean started = new AtomicBoolean(false);
        private volatile boolean cancelled;
        private volatile boolean closingInternally;
        private Stage stage;

        private Handle(String authUrl, Consumer<String> status,
                       Consumer<Result> onSuccess, Consumer<String> onError) {
            this.authUrl   = authUrl;
            this.status    = status;
            this.onSuccess = onSuccess;
            this.onError   = onError;
        }

        /** Stop everything; no further callbacks are delivered. */
        public void cancel() {
            cancelled = true;
            closeStage();
        }

        /** Close the in-app window and open the sign-in page in the system browser. */
        public void openInBrowser() {
            closeStage();
            LauncherConfig.openUrl(authUrl);
        }

        /**
         * Used with the browser fallback: after signing in, the browser shows a blank
         * page whose address contains "code=...". Paste that address (or just the code).
         */
        public void submitUrl(String text) {
            if (text == null || text.isBlank()) {
                fail("Paste the address of the blank page first.");
                return;
            }
            text = text.trim();
            if (text.contains("=") || text.contains("?")) handleRedirect(text);
            else startWithCode(text);
        }

        // ── WebView ───────────────────────────────────────────────────────────

        private void openWebView(Window owner) {
            try {
                CookieHandler.setDefault(new CookieManager());   // fresh session each time
                WebView view = new WebView();
                WebEngine engine = view.getEngine();
                engine.setUserAgent(USER_AGENT);
                engine.locationProperty().addListener((obs, old, loc) -> {
                    if (loc != null && loc.startsWith(REDIRECT)) handleRedirect(loc);
                });

                stage = new Stage();
                if (owner != null) {
                    stage.initOwner(owner);
                    stage.initModality(Modality.WINDOW_MODAL);
                }
                stage.setTitle("Sign in with Microsoft");
                stage.setScene(new Scene(view, 520, 720));
                stage.setOnHidden(e -> {
                    if (!closingInternally && !started.get() && !cancelled)
                        fail("The sign-in window was closed before finishing.");
                });
                stage.setAlwaysOnTop(true);
                stage.show();
                stage.toFront();
                stage.requestFocus();
                // drop alwaysOnTop after focus is established so it doesn't block other windows
                javafx.animation.PauseTransition dropTop = new javafx.animation.PauseTransition(javafx.util.Duration.millis(800));
                dropTop.setOnFinished(ev -> stage.setAlwaysOnTop(false));
                dropTop.play();
                engine.load(authUrl);
            } catch (Throwable t) {
                fail("Could not open the sign-in window (" + t.getMessage()
                    + "). Try \"Use my browser instead\".");
            }
        }

        private void closeStage() {
            Runnable r = () -> {
                if (stage != null) {
                    closingInternally = true;
                    stage.close();
                }
            };
            if (Platform.isFxApplicationThread()) r.run(); else Platform.runLater(r);
        }

        // ── Redirect handling ─────────────────────────────────────────────────

        private void handleRedirect(String url) {
            Map<String, String> q = parseQuery(url);
            if (q.containsKey("error")) {
                if (!started.compareAndSet(false, true)) return;
                closeStage();
                String desc = q.getOrDefault("error_description", q.get("error"));
                fail("Microsoft returned an error: " + desc);
                return;
            }
            String code = q.get("code");
            if (code == null || code.isBlank()) return;   // not the final redirect yet
            startWithCode(code);
        }

        private void startWithCode(String code) {
            if (!started.compareAndSet(false, true)) return;
            closeStage();
            status.accept("Signing in to Xbox and Minecraft…");
            Thread t = new Thread(() -> {
                try {
                    Result r = finish(code);
                    if (!cancelled) Platform.runLater(() -> {
                        onSuccess.accept(r);
                        // bring the launcher window back to front after sign-in
                        if (stage != null && stage.getOwner() instanceof javafx.stage.Stage owner) {
                            owner.toFront();
                            owner.requestFocus();
                        }
                    });
                } catch (AuthException e) {
                    fail(e.getMessage());
                } catch (Exception e) {
                    fail("Sign-in failed: " + e.getMessage());
                }
            }, "orphix-auth");
            t.setDaemon(true);
            t.start();
        }

        private void fail(String msg) {
            if (cancelled) return;
            Platform.runLater(() -> onError.accept(msg));
        }
    }

    // ── The auth chain ────────────────────────────────────────────────────────

    /**
     * Gets a fresh Minecraft token from a saved Microsoft refresh token (no browser needed).
     * Minecraft tokens last about 24 hours; call this before launching or using the profile API.
     */
    public static Result refresh(String refreshToken) throws Exception {
        if (refreshToken == null || refreshToken.isBlank())
            throw new AuthException("Please sign in with Microsoft again.");
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", CLIENT_ID);
        form.put("refresh_token", refreshToken);
        form.put("grant_type", "refresh_token");
        form.put("redirect_uri", REDIRECT);
        form.put("scope", SCOPE);
        return exchange(form);
    }

    private static Result finish(String code) throws Exception {
        // 1) authorization code -> Microsoft access token
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", CLIENT_ID);
        form.put("code", code);
        form.put("grant_type", "authorization_code");
        form.put("redirect_uri", REDIRECT);
        form.put("scope", SCOPE);
        return exchange(form);
    }

    private static Result exchange(Map<String, String> form) throws Exception {
        Resp t = send(HttpRequest.newBuilder(URI.create(TOKEN_URL))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .timeout(Duration.ofSeconds(30))
            .POST(HttpRequest.BodyPublishers.ofString(formBody(form)))
            .build());
        if (t.status != 200 || t.json == null || !t.json.has("access_token"))
            throw new AuthException("Microsoft did not accept the sign-in" + detail(t));
        String msAccess  = t.json.get("access_token").getAsString();
        String msRefresh = t.json.has("refresh_token") ? t.json.get("refresh_token").getAsString()
            : form.getOrDefault("refresh_token", "");

        // 2) Xbox Live
        JsonObject xblProps = new JsonObject();
        xblProps.addProperty("AuthMethod", "RPS");
        xblProps.addProperty("SiteName", "user.auth.xboxlive.com");
        xblProps.addProperty("RpsTicket", msAccess);   // official client id: raw token, no "d=" prefix
        JsonObject xblBody = new JsonObject();
        xblBody.add("Properties", xblProps);
        xblBody.addProperty("RelyingParty", "http://auth.xboxlive.com");
        xblBody.addProperty("TokenType", "JWT");
        Resp x = send(jsonPost(XBL_URL, xblBody));
        if (x.status != 200 || x.json == null || !x.json.has("Token"))
            throw new AuthException("Xbox Live sign-in failed (HTTP " + x.status + ")");
        String xblToken = x.json.get("Token").getAsString();
        String uhs = x.json.getAsJsonObject("DisplayClaims")
            .getAsJsonArray("xui").get(0).getAsJsonObject().get("uhs").getAsString();

        // 3) XSTS
        JsonArray userTokens = new JsonArray();
        userTokens.add(xblToken);
        JsonObject xstsProps = new JsonObject();
        xstsProps.addProperty("SandboxId", "RETAIL");
        xstsProps.add("UserTokens", userTokens);
        JsonObject xstsBody = new JsonObject();
        xstsBody.add("Properties", xstsProps);
        xstsBody.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        xstsBody.addProperty("TokenType", "JWT");
        Resp s = send(jsonPost(XSTS_URL, xstsBody));
        if (s.status == 401) {
            long xerr = (s.json != null && s.json.has("XErr")) ? s.json.get("XErr").getAsLong() : 0;
            throw new AuthException(xstsMessage(xerr));
        }
        if (s.status != 200 || s.json == null || !s.json.has("Token"))
            throw new AuthException("Xbox authorization failed (HTTP " + s.status + ")");
        String xstsToken = s.json.get("Token").getAsString();

        // 4) Minecraft services token
        JsonObject mcBody = new JsonObject();
        mcBody.addProperty("identityToken", "XBL3.0 x=" + uhs + ";" + xstsToken);
        Resp m = send(jsonPost(MC_LOGIN, mcBody));
        if (m.status != 200 || m.json == null || !m.json.has("access_token"))
            throw new AuthException("Minecraft services rejected the login (HTTP " + m.status + ")");
        String mcToken = m.json.get("access_token").getAsString();
        long expiresIn = m.json.has("expires_in") ? m.json.get("expires_in").getAsLong() : 86400;
        long expiresAt = System.currentTimeMillis() + expiresIn * 1000L;

        // 5) Minecraft profile (this also proves the account owns the game)
        Resp p = send(HttpRequest.newBuilder(URI.create(MC_PROFILE))
            .header("Authorization", "Bearer " + mcToken)
            .header("Accept", "application/json")
            .timeout(Duration.ofSeconds(30))
            .GET().build());
        if (p.status == 404)
            throw new AuthException("This Microsoft account doesn't own Minecraft: Java Edition "
                + "(or has no profile yet). Sign in with the account that bought the game.");
        if (p.status != 200 || p.json == null || !p.json.has("id") || !p.json.has("name"))
            throw new AuthException("Could not load the Minecraft profile (HTTP " + p.status + ")");

        return new Result(p.json.get("name").getAsString(),
                          p.json.get("id").getAsString(),
                          mcToken, msRefresh, expiresAt);
    }

    /**
     * Uploads a skin to the signed-in Microsoft account, so it shows in game and to other players.
     * Uses the official Minecraft services API with the account's own token.
     */
    public static void uploadSkin(String mcToken, java.nio.file.Path png, boolean slim) throws Exception {
        String boundary = "----orphix" + Long.toHexString(System.nanoTime());
        byte[] file = com.papia.ui.SkinTools.encodeNormalized(png.toFile(), slim);
        java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n"
            + (slim ? "slim" : "classic") + "\r\n--" + boundary
            + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n";
        body.write(head.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        body.write(file);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Resp r = send(HttpRequest.newBuilder(URI.create(MC_PROFILE + "/skins"))
            .header("Authorization", "Bearer " + mcToken)
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .timeout(Duration.ofSeconds(30))
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build());
        if (r.status == 401) throw new AuthException("Your Microsoft session expired. Sign in again.");
        if (r.status / 100 != 2) throw new AuthException("Minecraft did not accept the skin (HTTP " + r.status + ")");
    }

    private static String xstsMessage(long xerr) {
        if (xerr == 2148916233L)
            return "This Microsoft account has no Xbox account. Sign in once at xbox.com to create one, then try again.";
        if (xerr == 2148916235L)
            return "Xbox Live isn't available in your country/region.";
        if (xerr == 2148916236L || xerr == 2148916237L)
            return "This account needs adult verification on the Xbox website.";
        if (xerr == 2148916238L)
            return "This is a child account. An adult must add it to a Microsoft family group first.";
        return "Xbox authorization was refused" + (xerr != 0 ? " (code " + xerr + ")." : ".");
    }

    // ── HTTP helpers ──────────────────────────────────────────────────────────

    private record Resp(int status, JsonObject json) {}

    private static Resp send(HttpRequest req) throws IOException, InterruptedException {
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        JsonObject json = null;
        try {
            JsonElement el = JsonParser.parseString(res.body());
            if (el.isJsonObject()) json = el.getAsJsonObject();
        } catch (Exception ignored) {}
        return new Resp(res.statusCode(), json);
    }

    private static HttpRequest jsonPost(String url, JsonObject body) {
        return HttpRequest.newBuilder(URI.create(url))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .timeout(Duration.ofSeconds(30))
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
    }

    private static String detail(Resp r) {
        if (r.json != null) {
            if (r.json.has("error_description"))
                return ": " + r.json.get("error_description").getAsString();
            if (r.json.has("error"))
                return ": " + r.json.get("error").getAsString();
        }
        return " (HTTP " + r.status + ")";
    }

    private static String formBody(Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        return sb.toString();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseQuery(String url) {
        int i = url.indexOf('?');
        String qs = i >= 0 ? url.substring(i + 1) : url;
        int h = qs.indexOf('#');
        if (h >= 0) qs = qs.substring(0, h);
        Map<String, String> map = new HashMap<>();
        for (String pair : qs.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            try {
                map.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
            } catch (Exception ignored) {}
        }
        return map;
    }
}
