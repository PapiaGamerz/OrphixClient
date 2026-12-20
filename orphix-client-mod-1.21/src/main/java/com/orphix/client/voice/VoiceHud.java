package com.orphix.client.voice;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Voice status indicator: whether the microphone is live, muted or deafened, and how many
 * people are in the call. It only appears when a voice backend is genuinely connected, so it
 * never implies a call that is not there.
 */
public final class VoiceHud {

    private static final int ACCENT = 0xFF8B5CF6;
    private static final int RED = 0xFFEF4444;
    private static final int GREEN = 0xFF22C55E;
    private static final int MUTED_COLOR = 0xFF8B8B9A;

    private VoiceHud() {}

    /** True only when a voice backend is actually connected. */
    public static boolean active() {
        VoiceManager vm = VoiceManager.instance();
        return vm != null && vm.isConnected();
    }

    public static int[] measure(Minecraft mc) {
        if (!active()) return new int[] { 0, 0 };
        return new int[] { Math.max(96, mc.font.width(statusLine()) + 12), 26 };
    }

    private static String statusLine() {
        VoiceManager vm = VoiceManager.instance();
        if (vm == null) return "VOICE  OFF";
        return "VOICE  " + (vm.isDeafened() ? "DEAFENED" : vm.isMuted() ? "MUTED" : "LIVE");
    }

    /** Draws the indicator with its top-left corner at (x, y). */
    public static void drawAt(GuiGraphics g, int x, int y, float opacity) {
        VoiceManager vm = VoiceManager.instance();
        if (vm == null || !vm.isConnected()) return;
        Minecraft mc = Minecraft.getInstance();
        int[] size = measure(mc);
        int a = Math.round(Math.max(0f, Math.min(1f, opacity)) * 255f);

        g.fill(x, y, x + size[0], y + size[1], (Math.round(a * 0.56f) << 24) | 0x080818);
        g.fill(x, y, x + 2, y + size[1], (a << 24) | (ACCENT & 0xFFFFFF));

        int statusColor = vm.isMuted() || vm.isDeafened() ? RED : GREEN;
        g.drawString(mc.font, statusLine(), x + 6, y + 4, (a << 24) | (statusColor & 0xFFFFFF), true);

        int members = vm.activeSpeakers().size() + 1;
        g.drawString(mc.font, members + (members == 1 ? " in call" : " in call"),
            x + 6, y + 15, (a << 24) | (MUTED_COLOR & 0xFFFFFF), true);
    }

    /** Legacy entry point: draws at the saved HUD slot. */
    public static void render(GuiGraphics g, int screenW, int screenH) {
        if (!active()) return;
        drawAt(g, screenW - 126, 10, 1f);
    }
}
