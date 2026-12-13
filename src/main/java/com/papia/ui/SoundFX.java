package com.papia.ui;

import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

public final class SoundFX {
    private static Clip clickClip, hoverClip, launchClip;
    private static boolean enabled = true;

    private SoundFX() {}

    public static void init() {
        try {
            clickClip = makeClip(880, 0.04, 0.3);
            hoverClip = makeClip(1200, 0.025, 0.12);
            launchClip = makeClip(523, 0.15, 0.4);
        } catch (Exception e) {
            System.err.println("[SoundFX] init failed: " + e.getMessage());
        }
    }

    public static void setEnabled(boolean on) { enabled = on; }

    public static void click() { play(clickClip); }
    public static void hover() { play(hoverClip); }
    public static void launch() { play(launchClip); }

    private static void play(Clip clip) {
        if (!enabled || clip == null) return;
        try {
            clip.stop();
            clip.setFramePosition(0);
            clip.start();
        } catch (Exception ignored) {}
    }

    private static Clip makeClip(double freq, double durationSec, double volume) throws Exception {
        int sampleRate = 44100;
        int samples = (int) (sampleRate * durationSec);
        byte[] buf = new byte[samples * 2];
        for (int i = 0; i < samples; i++) {
            double t = (double) i / sampleRate;
            double env = 1.0 - (t / durationSec);
            env = env * env;
            double val = Math.sin(2 * Math.PI * freq * t) * env * volume;
            short s = (short) (val * Short.MAX_VALUE);
            buf[i * 2] = (byte) (s & 0xff);
            buf[i * 2 + 1] = (byte) ((s >> 8) & 0xff);
        }
        AudioFormat fmt = new AudioFormat(sampleRate, 16, 1, true, false);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        AudioSystem.write(new AudioInputStream(
            new ByteArrayInputStream(buf), fmt, samples), AudioFileFormat.Type.WAVE, baos);
        Clip clip = AudioSystem.getClip();
        clip.open(AudioSystem.getAudioInputStream(new ByteArrayInputStream(baos.toByteArray())));
        return clip;
    }
}
