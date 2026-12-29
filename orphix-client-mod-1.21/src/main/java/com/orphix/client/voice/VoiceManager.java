package com.orphix.client.voice;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;

import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ORPHIX Voice Chat: microphone capture and playback with three transports,
 * tried in this order when a world is joined:
 *
 * <ol>
 *   <li><b>Cloudflare TURN</b> (the supported path): short-lived credentials
 *       are fetched from the cloudflare-turn-worker ({@code voiceWorkerUrl}
 *       in config/orphix-client.json, or set in the launcher's Voice page),
 *       a relayed address is allocated on Cloudflare's TURN service, peers
 *       are exchanged through the worker's room signaling, and voice packets
 *       travel peer-to-peer through the TURN relay. Works across NATs.</li>
 *   <li><b>Direct STUN</b>: if TURN credentials/allocation fail but the
 *       worker's signaling answers, peers exchange STUN-discovered addresses
 *       and send UDP directly. Works on many home networks, not symmetric NAT.</li>
 *   <li><b>Legacy backend relay</b>: the old {@code /v1/voice/join} UDP relay
 *       on the ORPHIX backend, for self-hosted backends that actually run it.
 *       The production backend is a Cloudflare Worker, which cannot relay
 *       UDP, so this path alone never worked in production.</li>
 * </ol>
 *
 * <p>Audio is raw 24 kHz 16-bit mono PCM in 20 ms frames (960 bytes). Packet
 * format peer-to-peer and relay-to-client: [4 byte speaker uuid hash]
 * [2 byte sequence] [PCM]. Legacy client-to-relay adds room id and uses the
 * voice token hash instead: [4][2 room][2 seq][PCM].
 *
 * <p>Shared by every mod version; plain threads only, because the 1.20.1
 * build runs on Java 17 where virtual threads do not exist.
 */
public final class VoiceManager {

    static final int FRAME_BYTES = 960; // 24 kHz * 20 ms * 2 bytes
    private static final long HEARTBEAT_MS = 15_000;
    private static final long PERMISSION_REFRESH_MS = 240_000; // TURN permissions live 300 s
    private static final int MAX_CONNECT_ATTEMPTS = 5;

    private enum Mode { NONE, TURN, DIRECT, LEGACY }

    private static VoiceManager instance;

    private final String api;
    private final String localUuid;
    private final String token;
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5)).build();

    private volatile Mode mode = Mode.NONE;
    private volatile boolean connected;
    private volatile boolean wantConnected;
    private volatile short roomId;
    private volatile String status = "Not connected";
    private final AtomicBoolean connecting = new AtomicBoolean(false);
    private final AtomicInteger generation = new AtomicInteger(0);
    private final AtomicBoolean muted = new AtomicBoolean(false);
    private final AtomicBoolean deafened = new AtomicBoolean(false);
    /** Set from the client tick while the push-to-talk key is held. */
    private static final AtomicBoolean pushToTalkDown = new AtomicBoolean(false);
    /** True only while microphone frames are actually being sent. */
    private final AtomicBoolean transmitting = new AtomicBoolean(false);

    private volatile TurnClient transport;
    private volatile VoiceSignaling signaling;
    private volatile IceServers ice;
    private volatile InetSocketAddress relayAddress;   // our TURN relayed address
    private volatile InetSocketAddress srflxAddress;   // our STUN-discovered address
    private volatile InetSocketAddress legacyRelay;    // legacy backend relay
    private volatile String legacyVoiceToken;
    private final Map<String, VoiceSignaling.Peer> peers = new ConcurrentHashMap<>();
    private final Map<Integer, Speaker> speakers = new ConcurrentHashMap<>();
    private volatile long lastPermissionRefresh;
    private volatile long nextAllocationRefresh;

    private volatile Thread captureThread;
    private volatile Thread maintenanceThread;
    private volatile TargetDataLine mic;
    private short seq = 0;

    private VoiceManager(String api, String uuid, String token) {
        this.api = api;
        this.localUuid = uuid;
        this.token = token;
    }

    public static VoiceManager instance() { return instance; }

    /**
     * Reads config/orphix/cosmetics.json, which the launcher writes at launch
     * (backend URL, UUID, session token, voice worker URL/key and the
     * launcher's voice settings). Launcher voice settings are applied to the
     * in-memory config here; changing them in game still takes effect at once
     * and is saved to config/orphix-client.json as usual.
     */
    public static void init() {
        String apiUrl = "";
        String uuid = "";
        String tkn = "";
        Path f = FabricLoader.getInstance().getConfigDir().resolve("orphix").resolve("cosmetics.json");
        try {
            if (Files.exists(f)) {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                apiUrl = stringField(o, "api").replaceAll("/+$", "");
                uuid = stringField(o, "uuid");
                tkn = stringField(o, "token");
                OrphixConfig cfg = OrphixConfig.get();
                String workerUrl = stringField(o, "voiceWorkerUrl");
                if (!workerUrl.isBlank()) cfg.voiceWorkerUrl = workerUrl;
                String workerKey = stringField(o, "voiceWorkerKey");
                if (!workerKey.isBlank()) cfg.voiceWorkerKey = workerKey;
                if (o.has("voiceEnabled")) cfg.voiceEnabled = o.get("voiceEnabled").getAsBoolean();
                if (o.has("pushToTalk")) cfg.pushToTalk = o.get("pushToTalk").getAsBoolean();
                if (o.has("voiceInputVolume"))
                    cfg.voiceInputVolume = clampVolume(o.get("voiceInputVolume").getAsInt());
                if (o.has("voiceOutputVolume"))
                    cfg.voiceOutputVolume = clampVolume(o.get("voiceOutputVolume").getAsInt());
            }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read cosmetics.json for voice chat", e);
        }
        if (uuid.isBlank()) uuid = UUID.randomUUID().toString().replace("-", "");
        instance = new VoiceManager(apiUrl, uuid, tkn);
        OrphixClient.LOG.info("ORPHIX Voice Chat initialized (worker: {})",
            OrphixConfig.get().voiceWorkerUrl.isBlank() ? "not configured" : "configured");
    }

    private static String stringField(JsonObject o, String name) {
        return o.has(name) && !o.get(name).isJsonNull() ? o.get(name).getAsString() : "";
    }

    private static int clampVolume(int v) { return Math.max(0, Math.min(200, v)); }

    public static void setPushToTalkDown(boolean down) { pushToTalkDown.set(down); }
    public static boolean isPushToTalkDown() { return pushToTalkDown.get(); }

    /** True only while the microphone is genuinely sending frames. */
    public boolean isTransmitting() { return transmitting.get(); }

    /** Plain-language reason for the current state; never claims a connection that is not there. */
    public String status() { return status; }

    public boolean isConnected() { return connected; }
    public boolean isMuted() { return muted.get(); }
    public boolean isDeafened() { return deafened.get(); }

    /** UUIDs of the other players in the voice room (legacy mode: players heard). */
    public Set<String> activeSpeakers() {
        if (mode == Mode.LEGACY) {
            Set<String> heard = ConcurrentHashMap.newKeySet();
            long now = System.currentTimeMillis();
            speakers.forEach((hash, s) -> {
                if (now - s.lastTime < 30_000) heard.add(Integer.toHexString(hash));
            });
            return heard;
        }
        return Set.copyOf(peers.keySet());
    }

    public void toggleMute() { muted.set(!muted.get()); }
    public void toggleDeafen() { deafened.set(!deafened.get()); }

    // -------------------------------------------------------------- lifecycle

    /**
     * Joins the voice room. Called automatically when a world/server is
     * joined (client tick transition in OrphixClient, plus the 1.21 login
     * mixin) and from the voice settings screen. Idempotent: a second call
     * while connected/connecting to the same room does nothing, which is
     * what makes the duplicate auto-join triggers safe.
     */
    public void joinRoom(short room) {
        if (!OrphixConfig.get().voiceEnabled) {
            status = "Voice chat is disabled in settings";
            return;
        }
        if ((connected || connecting.get()) && room == roomId && wantConnected) return;
        roomId = room;
        wantConnected = true;
        int gen = generation.incrementAndGet();
        connecting.set(true);
        status = "Connecting to voice...";
        Thread t = new Thread(() -> connectWithRetry(gen), "orphix-voice-join");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Leaves the voice room without blocking the caller. This runs on the
     * render thread when a world is left: closing audio lines while another
     * thread is inside read()/write() blocks on Windows, so the caller only
     * stops/flushes lines (which makes pending reads return) and everything
     * that can block happens on a worker.
     */
    public void leaveRoom() {
        wantConnected = false;
        generation.incrementAndGet();
        connected = false;
        connecting.set(false);
        transmitting.set(false);
        status = "Not connected";
        Mode wasMode = mode;
        mode = Mode.NONE;
        peers.clear();

        TargetDataLine micLine = mic;
        try { if (micLine != null) { micLine.stop(); micLine.flush(); } } catch (Exception ignored) { }

        TurnClient oldTransport = transport;
        VoiceSignaling oldSignaling = signaling;
        transport = null;
        signaling = null;
        relayAddress = null;
        srflxAddress = null;

        Thread worker = new Thread(() -> {
            for (Speaker sp : speakers.values()) closeLine(sp.line);
            speakers.clear();
            if (wasMode == Mode.LEGACY) legacyLeave();
            if (oldSignaling != null) oldSignaling.leave(roomId, localUuid);
            if (oldTransport != null) oldTransport.close();
        }, "orphix-voice-leave");
        worker.setDaemon(true);
        worker.start();
    }

    private void connectWithRetry(int gen) {
        long[] backoffMs = {0, 2_000, 5_000, 10_000, 20_000};
        String lastError = "";
        for (int attempt = 0; attempt < MAX_CONNECT_ATTEMPTS; attempt++) {
            if (!wantConnected || gen != generation.get()) return;
            if (backoffMs[attempt] > 0) {
                status = "Voice reconnecting... (" + lastError + ")";
                try { Thread.sleep(backoffMs[attempt]); } catch (InterruptedException e) { return; }
                if (!wantConnected || gen != generation.get()) return;
            }
            try {
                connectOnce(gen);
                connecting.set(false);
                return;
            } catch (Exception e) {
                lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                OrphixClient.LOG.warn("ORPHIX Voice connect attempt {} failed: {}",
                    attempt + 1, lastError);
                teardownTransport();
            }
        }
        connecting.set(false);
        connected = false;
        mode = Mode.NONE;
        status = "Voice could not connect: " + lastError;
    }

    private void connectOnce(int gen) throws Exception {
        OrphixConfig cfg = OrphixConfig.get();
        String workerUrl = cfg.voiceWorkerUrl == null ? "" : cfg.voiceWorkerUrl.trim();
        String workerKey = cfg.voiceWorkerKey == null ? "" : cfg.voiceWorkerKey.trim();

        if (!workerUrl.isEmpty()) {
            connectViaWorker(gen, workerUrl, workerKey);
            return;
        }
        // No worker configured: only the legacy backend relay can work, and
        // only if that backend really runs the UDP relay.
        try {
            connectLegacy(gen);
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage()
                + " Set voiceWorkerUrl in config/orphix-client.json "
                + "(or in the launcher Voice page) after deploying cloudflare-turn-worker.");
        }
    }

    private void connectViaWorker(int gen, String workerUrl, String workerKey) throws Exception {
        signaling = new VoiceSignaling(workerUrl, workerKey, http);
        String turnError = null;
        try {
            ice = IceServers.fetch(workerUrl, workerKey, http);
        } catch (Exception e) {
            // Signaling may still work (e.g. TURN secrets not set yet), so
            // fall through to direct STUN mode with the reason recorded.
            turnError = e.getMessage();
            ice = IceServers.stunOnly();
            OrphixClient.LOG.warn("ORPHIX Voice: no TURN credentials ({}); trying direct STUN",
                turnError);
        }

        transport = new TurnClient(this::onPacket);
        if (ice.hasTurn()) {
            try {
                InetSocketAddress endpoint = ice.turnEndpoint();
                if (endpoint == null) throw new IOException("No UDP TURN URL in ICE configuration");
                relayAddress = transport.allocate(endpoint, ice.username(), ice.credential());
                srflxAddress = transport.mappedAddress();
                mode = Mode.TURN;
            } catch (Exception e) {
                turnError = e.getMessage();
                OrphixClient.LOG.warn("ORPHIX Voice: TURN allocate failed ({}); trying direct STUN",
                    turnError);
                relayAddress = null;
            }
        }
        if (mode != Mode.TURN) {
            srflxAddress = transport.stunBinding(ice.stunEndpoint());
            if (srflxAddress == null) {
                throw new IllegalStateException("Could not reach a STUN server"
                    + (turnError != null ? " and TURN failed: " + turnError : "")
                    + ". Check the voice worker URL and your network.");
            }
            mode = Mode.DIRECT;
        }

        List<VoiceSignaling.Peer> found = signaling.join(roomId, localUuid, relayAddress, srflxAddress);
        if (!wantConnected || gen != generation.get()) throw new IllegalStateException("Join cancelled");
        applyPeers(found, true);
        connected = true;
        lastPermissionRefresh = System.currentTimeMillis();
        nextAllocationRefresh = System.currentTimeMillis()
            + Math.max(60, transport.allocationLifetimeSeconds() / 2) * 1000L;
        status = mode == Mode.TURN
            ? "Connected via Cloudflare TURN"
            : "Connected direct (STUN only" + (turnError != null ? "; TURN unavailable" : "") + ")";
        OrphixClient.LOG.info("ORPHIX Voice: joined room {} via {} ({} peer(s))",
            roomId, mode, peers.size());
        startCapture(gen);
        startMaintenance(gen);
    }

    private void connectLegacy(int gen) throws Exception {
        if (api.isEmpty() || token == null || token.isEmpty()) {
            throw new IllegalStateException("Sign in to ORPHIX in the launcher to use voice.");
        }
        JsonObject body = new JsonObject();
        body.addProperty("roomId", (int) roomId);
        body.addProperty("uuid", localUuid);
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create(api + "/v1/voice/join"))
            .timeout(Duration.ofSeconds(8))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + token)
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            // The response body can carry tokens, so it is not logged.
            throw new IllegalStateException(switch (resp.statusCode()) {
                case 401, 403 -> "Sign in to ORPHIX to use voice.";
                case 404 -> "Voice server not available on " + api + ".";
                case 429 -> "Too many voice requests, try again shortly.";
                default -> "Voice server error (HTTP " + resp.statusCode() + ").";
            });
        }
        JsonObject r = JsonParser.parseString(resp.body()).getAsJsonObject();
        legacyVoiceToken = r.get("token").getAsString();
        int udpPort = r.get("udpPort").getAsInt();
        legacyRelay = new InetSocketAddress(URI.create(api).getHost(), udpPort);
        transport = new TurnClient(this::onPacket);
        mode = Mode.LEGACY;
        // Hello packet: the relay only learns our UDP address from a packet
        // we send. Without this, a player who has not spoken yet (push-to-talk
        // or voice activation) is unreachable and hears nobody.
        sendLegacyHello();
        connected = true;
        status = "Connected via ORPHIX relay";
        OrphixClient.LOG.info("ORPHIX Voice: joined room {} via legacy relay", roomId);
        startCapture(gen);
        startMaintenance(gen);
    }

    private void legacyLeave() {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("roomId", (int) roomId);
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(api + "/v1/voice/leave"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
            http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (Exception ignored) { }
    }

    private void teardownTransport() {
        TurnClient old = transport;
        transport = null;
        signaling = null;
        relayAddress = null;
        srflxAddress = null;
        connected = false;
        mode = Mode.NONE;
        peers.clear();
        if (old != null) {
            Thread t = new Thread(old::close, "orphix-voice-close");
            t.setDaemon(true);
            t.start();
        }
    }

    // ------------------------------------------------------------ maintenance

    /**
     * Heartbeat/signaling refresh, TURN permission + allocation refresh,
     * legacy hello keepalive, idle-speaker pruning and reconnect on failure.
     * The old design had none of this: silent listeners were dropped by the
     * relay after two minutes and never rejoined.
     */
    private void startMaintenance(int gen) {
        Thread t = new Thread(() -> {
            int failures = 0;
            while (wantConnected && gen == generation.get() && connected) {
                try { Thread.sleep(HEARTBEAT_MS); } catch (InterruptedException e) { return; }
                if (!wantConnected || gen != generation.get() || !connected) return;
                try {
                    maintainOnce();
                    failures = 0;
                } catch (Exception e) {
                    failures++;
                    OrphixClient.LOG.warn("ORPHIX Voice maintenance failed ({}/3): {}",
                        failures, e.getMessage());
                    if (failures >= 3) {
                        reconnect(gen, e.getMessage());
                        return;
                    }
                }
            }
        }, "orphix-voice-maintenance");
        t.setDaemon(true);
        maintenanceThread = t;
        t.start();
    }

    private void maintainOnce() throws Exception {
        long now = System.currentTimeMillis();
        if (mode == Mode.TURN || mode == Mode.DIRECT) {
            List<VoiceSignaling.Peer> found =
                signaling.heartbeat(roomId, localUuid, relayAddress, srflxAddress);
            applyPeers(found, false);
            sendHelloToPeers();
            if (mode == Mode.TURN) {
                if (now - lastPermissionRefresh >= PERMISSION_REFRESH_MS) {
                    for (VoiceSignaling.Peer peer : peers.values())
                        if (peer.relay != null) transport.createPermission(peer.relay);
                    lastPermissionRefresh = now;
                }
                if (now >= nextAllocationRefresh) {
                    if (!transport.refresh(600))
                        throw new IOException("TURN allocation refresh failed");
                    nextAllocationRefresh = now
                        + Math.max(60, transport.allocationLifetimeSeconds() / 2) * 1000L;
                }
            }
        } else if (mode == Mode.LEGACY) {
            sendLegacyHello();
        }
        // Close playback lines for players not heard for a while; these used
        // to leak one mixer line per player heard in the session.
        speakers.entrySet().removeIf(entry -> {
            if (now - entry.getValue().lastTime > 60_000) {
                closeLine(entry.getValue().line);
                return true;
            }
            return false;
        });
    }

    private void reconnect(int gen, String reason) {
        if (!wantConnected || gen != generation.get()) return;
        OrphixClient.LOG.warn("ORPHIX Voice: reconnecting ({})", reason);
        connected = false;
        teardownTransport();
        connecting.set(true);
        status = "Voice reconnecting...";
        Thread t = new Thread(() -> connectWithRetry(gen), "orphix-voice-reconnect");
        t.setDaemon(true);
        t.start();
    }

    private void applyPeers(List<VoiceSignaling.Peer> found, boolean initial) {
        Map<String, VoiceSignaling.Peer> next = new ConcurrentHashMap<>();
        for (VoiceSignaling.Peer peer : found) {
            if (!peer.uuid.equals(localUuid)) next.put(peer.uuid, peer);
        }
        for (VoiceSignaling.Peer peer : next.values()) {
            boolean isNew = !peers.containsKey(peer.uuid);
            if (mode == Mode.TURN && peer.relay != null && (isNew || initial)) {
                // Permission first, or the TURN server drops their audio.
                transport.createPermission(peer.relay);
            }
            if (isNew) sendHello(peer);
        }
        peers.clear();
        peers.putAll(next);
    }

    // ------------------------------------------------------------------ audio

    private void startCapture(int gen) {
        Thread t = new Thread(() -> {
            TargetDataLine line = null;
            try {
                String device = OrphixConfig.get().voiceInputDevice;
                try {
                    line = VoiceDevices.openMicrophone(device);
                } catch (LineUnavailableException e) {
                    if (device != null && !device.isBlank()) {
                        OrphixClient.LOG.warn(
                            "ORPHIX Voice: microphone '{}' unavailable, using system default", device);
                        line = VoiceDevices.openMicrophone("");
                    } else {
                        throw e;
                    }
                }
                mic = line;
                line.start();
                byte[] buf = new byte[FRAME_BYTES];
                while (wantConnected && gen == generation.get() && connected) {
                    int read = line.read(buf, 0, buf.length);
                    if (read <= 0) { transmitting.set(false); continue; }
                    if (muted.get()) { transmitting.set(false); continue; }
                    OrphixConfig cfg = OrphixConfig.get();
                    // Push to talk: nothing leaves the microphone unless held.
                    if (cfg.pushToTalk && !pushToTalkDown.get()) {
                        transmitting.set(false);
                        continue;
                    }
                    applyGain(buf, read, cfg.voiceInputVolume);
                    // Voice activation: only send above the configured threshold.
                    if (!cfg.pushToTalk && isSilent(buf, read, cfg.voiceActivationThreshold)) {
                        transmitting.set(false);
                        continue;
                    }
                    transmitting.set(true);
                    sendAudio(buf, read);
                }
                transmitting.set(false);
            } catch (LineUnavailableException e) {
                // Listening still works without a microphone; say so honestly.
                status = "Connected (no microphone available)";
                OrphixClient.LOG.warn("ORPHIX Voice: microphone unavailable", e);
            } catch (Exception e) {
                OrphixClient.LOG.warn("ORPHIX Voice capture error", e);
            } finally {
                transmitting.set(false);
                if (mic == line) mic = null;
                if (line != null) closeLine(line);
            }
        }, "orphix-voice-capture");
        t.setDaemon(true);
        captureThread = t;
        t.start();
    }

    private void onPacket(InetSocketAddress from, byte[] data, int length) {
        if (!connected || deafened.get() || length < 6) return;
        ByteBuffer bb = ByteBuffer.wrap(data, 0, length);
        int speakerHash = bb.getInt();
        bb.getShort(); // sequence; ordering/jitter buffering is future work
        int audioLength = length - 6;
        if (audioLength <= 0) return; // hello/keepalive packet
        byte[] audio = new byte[audioLength];
        bb.get(audio);
        applyGain(audio, audioLength, OrphixConfig.get().voiceOutputVolume);
        playAudio(speakerHash, audio);
    }

    private void sendAudio(byte[] data, int len) {
        TurnClient tx = transport;
        if (tx == null) return;
        try {
            if (mode == Mode.LEGACY) {
                ByteBuffer pkt = ByteBuffer.allocate(8 + len);
                pkt.putInt(legacyVoiceToken.hashCode());
                pkt.putShort(roomId);
                pkt.putShort(seq++);
                pkt.put(data, 0, len);
                tx.sendRaw(legacyRelay, pkt.array(), pkt.array().length);
                return;
            }
            ByteBuffer pkt = ByteBuffer.allocate(6 + len);
            pkt.putInt(localUuid.hashCode());
            pkt.putShort(seq++);
            pkt.put(data, 0, len);
            byte[] bytes = pkt.array();
            for (VoiceSignaling.Peer peer : peers.values()) {
                InetSocketAddress dest = peer.addressFor(mode == Mode.TURN);
                if (dest == null) continue;
                if (mode == Mode.TURN) tx.sendViaTurn(dest, bytes, bytes.length);
                else tx.sendRaw(dest, bytes, bytes.length);
            }
        } catch (IOException e) {
            if (connected) OrphixClient.LOG.warn("ORPHIX Voice send error", e);
        }
    }

    private void sendHelloToPeers() {
        for (VoiceSignaling.Peer peer : peers.values()) sendHello(peer);
    }

    /** Empty voice packet: opens NAT mappings / proves liveness, plays nothing. */
    private void sendHello(VoiceSignaling.Peer peer) {
        TurnClient tx = transport;
        if (tx == null) return;
        try {
            ByteBuffer pkt = ByteBuffer.allocate(6);
            pkt.putInt(localUuid.hashCode());
            pkt.putShort(seq++);
            InetSocketAddress dest = peer.addressFor(mode == Mode.TURN);
            if (dest == null) return;
            if (mode == Mode.TURN) tx.sendViaTurn(dest, pkt.array(), 6);
            else if (mode == Mode.DIRECT) tx.sendRaw(dest, pkt.array(), 6);
        } catch (Exception ignored) { }
    }

    private void sendLegacyHello() {
        TurnClient tx = transport;
        if (tx == null || legacyRelay == null || legacyVoiceToken == null) return;
        try {
            ByteBuffer pkt = ByteBuffer.allocate(8);
            pkt.putInt(legacyVoiceToken.hashCode());
            pkt.putShort(roomId);
            pkt.putShort(seq++);
            tx.sendRaw(legacyRelay, pkt.array(), 8);
        } catch (Exception ignored) { }
    }

    private void playAudio(int speakerHash, byte[] audio) {
        Speaker s = speakers.computeIfAbsent(speakerHash, k -> {
            String device = OrphixConfig.get().voiceOutputDevice;
            try {
                SourceDataLine line = VoiceDevices.openSpeaker(device);
                line.start();
                return new Speaker(line);
            } catch (LineUnavailableException e) {
                if (device != null && !device.isBlank()) {
                    try {
                        SourceDataLine line = VoiceDevices.openSpeaker("");
                        line.start();
                        return new Speaker(line);
                    } catch (LineUnavailableException ignored) { }
                }
                OrphixClient.LOG.warn("ORPHIX Voice: speaker unavailable", e);
                return null;
            }
        });
        if (s == null) return;
        s.line.write(audio, 0, audio.length);
        s.lastTime = System.currentTimeMillis();
    }

    private static void closeLine(javax.sound.sampled.DataLine line) {
        try { line.stop(); line.flush(); line.close(); } catch (Exception ignored) { }
    }

    /** In-place 16-bit PCM gain; volume 100 = unchanged, 0 = silent, 200 = double. */
    static void applyGain(byte[] buf, int len, int volumePercent) {
        if (volumePercent == 100) return;
        double gain = Math.max(0, Math.min(200, volumePercent)) / 100.0;
        for (int i = 0; i + 1 < len; i += 2) {
            int sample = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
            int scaled = (int) Math.round(sample * gain);
            scaled = Math.max(-32768, Math.min(32767, scaled));
            buf[i] = (byte) (scaled & 0xFF);
            buf[i + 1] = (byte) ((scaled >> 8) & 0xFF);
        }
    }

    /**
     * Voice-activation gate. Threshold is the 0..100 config value; it maps to
     * an RMS level of threshold * 6 (default 30 -> RMS 180, above typical
     * room noise, below normal speech close to a microphone).
     */
    static boolean isSilent(byte[] buf, int len, int threshold) {
        if (len < 2) return true;
        long energy = 0;
        int samples = len / 2;
        for (int i = 0; i + 1 < len; i += 2) {
            short sample = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
            energy += (long) sample * sample;
        }
        double rms = Math.sqrt(energy / (double) samples);
        return rms < Math.max(0, threshold) * 6.0;
    }

    private static final class Speaker {
        final SourceDataLine line;
        volatile long lastTime;
        Speaker(SourceDataLine line) {
            this.line = line;
            this.lastTime = System.currentTimeMillis();
        }
    }
}
