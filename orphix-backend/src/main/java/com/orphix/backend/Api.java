package com.orphix.backend;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** HTTP API used by ORPHIX Launcher and ORPHIX Client. */
public final class Api {

    /** Cape catalog: every cape is original ORPHIX art and needs ORPHIX Discord membership to claim. */
    static final Map<String, String> CAPES = Map.of("orphix_founder", "ORPHIX Cape");
    static final String AUTO_CAPE = "orphix_founder";

    static final long LINK_TTL = 10 * 60_000L;
    static final long CHALLENGE_TTL = 5 * 60_000L;
    static final long ONLINE_WINDOW = 2 * 60_000L;
    static final int MAX_BODY = 16 * 1024;
    static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{2,32}");
    static final Pattern UUID_RE = Pattern.compile("[0-9a-fA-F]{32}");

    private final Config cfg;
    private final Db db;
    private final Crypto crypto;
    private final Remote remote;
    private final VoiceRelay voice;
    private final Map<String, long[]> buckets = new ConcurrentHashMap<>();
    private HttpServer server;

    public Api(Config cfg, Db db, Remote remote) {
        this.cfg = cfg;
        this.db = db;
        this.crypto = new Crypto(cfg.tokenKey());
        this.remote = remote;
        this.voice = new VoiceRelay(cfg.port() + 1);
    }

    public int start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(cfg.port()), 64);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::handle);
        server.start();
        voice.start();
        return server.getAddress().getPort();
    }

    public void stop() { voice.stop(); if (server != null) server.stop(0); }

    // ── routing ───────────────────────────────────────────────────────────

    private record Req(HttpExchange ex, String method, String path, Map<String, String> query, JsonObject body, String ip) {}

    private static final class HttpError extends Exception {
        final int status;
        HttpError(int status, String msg) { super(msg); this.status = status; }
    }

    private void cors(HttpExchange ex) {
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization");
        ex.getResponseHeaders().set("Access-Control-Max-Age", "86400");
    }

    private void handle(HttpExchange ex) {
        try {
            cors(ex);
            if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
                ex.sendResponseHeaders(204, -1); ex.close(); return;
            }
            URI u = ex.getRequestURI();
            String ip = ex.getRemoteAddress().getAddress().getHostAddress();
            String fwd = ex.getRequestHeaders().getFirst("X-Forwarded-For");
            if (fwd != null && !fwd.isBlank()) ip = fwd.split(",")[0].trim();
            Req r = new Req(ex, ex.getRequestMethod(), u.getPath(), query(u.getRawQuery()), body(ex), ip);
            route(r);
        } catch (HttpError e) {
            error(ex, e.status, e.getMessage());
        } catch (Exception e) {
            System.err.println("[api] " + ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + ": " + e);
            error(ex, 500, "Internal error");
        } finally {
            ex.close();
        }
    }

    private void route(Req r) throws Exception {
        String m = r.method(), p = r.path();
        Matcher mm;
        if (m.equals("GET") && p.equals("/v1/health")) { json(r.ex(), 200, obj("ok", true)); return; }
        if (m.equals("POST") && p.equals("/v1/link/start")) { linkStart(r); return; }
        if (m.equals("GET") && p.equals("/v1/auth/discord/start")) { authStart(r); return; }
        if (m.equals("GET") && p.equals("/v1/auth/discord/callback")) { authCallback(r); return; }
        if (m.equals("POST") && p.equals("/v1/link/poll")) { linkPoll(r); return; }
        if (m.equals("GET") && (mm = Pattern.compile("/v1/capes/([0-9a-fA-F-]{32,36})").matcher(p)).matches()) {
            publicCape(r, mm.group(1)); return;
        }
        if (m.equals("GET") && (mm = Pattern.compile("/v1/capes/texture/([a-z_]+)\\.png").matcher(p)).matches()) {
            capeTexture(r, mm.group(1)); return;
        }

        // ── admin routes (basic auth) ─────────────────────────────────────
        if (p.startsWith("/v1/admin/")) {
            String adminUser = authAdminUser(r);
            switch (m + " " + p) {
                case "GET /v1/admin/status" -> adminStatus(r);
                case "POST /v1/admin/redeem/create" -> adminCreateCode(r);
                case "GET /v1/admin/redeem/list" -> adminRedeemList(r);
                case "GET /v1/admin/users" -> adminUsers(r);
                case "POST /v1/admin/profile" -> adminUpdateProfile(r, adminUser);
                default -> throw new HttpError(404, "Not found");
            }
            return;
        }

        // ── nova skin public lookup ───────────────────────────────────────
        if (m.equals("GET") && (mm = Pattern.compile("/v1/nova/([0-9a-fA-F-]{32,36})(?:/(\\d+))?").matcher(p)).matches()) {
            novaSkinPublic(r, mm.group(1), mm.group(2) == null ? 0 : Integer.parseInt(mm.group(2)));
            return;
        }

        long uid = auth(r);
        switch (m + " " + p) {
            case "GET /v1/me" -> me(r, uid);
            case "POST /v1/logout" -> { db.deleteSession(Crypto.sha256(bearer(r))); json(r.ex(), 200, obj("ok", true)); }
            case "POST /v1/me/member/refresh" -> json(r.ex(), 200, obj("member", refreshMember(uid)));
            case "POST /v1/me/capes/claim" -> claim(r, uid);
            case "POST /v1/me/capes/equip" -> equip(r, uid);
            case "POST /v1/me/minecraft/challenge" -> challenge(r, uid);
            case "POST /v1/me/minecraft/verify" -> verify(r, uid);
            case "POST /v1/me/presence" -> presence(r, uid);
            case "GET /v1/friends" -> friends(r, uid);
            case "POST /v1/friends/request" -> friendRequest(r, uid);
            case "POST /v1/me/nova/upload" -> novaUpload(r, uid);
            case "GET /v1/me/nova" -> novaGet(r, uid);
            case "POST /v1/me/redeem" -> redeem(r, uid);
            case "GET /v1/me/premium" -> json(r.ex(), 200, obj("premium", db.hasPremium(uid)));
            case "POST /v1/voice/join" -> voiceJoin(r, uid);
            case "POST /v1/voice/leave" -> voiceLeave(r, uid);
            case "GET /v1/voice/room" -> voiceRoom(r, uid);
            default -> {
                if ((mm = Pattern.compile("/v1/friends/(\\d+)(/accept|/reject)?").matcher(p)).matches()) {
                    friendAction(r, uid, Long.parseLong(mm.group(1)), mm.group(2));
                } else {
                    throw new HttpError(404, "Not found");
                }
            }
        }
    }

    // ── Discord OAuth linking ─────────────────────────────────────────────

    private void linkStart(Req r) throws Exception {
        limit(r.ip() + ":link", 10, 60_000);
        String linkId = Crypto.randomToken();
        String state = Crypto.randomToken();
        db.createLink(linkId, state);
        db.purgeLinks(24 * 3600_000L);
        json(r.ex(), 200, obj("linkId", linkId, "url", cfg.publicUrl() + "/v1/auth/discord/start?link=" + linkId));
    }

    private void authStart(Req r) throws Exception {
        Db.Link l = db.linkById(r.query().getOrDefault("link", ""));
        if (l == null || !"pending".equals(l.status()) || System.currentTimeMillis() - l.created() > LINK_TTL) {
            html(r.ex(), 400, "This sign-in link has expired", "Go back to ORPHIX Launcher and press Connect Discord again.");
            return;
        }
        r.ex().getResponseHeaders().set("Location", remote.authorizeUrl(l.state()));
        r.ex().getResponseHeaders().set("Cache-Control", "no-store");
        r.ex().sendResponseHeaders(302, -1);
    }

    private void authCallback(Req r) throws Exception {
        String state = r.query().getOrDefault("state", "");
        String code = r.query().get("code");
        Db.Link l = state.isEmpty() ? null : db.claimState(state, LINK_TTL);
        if (l == null) {
            html(r.ex(), 400, "Sign-in could not be verified", "The link is invalid, already used or expired. Try again from ORPHIX Launcher.");
            return;
        }
        if (code == null || code.isBlank()) {
            db.finishLink(l.linkId(), "cancelled");
            html(r.ex(), 400, "Discord sign-in was cancelled", "You can close this tab.");
            return;
        }
        try {
            Remote.Tokens t = remote.exchangeCode(code);
            Remote.DiscordUser du = remote.me(t);
            boolean member = remote.isMember(t);
            long uid = db.upsertDiscordUser(du.id(), du.username(), du.avatar(), crypto.encrypt(t.toJson().toString()), member);
            autoCape(uid, member);
            String session = Crypto.randomToken();
            db.createSession(Crypto.sha256(session), uid);
            db.completeLink(l.linkId(), uid, crypto.encrypt(session));
            html(r.ex(), 200, "Discord connected", "You can close this tab and return to ORPHIX Launcher.");
        } catch (IOException e) {
            db.finishLink(l.linkId(), "failed");
            html(r.ex(), 502, "Discord sign-in failed", "Discord did not respond as expected. Please try again.");
        }
    }

    private void linkPoll(Req r) throws Exception {
        limit(r.ip() + ":poll", 120, 60_000);
        Db.Link l = db.linkById(str(r.body(), "linkId"));
        if (l == null) throw new HttpError(404, "Unknown link");
        boolean expired = System.currentTimeMillis() - l.created() > LINK_TTL;
        switch (l.status()) {
            case "done" -> {
                if (l.sessionToken() == null) { json(r.ex(), 200, obj("status", "expired")); return; }
                db.finishLink(l.linkId(), "delivered");          // the token is handed out exactly once
                json(r.ex(), 200, obj("status", "done", "token", crypto.decrypt(l.sessionToken())));
            }
            case "pending", "authorizing" -> json(r.ex(), 200, obj("status", expired ? "expired" : "pending"));
            default -> json(r.ex(), 200, obj("status", "expired"));
        }
    }

    // ── account ───────────────────────────────────────────────────────────

    private void me(Req r, long uid) throws Exception {
        Db.User u = db.user(uid);
        JsonObject d = obj("id", u.discordId(), "username", u.username(), "avatarUrl", avatarUrl(u));
        JsonArray capes = new JsonArray();
        for (var e : CAPES.entrySet())
            capes.add(obj("id", e.getKey(), "name", e.getValue(), "owned", db.ownsCape(uid, e.getKey()),
                "textureUrl", "/v1/capes/texture/" + e.getKey() + ".png"));
        JsonObject o = obj("discord", d, "member", u.member(), "inviteUrl", cfg.discordInviteUrl(),
            "capes", capes, "equipped", u.equipped());
        o.add("minecraft", u.mcUuid() == null ? JsonNull.INSTANCE : obj("uuid", u.mcUuid(), "name", u.mcName(), "verified", true));
        json(r.ex(), 200, o);
    }

    /** Re-checks ORPHIX Discord membership live (refreshing the Discord token when needed). */
    private boolean refreshMember(long uid) throws Exception {
        Db.User u = db.user(uid);
        if (u.discordTokens() == null) throw new HttpError(409, "Connect Discord again.");
        Remote.Tokens t = Remote.Tokens.fromJson(crypto.decrypt(u.discordTokens()));
        String newEnc = null;
        if (System.currentTimeMillis() > t.expiresAt() - 60_000) {
            try {
                t = remote.refresh(t);
                newEnc = crypto.encrypt(t.toJson().toString());
            } catch (IOException e) {
                throw new HttpError(409, "Your Discord authorization expired. Connect Discord again.");
            }
        }
        boolean member;
        try { member = remote.isMember(t); }
        catch (IOException e) { throw new HttpError(502, "Discord is not responding. Try again later."); }
        db.setMember(uid, member, newEnc);
        autoCape(uid, member);
        return member;
    }

    /**
     * Joining the ORPHIX Discord server unlocks the ORPHIX cape automatically: it is granted and,
     * if the player wears no cape yet, equipped. A cape the player took off stays off.
     */
    private void autoCape(long uid, boolean member) throws Exception {
        if (!member || db.ownsCape(uid, AUTO_CAPE)) return;
        db.grantCape(uid, AUTO_CAPE);
        if (db.user(uid).equipped() == null) db.setEquipped(uid, AUTO_CAPE);
    }

    private void claim(Req r, long uid) throws Exception {
        limit("claim:" + uid, 10, 60_000);
        String cape = str(r.body(), "cape");
        if (!CAPES.containsKey(cape)) throw new HttpError(400, "Unknown cape");
        if (!refreshMember(uid)) throw new HttpError(403, "Join the ORPHIX Discord server to claim this cape.");
        db.grantCape(uid, cape);
        json(r.ex(), 200, obj("ok", true, "cape", cape));
    }

    private void equip(Req r, long uid) throws Exception {
        JsonElement c = r.body().get("cape");
        String cape = c == null || c.isJsonNull() ? null : c.getAsString();
        if (cape != null && !db.ownsCape(uid, cape)) throw new HttpError(403, "You don't own this cape.");
        db.setEquipped(uid, cape);
        json(r.ex(), 200, obj("ok", true, "equipped", cape));
    }

    private void challenge(Req r, long uid) throws Exception {
        limit("mc:" + uid, 10, 60_000);
        String serverId = Crypto.randomToken().substring(0, 40).replace('-', 'a').replace('_', 'b');
        db.createChallenge(serverId, uid);
        json(r.ex(), 200, obj("serverId", serverId));
    }

    private void verify(Req r, long uid) throws Exception {
        String username = str(r.body(), "username");
        String serverId = str(r.body(), "serverId");
        if (username == null || !username.matches("[A-Za-z0-9_]{1,16}") || serverId == null)
            throw new HttpError(400, "Invalid request");
        if (!db.consumeChallenge(serverId, uid, CHALLENGE_TTL)) throw new HttpError(400, "Challenge expired. Try again.");
        String uuid;
        try { uuid = remote.hasJoined(username, serverId); }
        catch (IOException e) { throw new HttpError(502, "Mojang is not responding. Try again later."); }
        if (uuid == null) throw new HttpError(403, "Mojang could not confirm this Minecraft account.");
        db.linkMinecraft(uid, uuid.toLowerCase(), username);
        json(r.ex(), 200, obj("ok", true, "uuid", uuid));
    }

    private void presence(Req r, long uid) throws Exception {
        limit("presence:" + uid, 30, 60_000);
        JsonElement v = r.body().get("visible");
        String activity = str(r.body(), "activity");
        if (activity != null && activity.length() > 64) activity = activity.substring(0, 64);
        db.presence(uid, v == null || v.getAsBoolean(), activity);
        json(r.ex(), 200, obj("ok", true));
    }

    // ── public cape lookup (used by ORPHIX Client in game) ────────────────

    private void publicCape(Req r, String uuid) throws Exception {
        limit(r.ip() + ":cape", 600, 60_000);
        String id = uuid.replace("-", "").toLowerCase();
        if (!UUID_RE.matcher(id).matches()) throw new HttpError(400, "Invalid UUID");
        Db.User u = db.userByMcUuid(id);
        String cape = u == null ? null : u.equipped();
        if (cape != null && !db.ownsCape(u.id(), cape)) cape = null;
        r.ex().getResponseHeaders().set("Cache-Control", "public, max-age=300");
        json(r.ex(), 200, obj("cape", cape, "url", cape == null ? null : "/v1/capes/texture/" + cape + ".png",
            "orphix", u != null));   // verified ORPHIX user: shows the ORPHIX badge in game
    }

    private void capeTexture(Req r, String id) throws Exception {
        if (!CAPES.containsKey(id)) throw new HttpError(404, "Not found");
        try (InputStream in = Api.class.getResourceAsStream("/capes/" + id + ".png")) {
            if (in == null) throw new HttpError(404, "Not found");
            byte[] png = in.readAllBytes();
            r.ex().getResponseHeaders().set("Content-Type", "image/png");
            r.ex().getResponseHeaders().set("Cache-Control", "public, max-age=86400");
            r.ex().sendResponseHeaders(200, png.length);
            try (OutputStream os = r.ex().getResponseBody()) { os.write(png); }
        }
    }

    // ── friends ───────────────────────────────────────────────────────────

    private void friends(Req r, long uid) throws Exception {
        JsonArray friends = new JsonArray(), incoming = new JsonArray(), outgoing = new JsonArray();
        long now = System.currentTimeMillis();
        for (Db.FriendRow f : db.friendsOf(uid)) {
            Db.User o = f.other();
            boolean accepted = "accepted".equals(f.status());
            boolean online = accepted && o.showOnline() && now - o.lastSeen() < ONLINE_WINDOW;
            JsonObject j = obj("id", String.valueOf(o.id()), "username", o.username(), "avatarUrl", avatarUrl(o),
                "discordId", o.discordId(), "online", online, "activity", online ? o.activity() : null,
                "status", accepted ? "friend" : f.incoming() ? "incoming" : "outgoing");
            (accepted ? friends : f.incoming() ? incoming : outgoing).add(j);
        }
        json(r.ex(), 200, obj("friends", friends, "incoming", incoming, "outgoing", outgoing));
    }

    private void friendRequest(Req r, long uid) throws Exception {
        limit("friend:" + uid, 20, 60_000);
        String name = str(r.body(), "username");
        if (name == null || !NAME.matcher(name).matches()) throw new HttpError(400, "Enter a valid Discord username.");
        Db.User other = db.userByName(name);
        if (other == null) throw new HttpError(404, "No ORPHIX player with that Discord username. They need to connect Discord in ORPHIX first.");
        if (other.id() == uid) throw new HttpError(400, "You can't add yourself.");
        String st = db.friendStatus(uid, other.id());
        if ("accepted".equals(st)) throw new HttpError(409, "You are already friends.");
        if ("pending".equals(st)) {
            if (db.friendRequester(uid, other.id()) == other.id()) {    // they asked first -> accept
                db.acceptFriend(uid, other.id());
                json(r.ex(), 200, obj("ok", true, "status", "friend"));
                return;
            }
            throw new HttpError(409, "Request already sent.");
        }
        db.requestFriend(uid, other.id());
        json(r.ex(), 200, obj("ok", true, "status", "outgoing"));
    }

    private void friendAction(Req r, long uid, long other, String action) throws Exception {
        String st = db.friendStatus(uid, other);
        if (st == null) throw new HttpError(404, "No such friend or request.");
        if (r.method().equals("POST") && "/accept".equals(action)) {
            if (!"pending".equals(st) || db.friendRequester(uid, other) == uid) throw new HttpError(409, "Nothing to accept.");
            db.acceptFriend(uid, other);
        } else if (r.method().equals("POST") && "/reject".equals(action)) {
            if (!"pending".equals(st)) throw new HttpError(409, "Nothing to reject.");
            db.deleteFriend(uid, other);
        } else if (r.method().equals("DELETE") && action == null) {
            db.deleteFriend(uid, other);
        } else {
            throw new HttpError(404, "Not found");
        }
        json(r.ex(), 200, obj("ok", true));
    }

    // ── nova skins ────────────────────────────────────────────────────────

    private void novaUpload(Req r, long uid) throws Exception {
        limit("nova:" + uid, 10, 60_000);
        int slot = 0;
        JsonElement s = r.body().get("slot");
        if (s != null && !s.isJsonNull()) slot = s.getAsInt();
        if (slot < 0 || slot > 4) throw new HttpError(400, "Slot must be 0-4");
        boolean premium = slot > 0;
        if (premium && !db.hasPremium(uid)) throw new HttpError(403, "Premium required for extra skin slots. Redeem a code first.");
        String b64 = str(r.body(), "skin");
        if (b64 == null || b64.isBlank()) throw new HttpError(400, "Missing skin data");
        byte[] data = java.util.Base64.getDecoder().decode(b64);
        if (data.length > 128 * 128 * 4 + 1024) throw new HttpError(400, "Skin file too large. Max 128x128 PNG.");
        db.saveNovaSkin(uid, slot, data, premium);
        json(r.ex(), 200, obj("ok", true, "slot", slot));
    }

    private void novaGet(Req r, long uid) throws Exception {
        byte[] data = db.getNovaSkin(uid, 0);
        boolean premium = db.hasPremium(uid);
        json(r.ex(), 200, obj("hasSkin", data != null, "premium", premium,
            "skin", data != null ? java.util.Base64.getEncoder().encodeToString(data) : null));
    }

    private void novaSkinPublic(Req r, String uuid, int slot) throws Exception {
        limit(r.ip() + ":nova", 300, 60_000);
        String id = uuid.replace("-", "").toLowerCase();
        if (!UUID_RE.matcher(id).matches()) throw new HttpError(400, "Invalid UUID");
        byte[] data = db.getNovaSkinByMcUuid(id, slot);
        if (data == null) { json(r.ex(), 200, obj("hasSkin", false)); return; }
        r.ex().getResponseHeaders().set("Cache-Control", "public, max-age=120");
        json(r.ex(), 200, obj("hasSkin", true, "skin", java.util.Base64.getEncoder().encodeToString(data)));
    }

    // ── redeem codes ─────────────────────────────────────────────────────

    private void redeem(Req r, long uid) throws Exception {
        limit("redeem:" + uid, 5, 60_000);
        String code = str(r.body(), "code");
        if (code == null || code.isBlank()) throw new HttpError(400, "Enter a redeem code.");
        String result = db.redeemCode(code.trim().toUpperCase(), uid);
        if (result == null) throw new HttpError(404, "Invalid redeem code.");
        if ("already_used".equals(result)) throw new HttpError(409, "This code has already been used.");
        json(r.ex(), 200, obj("ok", true, "type", result, "message",
            "premium".equals(result) ? "ORPHIX Premium unlocked! Nova Skins are now available."
                                     : "Code redeemed: " + result));
    }

    // ── admin ────────────────────────────────────────────────────────────

    private long authAdmin(Req r) throws HttpError { authAdminUser(r); return 0; }

    private String authAdminUser(Req r) throws HttpError {
        String auth = r.ex().getRequestHeaders().getFirst("Authorization");
        if (auth == null || !auth.startsWith("Basic "))
            throw new HttpError(401, "Admin login required");
        try {
            String decoded = new String(java.util.Base64.getDecoder().decode(auth.substring(6)), StandardCharsets.UTF_8);
            String[] parts = decoded.split(":", 2);
            if (parts.length != 2) throw new HttpError(401, "Invalid credentials");
            String hash = db.adminPasswordHash(parts[0]);
            if (hash == null) throw new HttpError(401, "Invalid credentials");
            if (!Crypto.sha256(parts[1]).equals(hash)) throw new HttpError(401, "Invalid credentials");
            return parts[0];
        } catch (HttpError e) { throw e; }
        catch (Exception e) { throw new HttpError(401, "Invalid credentials"); }
    }

    private void adminStatus(Req r) throws Exception {
        json(r.ex(), 200, obj(
            "status", "ok",
            "users", db.userCount(),
            "sessions", db.activeSessionCount(),
            "codes", db.redeemCodeTotal(),
            "codesUsed", db.redeemCodeUsed(),
            "codesUnused", db.redeemCodeCount(),
            "version", "2.0.4",
            "api", "healthy"));
    }

    private void adminRedeemList(Req r) throws Exception {
        JsonArray arr = new JsonArray();
        for (Db.RedeemCodeRow rc : db.allRedeemCodes()) {
            JsonObject o = obj("code", rc.code(), "type", rc.type(), "createdBy", rc.createdBy(),
                "created", rc.created());
            o.addProperty("used", rc.redeemedBy() != null);
            if (rc.redeemedBy() != null) {
                o.addProperty("redeemedBy", rc.redeemedByName() != null ? rc.redeemedByName() : String.valueOf(rc.redeemedBy()));
                o.addProperty("redeemedAt", rc.redeemedAt());
            }
            arr.add(o);
        }
        json(r.ex(), 200, obj("codes", arr));
    }

    private void adminUsers(Req r) throws Exception {
        JsonArray arr = new JsonArray();
        for (Db.UserRow u : db.allUsers()) {
            arr.add(obj("id", u.id(), "discordId", u.discordId(), "username", u.username(),
                "avatar", u.avatar() == null ? null : "https://cdn.discordapp.com/avatars/" + u.discordId() + "/" + u.avatar() + ".png?size=64",
                "member", u.member(), "mcUuid", u.mcUuid(), "mcName", u.mcName(),
                "premium", u.premium(), "lastSeen", u.lastSeen(), "equipped", u.equipped()));
        }
        json(r.ex(), 200, obj("users", arr));
    }

    private void adminUpdateProfile(Req r, String currentAdmin) throws Exception {
        String newUsername = str(r.body(), "username");
        String newPassword = str(r.body(), "password");
        if (newUsername != null && !newUsername.isBlank() && !newUsername.equals(currentAdmin)) {
            db.updateAdminUsername(currentAdmin, newUsername.trim());
            currentAdmin = newUsername.trim();
        }
        if (newPassword != null && !newPassword.isBlank()) {
            if (newPassword.length() < 6) throw new HttpError(400, "Password must be at least 6 characters.");
            db.updateAdminPassword(currentAdmin, Crypto.sha256(newPassword));
        }
        json(r.ex(), 200, obj("ok", true, "message", "Profile updated."));
    }

    private void adminCreateCode(Req r) throws Exception {
        String type = str(r.body(), "type");
        if (type == null) type = "premium";
        int count = 1;
        JsonElement c = r.body().get("count");
        if (c != null && !c.isJsonNull()) count = Math.min(c.getAsInt(), 50);
        com.google.gson.JsonArray codes = new com.google.gson.JsonArray();
        for (int i = 0; i < count; i++) {
            String code = Crypto.randomToken().substring(0, 16).toUpperCase();
            db.createRedeemCode(code, type, "admin");
            codes.add(code);
        }
        json(r.ex(), 200, obj("ok", true, "codes", codes));
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private long auth(Req r) throws Exception {
        String token = bearer(r);
        Long uid = token == null ? null : db.sessionUser(Crypto.sha256(token));
        if (uid == null) throw new HttpError(401, "Not signed in");
        return uid;
    }

    private static String bearer(Req r) {
        String h = r.ex().getRequestHeaders().getFirst("Authorization");
        return h != null && h.startsWith("Bearer ") ? h.substring(7).trim() : null;
    }

    private void limit(String key, int max, long windowMs) throws HttpError {
        long now = System.currentTimeMillis();
        long[] b = buckets.compute(key, (k, v) -> v == null || now - v[0] > windowMs ? new long[]{now, 0} : v);
        synchronized (b) {
            if (++b[1] > max) throw new HttpError(429, "Too many requests. Slow down.");
        }
    }

    private static String avatarUrl(Db.User u) {
        return u.avatar() == null ? null : "https://cdn.discordapp.com/avatars/" + u.discordId() + "/" + u.avatar() + ".png?size=64";
    }

    private static JsonObject body(HttpExchange ex) throws IOException, HttpError {
        try (InputStream in = ex.getRequestBody()) {
            byte[] b = in.readNBytes(MAX_BODY + 1);
            if (b.length > MAX_BODY) throw new HttpError(413, "Request too large");
            if (b.length == 0) return new JsonObject();
            JsonElement e = JsonParser.parseString(new String(b, StandardCharsets.UTF_8));
            if (!e.isJsonObject()) throw new HttpError(400, "Expected a JSON object");
            return e.getAsJsonObject();
        } catch (com.google.gson.JsonParseException e) {
            throw new HttpError(400, "Invalid JSON");
        }
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String kv : raw.split("&")) {
            int i = kv.indexOf('=');
            if (i <= 0) continue;
            m.put(URLDecoder.decode(kv.substring(0, i), StandardCharsets.UTF_8),
                  URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : null;
    }

    static JsonObject obj(Object... kv) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            String k = (String) kv[i];
            Object v = kv[i + 1];
            if (v == null) o.add(k, JsonNull.INSTANCE);
            else if (v instanceof JsonElement je) o.add(k, je);
            else if (v instanceof Boolean b) o.addProperty(k, b);
            else if (v instanceof Number n) o.addProperty(k, n);
            else o.addProperty(k, v.toString());
        }
        return o;
    }

    private static void json(HttpExchange ex, int status, JsonObject o) throws IOException {
        byte[] b = o.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    private static void error(HttpExchange ex, int status, String msg) {
        try { json(ex, status, obj("error", msg)); } catch (IOException ignored) {}
    }

    /** Minimal page for the browser after Discord sign-in. Text is static (no user input reflected). */
    private static void html(HttpExchange ex, int status, String title, String text) throws IOException {
        String page = "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>ORPHIX</title>"
            + "<style>body{margin:0;height:100vh;display:flex;align-items:center;justify-content:center;"
            + "background:#111114;color:#e8e8ec;font-family:system-ui,sans-serif}"
            + "div{text-align:center}h1{color:#f97316;font-size:24px}p{color:#8b8b9a}</style></head>"
            + "<body><div><h1>" + title + "</h1><p>" + text + "</p></div></body></html>";
        byte[] b = page.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.getResponseHeaders().set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    // ── Voice Chat ────────────────────────────────────────────────────────

    private void voiceJoin(Req r, long uid) throws Exception {
        limit(r.ip() + ":voice", 20, 60_000);
        short roomId = r.body().has("roomId") ? r.body().get("roomId").getAsShort() : 0;
        String uuid = r.body().has("uuid") ? r.body().get("uuid").getAsString() : "";
        if (uuid.isEmpty()) throw new HttpError(400, "Missing uuid");
        String token = Crypto.randomToken();
        int hash = voice.join(uid, uuid, token, roomId);
        JsonObject res = obj("ok", true);
        res.addProperty("token", token);
        res.addProperty("udpPort", cfg.port() + 1);
        res.addProperty("roomId", (int) roomId);
        json(r.ex(), 200, res);
    }

    private void voiceLeave(Req r, long uid) throws Exception {
        short roomId = r.body().has("roomId") ? r.body().get("roomId").getAsShort() : 0;
        voice.leave(uid, roomId);
        json(r.ex(), 200, obj("ok", true));
    }

    private void voiceRoom(Req r, long uid) throws Exception {
        short roomId = Short.parseShort(r.query().getOrDefault("roomId", "0"));
        var members = voice.roomMembers(roomId);
        JsonArray arr = new JsonArray();
        for (var p : members) {
            JsonObject m = new JsonObject();
            m.addProperty("uuid", p.uuid());
            m.addProperty("connected", p.address() != null);
            arr.add(m);
        }
        JsonObject res = obj("ok", true);
        res.add("members", arr);
        json(r.ex(), 200, res);
    }

    // test hook
    List<String> capeIds() { return List.copyOf(CAPES.keySet()); }
}
