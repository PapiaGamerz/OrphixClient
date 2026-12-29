package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import com.orphix.client.hud.HudElements;
import com.orphix.client.hud.HudLayout;
import com.orphix.client.hud.OrphixHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX HUD editor (Feather-style usability, original ORPHIX branding).
 *
 * <p>Opens as a proper screen above the game: the world stays visible under a light dim,
 * every element is drawn by its real render code (or a clearly labelled placeholder when it
 * has nothing real to show), and the live HUD is suppressed so nothing draws twice.
 * Elements can be selected, dragged, corner-resized, snapped to edges/centre/other
 * elements/an optional grid, and tuned with Scale/Opacity/X/Y controls. Save persists the
 * layout; Cancel restores the exact snapshot taken when the editor opened.
 *
 * <p>Render order matters: elements, selection chrome and the sidebar panel are drawn
 * first and the widgets LAST. The previous version called {@code super.render} first and
 * then painted the opaque sidebar over every button, so the controls were invisible.
 */
public class HudEditorScreen extends Screen {

    private final Screen parent;

    private record Box(HudElements.Element el, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Box> boxes = new ArrayList<>();
    /** Own widget list: Screen.renderables is private in this version. */
    private final List<Renderable> widgets = new ArrayList<>();
    private String selected;
    private String dragging;
    private String resizing;
    private double grabX, grabY;
    private int dragW, dragH;
    private double resizeStartDist;
    private float resizeStartScale;
    private int guideX = -1, guideY = -1;
    private String toast;
    private long toastUntil;

    /** Snapshot for Cancel: layout plus the config toggles the editor can flip. */
    private HudLayout snapshot;
    private boolean[] configSnapshot;

    private static final int SIDE_W = 136;
    private static final int SNAP = 6;
    private static final int GRID = 8;
    private static final int LIST_Y = 26;
    private static final int ROW_H = 17;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("ORPHIX HUD Editor"));
        this.parent = parent;
    }

    private HudLayout layout() { return HudLayout.get(); }

    private HudLayout.Slot sel() {
        return selected == null ? null : layout().slot(selected);
    }

    private HudElements.Element selElement() {
        return selected == null ? null : HudElements.byId(selected);
    }

    @Override
    protected void init() {
        OrphixHud.editorOpen = true;
        if (snapshot == null) {
            snapshot = layout().snapshot();
            OrphixConfig c = OrphixConfig.get();
            configSnapshot = new boolean[HudElements.ALL.size()];
            for (int i = 0; i < HudElements.ALL.size(); i++)
                configSnapshot[i] = HudElements.ALL.get(i).enabled(c);
        }
        if (selected == null) selected = HudElements.HEALTH;
        buildControls();
    }

    // ── controls ──────────────────────────────────────────────────────────

    private <T extends net.minecraft.client.gui.components.AbstractWidget> T addWidget(T w) {
        widgets.add(w);
        return addRenderableWidget(w);
    }

    private void buildControls() {
        clearWidgets();
        widgets.clear();
        stepperRows.clear();
        int x = 6, bw = SIDE_W - 12, bh = 15;
        HudLayout.Slot s = sel();
        HudElements.Element el = selElement();
        int cy = LIST_Y + HudElements.ALL.size() * ROW_H + 8;

        if (s != null && el != null) {
            cy = stepper(x, cy, bw, bh, "Scale", String.format("%.2fx", s.scale),
                () -> adjustScale(-0.05f), () -> adjustScale(0.05f));
            cy = stepper(x, cy, bw, bh, "Opacity", Math.round(s.opacity * 100) + "%",
                () -> adjustOpacity(-0.05f), () -> adjustOpacity(0.05f));
            Box b = boxFor(selected);
            cy = stepper(x, cy, bw, bh, "X", b == null ? "-" : String.valueOf(b.x),
                () -> nudge(-1, 0), () -> nudge(1, 0));
            cy = stepper(x, cy, bw, bh, "Y", b == null ? "-" : String.valueOf(b.y),
                () -> nudge(0, -1), () -> nudge(0, 1));

            int half = (bw - 4) / 2;
            addWidget(new OrphixButton(x, cy, half, bh,
                "BG " + (s.background ? "ON" : "OFF"), () -> {
                    s.background = !s.background; custom(); buildControls();
                }).primary(s.background));
            addWidget(new OrphixButton(x + half + 4, cy, half, bh,
                s.locked ? "LOCKED" : "UNLOCKED", () -> {
                    s.locked = !s.locked; buildControls();
                }).primary(s.locked));
            cy += bh + 3;
            addWidget(new OrphixButton(x, cy, half, bh,
                "GRID " + (layout().gridSnap ? "ON" : "OFF"), () -> {
                    layout().gridSnap = !layout().gridSnap; buildControls();
                }).primary(layout().gridSnap));
            addWidget(new OrphixButton(x + half + 4, cy, half, bh, "RESET THIS", () -> {
                HudLayout.Slot d = HudLayout.defaults().slot(selected);
                s.x = d.x; s.y = d.y; s.scale = d.scale; s.opacity = d.opacity;
                s.background = d.background; s.locked = false;
                custom(); buildControls(); say("Element reset");
            }));
            cy += bh + 3;

            if (HudElements.KEYSTROKES.equals(selected)) {
                OrphixConfig kc = OrphixConfig.get();
                addWidget(new OrphixButton(x, cy, half, bh,
                    "SPACE " + (kc.hudKeysSpace ? "ON" : "OFF"), () -> {
                        kc.hudKeysSpace = !kc.hudKeysSpace; kc.save(); buildControls();
                    }));
                addWidget(new OrphixButton(x + half + 4, cy, half, bh,
                    "CPS " + (kc.hudKeysCps ? "ON" : "OFF"), () -> {
                        kc.hudKeysCps = !kc.hudKeysCps; kc.save(); buildControls();
                    }));
                cy += bh + 3;
            }
            if (HudElements.HEALTH.equals(selected)) {
                OrphixConfig kc = OrphixConfig.get();
                addWidget(new OrphixButton(x, cy, bw, bh,
                    "HEALTH: " + ("HEARTS".equals(kc.healthMode) ? "HEARTS" : "NUMBER")
                        + (kc.healthShowNumber ? " + NUM" : ""), () -> {
                        if ("HEARTS".equals(kc.healthMode) && !kc.healthShowNumber) kc.healthShowNumber = true;
                        else if ("HEARTS".equals(kc.healthMode)) { kc.healthMode = "NUMBER"; kc.healthShowNumber = false; }
                        else kc.healthMode = "HEARTS";
                        kc.save(); buildControls();
                    }));
                cy += bh + 3;
            }
        }

        // presets + actions pinned to the bottom of the sidebar
        int by = height - 6 - bh;
        int half = (bw - 4) / 2;
        addWidget(new OrphixButton(x, by, half, bh, "CANCEL", this::cancel));
        addWidget(new OrphixButton(x + half + 4, by, half, bh, "SAVE", this::saveAndClose)
            .primary(true));
        by -= bh + 3;
        addWidget(new OrphixButton(x, by, bw, bh, "RESET ALL", () -> {
            layout().copyFrom(HudLayout.defaults());
            buildControls(); say("Layout reset - Save to keep");
        }));
        String[] presets = { "Orphix Default", "PvP", "Survival", "Minimal", "Performance" };
        for (int i = presets.length - 1; i >= 0; i--) {
            final String p = presets[i];
            by -= bh + 3;
            if (by < cy + 4) break;   // small window: presets yield to element controls
            addWidget(new OrphixButton(x, by, bw, bh, p.toUpperCase(), () -> {
                layout().copyFrom(HudLayout.preset(p));
                buildControls(); say(p + " preset - Save to keep");
            }).primary(p.equals(layout().preset)));
        }
    }

    /** Label row with - / value / + buttons. Returns the next y. */
    private int stepper(int x, int y, int bw, int bh, String label, String value,
                        Runnable minus, Runnable plus) {
        int btn = 18;
        addWidget(new OrphixButton(x + bw - btn * 2 - 4, y, btn, bh, "-", minus));
        addWidget(new OrphixButton(x + bw - btn, y, btn, bh, "+", plus));
        // label + value are drawn in drawSidebar at the same rows
        stepperRows.add(new String[] { label, value, String.valueOf(y) });
        return y + bh + 3;
    }

    private final List<String[]> stepperRows = new ArrayList<>();

    private void custom() { layout().preset = "Custom"; }

    private void adjustScale(float d) {
        HudLayout.Slot s = sel();
        if (s == null || s.locked) return;
        s.scale = Math.max(0.5f, Math.min(2f, s.scale + d));
        custom(); buildControls();
    }

    private void adjustOpacity(float d) {
        HudLayout.Slot s = sel();
        if (s == null) return;
        s.opacity = Math.max(0.1f, Math.min(1f, s.opacity + d));
        custom(); buildControls();
    }

    private void nudge(int dx, int dy) {
        HudLayout.Slot s = sel();
        Box b = selected == null ? null : boxFor(selected);
        if (s == null || b == null || s.locked) return;
        s.x = HudLayout.fraction(b.x + dx, b.w, width, 4);
        s.y = HudLayout.fraction(b.y + dy, b.h, height, 4);
        custom(); buildControls();
    }

    private void say(String message) {
        toast = message;
        toastUntil = System.currentTimeMillis() + 1800;
    }

    private void saveAndClose() {
        layout().clamp();
        layout().save();
        OrphixConfig.get().save();
        snapshot = null;
        OrphixHud.editorOpen = false;
        minecraft.setScreen(parent);
    }

    private void cancel() {
        if (snapshot != null) {
            layout().copyFrom(snapshot);
            OrphixConfig c = OrphixConfig.get();
            for (int i = 0; i < HudElements.ALL.size(); i++)
                HudElements.ALL.get(i).setEnabled(c, configSnapshot[i]);
            c.save();
            snapshot = null;
        }
        OrphixHud.editorOpen = false;
        minecraft.setScreen(parent);
    }

    // ── rendering ─────────────────────────────────────────────────────────

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // keep the world visible so the HUD is judged against real gameplay
        g.fill(0, 0, width, height, 0x5C000014);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Minecraft mc = this.minecraft;
        if (mc == null) return;

        if (layout().gridSnap) drawGrid(g);

        // every element, including disabled/invisible ones (labelled placeholders),
        // so hearts/armor/potions can always be placed
        boxes.clear();
        for (HudElements.Element el : HudElements.ALL) {
            int[] r = OrphixHud.drawElement(g, mc, el, true);
            if (r[2] <= 0) continue;
            boxes.add(new Box(el, r[0], r[1], r[2], r[3]));
        }

        for (Box b : boxes) {
            boolean isSel = b.el.id.equals(selected);
            boolean hover = b.contains(mouseX, mouseY);
            boolean on = b.el.enabled(OrphixConfig.get());
            int border = isSel ? ACCENT : hover ? 0xB0B07CFF : on ? 0x50FFFFFF : 0x30FF6B6B;
            outline(g, b.x - 2, b.y - 2, b.w + 4, b.h + 4, border);
            if (isSel) {
                handle(g, b.x - 2, b.y - 2);
                handle(g, b.x + b.w - 2, b.y - 2);
                handle(g, b.x - 2, b.y + b.h - 2);
                handle(g, b.x + b.w - 2, b.y + b.h - 2);
                String tag = b.el.label + (layout().slot(b.el.id).locked ? " (locked)" : "");
                g.drawString(font, tag, b.x, Math.max(2, b.y - 12), 0xFFFFFFFF, true);
            }
        }

        if (guideX >= 0) g.fill(guideX, 0, guideX + 1, height, 0x90B07CFF);
        if (guideY >= 0) g.fill(0, guideY, width, guideY + 1, 0x90B07CFF);

        drawSidebar(g, mouseX, mouseY);
        drawToast(g);

        // widgets LAST so buttons are never painted over by the sidebar panel
        for (Renderable r : widgets) r.render(g, mouseX, mouseY, partialTick);
    }

    private void drawGrid(GuiGraphics g) {
        for (int x = SIDE_W + (GRID - SIDE_W % GRID); x < width; x += GRID)
            g.fill(x, 0, x + 1, height, 0x14FFFFFF);
        for (int y = GRID; y < height; y += GRID)
            g.fill(SIDE_W, y, width, y + 1, 0x14FFFFFF);
    }

    private void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void handle(GuiGraphics g, int x, int y) {
        g.fill(x - 2, y - 2, x + 4, y + 4, ACCENT);
        g.fill(x - 1, y - 1, x + 3, y + 3, 0xFFFFFFFF);
    }

    private Box boxFor(String id) {
        for (Box b : boxes) if (b.el.id.equals(id)) return b;
        return null;
    }

    private void drawSidebar(GuiGraphics g, int mouseX, int mouseY) {
        panel(g, 0, 0, SIDE_W, height, 0xF0070714, 0xFF2A1C52);
        OrphixUi.logo(g, 6, 5, 14, 1f);
        OrphixUi.pixelText(g, "HUD EDITOR", 24, 7, 1, 0xFFFFFFFF);
        g.drawString(font, "Drag - corners resize", 6, 17, MUTED, false);

        OrphixConfig c = OrphixConfig.get();
        int y = LIST_Y;
        for (HudElements.Element el : HudElements.ALL) {
            boolean on = el.enabled(c);
            boolean isSel = el.id.equals(selected);
            boolean hover = mouseX >= 4 && mouseX < SIDE_W - 4 && mouseY >= y && mouseY < y + ROW_H - 1;
            if (isSel) g.fill(4, y, SIDE_W - 4, y + ROW_H - 1, 0xFF2A1C52);
            else if (hover) g.fill(4, y, SIDE_W - 4, y + ROW_H - 1, 0x40B07CFF);
            if (isSel) g.fill(4, y, 6, y + ROW_H - 1, ACCENT);
            g.drawString(font, el.label, 10, y + 4, on ? TEXT : 0xFF8A8AA0, false);
            // ON/OFF pill
            int pw = 26, px = SIDE_W - 4 - pw;
            g.fill(px, y + 2, px + pw, y + ROW_H - 3, on ? 0xFF14532D : 0xFF3A1520);
            String t = on ? "ON" : "OFF";
            g.drawString(font, t, px + (pw - font.width(t)) / 2, y + 4,
                on ? 0xFF4ADE80 : 0xFFF87171, false);
            y += ROW_H;
        }

        for (String[] row : stepperRows) {
            int ry = Integer.parseInt(row[2]);
            g.drawString(font, row[0], 6, ry + 4, MUTED, false);
            g.drawString(font, row[1], 52, ry + 4, TEXT, false);
        }

        if (height >= 330) {
            g.drawString(font, "Wheel: scale  Arrows: move", 6, height - 122, MUTED, false);
            g.drawString(font, "G grid  L lock  Esc cancel", 6, height - 112, MUTED, false);
        }
    }

    private void drawToast(GuiGraphics g) {
        if (toast == null || System.currentTimeMillis() > toastUntil) return;
        int w = font.width(toast) + 16;
        int x = (width + SIDE_W - w) / 2, y = 8;
        panel(g, x, y, w, 18, 0xF01A1030, ACCENT);
        g.drawString(font, toast, x + 8, y + 5, TEXT, false);
    }

    // ── input ─────────────────────────────────────────────────────────────

    private boolean nearHandle(Box b, double mx, double my) {
        int[][] corners = { { b.x - 2, b.y - 2 }, { b.x + b.w - 2, b.y - 2 },
            { b.x - 2, b.y + b.h - 2 }, { b.x + b.w - 2, b.y + b.h - 2 } };
        for (int[] cn : corners)
            if (Math.abs(mx - cn[0]) <= 5 && Math.abs(my - cn[1]) <= 5) return true;
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean fromSelf) {
        double mx = event.x(), my = event.y();

        if (mx < SIDE_W) {
            int y = LIST_Y;
            for (HudElements.Element el : HudElements.ALL) {
                if (my >= y && my < y + ROW_H - 1) {
                    if (mx >= SIDE_W - 30) {          // ON/OFF pill
                        OrphixConfig c = OrphixConfig.get();
                        el.setEnabled(c, !el.enabled(c));
                        c.save();
                        selected = el.id;
                    } else {
                        selected = el.id;
                    }
                    buildControls();
                    return true;
                }
                y += ROW_H;
            }
            return super.mouseClicked(event, fromSelf);
        }

        if (event.button() == 0) {
            // resize handles of the selected element first
            Box selBox = selected == null ? null : boxFor(selected);
            if (selBox != null && !layout().slot(selected).locked && nearHandle(selBox, mx, my)) {
                resizing = selected;
                resizeStartScale = layout().slot(selected).scale;
                resizeStartDist = Math.max(8, Math.hypot(mx - selBox.x, my - selBox.y));
                return true;
            }
            for (int i = boxes.size() - 1; i >= 0; i--) {
                Box b = boxes.get(i);
                if (!b.contains(mx, my)) continue;
                selected = b.el.id;
                buildControls();
                if (!layout().slot(b.el.id).locked) {
                    dragging = b.el.id;
                    grabX = mx - b.x;
                    grabY = my - b.y;
                    dragW = b.w;
                    dragH = b.h;
                }
                return true;
            }
        }
        return super.mouseClicked(event, fromSelf);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (resizing != null) {
            Box b = boxFor(resizing);
            HudLayout.Slot s = layout().slot(resizing);
            if (b != null) {
                double dist = Math.max(8, Math.hypot(event.x() - b.x, event.y() - b.y));
                s.scale = Math.max(0.5f, Math.min(2f,
                    resizeStartScale * (float) (dist / resizeStartDist)));
                custom();
            }
            return true;
        }
        if (dragging != null) {
            int x = (int) Math.round(event.x() - grabX);
            int y = (int) Math.round(event.y() - grabY);
            guideX = -1; guideY = -1;

            // snap targets: edges, centre, other elements' edges/centres
            List<int[]> xTargets = new ArrayList<>();   // {elementEdgeOffset, guideLine}
            xTargets.add(new int[] { 4, 4 });
            xTargets.add(new int[] { width - 4 - dragW, width - 4 });
            xTargets.add(new int[] { (width - dragW) / 2, width / 2 });
            List<int[]> yTargets = new ArrayList<>();
            yTargets.add(new int[] { 4, 4 });
            yTargets.add(new int[] { height - 4 - dragH, height - 4 });
            yTargets.add(new int[] { (height - dragH) / 2, height / 2 });
            for (Box b : boxes) {
                if (b.el.id.equals(dragging)) continue;
                xTargets.add(new int[] { b.x, b.x });
                xTargets.add(new int[] { b.x + b.w - dragW, b.x + b.w });
                xTargets.add(new int[] { b.x + (b.w - dragW) / 2, b.x + b.w / 2 });
                yTargets.add(new int[] { b.y, b.y });
                yTargets.add(new int[] { b.y + b.h - dragH, b.y + b.h });
                yTargets.add(new int[] { b.y + (b.h - dragH) / 2, b.y + b.h / 2 });
            }
            for (int[] t : xTargets)
                if (Math.abs(x - t[0]) <= SNAP) { x = t[0]; guideX = t[1]; break; }
            for (int[] t : yTargets)
                if (Math.abs(y - t[0]) <= SNAP) { y = t[0]; guideY = t[1]; break; }

            if (layout().gridSnap) {
                if (guideX < 0) x = Math.round(x / (float) GRID) * GRID;
                if (guideY < 0) y = Math.round(y / (float) GRID) * GRID;
            }
            x = Math.max(0, Math.min(width - dragW, x));
            y = Math.max(0, Math.min(height - dragH, y));

            HudLayout.Slot s = layout().slot(dragging);
            s.x = HudLayout.fraction(x, dragW, width, 4);
            s.y = HudLayout.fraction(y, dragH, height, 4);
            custom();
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null || resizing != null) {
            dragging = null;
            resizing = null;
            guideX = -1; guideY = -1;
            buildControls();   // refresh X/Y/scale readouts; persisted on Save
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx >= SIDE_W && dy != 0) {
            // scale the hovered element, else the selected one
            for (int i = boxes.size() - 1; i >= 0; i--) {
                if (boxes.get(i).contains(mx, my)) { selected = boxes.get(i).el.id; break; }
            }
            adjustScale((float) dy * 0.05f);
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == 256) { cancel(); return true; }              // Escape
        HudLayout.Slot s = sel();
        if (key == 71) {                                          // G
            layout().gridSnap = !layout().gridSnap; buildControls(); return true;
        }
        if (key == 76 && s != null) {                             // L
            s.locked = !s.locked; buildControls(); return true;
        }
        if (key == 257 || key == 335) { saveAndClose(); return true; }  // Enter
        Box b = selected == null ? null : boxFor(selected);
        if (s != null && b != null && !s.locked) {
            int step = isShiftDown() ? 10 : 1;
            int dx = 0, dy = 0;
            switch (key) {
                case 263 -> dx = -step;
                case 262 -> dx = step;
                case 265 -> dy = -step;
                case 264 -> dy = step;
                default -> { }
            }
            if (dx != 0 || dy != 0) { nudge(dx, dy); return true; }
        }
        return super.keyPressed(event);
    }

    private boolean isShiftDown() {
        if (minecraft == null) return false;
        var win = minecraft.getWindow();
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(win, 340)
            || com.mojang.blaze3d.platform.InputConstants.isKeyDown(win, 344);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() { saveAndClose(); }

    @Override
    public void removed() {
        OrphixHud.editorOpen = false;
        super.removed();
    }
}
