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

    public boolean isConnected() { return connected; }
    public boolean isMuted() { return muted.get(); }
    public boolean isDeafened() { return deafened.get(); }
    public Set<String> activeSpeakers() { return activeSpeakers; }

    public void toggleMute() { muted.set(!muted.get()); }
    public void toggleDeafen() { deafened.set(!deafened.get()); }

    public void joinRoom(short roomId) {
        if (connected) leaveRoom();
        this.roomId = roomId;
        newDaemon("orphix-voice-join", () -> {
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
                    OrphixClient.LOG.warn("Voice join failed: {}", resp.body());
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
                startCapture();
                startReceive();
                OrphixClient.LOG.info("ORPHIX Voice: joined room {}", roomId);
            } catch (Exception e) {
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
     * <p>So the caller only does what returns at once, and the lines are closed on a worker.
     */
    public void leaveRoom() {
        connected = false;

        TargetDataLine micLine = mic;
        SourceDataLine spkLine = speaker;
        try { if (micLine != null) { micLine.stop(); micLine.flush(); } } catch (Exception ignored) {}
        try { if (spkLine != null) { spkLine.stop(); spkLine.flush(); } } catch (Exception ignored) {}
        if (socket != null) { socket.close(); socket = null; }

        Thread cap = captureThread, rec = receiveThread;
        captureThread = null;
        receiveThread = null;
        mic = null;
        speaker = null;
        activeSpeakers.clear();

        newDaemon("orphix-voice-leave", () -> {
            if (cap != null) cap.interrupt();
            if (rec != null) rec.interrupt();

            // Each incoming speaker holds its own playback line. These were only dropped from
            // the map before, which leaked a mixer line for every player heard in the session.
            for (Speaker sp : speakers.values()) {
                try { sp.line.stop(); sp.line.flush(); sp.line.close(); } catch (Exception ignored) {}
            }
            speakers.clear();
            try { if (micLine != null) micLine.close(); } catch (Exception ignored) {}
            try { if (spkLine != null) spkLine.close(); } catch (Exception ignored) {}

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
        captureThread = newDaemon("orphix-voice-capture", () -> {
            TargetDataLine line = null;
            try {
                line = AudioSystem.getTargetDataLine(FORMAT);
                mic = line;
                line.open(FORMAT, FRAME_BYTES * 4);
                line.start();
                byte[] buf = new byte[FRAME_BYTES];
                while (connected) {
                    int read = line.read(buf, 0, buf.length);
                    if (read <= 0 || muted.get() || !connected) continue;
                    if (isSilent(buf, read)) continue;
                    sendAudio(buf, read);
                }
            } catch (LineUnavailableException e) {
                OrphixClient.LOG.warn("Microphone unavailable", e);
            } finally {
                // The thread that owns the line is the one that closes it, so a close can
                // never land while this loop is inside read().
                if (line != null) {
                    try { line.stop(); line.flush(); line.close(); } catch (Exception ignored) {}
                }
            }
        });
    }

    private void startReceive() {
        receiveThread = newDaemon("orphix-voice-receive", () -> {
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

    private static Thread newDaemon(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static final class Speaker {
        final SourceDataLine line;
        long lastTime;
        Speaker(SourceDataLine line) { this.line = line; this.lastTime = System.currentTimeMillis(); }
    }
}
