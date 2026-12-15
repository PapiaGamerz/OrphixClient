package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import com.orphix.client.crosshair.CrosshairSettings;
import com.orphix.client.crosshair.CrosshairStore;
import com.orphix.client.module.Emotes;
import com.orphix.client.module.FpsPresets;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;

import static com.orphix.client.screen.OrphixUi.*;

/** ORPHIX Settings: FPS Boost, Zoom, HUD, Client and Performance. Changes save immediately. */
public class OrphixSettingsScreen extends Screen {

    private enum Tab { FPS("FPS Boost"), ZOOM("Zoom"), HUD("HUD"), PLAYER("Player"), PVP("PVP"), CLIENT("Client"), EMOTES("Emotes"), VOICE("Voice Chat"), PERF("Performance");
        final String label; Tab(String l) { label = l; } }

    private static Tab lastTab = Tab.FPS;
    private final Screen parent;
    private Tab tab = lastTab;
    private int px, py, pw, ph, cx, cy, cw;
    private int capturingEmote = -1;

    public OrphixSettingsScreen(Screen parent) {
        super(Component.literal("ORPHIX Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 20, 460);
        ph = Math.min(height - 20, 280);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int sideW = 104;
        cx = px + sideW + 12;
        cy = py + 40;
        cw = pw - sideW - 24;

        int ty = py + 40;
        for (Tab t : Tab.values()) {
            addRenderableWidget(new OrphixButton(px + 8, ty, sideW - 12, 18, t.label, () -> { tab = t; lastTab = t; rebuildWidgets(); })
                .primary(t == tab));
            ty += 21;
        }
        addRenderableWidget(new OrphixButton(px + 8, py + ph - 26, sideW - 12, 18, "Done", this::onClose));

        switch (tab) {
            case FPS -> fpsTab();
            case ZOOM -> zoomTab();
            case HUD -> hudTab();
            case PLAYER -> playerTab();
            case PVP -> pvpTab();
            case CLIENT -> clientTab();
            case EMOTES -> emotesTab();
            case VOICE -> voiceTab();
            case PERF -> { }
        }
    }

    // ── tabs ──────────────────────────────────────────────────────────────

    private void fpsTab() {
        OrphixConfig c = OrphixConfig.get();
        int bw = (cw - 9) / 4;
        String[] names = FpsPresets.NAMES;
        for (int i = 0; i < names.length; i++) {
            String n = names[i];
            addRenderableWidget(new OrphixButton(cx + i * (bw + 3), cy + 14, bw, 18, n, () -> {
                FpsPresets.apply(minecraft, n);
                rebuildWidgets();
            }).primary(n.equals(c.preset)));
        }
        var o = minecraft.options;
        int half = (cw - 6) / 2, y = cy + 44;
        add(o.renderDistance().createButton(o, cx, y, half));
        add(o.simulationDistance().createButton(o, cx + half + 6, y, half));
        y += 24;
        add(o.entityDistanceScaling().createButton(o, cx, y, half));
        add(o.particles().createButton(o, cx + half + 6, y, half));
        y += 24;
        add(o.graphicsPreset().createButton(o, cx, y, half));
        add(o.cloudStatus().createButton(o, cx + half + 6, y, half));
        y += 24;
        add(o.ambientOcclusion().createButton(o, cx, y, half));
        add(o.enableVsync().createButton(o, cx + half + 6, y, half));
    }

    private void zoomTab() {
        OrphixConfig c = OrphixConfig.get();
        int y = cy + 4;
        toggle(cx, y, cw, () -> "Mode: " + (c.zoomHold ? "Hold to zoom" : "Toggle zoom"), () -> c.zoomHold = !c.zoomHold);
        y += 24;
        addRenderableWidget(new Slider(cx, y, cw, 2, 10, c.zoomLevel, v -> String.format("Zoom level: %.1fx", v), v -> c.zoomLevel = v));
        y += 24;
        toggle(cx, y, cw, () -> "Smooth zoom: " + onOff(c.smoothZoom), () -> c.smoothZoom = !c.smoothZoom);
        y += 24;
        toggle(cx, y, cw, () -> "Scroll to change zoom: " + onOff(c.zoomScroll), () -> c.zoomScroll = !c.zoomScroll);
    }

    private void hudTab() {
        OrphixConfig c = OrphixConfig.get();
        int half = (cw - 6) / 2, y = cy + 4;
        toggle(cx, y, half, () -> "HUD: " + onOff(c.hudEnabled), () -> c.hudEnabled = !c.hudEnabled);
        toggle(cx + half + 6, y, half, () -> "Position: " + c.hudCorner.replace('_', ' ').toLowerCase(), () -> {
            String[] corners = {"TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT"};
            int i = java.util.Arrays.asList(corners).indexOf(c.hudCorner);
            c.hudCorner = corners[(i + 1) % corners.length];
        });
        y += 24;
        toggle(cx, y, half, () -> "FPS: " + onOff(c.hudFps), () -> c.hudFps = !c.hudFps);
        toggle(cx + half + 6, y, half, () -> "Coordinates: " + onOff(c.hudCoords), () -> c.hudCoords = !c.hudCoords);
        y += 24;
        toggle(cx, y, half, () -> "Memory: " + onOff(c.hudMemory), () -> c.hudMemory = !c.hudMemory);
        toggle(cx + half + 6, y, half, () -> "Zoom indicator: " + onOff(c.hudZoom), () -> c.hudZoom = !c.hudZoom);
        y += 24;
        toggle(cx, y, half, () -> "Armor HUD: " + onOff(c.armorHud), () -> c.armorHud = !c.armorHud);
        toggle(cx + half + 6, y, half, () -> "Health HUD: " + onOff(c.healthHud), () -> c.healthHud = !c.healthHud);
        y += 24;
        toggle(cx, y, half, () -> "CPS Counter: " + onOff(c.hudCps), () -> c.hudCps = !c.hudCps);
        toggle(cx + half + 6, y, half, () -> "Ping: " + onOff(c.hudPing), () -> c.hudPing = !c.hudPing);
        y += 24;
        toggle(cx, y, half, () -> "Potion Effects: " + onOff(c.hudPotions), () -> c.hudPotions = !c.hudPotions);
        toggle(cx + half + 6, y, half, () -> "Direction: " + onOff(c.hudDirection), () -> c.hudDirection = !c.hudDirection);
        y += 24;
        toggle(cx, y, half, () -> "Keystrokes: " + onOff(c.hudKeystrokes), () -> c.hudKeystrokes = !c.hudKeystrokes);
        addRenderableWidget(new OrphixButton(cx + half + 6, y, half, 20, "Crosshair Editor...",
            () -> minecraft.setScreen(new CrosshairScreen(this))));
        y += 24;
        addRenderableWidget(new Slider(cx, y, cw, 0.5, 2, c.hudScale, v -> String.format("HUD scale: %d%%", Math.round(v * 100)), v -> c.hudScale = v));
    }

    private void playerTab() {
        OrphixConfig c = OrphixConfig.get();
        int y = cy + 4;
        toggle(cx, y, cw, () -> "Show own nameplate (F5): " + onOff(c.showOwnNameplate), () -> c.showOwnNameplate = !c.showOwnNameplate);
        y += 24;
        toggle(cx, y, cw, () -> "ORPHIX badge before names: " + onOff(c.showBadge), () -> c.showBadge = !c.showBadge);
        y += 24;
        toggle(cx, y, cw, () -> "Show ORPHIX capes: " + onOff(c.showCape), () -> c.showCape = !c.showCape);
        y += 24;
        toggle(cx, y, cw, () -> "Gamertag in HUD: " + onOff(c.hudWatermark), () -> c.hudWatermark = !c.hudWatermark);
    }

    private void pvpTab() {
        OrphixConfig c = OrphixConfig.get();
        int half = (cw - 6) / 2, y = cy + 4;
        toggle(cx, y, cw, () -> "Show Player Hitbox: " + onOff(c.showHitbox), () -> {
            c.showHitbox = !c.showHitbox;
        });
        y += 24;
        toggle(cx, y, cw, () -> "Player Hearts (below names): " + onOff(c.playerHearts), () -> c.playerHearts = !c.playerHearts);
        y += 24;
        toggle(cx, y, cw, () -> "Zoom Enabled: " + onOff(c.zoomEnabled), () -> c.zoomEnabled = !c.zoomEnabled);
        y += 24;
        addRenderableWidget(new OrphixButton(cx, y, cw, 20,
            "Crosshair: " + CrosshairSettings.label(CrosshairStore.get().current.style) + "  —  open editor",
            () -> minecraft.setScreen(new CrosshairScreen(this))).primary(true));
    }

    private void clientTab() {
        OrphixConfig c = OrphixConfig.get();
        int y = cy + 4;
        toggle(cx, y, cw, () -> "ORPHIX main menu: " + onOff(c.customMainMenu), () -> c.customMainMenu = !c.customMainMenu);
        y += 24;
        toggle(cx, y, cw, () -> "ORPHIX loading screen: " + onOff(c.customLoadingScreen), () -> c.customLoadingScreen = !c.customLoadingScreen);
        y += 24;
        var o = minecraft.options;
        add(o.guiScale().createButton(o, cx, y, cw));
        y += 24;
        add(o.menuBackgroundBlurriness().createButton(o, cx, y, cw));
    }

    private void emotesTab() {
        OrphixConfig c = OrphixConfig.get();
        int y = cy + 4;
        toggle(cx, y, cw, () -> "In-game Emotes: " + onOff(c.emotesEnabled), () -> c.emotesEnabled = !c.emotesEnabled);
        addRenderableWidget(new OrphixButton(cx, cy + 151, (cw - 6) / 2, 20, "RESET EMOTE KEYS", () -> {
            c.emoteKeys = new OrphixConfig().emoteKeys;
            c.save(); capturingEmote = -1;
        }));
        addRenderableWidget(new OrphixButton(cx + (cw - 6) / 2 + 6, cy + 151, (cw - 6) / 2, 20, "PREVIEW WAVE", () -> Emotes.preview(0)));
    }

    private void voiceTab() {
        OrphixConfig c = OrphixConfig.get();
        int y = cy + 4;
        toggle(cx, y, cw, () -> "Voice Chat: " + onOff(c.voiceEnabled), () -> c.voiceEnabled = !c.voiceEnabled);
        y += 23;
        toggle(cx, y, cw, () -> "Mode: " + (c.pushToTalk ? "Push to Talk" : "Voice Activation"), () -> c.pushToTalk = !c.pushToTalk);
        y += 23;
        var vm = com.orphix.client.voice.VoiceManager.instance();
        if (vm != null && vm.isConnected()) {
            toggle(cx, y, cw, () -> vm.isMuted() ? "Unmute" : "Mute", vm::toggleMute);
            y += 23;
            toggle(cx, y, cw, () -> vm.isDeafened() ? "Undeafen" : "Deafen", vm::toggleDeafen);
        }
    }

    // ── drawing ───────────────────────────────────────────────────────────

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        panel(g, px, py, pw, ph, 0xF00A0A1A, 0xFF1E1E3A);
        g.fill(px + 1, py + 1, px + 104, py + ph - 1, 0xFF080818);
        OrphixUi.logo(g, px + 8, py + 8, 20, 1f);
        OrphixUi.pixelText(g, "ORPHIX", px + 33, py + 11, 1, 0xFFFFFFFF);
        g.drawString(font, "Settings", px + 33, py + 20, MUTED, false);
        g.drawString(font, tab.label, cx, py + 12, 0xFFFFFFFF, false);
        g.drawString(font, subtitle(), cx, py + 24, MUTED, false);

        if (tab == Tab.FPS) {
            String rec = "Recommended for this PC: " + FpsPresets.recommended();
            g.drawString(font, rec, cx, cy + 2, ACCENT, false);
        }
        if (tab == Tab.EMOTES) drawEmotes(g);
        if (tab == Tab.PERF) drawPerformance(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private String subtitle() {
        return switch (tab) {
            case FPS -> "Presets change Minecraft's video settings";
            case ZOOM -> "Key: " + OrphixClient.zoomKeyName() + "  (change it in Controls)";
            case HUD -> "What the ORPHIX HUD shows in game";
            case PLAYER -> "Your name, badge and cape in game";
            case PVP -> "Hitbox, hearts, zoom and crosshair for PVP";
            case CLIENT -> "Menus and interface";
            case EMOTES -> capturingEmote >= 0 ? "Press a number key for this emote · Esc cancels" : "Click a shortcut to change it · Shift+1 is FREE Wave";
            case VOICE -> "Talk with other ORPHIX players — key: M to mute";
            case PERF -> "Live numbers from this game session";
        };
    }

    private void drawEmotes(GuiGraphics g) {
        g.drawString(font, "Keybinds (hold Shift + number in game):", cx, cy + 32, MUTED, false);
        String[] names = Emotes.names();
        int bw = (cw - 6) / 2;
        for (int i = 0; i < names.length; i++) {
            int col = i / 5, row = i % 5;
            int x = cx + col * (bw + 6), y = cy + 46 + row * 20;
            panel(g, x, y, bw, 17, SURFACE, BORDER);
            String key = (capturingEmote == i ? "[PRESS]" : "Shift+" + keyDigit(OrphixConfig.get().emoteKeys[i]));
            g.drawString(font, key, x + 6, y + 5, ACCENT, false);
            g.drawString(font, names[i], x + 58, y + 5, 0xFFE8E8EC, false);
        }
    }

    private static String keyDigit(int key) { return key == org.lwjgl.glfw.GLFW.GLFW_KEY_0 ? "0" : String.valueOf(key - org.lwjgl.glfw.GLFW.GLFW_KEY_1 + 1); }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        double mx = event.x(), my = event.y();
        if (tab != Tab.EMOTES || event.button() != 0) return false;
        int bw = (cw - 6) / 2;
        for (int i = 0; i < 10; i++) {
            int col = i / 5, row = i % 5, x = cx + col * (bw + 6), y = cy + 46 + row * 20;
            if (mx >= x && mx <= x + bw && my >= y && my <= y + 17) { capturingEmote = i; return true; }
        }
        return false;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (capturingEmote >= 0) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { capturingEmote = -1; return true; }
            if (key >= org.lwjgl.glfw.GLFW.GLFW_KEY_0 && key <= org.lwjgl.glfw.GLFW.GLFW_KEY_9) {
                OrphixConfig c = OrphixConfig.get();
                for (int i = 0; i < c.emoteKeys.length; i++) if (i != capturingEmote && c.emoteKeys[i] == key) return true;
                c.emoteKeys[capturingEmote] = key; c.save(); capturingEmote = -1;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private void drawPerformance(GuiGraphics g) {
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024), max = rt.maxMemory() / (1024 * 1024);
        int fps = minecraft.getFps();
        String[][] stats = {
            {"FPS", String.valueOf(fps)},
            {"FRAME TIME", fps > 0 ? String.format("%.1f ms", 1000.0 / fps) : "-"},
            {"MEMORY", used + " / " + max + " MB"},
            {"CPU THREADS", String.valueOf(rt.availableProcessors())},
        };
        int bw = (cw - 6) / 2;
        for (int i = 0; i < stats.length; i++) {
            int x = cx + (i % 2) * (bw + 6), y = cy + 4 + (i / 2) * 44;
            panel(g, x, y, bw, 38, SURFACE, BORDER);
            g.drawString(font, stats[i][0], x + 8, y + 7, MUTED, false);
            g.drawString(font, stats[i][1], x + 8, y + 21, 0xFFFFFFFF, false);
        }
        int y = cy + 98;
        g.drawString(font, "Java " + Runtime.version().feature() + "  ·  render distance " + minecraft.options.renderDistance().get()
            + " chunks", cx, y, MUTED, false);
        String tip = max < 2000 ? "Low memory: use the Low or Ultra Low preset." :
            minecraft.options.renderDistance().get() > 12 && fps < 50 ? "Tip: lower render distance for higher FPS." :
            "Everything looks fine.";
        g.drawString(font, tip, cx, y + 14, max < 2000 ? 0xFFFBBF24 : 0xFFA78BFA, false);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private void add(AbstractWidget w) { addRenderableWidget(w); }

    private void toggle(int x, int y, int w, Supplier<String> label, Runnable flip) {
        OrphixButton[] ref = new OrphixButton[1];
        ref[0] = new OrphixButton(x, y, w, 20, label.get(), () -> {
            flip.run();
            OrphixConfig.get().save();
            ref[0].setMessage(Component.literal(label.get()));
        });
        addRenderableWidget(ref[0]);
    }

    private static String onOff(boolean b) { return b ? "ON" : "OFF"; }

    @Override
    public void onClose() {
        OrphixConfig.get().save();
        minecraft.options.save();
        minecraft.setScreen(parent);
    }

    /** Slider over [min, max] that saves the config when released. */
    private static final class Slider extends AbstractSliderButton {
        private final double min, max;
        private final DoubleFunction<String> label;
        private final Consumer<Double> set;

        Slider(int x, int y, int w, double min, double max, double v, DoubleFunction<String> label, Consumer<Double> set) {
            super(x, y, w, 20, Component.literal(label.apply(v)), (v - min) / (max - min));
            this.min = min; this.max = max; this.label = label; this.set = set;
        }
        private double real() { return min + value * (max - min); }
        @Override protected void updateMessage() { setMessage(Component.literal(label.apply(real()))); }
        @Override protected void applyValue() { set.accept(real()); OrphixConfig.get().save(); }
    }
}
