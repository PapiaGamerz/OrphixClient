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
 * ICE server configuration for ORPHIX voice: STUN servers plus short-lived
 * Cloudflare TURN credentials fetched from the cloudflare-turn-worker.
 *
 * <p>The worker URL comes from the mod config ({@code voiceWorkerUrl} in
 * config/orphix-client.json) or from the launcher, which writes it into
 * config/orphix/cosmetics.json at launch. It is empty by default: without a
 * worker there are no TURN credentials, and voice honestly falls back to
 * STUN-only direct mode / the legacy backend relay instead of pretending.
 *
 * <p>Fetched credentials are cached until shortly before they expire, so
 * rejoining a world does not mint a new credential every time.
 */
public final class IceServers {

    public static final List<String> FALLBACK_STUN = List.of(
        "stun:stun.cloudflare.com:3478",
        "stun:stun.l.google.com:19302");

    private final List<String> stunUrls;
    private final List<String> turnUrls;
    private final String username;
    private final String credential;
    private final long expiresAtMillis;
    private final boolean fromWorker;

    private static volatile IceServers cached;
    private static volatile String cachedForUrl = "";

    private IceServers(List<String> stunUrls, List<String> turnUrls, String username,
                       String credential, long expiresAtMillis, boolean fromWorker) {
        this.stunUrls = stunUrls;
        this.turnUrls = turnUrls;
        this.username = username;
        this.credential = credential;
        this.expiresAtMillis = expiresAtMillis;
        this.fromWorker = fromWorker;
    }

    /** STUN-only configuration used when no TURN worker is configured/reachable. */
    public static IceServers stunOnly() {
        return new IceServers(FALLBACK_STUN, List.of(), "", "", 0, false);
    }

    public boolean hasTurn() {
        return !turnUrls.isEmpty() && username != null && !username.isEmpty()
            && credential != null && !credential.isEmpty();
    }

    public boolean fromWorker() { return fromWorker; }
    public String username() { return username; }
    public String credential() { return credential; }
    public List<String> stunUrls() { return stunUrls; }
    public List<String> turnUrls() { return turnUrls; }

    /** True while the cached credentials still have comfortable life left. */
    boolean fresh(long nowMillis) {
        return expiresAtMillis > nowMillis + 60_000;
    }

    /**
     * Best TURN endpoint to allocate on: UDP only (this client speaks TURN
     * over UDP), port 3478 first, then 443 for networks that block 3478.
     * Port 53 and TCP/TLS URLs from the credential response are skipped.
     */
    public InetSocketAddress turnEndpoint() {
        InetSocketAddress best = null;
        int bestRank = Integer.MAX_VALUE;
        for (String url : turnUrls) {
            Endpoint ep = Endpoint.parse(url);
            if (ep == null || !"udp".equals(ep.transport)) continue;
            int rank = ep.port == 3478 ? 0 : ep.port == 443 ? 1 : ep.port == 53 ? 3 : 2;
            if (rank < bestRank) {
                bestRank = rank;
                best = new InetSocketAddress(ep.host, ep.port);
            }
        }
        return best;
    }

    public InetSocketAddress stunEndpoint() {
        for (String url : stunUrls) {
            Endpoint ep = Endpoint.parse(url);
            if (ep != null) return new InetSocketAddress(ep.host, ep.port);
        }
        return new InetSocketAddress("stun.cloudflare.com", 3478);
    }

    /**
     * Fetches (or returns the cached) ICE configuration from the worker's
     * {@code /ice-servers} endpoint. Throws with a plain-language message on
     * any failure so the caller can show it and fall back honestly.
     */
    public static IceServers fetch(String workerUrl, String sharedKey, HttpClient http)
            throws Exception {
        String base = normalizeBase(workerUrl);
        IceServers hit = cached;
        if (hit != null && base.equals(cachedForUrl) && hit.fresh(System.currentTimeMillis())) {
            return hit;
        }
        HttpRequest.Builder req = HttpRequest.newBuilder()
            .uri(URI.create(base + "/ice-servers"))
            .timeout(Duration.ofSeconds(8))
            .header("Accept", "application/json")
            .GET();
        if (sharedKey != null && !sharedKey.isBlank())
            req.header("X-Orphix-Voice-Key", sharedKey.trim());
        HttpResponse<String> resp = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            String detail = extractError(resp.body());
            throw new IllegalStateException("Voice worker returned HTTP " + resp.statusCode()
                + (detail.isEmpty() ? "" : ": " + detail));
        }
        IceServers parsed = parse(resp.body());
        if (!parsed.hasTurn()) {
            throw new IllegalStateException(
                "Voice worker returned no TURN credentials. Check the worker's "
                    + "TURN_KEY_ID / TURN_API_TOKEN secrets.");
        }
        cached = parsed;
        cachedForUrl = base;
        return parsed;
    }

    /** Parses a worker / Cloudflare generate-ice-servers response body. */
    public static IceServers parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        List<String> stun = new ArrayList<>();
        List<String> turn = new ArrayList<>();
        String user = "";
        String pass = "";
        JsonElement serversEl = root.get("iceServers");
        List<JsonObject> servers = new ArrayList<>();
        if (serversEl != null && serversEl.isJsonArray()) {
            for (JsonElement el : serversEl.getAsJsonArray())
                if (el.isJsonObject()) servers.add(el.getAsJsonObject());
        } else if (serversEl != null && serversEl.isJsonObject()) {
            servers.add(serversEl.getAsJsonObject());
        }
        for (JsonObject server : servers) {
            List<String> urls = new ArrayList<>();
            JsonElement urlsEl = server.get("urls");
            if (urlsEl != null && urlsEl.isJsonArray()) {
                JsonArray arr = urlsEl.getAsJsonArray();
                for (JsonElement u : arr) if (u.isJsonPrimitive()) urls.add(u.getAsString());
            } else if (urlsEl != null && urlsEl.isJsonPrimitive()) {
                urls.add(urlsEl.getAsString());
            }
            for (String url : urls) {
                if (url.startsWith("stun:")) stun.add(url);
                else if (url.startsWith("turn:")) turn.add(url);
            }
            if (server.has("username") && !server.get("username").isJsonNull())
                user = server.get("username").getAsString();
            if (server.has("credential") && !server.get("credential").isJsonNull())
                pass = server.get("credential").getAsString();
        }
        if (stun.isEmpty()) stun.addAll(FALLBACK_STUN);
        long expiresAt = 0;
        if (root.has("expiresAt") && root.get("expiresAt").isJsonPrimitive()) {
            expiresAt = root.get("expiresAt").getAsLong() * 1000L;
        } else if (root.has("ttl") && root.get("ttl").isJsonPrimitive()) {
            expiresAt = System.currentTimeMillis() + root.get("ttl").getAsLong() * 1000L;
        } else {
            // No expiry information: assume an hour rather than caching forever.
            expiresAt = System.currentTimeMillis() + 3_600_000L;
        }
        return new IceServers(stun, turn, user, pass, expiresAt, true);
    }

    static String normalizeBase(String workerUrl) {
        String base = workerUrl == null ? "" : workerUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base;
    }

    private static String extractError(String body) {
        try {
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            if (o.has("error")) return o.get("error").getAsString();
        } catch (Exception ignored) { }
        return "";
    }

    /** One parsed stun:/turn: URL. */
    static final class Endpoint {
        final String host;
        final int port;
        final String transport;

        private Endpoint(String host, int port, String transport) {
            this.host = host;
            this.port = port;
            this.transport = transport;
        }

        static Endpoint parse(String url) {
            if (url == null) return null;
            int colon = url.indexOf(':');
            if (colon < 0) return null;
            String rest = url.substring(colon + 1);
            String transport = "udp";
            int q = rest.indexOf('?');
            if (q >= 0) {
                String query = rest.substring(q + 1);
                rest = rest.substring(0, q);
                for (String part : query.split("&")) {
                    if (part.startsWith("transport="))
                        transport = part.substring("transport=".length()).toLowerCase();
                }
            }
            String host;
            int port = 3478;
            if (rest.startsWith("[")) { // IPv6 literal
                int close = rest.indexOf(']');
                if (close < 0) return null;
                host = rest.substring(1, close);
                if (rest.length() > close + 1 && rest.charAt(close + 1) == ':')
                    port = parsePort(rest.substring(close + 2));
            } else {
                int lastColon = rest.lastIndexOf(':');
                if (lastColon > 0) {
                    host = rest.substring(0, lastColon);
                    port = parsePort(rest.substring(lastColon + 1));
                } else {
                    host = rest;
                }
            }
            if (host.isEmpty() || port <= 0) return null;
            return new Endpoint(host, port, transport);
        }

        private static int parsePort(String s) {
            try {
                int p = Integer.parseInt(s.trim());
                return p >= 1 && p <= 65535 ? p : -1;
            } catch (NumberFormatException e) {
                return -1;
            }
        }
    }
}
