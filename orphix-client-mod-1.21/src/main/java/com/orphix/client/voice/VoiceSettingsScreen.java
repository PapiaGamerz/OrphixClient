package com.orphix.client.voice;

import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import com.orphix.client.screen.OrphixButton;
import com.orphix.client.screen.OrphixUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * ORPHIX voice settings.
 *
 * <p>Device lists come from the system's real audio mixers and the level meter reads the actual
 * microphone, so this screen tells the truth about the hardware even when no voice server is
 * reachable. The connection line reports the real state and never shows "Connected" otherwise.
 */
public class VoiceSettingsScreen extends Screen {

    private final Screen parent;
    private int px, py, pw, ph;

    public VoiceSettingsScreen(Screen parent) {
        super(Component.literal("ORPHIX Voice Chat"));
        this.parent = parent;
    }

    private static OrphixConfig cfg() { return OrphixConfig.get(); }

    @Override
    protected void init() {
        OrphixConfig c = cfg();
        VoiceManager vm = VoiceManager.instance();

        pw = Math.min(360, width - 20);
        ph = Math.min(236, height - 16);
        px = (width - pw) / 2;
        py = (height - ph) / 2;

        int x = px + 12;
        int cw = pw - 24;
        int half = (cw - 6) / 2;
        int bh = 18;
        int y = py + 40;

        addRenderableWidget(new OrphixButton(x, y, half, bh,
            "Voice: " + (c.voiceEnabled ? "ON" : "OFF"), () -> {
                c.voiceEnabled = !c.voiceEnabled;
                c.save();
                rebuild();
            }).primary(c.voiceEnabled));

        addRenderableWidget(new OrphixButton(x + half + 6, y, half, bh,
            c.pushToTalk ? "Push to Talk" : "Voice Activation", () -> {
                c.pushToTalk = !c.pushToTalk;
                c.save();
                rebuild();
            }).hint(c.pushToTalk ? OrphixClient.pushToTalkKeyName() : null));
        y += bh + 5;

        // microphone
        List<String> mics = VoiceDevices.inputs();
        addRenderableWidget(new OrphixButton(x, y, cw, bh,
            "Mic: " + deviceLabel(c.voiceInputDevice, mics), () -> {
                c.voiceInputDevice = cycle(c.voiceInputDevice, mics);
                c.save();
                if (VoiceDevices.testing()) VoiceDevices.startTest(c.voiceInputDevice);
                rebuild();
            }).active(!mics.isEmpty()).hint(mics.isEmpty() ? "none found" : mics.size() + " found"));
        y += bh + 5;

        // speaker
        List<String> outs = VoiceDevices.outputs();
        addRenderableWidget(new OrphixButton(x, y, cw, bh,
            "Speaker: " + deviceLabel(c.voiceOutputDevice, outs), () -> {
                c.voiceOutputDevice = cycle(c.voiceOutputDevice, outs);
                c.save();
                rebuild();
            }).active(!outs.isEmpty()).hint(outs.isEmpty() ? "none found" : outs.size() + " found"));
        y += bh + 5;

        // volumes
        addRenderableWidget(new OrphixButton(x, y, half, bh,
            "Input " + c.voiceInputVolume + "%", () -> {
                c.voiceInputVolume = c.voiceInputVolume >= 200 ? 0 : c.voiceInputVolume + 25;
                c.save();
                rebuild();
            }));
        addRenderableWidget(new OrphixButton(x + half + 6, y, half, bh,
            "Output " + c.voiceOutputVolume + "%", () -> {
                c.voiceOutputVolume = c.voiceOutputVolume >= 200 ? 0 : c.voiceOutputVolume + 25;
                c.save();
                rebuild();
            }));
        y += bh + 5;

        // microphone test
        addRenderableWidget(new OrphixButton(x, y, half, bh,
            VoiceDevices.testing() ? "Stop mic test" : "Test microphone", () -> {
                if (VoiceDevices.testing()) VoiceDevices.stopTest();
                else VoiceDevices.startTest(c.voiceInputDevice);
                rebuild();
            }).primary(VoiceDevices.testing()));

        boolean live = vm != null && vm.isConnected();
        addRenderableWidget(new OrphixButton(x + half + 6, y, half, bh,
            live ? (vm.isMuted() ? "Unmute" : "Mute") : "Mute",
            () -> { if (vm != null) vm.toggleMute(); rebuild(); }).active(live));
        y += bh + 5;

        // connection
        if (live) {
            addRenderableWidget(new OrphixButton(x, y, half, bh,
                vm.isDeafened() ? "Undeafen" : "Deafen",
                () -> { vm.toggleDeafen(); rebuild(); }));
            addRenderableWidget(new OrphixButton(x + half + 6, y, half, bh, "Disconnect",
                () -> { vm.leaveRoom(); rebuild(); }));
        } else {
            addRenderableWidget(new OrphixButton(x, y, cw, bh, "Connect to voice",
                () -> { if (vm != null) vm.joinRoom((short) 0); rebuild(); })
                .active(vm != null && c.voiceEnabled));
        }

        addRenderableWidget(new OrphixButton(px + pw / 2 - 50, py + ph - 26, 100, bh, "Done", this::onClose)
            .primary(true));
    }

    private void rebuild() {
        clearWidgets();
        init();
    }

    private static String deviceLabel(String chosen, List<String> all) {
        if (chosen == null || chosen.isBlank()) return "System default";
        String s = chosen.length() > 26 ? chosen.substring(0, 24) + ".." : chosen;
        return all.contains(chosen) ? s : s + " (missing)";
    }

    /** Steps to the next device, with "system default" as the first entry. */
    private static String cycle(String current, List<String> all) {
        if (all.isEmpty()) return "";
        int i = all.indexOf(current);
        if (current == null || current.isBlank()) return all.get(0);
        return i < 0 || i >= all.size() - 1 ? "" : all.get(i + 1);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0x90000010, 0xD0000018);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        panel(g, px, py, pw, ph, 0xF00A0A18, 0xFF56359A);
        g.fill(px + 1, py + 1, px + pw - 1, py + 3, ACCENT);

        OrphixUi.logo(g, px + 12, py + 8, 18, 1f);
        OrphixUi.pixelText(g, "VOICE CHAT", px + 36, py + 10, 1, 0xFFFFFFFF);

        super.render(g, mx, my, pt);

        drawStatus(g);
        drawMeter(g);
    }

    /** The real connection state, plus the reason when there is not one. */
    private void drawStatus(GuiGraphics g) {
        VoiceManager vm = VoiceManager.instance();
        String text;
        int color;
        if (vm == null) {
            text = "Voice unavailable — no ORPHIX account linked";
            color = 0xFFFBBF24;
        } else if (vm.isConnected()) {
            text = vm.isTransmitting() ? "Connected — transmitting" : "Connected";
            color = 0xFF22C55E;
        } else {
            text = vm.status();
            color = 0xFFEF4444;
        }
        g.drawString(font, text, px + 12, py + 24, color, false);
    }

    /** Live microphone level, straight from the input line. */
    private void drawMeter(GuiGraphics g) {
        int x = px + 12, w = pw - 24;
        int y = py + ph - 44;
        String err = VoiceDevices.testError();

        if (err != null) {
            g.drawString(font, err, x, y, 0xFFEF4444, false);
            return;
        }
        if (!VoiceDevices.testing()) {
            String hint = cfg().pushToTalk
                ? "Hold " + OrphixClient.pushToTalkKeyName() + " to talk  ·  "
                  + OrphixClient.voiceSettingsKeyName() + " opens this screen"
                : "Voice activation  ·  " + OrphixClient.voiceSettingsKeyName() + " opens this screen";
            g.drawString(font, hint, x, y, MUTED, false);
            return;
        }

        float level = VoiceDevices.level();
        g.fill(x, y, x + w, y + 8, 0xFF1A1A2A);
        int filled = Math.round(w * Math.min(1f, level));
        int color = level > 0.8f ? 0xFFEF4444 : level > 0.08f ? 0xFF22C55E : 0xFF4A4A5A;
        g.fill(x, y, x + filled, y + 8, color);
        g.drawString(font, level > 0.03f ? "Microphone is picking up sound" : "Speak into your microphone",
            x, y - 11, level > 0.03f ? 0xFF22C55E : MUTED, false);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        VoiceDevices.stopTest();
        super.removed();
    }

    @Override
    public void onClose() {
        VoiceDevices.stopTest();
        minecraft.setScreen(parent);
    }
}
