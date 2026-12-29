package com.orphix.client.voice;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Room signaling against the cloudflare-turn-worker: join, heartbeat and
 * leave. This only exchanges addresses (each player's TURN relayed address,
 * or STUN-discovered address in direct mode); audio never passes through the
 * worker.
 */
public final class VoiceSignaling {

    /** One other player in the room and where to send their audio. */
    public static final class Peer {
        public final String uuid;
        public final String name;
        public final InetSocketAddress relay; // TURN relayed address, may be null
        public final InetSocketAddress srflx; // STUN-discovered address, may be null

        Peer(String uuid, String name, InetSocketAddress relay, InetSocketAddress srflx) {
            this.uuid = uuid;
            this.name = name;
            this.relay = relay;
            this.srflx = srflx;
        }

        /** Address to send to when we are on TURN, else the direct address. */
        public InetSocketAddress addressFor(boolean weUseTurn) {
            if (weUseTurn) return relay;
            return srflx != null ? srflx : relay;
        }
    }

    private final String base;
    private final String sharedKey;
    private final HttpClient http;
    private volatile String sessionId = "";

    public VoiceSignaling(String workerUrl, String sharedKey, HttpClient http) {
        this.base = IceServers.normalizeBase(workerUrl);
        this.sharedKey = sharedKey == null ? "" : sharedKey.trim();
        this.http = http;
    }

    public String sessionId() { return sessionId; }

    public List<Peer> join(short roomId, String uuid, InetSocketAddress relay,
                           InetSocketAddress srflx) throws Exception {
        return post("/voice/room/join", roomId, uuid, relay, srflx);
    }

    public List<Peer> heartbeat(short roomId, String uuid, InetSocketAddress relay,
                                InetSocketAddress srflx) throws Exception {
        return post("/voice/room/heartbeat", roomId, uuid, relay, srflx);
    }

    public void leave(short roomId, String uuid) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("roomId", (int) roomId);
            body.addProperty("uuid", uuid);
            if (!sessionId.isEmpty()) body.addProperty("sessionId", sessionId);
            send("/voice/room/leave", body);
        } catch (Exception ignored) {
            // Leaving is best effort; the room expires us after 45 s anyway.
        }
        sessionId = "";
    }

    private List<Peer> post(String path, short roomId, String uuid,
                            InetSocketAddress relay, InetSocketAddress srflx) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("roomId", (int) roomId);
        body.addProperty("uuid", uuid);
        if (!sessionId.isEmpty()) body.addProperty("sessionId", sessionId);
        if (relay != null) body.add("relay", addressJson(relay));
        if (srflx != null) body.add("srflx", addressJson(srflx));
        HttpResponse<String> resp = send(path, body);
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("Voice signaling returned HTTP " + resp.statusCode()
                + errorSuffix(resp.body()));
        }
        JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
        if (root.has("sessionId") && !root.get("sessionId").isJsonNull())
            sessionId = root.get("sessionId").getAsString();
        return parsePeers(root);
    }

    private HttpResponse<String> send(String path, JsonObject body) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder()
            .uri(URI.create(base + path))
            .timeout(Duration.ofSeconds(8))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        if (!sharedKey.isEmpty()) req.header("X-Orphix-Voice-Key", sharedKey);
        return http.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    static JsonObject addressJson(InetSocketAddress addr) {
        JsonObject o = new JsonObject();
        o.addProperty("ip", addr.getAddress().getHostAddress());
        o.addProperty("port", addr.getPort());
        return o;
    }

    static List<Peer> parsePeers(JsonObject root) {
        List<Peer> peers = new ArrayList<>();
        JsonElement el = root.get("peers");
        if (el == null || !el.isJsonArray()) return peers;
        JsonArray arr = el.getAsJsonArray();
        for (JsonElement item : arr) {
            if (!item.isJsonObject()) continue;
            JsonObject p = item.getAsJsonObject();
            String uuid = p.has("uuid") ? p.get("uuid").getAsString() : "";
            if (uuid.isEmpty()) continue;
            String name = p.has("name") && !p.get("name").isJsonNull()
                ? p.get("name").getAsString() : "";
            peers.add(new Peer(uuid, name,
                parseAddress(p.get("relay")), parseAddress(p.get("srflx"))));
        }
        return peers;
    }

    private static InetSocketAddress parseAddress(JsonElement el) {
        if (el == null || !el.isJsonObject()) return null;
        JsonObject o = el.getAsJsonObject();
        if (!o.has("ip") || !o.has("port")) return null;
        String ip = o.get("ip").getAsString();
        int port = o.get("port").getAsInt();
        if (ip.isEmpty() || port < 1 || port > 65535) return null;
        return new InetSocketAddress(ip, port);
    }

    private static String errorSuffix(String body) {
        try {
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            if (o.has("error")) return ": " + o.get("error").getAsString();
        } catch (Exception ignored) { }
        return "";
    }
}
