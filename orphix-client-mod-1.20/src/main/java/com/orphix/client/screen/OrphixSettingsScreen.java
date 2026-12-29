package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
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

    private enum Tab { FPS("FPS Boost"), ZOOM("Zoom"), HUD("HUD"), PLAYER("Player"), CLIENT("Client"), PERF("Performance");
        final String label; Tab(String l) { label = l; } }

    private static Tab lastTab = Tab.FPS;
    private final Screen parent;
    private Tab tab = lastTab;
    private int px, py, pw, ph, cx, cy, cw;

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
            case CLIENT -> clientTab();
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
        add(o.graphicsMode().createButton(o, cx, y, half));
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
        // Position and scale are per element now, in the HUD editor; the old corner/scale
        // controls are gone (their config fields remain only as the info panel's defaults).
        toggle(cx, y, half, () -> "Info panel: " + onOff(c.hudEnabled), () -> c.hudEnabled = !c.hudEnabled);
        addRenderableWidget(new OrphixButton(cx + half + 6, y, half, 20, "Edit HUD Layout",
            () -> minecraft.setScreen(new HudEditorScreen(this))).primary(true));
        y += 24;
        toggle(cx, y, half, () -> "FPS: " + onOff(c.hudFps), () -> c.hudFps = !c.hudFps);
        toggle(cx + half + 6, y, half, () -> "Coordinates: " + onOff(c.hudCoords), () -> c.hudCoords = !c.hudCoords);
        y += 24;
        toggle(cx, y, half, () -> "Memory: " + onOff(c.hudMemory), () -> c.hudMemory = !c.hudMemory);
        toggle(cx + half + 6, y, half, () -> "Zoom indicator: " + onOff(c.hudZoom), () -> c.hudZoom = !c.hudZoom);
        y += 24;
        toggle(cx, y, half, () -> "Health HUD: " + onOff(c.healthHud), () -> c.healthHud = !c.healthHud);
        toggle(cx + half + 6, y, half, () -> "Armor HUD: " + onOff(c.armorHud), () -> c.armorHud = !c.armorHud);
        y += 24;
        toggle(cx, y, half, () -> "Potion effects: " + onOff(c.hudPotions), () -> c.hudPotions = !c.hudPotions);
        toggle(cx + half + 6, y, half, () -> "Keystrokes: " + onOff(c.hudKeystrokes), () -> c.hudKeystrokes = !c.hudKeystrokes);
        // Extra read-outs only when the panel is tall enough for more rows.
        if (ph >= 230) {
            y += 24;
            toggle(cx, y, half, () -> "Ping: " + onOff(c.hudPing), () -> c.hudPing = !c.hudPing);
            toggle(cx + half + 6, y, half, () -> "CPS counter: " + onOff(c.hudCps), () -> c.hudCps = !c.hudCps);
            y += 24;
            toggle(cx, y, half, () -> "Direction: " + onOff(c.hudDirection), () -> c.hudDirection = !c.hudDirection);
            toggle(cx + half + 6, y, half,
                () -> "Health: " + ("NUMBER".equals(c.healthMode) ? "Number" : "Hearts"),
                () -> c.healthMode = "NUMBER".equals(c.healthMode) ? "HEARTS" : "NUMBER");
        }
        if (ph >= 272) {
            y += 24;
            toggle(cx, y, half, () -> "Space row: " + onOff(c.hudKeysSpace), () -> c.hudKeysSpace = !c.hudKeysSpace);
            toggle(cx + half + 6, y, half, () -> "Shift/Ctrl row: " + onOff(c.hudKeysModifiers),
                () -> c.hudKeysModifiers = !c.hudKeysModifiers);
            y += 24;
            toggle(cx, y, half, () -> "CPS on keys: " + onOff(c.hudKeysCps), () -> c.hudKeysCps = !c.hudKeysCps);
            toggle(cx + half + 6, y, half, () -> "Armor % text: " + onOff(c.armorDurabilityText),
                () -> c.armorDurabilityText = !c.armorDurabilityText);
        }
    }

    private void playerTab() {
        OrphixConfig c = OrphixConfig.get();
        int y = cy + 4;
        toggle(cx, y, cw, () -> "Show own nameplate (F5): " + onOff(c.showOwnNameplate), () -> c.showOwnNameplate = !c.showOwnNameplate);
        y += 24;
        toggle(cx, y, cw, () -> "ORPHIX badge before names: " + onOff(c.showBadge), () -> c.showBadge = !c.showBadge);
        y += 24;
        int halfW = (cw - 6) / 2;
        toggle(cx, y, halfW, () -> "Player Hearts: " + onOff(c.playerHearts), () -> c.playerHearts = !c.playerHearts);
        toggle(cx + halfW + 6, y, halfW, () -> "Heart Numbers: " + onOff(c.playerHeartsNumber),
            () -> c.playerHeartsNumber = !c.playerHeartsNumber);
        y += 24;
        toggle(cx, y, cw, () -> "Show ORPHIX capes: " + onOff(c.showCape), () -> c.showCape = !c.showCape);
        y += 24;
        toggle(cx, y, cw, () -> "Gamertag in HUD: " + onOff(c.hudWatermark), () -> c.hudWatermark = !c.hudWatermark);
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
        add(o.fov().createButton(o, cx, y, cw));
    }

    // ── drawing ───────────────────────────────────────────────────────────

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        panel(g, px, py, pw, ph, 0xF0121216, 0xFF26262E);
        g.fill(px + 1, py + 1, px + 104, py + ph - 1, 0xFF0F0F13);
        OrphixUi.logo(g, px + 8, py + 8, 20, 1f);
        OrphixUi.pixelText(g, "ORPHIX", px + 33, py + 11, 1, 0xFFFFFFFF);
        g.drawString(font, "Settings", px + 33, py + 20, MUTED, false);
        g.drawString(font, tab.label, cx, py + 12, 0xFFFFFFFF, false);
        g.drawString(font, subtitle(), cx, py + 24, MUTED, false);

        if (tab == Tab.FPS) {
            String rec = "Recommended for this PC: " + FpsPresets.recommended();
            g.drawString(font, rec, cx, cy + 2, ORANGE, false);
        }
        if (tab == Tab.PERF) drawPerformance(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private String subtitle() {
        return switch (tab) {
            case FPS -> "Presets change Minecraft's video settings";
            case ZOOM -> "Key: " + OrphixClient.zoomKeyName() + "  (change it in Controls)";
            case HUD -> "What the ORPHIX HUD shows - editor key: " + OrphixClient.hudEditorKeyName();
            case PLAYER -> "Your name, badge and cape in game";
            case CLIENT -> "Menus and interface";
            case PERF -> "Live numbers from this game session";
        };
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
        g.drawString(font, tip, cx, y + 14, max < 2000 ? 0xFFFBBF24 : 0xFF4ADE80, false);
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
