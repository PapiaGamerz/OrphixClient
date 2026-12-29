package com.orphix.client.voice;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Voice status indicator: whether the microphone is live, muted or deafened, and how many
 * people are in the call. It only appears when a voice backend is genuinely connected, so it
 * never implies a call that is not there.
 *
 * <p>Positioning belongs to the movable HUD ({@code HudElements.VOICE_HUD}); this class only
 * measures and draws itself at a given point.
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

    /** Size in unscaled GUI pixels, or {0, 0} when there is nothing real to show. */
    public static int[] measure(Minecraft mc) {
        if (!active()) return new int[] { 0, 0 };
        int w = Math.max(mc.font.width(statusLine()), mc.font.width(membersLine())) + 12;
        return new int[] { Math.max(96, w), 26 };
    }

    private static String statusLine() {
        VoiceManager vm = VoiceManager.instance();
        if (vm == null) return "VOICE  OFF";
        return "VOICE  " + (vm.isDeafened() ? "DEAFENED" : vm.isMuted() ? "MUTED" : "LIVE");
    }

    private static String membersLine() {
        VoiceManager vm = VoiceManager.instance();
        int members = vm == null ? 0 : vm.activeSpeakers().size() + 1;
        return members + " in call";
    }

    /** Draws the indicator with its top-left corner at (x, y). */
    public static void drawAt(GuiGraphicsExtractor g, int x, int y, float opacity, boolean background) {
        VoiceManager vm = VoiceManager.instance();
        if (vm == null || !vm.isConnected()) return;
        Minecraft mc = Minecraft.getInstance();
        int[] size = measure(mc);
        if (size[0] <= 0) return;
        int a = Math.round(Math.max(0f, Math.min(1f, opacity)) * 255f);
        if (a <= 0) return;

        if (background) {
            g.fill(x, y, x + size[0], y + size[1], (Math.round(a * 0.56f) << 24) | 0x080818);
            g.fill(x, y, x + 2, y + size[1], (a << 24) | (ACCENT & 0xFFFFFF));
        }

        int statusColor = vm.isMuted() || vm.isDeafened() ? RED : GREEN;
        g.text(mc.font, statusLine(), x + 6, y + 4, (a << 24) | (statusColor & 0xFFFFFF), true);
        g.text(mc.font, membersLine(), x + 6, y + 15, (a << 24) | (MUTED_COLOR & 0xFFFFFF), true);
    }

    /** Legacy fixed-corner entry point; the movable HUD element is what the game uses. */
    public static void render(GuiGraphicsExtractor g, int screenW, int screenH) {
        if (!active()) return;
        int[] size = measure(Minecraft.getInstance());
        drawAt(g, screenW - size[0] - 4, 10, 1f, true);
    }
}
