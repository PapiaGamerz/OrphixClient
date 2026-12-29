package com.orphix.client.voice;

import com.orphix.client.OrphixConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Voice chat settings: input device, volume, push-to-talk, voice activation threshold.
 */
public class VoiceSettingsScreen extends Screen {

    private static final int BG = 0xE0111114;
    private static final int PANEL = 0xFF1A1A1F;
    private static final int ORANGE = 0xFF8B5CF6;
    private static final int TEXT = 0xFFE8E8EC;
    private static final int DIM = 0xFF8B8B9A;

    private final Screen parent;

    public VoiceSettingsScreen(Screen parent) {
        super(Component.literal("ORPHIX Voice Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int y = 50;

        OrphixConfig cfg = OrphixConfig.get();
        VoiceManager vm = VoiceManager.instance();

        // Voice enabled toggle
        addRenderableWidget(Button.builder(
            Component.literal("Voice Chat: " + (cfg.voiceEnabled ? "ON" : "OFF")),
            b -> {
                cfg.voiceEnabled = !cfg.voiceEnabled;
                b.setMessage(Component.literal("Voice Chat: " + (cfg.voiceEnabled ? "ON" : "OFF")));
                cfg.save();
            }).bounds(cx - 100, y, 200, 20).build());
        y += 26;

        // Push to talk vs voice activation
        addRenderableWidget(Button.builder(
            Component.literal("Mode: " + (cfg.pushToTalk ? "Push to Talk" : "Voice Activation")),
            b -> {
                cfg.pushToTalk = !cfg.pushToTalk;
                b.setMessage(Component.literal("Mode: " + (cfg.pushToTalk ? "Push to Talk" : "Voice Activation")));
                cfg.save();
            }).bounds(cx - 100, y, 200, 20).build());
        y += 26;

        // Mute toggle
        if (vm != null && vm.isConnected()) {
            addRenderableWidget(Button.builder(
                Component.literal(vm.isMuted() ? "Unmute" : "Mute"),
                b -> { vm.toggleMute(); b.setMessage(Component.literal(vm.isMuted() ? "Unmute" : "Mute")); }
            ).bounds(cx - 100, y, 95, 20).build());

            addRenderableWidget(Button.builder(
                Component.literal(vm.isDeafened() ? "Undeafen" : "Deafen"),
                b -> { vm.toggleDeafen(); b.setMessage(Component.literal(vm.isDeafened() ? "Undeafen" : "Deafen")); }
            ).bounds(cx + 5, y, 95, 20).build());
            y += 26;

            // Disconnect button
            addRenderableWidget(Button.builder(
                Component.literal("Disconnect Voice"),
                b -> { vm.leaveRoom(); onClose(); }
            ).bounds(cx - 100, y, 200, 20).build());
            y += 26;
        } else if (vm != null) {
            addRenderableWidget(Button.builder(
                Component.literal("Connect to Voice"),
                b -> { vm.joinRoom((short) 0); onClose(); }
            ).bounds(cx - 100, y, 200, 20).build());
            y += 26;
        }

        // Back button
        addRenderableWidget(Button.builder(
            Component.literal("Done"),
            b -> onClose()
        ).bounds(cx - 100, y + 10, 200, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g) {
        g.fill(0, 0, width, height, BG);
        int pw = 240;
        int ph = 220;
        int px = (width - pw) / 2;
        int py = 30;
        g.fill(px, py, px + pw, py + ph, PANEL);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.drawCenteredString(font, Component.literal("ORPHIX Voice Chat"), width / 2, 36, ORANGE);
        VoiceManager vm = VoiceManager.instance();
        String status = vm == null ? "Voice unavailable" : vm.status();
        g.drawCenteredString(font, Component.literal(status), width / 2, 226, DIM);
        super.render(g, mx, my, pt);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
