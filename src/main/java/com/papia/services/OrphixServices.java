package com.papia.services;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.papia.manager.ElyByOAuth;
import com.papia.manager.ProfileManager;
import com.papia.model.SavedAccount;
import com.papia.model.Settings;
import com.papia.util.LauncherConfig;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Client for the ORPHIX backend: Discord linking, cape entitlement and friends.
 * Secrets (Discord / Ely.by client secrets) live only on the backend; the launcher
 * stores opaque ORPHIX session tokens and never displays them.
 *
 * <p>Friends, chat and presence have a provider-neutral identity. When the active
 * account is Ely.by, the launcher exchanges its Ely.by access token for an ORPHIX
 * session ({@code POST /v1/auth/ely/session}, verified by the backend against
 * Ely.by) and friends work with NO Discord connection. Discord linking remains
 * only for capes/guild membership, and as a fallback friends identity when the
 * active account is not Ely.by.
 */
public class OrphixServices {

    public record Me(String discordId, String discordName, String avatarUrl, boolean member,
                     String inviteUrl, List<Cape> capes, String equipped,
                     String minecraftName, boolean minecraftVerified) {}

    public record Cape(String id, String name, boolean owned, String textureUrl) {}

    public record Friend(String id, String name, String avatarUrl, boolean online,
                         String status, String activity, String provider) {}

    public record Friends(List<Friend> friends, List<Friend> incoming, List<Friend> outgoing) {}

    /** One message in a conversation. {@code mine} is true when this launcher's user sent it. */
    public record Message(String id, String fromId, String text, long at, boolean mine) {}

    public record LinkStart(String linkId, String url) {}

    public static final class ServiceException extends IOException {
        public final int status;
        ServiceException(int status, String msg) { super(msg); this.status = status; }
    }

    private final Settings settings;
    private final ProfileManager pm;
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    public OrphixServices(Settings settings, ProfileManager pm) {
        this.settings = settings;
        this.pm = pm;
        startPresenceHeartbeat();
    }

    /**
     * Real online status needs a heartbeat: the backend shows a friend online
     * only while presence pings keep arriving (2-minute window). Ping every
     * 45s while the launcher is open, for whichever friends identity is
     * available (Ely.by active account, else Discord link). Failures are
     * silent: being offline to friends is the honest state when it fails.
     */
    private void startPresenceHeartbeat() {
        Thread t = new Thread(() -> {
            try { Thread.sleep(3_000); } catch (InterruptedException e) { return; }
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    if (configured() && (activeElyAccount() != null || linked()))
                        presence(null);
                } catch (Exception ignored) { }
                try { Thread.sleep(45_000); } catch (InterruptedException e) { return; }
            }
        }, "orphix-presence");
        t.setDaemon(true);
        t.start();
    }

    /** The account the launcher is currently playing as, or null. */
    public SavedAccount activeAccount() {
        String id = settings.getActiveAccountId();
        for (SavedAccount a : settings.getAccounts())
            if (a != null && id.equals(a.id)) return a;
        return null;
    }

    /** The active account when it is an Ely.by account, else null. */
    public SavedAccount activeElyAccount() {
        SavedAccount a = activeAccount();
        return a != null && a.isElyBy() ? a : null;
    }

    /**
     * True when friends/chat can work: an Ely.by active account (no Discord
     * needed) or a Discord link. This, not {@link #linked()}, gates Friends.
     */
    public boolean friendsReady() {
        if (!configured()) return false;
        SavedAccount ely = activeElyAccount();
        if (ely != null)
            return (ely.accessToken != null && !ely.accessToken.isBlank())
                || (ely.refreshToken != null && !ely.refreshToken.isBlank());
        return linked();
    }

    /** The backend base URL, or "" when online features are not set up. */
    public String baseUrl() {
        String u = System.getProperty("orphix.api");
        if (u == null || u.isBlank()) u = settings.getServicesUrl();
        if (u == null || u.isBlank()) u = LauncherConfig.SERVICES_URL;
        return u == null ? "" : u.replaceAll("/+$", "");
    }

    public boolean configured() { return !baseUrl().isBlank(); }

    public boolean linked() { return configured() && !settings.getOrphixSession().isBlank(); }

    public boolean isReachable() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl() + "/v1/health"))
                .timeout(Duration.ofSeconds(5))
                .GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() / 100 == 2;
        } catch (Exception e) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl()))
                    .timeout(Duration.ofSeconds(5))
                    .GET().build();
                HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
                return res.statusCode() / 100 != 5;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    // ── Discord linking ───────────────────────────────────────────────────

    public LinkStart startLink() throws IOException {
        JsonObject o = call("POST", "/v1/link/start", new JsonObject(), false).getAsJsonObject();
        return new LinkStart(o.get("linkId").getAsString(), o.get("url").getAsString());
    }

    /** Returns true once the browser sign-in finished (the session is then stored). */
    public boolean pollLink(String linkId) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("linkId", linkId);
        JsonObject o = call("POST", "/v1/link/poll", body, false).getAsJsonObject();
        String status = o.get("status").getAsString();
        if ("expired".equals(status)) throw new ServiceException(410, "The sign-in link expired. Try again.");
        if (!"done".equals(status)) return false;
        settings.setOrphixSession(o.get("token").getAsString());
        save();
        return true;
    }

    public void logout() {
        try { if (linked()) call("POST", "/v1/logout", new JsonObject(), true); } catch (Exception ignored) {}
        settings.setOrphixSession("");
        settings.setElyOrphixSession("");
        settings.setElyOrphixAccountId("");
        save();
    }

    // ── profile / capes ───────────────────────────────────────────────────

    public Me me() throws IOException {
        JsonObject o = call("GET", "/v1/me", null, true).getAsJsonObject();
        JsonObject d = o.has("discord") && o.get("discord").isJsonObject()
            ? o.getAsJsonObject("discord") : null;
        List<Cape> capes = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("capes")) {
            JsonObject c = e.getAsJsonObject();
            capes.add(new Cape(c.get("id").getAsString(), c.get("name").getAsString(),
                c.get("owned").getAsBoolean(), absolute(str(c, "textureUrl"))));
        }
        JsonObject mc = o.has("minecraft") && o.get("minecraft").isJsonObject() ? o.getAsJsonObject("minecraft") : null;
        cachedDiscordId = str(d, "id");
        if (o.has("user") && o.get("user").isJsonObject())
            cachedMyId = str(o.getAsJsonObject("user"), "id");
        return new Me(str(d, "id"), str(d, "username"), str(d, "avatarUrl"),
            o.has("member") && o.get("member").getAsBoolean(),
            str(o, "inviteUrl"), capes, str(o, "equipped"),
            mc == null ? null : str(mc, "name"), mc != null && mc.get("verified").getAsBoolean());
    }

    public boolean refreshMembership() throws IOException {
        return call("POST", "/v1/me/member/refresh", new JsonObject(), true)
            .getAsJsonObject().get("member").getAsBoolean();
    }

    public void claimCape(String capeId) throws IOException {
        JsonObject b = new JsonObject();
        b.addProperty("cape", capeId);
        call("POST", "/v1/me/capes/claim", b, true);
    }

    /** capeId null = no cape. */
    public void equipCape(String capeId) throws IOException {
        JsonObject b = new JsonObject();
        if (capeId == null) b.add("cape", com.google.gson.JsonNull.INSTANCE); else b.addProperty("cape", capeId);
        call("POST", "/v1/me/capes/equip", b, true);
    }

    /**
     * Proves ownership of a Microsoft Minecraft account with the standard Mojang
     * join / hasJoined handshake: the Minecraft access token is only sent to Mojang.
     */
    public void verifyMinecraft(SavedAccount acct) throws IOException {
        if (acct == null || !acct.isMicrosoft() || !acct.isSessionValid())
            throw new ServiceException(400, "Sign in with a Microsoft account to show your cape to other players.");
        String serverId = call("POST", "/v1/me/minecraft/challenge", new JsonObject(), true)
            .getAsJsonObject().get("serverId").getAsString();

        JsonObject join = new JsonObject();
        join.addProperty("accessToken", acct.accessToken);
        join.addProperty("selectedProfile", acct.uuid.replace("-", ""));
        join.addProperty("serverId", serverId);
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder()
                    .uri(URI.create("https://sessionserver.mojang.com/session/minecraft/join"))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(join.toString())).build(),
                HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 204 && r.statusCode() != 200)
                throw new ServiceException(r.statusCode(), "Mojang rejected the session. Sign in again.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }

        JsonObject b = new JsonObject();
        b.addProperty("username", acct.username);
        b.addProperty("serverId", serverId);
        call("POST", "/v1/me/minecraft/verify", b, true);
    }

    // ── friends ───────────────────────────────────────────────────────────

    /**
     * Tells the backend which Minecraft profile this account plays as, so the in-game mod can
     * look a cape up by the id the game actually uses. Without it a claimed cape is owned on
     * the account but invisible to everyone in the world, including its owner.
     */
    public void setMinecraftIdentity(String uuid, String name) throws IOException {
        if (uuid == null || uuid.isBlank()) return;
        JsonObject b = new JsonObject();
        b.addProperty("uuid", uuid);
        if (name != null && !name.isBlank()) b.addProperty("name", name);
        call("POST", "/v1/me/minecraft", b, true);
    }

    public Friends friends() throws IOException {
        JsonObject o = callFriends("GET", "/v1/friends", null).getAsJsonObject();
        if (o.has("me") && o.get("me").isJsonObject())
            cachedMyId = str(o.getAsJsonObject("me"), "id");
        return new Friends(friendList(o.getAsJsonArray("friends")),
            friendList(o.getAsJsonArray("incoming")), friendList(o.getAsJsonArray("outgoing")));
    }

    /**
     * The conversation with one friend.
     *
     * @param since only messages newer than this timestamp, or 0 for the whole conversation
     */
    public List<Message> messages(String friendId, long since) throws IOException {
        String path = "/v1/messages?with=" + java.net.URLEncoder.encode(friendId,
            java.nio.charset.StandardCharsets.UTF_8) + (since > 0 ? "&since=" + since : "");
        JsonObject o = callFriends("GET", path, null).getAsJsonObject();
        List<Message> out = new ArrayList<>();
        if (!o.has("messages") || !o.get("messages").isJsonArray()) return out;
        String meId = cachedMyId != null ? cachedMyId : cachedDiscordId;
        for (JsonElement e : o.getAsJsonArray("messages")) {
            JsonObject m = e.getAsJsonObject();
            String from = str(m, "fromId") != null ? str(m, "fromId") : str(m, "from");
            out.add(new Message(str(m, "id"), from, str(m, "text"),
                m.has("at") ? m.get("at").getAsLong() : 0L,
                meId != null && meId.equals(from)));
        }
        return out;
    }

    /** A message from any friend, for new-message notifications. */
    public record Incoming(String fromId, String fromName, String text, long at) {}

    /** All friends' messages newer than {@code since} (0 = recent history). */
    public List<Incoming> messagesSince(long since) throws IOException {
        JsonObject o = callFriends("GET", "/v1/messages/since?since=" + since, null)
            .getAsJsonObject();
        List<Incoming> out = new ArrayList<>();
        if (!o.has("messages") || !o.get("messages").isJsonArray()) return out;
        for (JsonElement e : o.getAsJsonArray("messages")) {
            JsonObject m = e.getAsJsonObject();
            out.add(new Incoming(str(m, "from"), str(m, "fromName"), str(m, "text"),
                m.has("at") ? m.get("at").getAsLong() : 0L));
        }
        return out;
    }

    public Message sendMessage(String friendId, String text) throws IOException {
        JsonObject b = new JsonObject();
        b.addProperty("to", friendId);
        b.addProperty("text", text);
        JsonObject o = callFriends("POST", "/v1/messages", b).getAsJsonObject();
        JsonObject m = o.getAsJsonObject("message");
        return new Message(str(m, "id"), str(m, "from"), str(m, "text"),
            m.has("at") ? m.get("at").getAsLong() : System.currentTimeMillis(), true);
    }

    /** The signed-in user's own Discord id, so a message can be shown as theirs. */
    private volatile String cachedDiscordId;

    /** Own ORPHIX friends id (ely:<uuid> or Discord id), for "mine" bubbles. */
    private volatile String cachedMyId;

    /**
     * Sends a friend request by Ely.by username (or Discord username: the
     * backend checks the Ely.by index first, then Discord, so both kinds of
     * ORPHIX player can be added from either identity).
     */
    public void requestFriend(String username) throws IOException {
        JsonObject b = new JsonObject();
        b.addProperty("username", username);
        callFriends("POST", "/v1/friends/request", b);
    }

    public void acceptFriend(String id) throws IOException { callFriends("POST", "/v1/friends/" + seg(id) + "/accept", new JsonObject()); }
    public void rejectFriend(String id) throws IOException { callFriends("POST", "/v1/friends/" + seg(id) + "/reject", new JsonObject()); }
    public void removeFriend(String id) throws IOException { callFriends("DELETE", "/v1/friends/" + seg(id), null); }

    /** Path-segment encoding for ids like ely:<hex>. */
    private static String seg(String id) {
        return java.net.URLEncoder.encode(id, java.nio.charset.StandardCharsets.UTF_8)
            .replace("+", "%20");
    }

    // ── nova skins + redeem ─────────────────────────────────────────────

    public record NovaSkinInfo(boolean hasSkin, boolean premium, String skin) {}
    public record RedeemResult(String type, String message) {}

    public NovaSkinInfo getNovaSkin() throws IOException {
        JsonObject o = call("GET", "/v1/me/nova", null, true).getAsJsonObject();
        return new NovaSkinInfo(
            o.has("hasSkin") && o.get("hasSkin").getAsBoolean(),
            o.has("premium") && o.get("premium").getAsBoolean(),
            o.has("skin") && !o.get("skin").isJsonNull() ? o.get("skin").getAsString() : null);
    }

    public void uploadNovaSkin(byte[] pngData, int slot) throws IOException {
        JsonObject b = new JsonObject();
        b.addProperty("skin", java.util.Base64.getEncoder().encodeToString(pngData));
        b.addProperty("slot", slot);
        call("POST", "/v1/me/nova/upload", b, true);
    }

    public boolean isPremium() throws IOException {
        return call("GET", "/v1/me/premium", null, true)
            .getAsJsonObject().get("premium").getAsBoolean();
    }

    public RedeemResult redeemCode(String code) throws IOException {
        JsonObject b = new JsonObject();
        b.addProperty("code", code);
        JsonObject o = call("POST", "/v1/me/redeem", b, true).getAsJsonObject();
        return new RedeemResult(str(o, "type"), str(o, "message"));
    }

    /** Heartbeat so friends see you online; respects the privacy setting. */
    public void presence(String activity) throws IOException {
        JsonObject b = new JsonObject();
        b.addProperty("visible", settings.isShowOnlineStatus());
        if (activity != null) b.addProperty("activity", activity);
        callFriends("POST", "/v1/me/presence", b);
    }

    private List<Friend> friendList(JsonArray a) {
        List<Friend> l = new ArrayList<>();
        if (a == null) return l;
        for (JsonElement e : a) {
            JsonObject f = e.getAsJsonObject();
            l.add(new Friend(str(f, "id"), str(f, "username"), str(f, "avatarUrl"),
                f.has("online") && f.get("online").getAsBoolean(), str(f, "status"),
                str(f, "activity"), str(f, "provider")));
        }
        return l;
    }

    // ── transport ─────────────────────────────────────────────────────────

    /**
     * The ORPHIX session token the in-game mod should use for friends/chat,
     * written into the shared cosmetics.json at launch. Ely.by accounts get
     * their Ely.by-derived session; Discord-linked launchers their Discord one.
     */
    public String friendsTokenForGame() throws IOException {
        return ensureFriendsSession();
    }

    /**
     * Resolves the bearer token for friends/chat/presence. Ely.by active
     * account first (exchanging/refreshing as needed, no Discord involved),
     * Discord link as fallback.
     */
    public synchronized String ensureFriendsSession() throws IOException {
        if (!configured())
            throw new ServiceException(0, "ORPHIX online services are not set up for this launcher.");
        SavedAccount ely = activeElyAccount();
        if (ely == null) {
            if (linked()) return settings.getOrphixSession();
            throw new ServiceException(401,
                "Sign in with Ely.by (or connect Discord) to use friends and chat.");
        }
        if (!settings.getElyOrphixSession().isBlank()
                && ely.id.equals(settings.getElyOrphixAccountId()))
            return settings.getElyOrphixSession();

        // Refresh first when the Ely.by access token has expired, so the
        // exchange below presents a token Ely.by will still accept.
        if (!ely.isSessionValid() && ely.refreshToken != null && !ely.refreshToken.isBlank()) {
            try {
                ElyByOAuth.refresh(baseUrl(), ely);
                save();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted", e);
            }
        }
        if (ely.accessToken == null || ely.accessToken.isBlank())
            throw new ServiceException(401, "Sign in to Ely.by again to use friends and chat.");

        JsonObject body = new JsonObject();
        body.addProperty("access_token", ely.accessToken);
        JsonObject o = call("POST", "/v1/auth/ely/session", body, false).getAsJsonObject();
        String token = str(o, "token");
        if (token == null || token.isBlank())
            throw new ServiceException(502, "ORPHIX services did not return a friends session.");
        settings.setElyOrphixSession(token);
        settings.setElyOrphixAccountId(ely.id);
        if (o.has("user") && o.get("user").isJsonObject())
            cachedMyId = str(o.getAsJsonObject("user"), "id");
        save();
        return token;
    }

    /** Friends/chat/presence call with the resolved identity; re-exchanges once on 401. */
    private JsonElement callFriends(String method, String path, JsonObject body) throws IOException {
        String bearer = ensureFriendsSession();
        try {
            return callBearer(method, path, body, bearer, false);
        } catch (ServiceException e) {
            if (e.status != 401) throw e;
            if (activeElyAccount() != null) {
                // Stored Ely.by session died (revoked/expired): exchange a fresh one.
                settings.setElyOrphixSession("");
                settings.setElyOrphixAccountId("");
                save();
                return callBearer(method, path, body, ensureFriendsSession(), false);
            }
            settings.setOrphixSession("");
            save();
            throw new ServiceException(401, "Your Discord link expired. Connect Discord again.");
        }
    }

    private JsonElement call(String method, String path, JsonObject body, boolean auth) throws IOException {
        if (!auth) return callBearer(method, path, body, null, false);
        if (settings.getOrphixSession().isBlank())
            throw new ServiceException(401, "Connect Discord first.");
        return callBearer(method, path, body, settings.getOrphixSession(), true);
    }

    private JsonElement callBearer(String method, String path, JsonObject body,
                                   String bearer, boolean discordSession) throws IOException {
        if (!configured()) throw new ServiceException(0, "ORPHIX online services are not set up for this launcher.");
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl() + path))
            .timeout(Duration.ofSeconds(15))
            .header("Accept", "application/json")
            .header("User-Agent", "ORPHIX/" + LauncherConfig.VERSION);
        if (bearer != null && !bearer.isBlank())
            b.header("Authorization", "Bearer " + bearer);
        if (body != null) {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(body.toString()));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> r;
        try {
            r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } catch (java.net.ConnectException e) {
            throw new ServiceException(0, "Could not connect to ORPHIX services at " + baseUrl()
                + ". The server may be offline or unreachable.");
        } catch (java.net.http.HttpTimeoutException e) {
            throw new ServiceException(0, "ORPHIX services timed out (" + baseUrl()
                + "). Check your connection or try again later.");
        } catch (IOException e) {
            throw new ServiceException(0, "Could not reach ORPHIX services: " + e.getMessage()
                + ". Check your connection.");
        }
        JsonElement json;
        try { json = r.body().isBlank() ? new JsonObject() : JsonParser.parseString(r.body()); }
        catch (Exception e) { json = new JsonObject(); }
        if (r.statusCode() == 401 && discordSession) {
            settings.setOrphixSession("");
            save();
            throw new ServiceException(401, "Your Discord link expired. Connect Discord again.");
        }
        if (r.statusCode() >= 400) {
            String msg = json.isJsonObject() && json.getAsJsonObject().has("error")
                ? json.getAsJsonObject().get("error").getAsString() : null;
            if (msg == null) msg = describe(r.statusCode(), path);
            throw new ServiceException(r.statusCode(), msg);
        }
        return json;
    }

    /**
     * Turns a bare status code into something the player can act on.
     *
     * <p>404 is the one worth spelling out: it means the host answered but has no ORPHIX API on
     * it, which is what a launcher pointed at a domain serving only the website sees. "HTTP 404"
     * on its own reads like a bug in the launcher, when the fix is on the server.
     */
    private String describe(int status, String path) {
        String host = baseUrl();
        return switch (status) {
            case 404 -> "The ORPHIX backend is not running at " + host + " (no " + path
                + " there). Only the website is being served, so Ely.by/Discord linking, "
                + "capes and friends cannot work until the backend is deployed.";
            case 403 -> "ORPHIX services refused that request. Your account may not have access.";
            case 429 -> "Too many requests to ORPHIX services. Wait a moment and try again.";
            case 500, 502, 503, 504 -> "ORPHIX services are having trouble right now (HTTP "
                + status + "). Try again shortly.";
            default -> "ORPHIX services error (HTTP " + status + ")";
        };
    }

    private String absolute(String url) {
        if (url == null || url.isBlank() || url.startsWith("http")) return url;
        return baseUrl() + url;
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }

    private void save() {
        try { pm.saveSettings(settings); } catch (IOException ignored) {}
    }
}
