package com.orphix.client.voice;

import com.orphix.client.OrphixClient;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.util.ArrayList;
import java.util.List;

/**
 * Real audio devices reported by the system, plus a microphone level meter.
 *
 * <p>The meter opens the chosen input line and reports its actual amplitude, so a player can
 * tell whether their microphone works without needing a voice server to be running.
 *
 * <p>Shared by every mod version; plain threads only, because the 1.20.1 build
 * runs on Java 17 where virtual threads do not exist.
 */
public final class VoiceDevices {

    /** The capture format the voice system uses. */
    static final AudioFormat FORMAT = new AudioFormat(24000, 16, 1, true, false);

    private static volatile Thread testThread;
    private static volatile float level;       // 0..1
    private static volatile String testError;

    private VoiceDevices() {}

    /** Microphones the system can actually capture from, in its own order. */
    public static List<String> inputs() { return devices(TargetDataLine.class); }

    /** Output devices that can play the voice format. */
    public static List<String> outputs() { return devices(SourceDataLine.class); }

    private static List<String> devices(Class<?> lineType) {
        List<String> out = new ArrayList<>();
        DataLine.Info info = new DataLine.Info(
            lineType == TargetDataLine.class ? TargetDataLine.class : SourceDataLine.class, FORMAT);
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer mixer = AudioSystem.getMixer(mi);
                if (mixer.isLineSupported(info)) {
                    String name = mi.getName();
                    if (name != null && !name.isBlank() && !out.contains(name)) out.add(name);
                }
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** Finds the mixer whose name matches, or null to let the system choose. */
    static Mixer.Info mixerNamed(String name) {
        if (name == null || name.isBlank()) return null;
        for (Mixer.Info mi : AudioSystem.getMixerInfo())
            if (name.equals(mi.getName())) return mi;
        return null;
    }

    static TargetDataLine openMicrophone(String deviceName) throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        Mixer.Info mi = mixerNamed(deviceName);
        TargetDataLine line = mi != null
            ? (TargetDataLine) AudioSystem.getMixer(mi).getLine(info)
            : AudioSystem.getTargetDataLine(FORMAT);
        line.open(FORMAT, VoiceManager.FRAME_BYTES * 4);
        return line;
    }

    static SourceDataLine openSpeaker(String deviceName) throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, FORMAT);
        Mixer.Info mi = mixerNamed(deviceName);
        SourceDataLine line = mi != null
            ? (SourceDataLine) AudioSystem.getMixer(mi).getLine(info)
            : AudioSystem.getSourceDataLine(FORMAT);
        line.open(FORMAT, VoiceManager.FRAME_BYTES * 4);
        return line;
    }

    // -- microphone test ----------------------------------------------------

    public static boolean testing() { return testThread != null && testThread.isAlive(); }
    public static float level() { return level; }
    public static String testError() { return testError; }

    /** Starts reading the chosen microphone and publishing its live level. */
    public static void startTest(String deviceName) {
        stopTest();
        testError = null;
        level = 0f;
        Thread t = new Thread(() -> {
            TargetDataLine line = null;
            try {
                line = openMicrophone(deviceName);
                line.start();
                byte[] buf = new byte[960 * 2];
                while (!Thread.currentThread().isInterrupted()) {
                    int read = line.read(buf, 0, buf.length);
                    if (read <= 0) continue;
                    long peak = 0;
                    for (int i = 0; i + 1 < read; i += 2) {
                        int sample = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
                        peak = Math.max(peak, Math.abs(sample));
                    }
                    // ease downward so the bar reads smoothly instead of flickering
                    float now = Math.min(1f, peak / 32767f);
                    level = now > level ? now : level * 0.8f + now * 0.2f;
                }
            } catch (LineUnavailableException e) {
                testError = "Microphone is unavailable or in use by another app";
                OrphixClient.LOG.warn("Microphone test failed", e);
            } catch (Exception e) {
                testError = e.getClass().getSimpleName();
            } finally {
                if (line != null) { try { line.stop(); line.close(); } catch (Exception ignored) { } }
                level = 0f;
            }
        }, "orphix-mic-test");
        t.setDaemon(true);
        testThread = t;
        t.start();
    }

    public static void stopTest() {
        Thread t = testThread;
        if (t != null) {
            t.interrupt();
            testThread = null;
        }
        level = 0f;
    }
}
