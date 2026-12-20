package com.orphix.client.voice;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;

import javax.sound.sampled.*;
import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ORPHIX Voice Chat: captures microphone audio, sends it to the ORPHIX relay server
 * over UDP, and plays incoming audio from other players. Uses raw PCM for now;
 * Opus codec will be added when the native binding is bundled.
 */
public final class VoiceManager {

    private static final AudioFormat FORMAT = new AudioFormat(24000, 16, 1, true, false);
    private static final int FRAME_MS = 20;
    private static final int FRAME_SAMPLES = (int)(FORMAT.getSampleRate() * FRAME_MS / 1000);
    private static final int FRAME_BYTES = FRAME_SAMPLES * 2;

    private static VoiceManager instance;

    private final String api;
    private final String localUuid;
    private final String token;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private volatile DatagramSocket socket;
    private volatile InetSocketAddress relayAddr;
    private volatile String voiceToken;
    private volatile short roomId;
    private volatile boolean connected;
    private final AtomicBoolean muted = new AtomicBoolean(false);
    /** Set from the client tick while the push-to-talk key is held. */
    private static final AtomicBoolean pushToTalkDown = new AtomicBoolean(false);
    /** True only while microphone frames are actually being sent. */
    private final AtomicBoolean transmitting = new AtomicBoolean(false);
    /** Why voice is unavailable, shown verbatim in the voice screen. */
    private volatile String status = "Not connected";
    private final AtomicBoolean deafened = new AtomicBoolean(false);
    private final Map<Integer, Speaker> speakers = new ConcurrentHashMap<>();
    private final Set<String> activeSpeakers = ConcurrentHashMap.newKeySet();

    private Thread captureThread, receiveThread;
    private volatile TargetDataLine mic;
    private volatile SourceDataLine speaker;
    private short seq = 0;

    private VoiceManager(String api, String uuid, String token) {
        this.api = api;
        this.localUuid = uuid;
        this.token = token;
    }

    public static VoiceManager instance() { return instance; }

    public static void init() {
        Path f = FabricLoader.getInstance().getConfigDir().resolve("orphix").resolve("cosmetics.json");
        try {
            if (!Files.exists(f)) return;
            JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            String apiUrl = o.has("api") ? o.get("api").getAsString().replaceAll("/+$", "") : "";
            String uuid = o.has("uuid") ? o.get("uuid").getAsString() : "";
            String tkn = o.has("token") ? o.get("token").getAsString() : "";
            if (!apiUrl.isEmpty() && !uuid.isEmpty()) {
                instance = new VoiceManager(apiUrl, uuid, tkn);
                OrphixClient.LOG.info("ORPHIX Voice Chat initialized");
            }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not init voice chat", e);
        }
    }

    public static void setPushToTalkDown(boolean down) { pushToTalkDown.set(down); }
    public static boolean isPushToTalkDown() { return pushToTalkDown.get(); }

    /** True only while the microphone is genuinely sending frames to the relay. */
    public boolean isTransmitting() { return transmitting.get(); }

    /** Plain-language reason for the current state; never claims a connection that is not there. */
    public String status() { return status; }

    public boolean isConnected() { return connected; }
    public boolean isMuted() { return muted.get(); }
    public boolean isDeafened() { return deafened.get(); }
    public Set<String> activeSpeakers() { return activeSpeakers; }

    public void toggleMute() { muted.set(!muted.get()); }
    public void toggleDeafen() { deafened.set(!deafened.get()); }

    public void joinRoom(short roomId) {
        if (connected) leaveRoom();
        if (token == null || token.isEmpty()) {
            status = "Sign in to ORPHIX to use voice";
            OrphixClient.LOG.info("ORPHIX Voice: no account token, not joining");
            return;
        }
        this.roomId = roomId;
        Thread.ofVirtual().name("orphix-voice-join").start(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("roomId", (int) roomId);
                body.addProperty("uuid", localUuid);
                HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(api + "/v1/voice/join"))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) {
                    status = switch (resp.statusCode()) {
                        case 401, 403 -> "Sign in to ORPHIX to use voice";
                        case 404 -> "Voice server not available on " + api;
                        case 429 -> "Too many voice requests, try again shortly";
                        default -> "Voice server error (HTTP " + resp.statusCode() + ")";
                    };
                    // the body can carry tokens, so it is not logged
                    OrphixClient.LOG.warn("Voice join failed with HTTP {}", resp.statusCode());
                    return;
                }
                JsonObject r = JsonParser.parseString(resp.body()).getAsJsonObject();
                voiceToken = r.get("token").getAsString();
                int udpPort = r.get("udpPort").getAsInt();

                URI apiUri = URI.create(api);
                relayAddr = new InetSocketAddress(apiUri.getHost(), udpPort);
                socket = new DatagramSocket();
                socket.setSoTimeout(100);

                connected = true;
                status = "Connected";
                startCapture();
                startReceive();
                OrphixClient.LOG.info("ORPHIX Voice: joined room {}", roomId);
            } catch (java.net.ConnectException | java.net.UnknownHostException e) {
                status = "Cannot reach the ORPHIX voice server";
                OrphixClient.LOG.warn("Voice join could not reach {}", api);
            } catch (Exception e) {
                status = "Voice could not start: " + e.getClass().getSimpleName();
                OrphixClient.LOG.warn("Voice join error", e);
            }
        });
    }

    /**
     * Leaves the voice room without blocking the caller.
     *
     * <p>This runs on the render thread when a world is left, so nothing here may block. It
     * used to close the mixer lines directly, which froze the game at "Saving and pausing
     * game": closing an audio line while another thread is still inside {@code read()} or
     * {@code write()} blocks on Windows, and interrupting those threads does not help because
     * a Java Sound read is not interruptible.
     *
     * <p>So the caller only does what returns at once - {@code stop()} and {@code flush()},
     * which make a pending read or write return, and closing the socket, which does the same
     * for {@code receive()}. The lines are then closed by the threads that own them, and
     * everything else that can block happens on a worker.
     */
    public void leaveRoom() {
        connected = false;
        transmitting.set(false);
        status = "Not connected";

        TargetDataLine micLine = mic;
        SourceDataLine spkLine = speaker;
        try { if (micLine != null) { micLine.stop(); micLine.flush(); } } catch (Exception ignored) {}
        try { if (spkLine != null) { spkLine.stop(); spkLine.flush(); } } catch (Exception ignored) {}
        if (socket != null) { socket.close(); socket = null; }

        Thread cap = captureThread, rec = receiveThread;
        captureThread = null;
        receiveThread = null;
        activeSpeakers.clear();

        Thread.ofVirtual().name("orphix-voice-leave").start(() -> {
            if (cap != null) cap.interrupt();
            if (rec != null) rec.interrupt();

            // Each incoming speaker holds its own playback line. These were only dropped from
            // the map before, which leaked a mixer line for every player heard in the session.
            for (Speaker sp : speakers.values()) {
                try { sp.line.stop(); sp.line.flush(); sp.line.close(); } catch (Exception ignored) {}
            }
            speakers.clear();
            if (spkLine != null) { try { spkLine.close(); } catch (Exception ignored) {} }
            speaker = null;

            try {
                JsonObject body = new JsonObject();
                body.addProperty("roomId", (int) roomId);
                HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(api + "/v1/voice/leave"))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
                http.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (Exception ignored) {}
        });
    }

    private void startCapture() {
        captureThread = Thread.ofVirtual().name("orphix-voice-capture").start(() -> {
            TargetDataLine line = null;
            try {
                line = AudioSystem.getTargetDataLine(FORMAT);
                mic = line;
                line.open(FORMAT, FRAME_BYTES * 4);
                line.start();
                byte[] buf = new byte[FRAME_BYTES];
                while (connected) {
                    int read = line.read(buf, 0, buf.length);
                    if (read <= 0 || !connected) { transmitting.set(false); continue; }
                    if (muted.get()) { transmitting.set(false); continue; }
                    // Push to talk: nothing leaves the microphone unless the key is held.
                    if (OrphixConfig.get().pushToTalk && !pushToTalkDown.get()) {
                        transmitting.set(false);
                        continue;
                    }
                    // Voice activation: only send once the input passes the threshold.
                    if (!OrphixConfig.get().pushToTalk && isSilent(buf, read)) {
                        transmitting.set(false);
                        continue;
                    }
                    transmitting.set(true);
                    sendAudio(buf, read);
                }
                transmitting.set(false);
            } catch (LineUnavailableException e) {
                status = "No microphone available";
                OrphixClient.LOG.warn("Microphone unavailable", e);
            } finally {
                // The thread that owns the line is the one that closes it, so a close can
                // never land while this loop is inside read().
                transmitting.set(false);
                mic = null;
                if (line != null) {
                    try { line.stop(); line.flush(); line.close(); } catch (Exception ignored) {}
                }
            }
        });
    }

    private void startReceive() {
        receiveThread = Thread.ofVirtual().name("orphix-voice-receive").start(() -> {
            byte[] buf = new byte[1024];
            while (connected) {
                try {
                    DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                    socket.receive(pkt);
                    if (deafened.get() || pkt.getLength() < 6) continue;
                    ByteBuffer bb = ByteBuffer.wrap(buf, 0, pkt.getLength());
                    int speakerHash = bb.getInt();
                    short seqNum = bb.getShort();
                    byte[] audio = new byte[pkt.getLength() - 6];
                    bb.get(audio);
                    playAudio(speakerHash, audio);
                } catch (SocketTimeoutException ignored) {
                } catch (IOException e) {
                    if (connected) OrphixClient.LOG.warn("Voice receive error", e);
                }
            }
        });
    }

    private void sendAudio(byte[] data, int len) {
        if (socket == null || relayAddr == null || voiceToken == null) return;
        try {
            ByteBuffer pkt = ByteBuffer.allocate(8 + len);
            pkt.putInt(voiceToken.hashCode());
            pkt.putShort(roomId);
            pkt.putShort(seq++);
            pkt.put(data, 0, len);
            byte[] bytes = pkt.array();
            socket.send(new DatagramPacket(bytes, bytes.length, relayAddr));
        } catch (IOException e) {
            if (connected) OrphixClient.LOG.warn("Voice send error", e);
        }
    }

    private void playAudio(int speakerHash, byte[] audio) {
        Speaker s = speakers.computeIfAbsent(speakerHash, k -> {
            try {
                SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT);
                line.open(FORMAT, FRAME_BYTES * 4);
                line.start();
                return new Speaker(line);
            } catch (LineUnavailableException e) {
                OrphixClient.LOG.warn("Speaker unavailable", e);
                return null;
            }
        });
        if (s == null) return;
        s.line.write(audio, 0, audio.length);
        s.lastTime = System.currentTimeMillis();
    }

    private static boolean isSilent(byte[] buf, int len) {
        long energy = 0;
        for (int i = 0; i < len - 1; i += 2) {
            short sample = (short)((buf[i] & 0xFF) | (buf[i + 1] << 8));
            energy += (long) sample * sample;
        }
        return energy / (len / 2) < 200;
    }

    private static final class Speaker {
        final SourceDataLine line;
        long lastTime;
        Speaker(SourceDataLine line) { this.line = line; this.lastTime = System.currentTimeMillis(); }
    }
}
