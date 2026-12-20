package com.orphix.client.voice;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Renders voice chat status indicators on the HUD:
 * mic/mute icon, deafen icon, speaking indicator, connected players list.
 */
public final class VoiceHud {

    private static final int ICON_SIZE = 12;
    private static final int PADDING = 4;
    private static final int BG_COLOR = 0x80000000;
    private static final int ACCENT = 0xFF8B5CF6;
    private static final int RED = 0xFFEF4444;
    private static final int GREEN = 0xFF22C55E;
    private static final int WHITE = 0xFFE8E8EC;
    private static final int MUTED_COLOR = 0xFF8B8B9A;

    private VoiceHud() {}

    public static void render(GuiGraphicsExtractor g, int screenW, int screenH) {
        VoiceManager vm = VoiceManager.instance();
        if (vm == null || !vm.isConnected()) return;

        Minecraft mc = Minecraft.getInstance();
        int x = screenW - 120;
        int y = 10;

        // background panel
        g.fill(x - PADDING, y - PADDING, x + 110 + PADDING, y + 20 + PADDING, BG_COLOR);

        g.text(mc.font, "VOICE", x, y, ACCENT, true);
        g.text(mc.font, vm.isMuted() ? "MUTED" : vm.isDeafened() ? "DEAF" : "ON",
            x + 40, y, vm.isMuted() || vm.isDeafened() ? RED : GREEN, true);

        // connected members count
        int members = vm.activeSpeakers().size() + 1;
        g.text(mc.font, members + " in call", x, y + 12, MUTED_COLOR, true);
    }
}
