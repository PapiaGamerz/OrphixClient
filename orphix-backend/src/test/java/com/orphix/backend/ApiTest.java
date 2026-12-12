package com.orphix.backend;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/** End-to-end API tests against a fake Discord + Mojang. */
class ApiTest {

    static HttpServer fake;
    static Api api;
    static String base;
    static final Set<String> members = ConcurrentHashMap.newKeySet();
    static final Map<String, String> joined = new ConcurrentHashMap<>();   // username -> serverId
    static final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    static Path dbFile;

    @BeforeAll
    static void start() throws Exception {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/", ApiTest::fakeHandle);
        fake.start();
        String f = "http://127.0.0.1:" + fake.getAddress().getPort();

        dbFile = Files.createTempFile("orphix", ".db");
        byte[] key = new byte[32];
        new Random(1).nextBytes(key);
        Config cfg = new Config(0, "http://127.0.0.1:0", "client123", "secret456", "G1",
            "https://discord.gg/orphix", f + "/api", f + "/authorize", f, dbFile.toString(), key);
        // public URL must point at the real port, so start once to learn it
        Api probe = new Api(cfg, new Db(dbFile.toString()), new Remote(cfg));
        int port = probe.start();
        probe.stop();
        Config real = new Config(port, "http://127.0.0.1:" + port, cfg.discordClientId(), cfg.discordClientSecret(),
            cfg.discordGuildId(), cfg.discordInviteUrl(), cfg.discordApi(), cfg.discordAuthorizeUrl(),
            cfg.mojangSessionApi(), cfg.dbPath(), key);
        api = new Api(real, new Db(dbFile.toString()), new Remote(real));
        api.start();
        base = real.publicUrl();
    }

    @AfterAll
    static void stop() {
        api.stop();
        fake.stop(0);
    }

    // ── fake Discord / Mojang ─────────────────────────────────────────────

    static void fakeHandle(HttpExchange ex) throws IOException {
        String p = ex.getRequestURI().getPath();
        String auth = Optional.ofNullable(ex.getRequestHeaders().getFirst("Authorization")).orElse("");
        String who = auth.startsWith("Bearer at-") ? auth.substring(10) : auth.startsWith("Bearer at2-") ? auth.substring(11) : null;
        try {
            if (p.equals("/api/oauth2/token")) {
                Map<String, String> form = parseForm(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                if (!"secret456".equals(form.get("client_secret"))) { send(ex, 401, "{}"); return; }
                if ("refresh_token".equals(form.get("grant_type"))) {
                    String u = form.get("refresh_token").substring(3);
                    send(ex, 200, "{\"access_token\":\"at2-" + u + "\",\"refresh_token\":\"rt-" + u + "\",\"expires_in\":3600}");
                    return;
                }
                String code = form.get("code");
                if (code == null || !code.startsWith("code-")) { send(ex, 400, "{}"); return; }
                String u = code.substring(5);
                send(ex, 200, "{\"access_token\":\"at-" + u + "\",\"refresh_token\":\"rt-" + u + "\",\"expires_in\":3600}");
            } else if (p.equals("/api/users/@me") && who != null) {
                send(ex, 200, "{\"id\":\"9000" + who.length() + who.hashCode() + "\",\"username\":\"" + who + "\",\"avatar\":null}");
            } else if (p.equals("/api/users/@me/guilds/G1/member") && who != null) {
                send(ex, members.contains(who) ? 200 : 404, "{}");
            } else if (p.equals("/session/minecraft/hasJoined")) {
                Map<String, String> q = parseForm(ex.getRequestURI().getRawQuery());
                if (q.get("serverId").equals(joined.get(q.get("username"))))
                    send(ex, 200, "{\"id\":\"0123456789abcdef0123456789abcdef\",\"name\":\"" + q.get("username") + "\"}");
                else send(ex, 204, "");
            } else {
                send(ex, 404, "{}");
            }
        } finally {
            ex.close();
        }
    }

    static void send(HttpExchange ex, int code, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(code, code == 204 ? -1 : b.length);
        if (code != 204) try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    static Map<String, String> parseForm(String s) {
        Map<String, String> m = new HashMap<>();
        if (s == null) return m;
        for (String kv : s.split("&")) {
            int i = kv.indexOf('=');
            if (i > 0) m.put(URLDecoder.decode(kv.substring(0, i), StandardCharsets.UTF_8),
                URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    // ── client helpers ────────────────────────────────────────────────────

    record Res(int status, JsonObject json, String raw, HttpResponse<String> resp) {}

    static Res call(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(path.startsWith("http") ? path : base + path));
        if (token != null) b.header("Authorization", "Bearer " + token);
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        JsonObject j = null;
        try { j = JsonParser.parseString(r.body()).getAsJsonObject(); } catch (Exception ignored) {}
        return new Res(r.statusCode(), j, r.body(), r);
    }

    /** Full browser flow: start link, follow to Discord, Discord redirects back with a code, poll. */
    static String signIn(String user) throws Exception {
        Res start = call("POST", "/v1/link/start", "{}", null);
        assertEquals(200, start.status());
        String linkId = start.json().get("linkId").getAsString();
        Res toDiscord = call("GET", start.json().get("url").getAsString(), null, null);
        assertEquals(302, toDiscord.status());
        String location = toDiscord.resp().headers().firstValue("Location").orElseThrow();
        Map<String, String> q = parseForm(URI.create(location).getRawQuery());
        assertEquals("client123", q.get("client_id"));
        assertEquals("identify guilds.members.read", q.get("scope"));
        assertEquals("pending", call("POST", "/v1/link/poll", "{\"linkId\":\"" + linkId + "\"}", null).json().get("status").getAsString());

        Res cb = call("GET", "/v1/auth/discord/callback?code=code-" + user + "&state=" + q.get("state"), null, null);
        assertEquals(200, cb.status(), cb.raw());
        Res poll = call("POST", "/v1/link/poll", "{\"linkId\":\"" + linkId + "\"}", null);
        assertEquals("done", poll.json().get("status").getAsString());
        String token = poll.json().get("token").getAsString();
        // the session token is delivered exactly once
        assertEquals("expired", call("POST", "/v1/link/poll", "{\"linkId\":\"" + linkId + "\"}", null).json().get("status").getAsString());
        // the OAuth state cannot be replayed
        assertEquals(400, call("GET", "/v1/auth/discord/callback?code=code-" + user + "&state=" + q.get("state"), null, null).status());
        return token;
    }

    // ── tests ─────────────────────────────────────────────────────────────

    @Test
    void healthAndAuthRequired() throws Exception {
        assertEquals(200, call("GET", "/v1/health", null, null).status());
        assertEquals(401, call("GET", "/v1/me", null, null).status());
        assertEquals(401, call("GET", "/v1/me", null, "forged-token").status());
    }

    @Test
    void forgedStateIsRejected() throws Exception {
        assertEquals(400, call("GET", "/v1/auth/discord/callback?code=code-x&state=not-a-real-state", null, null).status());
        assertEquals(400, call("GET", "/v1/auth/discord/callback?code=code-x", null, null).status());
    }

    @Test
    void capeRequiresMembershipThenRendersForVerifiedUuid() throws Exception {
        String t = signIn("alice");
        Res me = call("GET", "/v1/me", null, t);
        assertEquals("alice", me.json().getAsJsonObject("discord").get("username").getAsString());
        assertFalse(me.json().get("member").getAsBoolean());
        assertFalse(me.raw().contains("at-alice"), "Discord tokens must never be returned");

        // not a member -> cannot claim
        assertEquals(403, call("POST", "/v1/me/capes/claim", "{\"cape\":\"orphix_founder\"}", t).status());
        assertEquals(403, call("POST", "/v1/me/capes/equip", "{\"cape\":\"orphix_founder\"}", t).status());

        members.add("alice");
        assertTrue(call("POST", "/v1/me/member/refresh", "{}", t).json().get("member").getAsBoolean());
        // joining the Discord server grants and equips the ORPHIX cape automatically
        Res after = call("GET", "/v1/me", null, t);
        assertEquals("orphix_founder", after.json().get("equipped").getAsString());
        assertEquals(200, call("POST", "/v1/me/capes/claim", "{\"cape\":\"orphix_founder\"}", t).status());
        assertEquals(400, call("POST", "/v1/me/capes/claim", "{\"cape\":\"mojang_migrator\"}", t).status());
        assertEquals(200, call("POST", "/v1/me/capes/equip", "{\"cape\":\"orphix_founder\"}", t).status());

        String uuid = "0123456789abcdef0123456789abcdef";
        // not visible publicly before the Minecraft account is verified
        assertTrue(call("GET", "/v1/capes/" + uuid, null, null).json().get("cape").isJsonNull());

        // wrong serverId -> Mojang says no
        String serverId = call("POST", "/v1/me/minecraft/challenge", "{}", t).json().get("serverId").getAsString();
        joined.put("PapiaGamerzYT", "something-else");
        assertEquals(403, call("POST", "/v1/me/minecraft/verify",
            "{\"username\":\"PapiaGamerzYT\",\"serverId\":\"" + serverId + "\"}", t).status());
        // challenges are single-use
        assertEquals(400, call("POST", "/v1/me/minecraft/verify",
            "{\"username\":\"PapiaGamerzYT\",\"serverId\":\"" + serverId + "\"}", t).status());

        serverId = call("POST", "/v1/me/minecraft/challenge", "{}", t).json().get("serverId").getAsString();
        joined.put("PapiaGamerzYT", serverId);
        assertEquals(200, call("POST", "/v1/me/minecraft/verify",
            "{\"username\":\"PapiaGamerzYT\",\"serverId\":\"" + serverId + "\"}", t).status());

        Res pub = call("GET", "/v1/capes/01234567-89ab-cdef-0123-456789abcdef", null, null);
        assertEquals("orphix_founder", pub.json().get("cape").getAsString());
        assertTrue(pub.json().get("orphix").getAsBoolean(), "verified ORPHIX users get the in-game badge");
        Res tex = call("GET", pub.json().get("url").getAsString(), null, null);
        assertEquals(200, tex.status());
        assertEquals("image/png", tex.resp().headers().firstValue("Content-Type").orElse(""));

        // unequip hides it again
        assertEquals(200, call("POST", "/v1/me/capes/equip", "{\"cape\":null}", t).status());
        assertTrue(call("GET", "/v1/capes/" + uuid, null, null).json().get("cape").isJsonNull());

        // logout invalidates the session
        assertEquals(200, call("POST", "/v1/logout", "{}", t).status());
        assertEquals(401, call("GET", "/v1/me", null, t).status());
    }

    @Test
    void friendsFlowWithPresenceAndPrivacy() throws Exception {
        String carol = signIn("carol");
        String dave = signIn("dave");

        assertEquals(404, call("POST", "/v1/friends/request", "{\"username\":\"nobody_here\"}", carol).status());
        assertEquals(400, call("POST", "/v1/friends/request", "{\"username\":\"carol\"}", carol).status());
        assertEquals(400, call("POST", "/v1/friends/request", "{\"username\":\"<script>\"}", carol).status());
        assertEquals(200, call("POST", "/v1/friends/request", "{\"username\":\"dave\"}", carol).status());
        assertEquals(409, call("POST", "/v1/friends/request", "{\"username\":\"dave\"}", carol).status());

        Res daveView = call("GET", "/v1/friends", null, dave);
        assertEquals(1, daveView.json().getAsJsonArray("incoming").size());
        String carolId = daveView.json().getAsJsonArray("incoming").get(0).getAsJsonObject().get("id").getAsString();
        assertEquals(1, call("GET", "/v1/friends", null, carol).json().getAsJsonArray("outgoing").size());

        // the requester cannot accept their own request
        String daveId = call("GET", "/v1/friends", null, carol).json().getAsJsonArray("outgoing").get(0)
            .getAsJsonObject().get("id").getAsString();
        assertEquals(409, call("POST", "/v1/friends/" + daveId + "/accept", "{}", carol).status());
        assertEquals(200, call("POST", "/v1/friends/" + carolId + "/accept", "{}", dave).status());

        // presence: visible
        assertEquals(200, call("POST", "/v1/me/presence", "{\"visible\":true,\"activity\":\"Playing Minecraft 26.4\"}", carol).status());
        var f = call("GET", "/v1/friends", null, dave).json().getAsJsonArray("friends").get(0).getAsJsonObject();
        assertTrue(f.get("online").getAsBoolean());
        assertEquals("Playing Minecraft 26.4", f.get("activity").getAsString());

        // privacy: hidden
        assertEquals(200, call("POST", "/v1/me/presence", "{\"visible\":false}", carol).status());
        f = call("GET", "/v1/friends", null, dave).json().getAsJsonArray("friends").get(0).getAsJsonObject();
        assertFalse(f.get("online").getAsBoolean());
        assertTrue(f.get("activity").isJsonNull());

        // remove
        assertEquals(200, call("DELETE", "/v1/friends/" + carolId, null, dave).status());
        assertEquals(0, call("GET", "/v1/friends", null, carol).json().getAsJsonArray("friends").size());
    }

    @Test
    void oversizedAndInvalidBodies() throws Exception {
        String t = signIn("erin");
        assertEquals(413, call("POST", "/v1/me/presence", "{\"a\":\"" + "x".repeat(20_000) + "\"}", t).status());
        assertEquals(400, call("POST", "/v1/me/presence", "not json", t).status());
    }

    @Test
    void tokensAreEncryptedAtRest() throws Exception {
        signIn("frank");
        String raw = new String(Files.readAllBytes(dbFile), StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("at-frank"), "Discord access token stored in plain text");
        assertFalse(raw.contains("rt-frank"), "Discord refresh token stored in plain text");
    }
}
