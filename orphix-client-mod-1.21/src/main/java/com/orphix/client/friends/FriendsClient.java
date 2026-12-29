package com.orphix.client.friends;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * ORPHIX friends/chat/presence from inside the game.
 *
 * <p>Identity comes from the shared config the launcher writes at launch
 * (config/orphix/cosmetics.json): the backend URL plus an ORPHIX session
 * token. For an Ely.by account that token is derived from the Ely.by sign-in
 * by the backend, so friends work in game with NO Discord connection; the
 * same list, requests and conversations the launcher shows appear here,
 * because both talk to the same backend account.
 *
 * <p>When the launcher has not written a token (offline account, backend not
 * set up, or an older launcher), {@link #configured()} is false and the
 * friends screen says so plainly instead of showing fake friends/online dots.
 *
 * <p>Presence is a real heartbeat (every 45s, backend window 2 minutes) and
 * new messages/requests are polled every 15s and shown in chat.
 */
public final class FriendsClient {

    public record Friend(String id, String name, boolean online, String status,
                         String activity, String provider) {}

    public record Friends(List<Friend> friends, List<Friend> incoming, List<Friend> outgoing) {}

    public record Message(String id, String from, String fromName, String text, long at, boolean mine) {}

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(8)).build();

    private static String api = "";
    private static String token = "";
    private static String username = "";
    private static String provider = "";
    private static boolean showOnline = true;
    private static volatile String myId;
    private static volatile long newestMessageAt = System.currentTimeMillis();
    private static final Set<String> seenIncoming = new HashSet<>();
    private static boolean firstRequestPoll = true;
    private static ScheduledExecutorService scheduler;

    private FriendsClient() {}

    public static void init() {
        Path f = FabricLoader.getInstance().getConfigDir().resolve("orphix").resolve("cosmetics.json");
        try {
            if (Files.exists(f)) {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                api = str(o, "api") == null ? "" : str(o, "api").replaceAll("/+$", "");
                token = str(o, "token") == null ? "" : str(o, "token");
                username = str(o, "username") == null ? "" : str(o, "username");
                provider = str(o, "provider") == null ? "" : str(o, "provider");
                if (o.has("showOnline")) showOnline = o.get("showOnline").getAsBoolean();
            }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read cosmetics.json for friends", e);
        }
        if (!configured()) {
            OrphixClient.LOG.info("ORPHIX friends not configured (no backend token from launcher)");
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "orphix-friends");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleAtFixedRate(FriendsClient::heartbeat, 2, 45, TimeUnit.SECONDS);
        scheduler.scheduleAtFixedRate(FriendsClient::pollNotifications, 8, 15, TimeUnit.SECONDS);
    }

    public static boolean configured() { return !api.isEmpty() && !token.isEmpty(); }

    public static String username() { return username; }

    public static String provider() { return provider; }

    /** Honest explanation shown when friends cannot work in this session. */
    public static String notConfiguredReason() {
        if (api.isEmpty())
            return "ORPHIX online services are not set up. Set the backend address in the launcher.";
        return "No ORPHIX friends session. Launch the game from ORPHIX Launcher signed in "
            + "with Ely.by (or with Discord connected), then friends work here too.";
    }

    // -- API (callbacks run on the Minecraft thread) --------------------------

    public static void friends(Consumer<Friends> ok, Consumer<String> err) {
        call("GET", "/v1/friends", null, o -> {
            if (o.has("me") && o.get("me").isJsonObject())
                myId = str(o.getAsJsonObject("me"), "id");
            ok.accept(new Friends(list(o, "friends"), list(o, "incoming"), list(o, "outgoing")));
        }, err);
    }

    public static void request(String name, Runnable ok, Consumer<String> err) {
        JsonObject b = new JsonObject();
        b.addProperty("username", name);
        call("POST", "/v1/friends/request", b, o -> ok.run(), err);
    }

    public static void accept(String id, Runnable ok, Consumer<String> err) {
        call("POST", "/v1/friends/" + seg(id) + "/accept", new JsonObject(), o -> ok.run(), err);
    }

    public static void reject(String id, Runnable ok, Consumer<String> err) {
        call("POST", "/v1/friends/" + seg(id) + "/reject", new JsonObject(), o -> ok.run(), err);
    }

    public static void remove(String id, Runnable ok, Consumer<String> err) {
        call("DELETE", "/v1/friends/" + seg(id), null, o -> ok.run(), err);
    }

    public static void messages(String friendId, Consumer<List<Message>> ok, Consumer<String> err) {
        call("GET", "/v1/messages?with=" + seg(friendId), null, o -> {
            List<Message> out = new ArrayList<>();
            if (o.has("messages") && o.get("messages").isJsonArray())
                for (JsonElement e : o.getAsJsonArray("messages")) {
                    JsonObject m = e.getAsJsonObject();
                    String from = str(m, "from");
                    out.add(new Message(str(m, "id"), from, str(m, "fromName"), str(m, "text"),
                        m.has("at") ? m.get("at").getAsLong() : 0L,
                        myId != null && myId.equals(from)));
                    if (m.has("at") && m.get("at").getAsLong() > newestMessageAt)
                        newestMessageAt = m.get("at").getAsLong();
                }
            ok.accept(out);
        }, err);
    }

    public static void send(String friendId, String text, Runnable ok, Consumer<String> err) {
        JsonObject b = new JsonObject();
        b.addProperty("to", friendId);
        b.addProperty("text", text);
        call("POST", "/v1/messages", b, o -> ok.run(), err);
    }

    // -- presence + notifications --------------------------------------------

    private static void heartbeat() {
        try {
            JsonObject b = new JsonObject();
            b.addProperty("visible", showOnline);
            b.addProperty("activity",
                Minecraft.getInstance().player != null ? "In game" : "In ORPHIX Client");
            sendSync("POST", "/v1/me/presence", b);
        } catch (Exception ignored) { }
    }

    private static void pollNotifications() {
        try {
            JsonObject o = sendSync("GET", "/v1/messages/since?since=" + newestMessageAt, null);
            if (o != null && o.has("messages") && o.get("messages").isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray("messages")) {
                    JsonObject m = e.getAsJsonObject();
                    long at = m.has("at") ? m.get("at").getAsLong() : 0L;
                    if (at > newestMessageAt) newestMessageAt = at;
                    String from = str(m, "fromName");
                    notifyChat("[ORPHIX] " + (from == null ? "Friend" : from) + ": " + str(m, "text"));
                }
            }
            JsonObject f = sendSync("GET", "/v1/friends", null);
            if (f != null) {
                if (f.has("me") && f.get("me").isJsonObject())
                    myId = str(f.getAsJsonObject("me"), "id");
                for (Friend r : list(f, "incoming")) {
                    if (seenIncoming.add(r.id()) && !firstRequestPoll)
                        notifyChat("[ORPHIX] " + r.name()
                            + " sent you a friend request. Press the Friends key to accept.");
                }
                firstRequestPoll = false;
            }
        } catch (Exception ignored) { }
    }

    private static void notifyChat(String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player == null) return;
            mc.player.displayClientMessage(Component.literal(text), false);
        });
    }

    // -- transport -------------------------------------------------------------

    private static void call(String method, String path, JsonObject body,
                             Consumer<JsonObject> ok, Consumer<String> err) {
        if (!configured()) { err.accept(notConfiguredReason()); return; }
        HttpRequest req = request(method, path, body);
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, ex) -> {
            Minecraft mc = Minecraft.getInstance();
            if (ex != null) {
                mc.execute(() -> err.accept("Could not reach ORPHIX services. Check your connection."));
                return;
            }
            JsonObject o = parse(res.body());
            if (res.statusCode() >= 400) {
                String msg = str(o, "error");
                mc.execute(() -> err.accept(msg == null
                    ? "ORPHIX services error (HTTP " + res.statusCode() + ")" : msg));
                return;
            }
            mc.execute(() -> ok.accept(o));
        });
    }

    private static JsonObject sendSync(String method, String path, JsonObject body) throws Exception {
        HttpResponse<String> res = HTTP.send(request(method, path, body),
            HttpResponse.BodyHandlers.ofString());
        return res.statusCode() < 400 ? parse(res.body()) : null;
    }

    private static HttpRequest request(String method, String path, JsonObject body) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(api + path))
            .timeout(Duration.ofSeconds(15))
            .header("Accept", "application/json")
            .header("Authorization", "Bearer " + token)
            .header("User-Agent", "ORPHIX-Client");
        if (body != null)
            b.header("Content-Type", "application/json")
             .method(method, HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        else
            b.method(method, HttpRequest.BodyPublishers.noBody());
        return b.build();
    }

    private static List<Friend> list(JsonObject o, String key) {
        List<Friend> out = new ArrayList<>();
        if (!o.has(key) || !o.get(key).isJsonArray()) return out;
        for (JsonElement e : o.getAsJsonArray(key)) {
            JsonObject f = e.getAsJsonObject();
            out.add(new Friend(str(f, "id"), str(f, "username"),
                f.has("online") && f.get("online").getAsBoolean(),
                str(f, "status"), str(f, "activity"), str(f, "provider")));
        }
        return out;
    }

    private static JsonObject parse(String body) {
        try {
            JsonElement e = JsonParser.parseString(body == null ? "" : body);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (Exception ex) {
            return new JsonObject();
        }
    }

    private static String seg(String id) {
        return URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }
}
