package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import com.orphix.client.hud.HudElements;
import com.orphix.client.hud.HudLayout;
import com.orphix.client.hud.OrphixHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX HUD editor.
 *
 * <p>Elements are drawn by their real render code, not by a mock-up, so what is dragged is
 * what will be on screen in game. Every element is editable here whether it is switched on
 * or currently has nothing to show: disabled elements are dimmed and tagged OFF, empty ones
 * show a labelled placeholder with no invented data.
 *
 * <p>The sidebar owns the left strip and the editing canvas is everything right of it, so
 * the sidebar can never cover an element. Positions are stored as fractions of the free
 * space, which is what makes a layout survive a resize or a GUI Scale change; the canvas
 * offset only affects this screen, never the saved fractions.
 *
 * <p>Nothing is written to disk while editing. Save persists the layout and the toggles;
 * Cancel (or Esc) restores the snapshot taken when the editor opened.
 */
public class HudEditorScreen extends Screen {

    private final Screen parent;

    /** An element's on-screen rectangle this frame, recomputed every render. */
    private record Box(HudElements.Element el, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int SIDE_W = 156;
    private static final int SNAP = 6;      // pixels of pull toward an edge or the centre
    private static final int GRID = 10;     // grid snap step, in GUI pixels
    private static boolean gridOn = true;   // remembered between editor visits, this session

    private final List<Box> boxes = new ArrayList<>();
    private String selected = HudElements.INFO;
    private String dragging;
    private String resizing;
    private double grabX, grabY;
    private int dragW, dragH;
    private double resizeCx, resizeCy, resizeStartDist;
    private float resizeStartScale;
    private String toast;
    private long toastUntil;
    private boolean finished;

    // layout metrics computed in init(), shared with the sidebar text drawing
    private int unit = 15, listTop, listRowH, selLabelY, hintY;

    // Cancel snapshot: the layout plus every config field this screen can change
    private final HudLayout snapshot;
    private final boolean sHudEnabled, sHudWatermark, sArmorHud, sArmorDurabilityText;
    private final boolean sHealthHud, sHealthShowNumber, sHudPotions, sHudKeystrokes;
    private final boolean sHudKeysSpace, sHudKeysModifiers, sHudKeysCps, sVoiceEnabled;
    private final String sHealthMode;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("ORPHIX HUD Editor"));
        this.parent = parent;
        this.snapshot = HudLayout.get().snapshot();
        OrphixConfig c = OrphixConfig.get();
        sHudEnabled = c.hudEnabled; sHudWatermark = c.hudWatermark;
        sArmorHud = c.armorHud; sArmorDurabilityText = c.armorDurabilityText;
        sHealthHud = c.healthHud; sHealthShowNumber = c.healthShowNumber; sHealthMode = c.healthMode;
        sHudPotions = c.hudPotions; sHudKeystrokes = c.hudKeystrokes;
        sHudKeysSpace = c.hudKeysSpace; sHudKeysModifiers = c.hudKeysModifiers; sHudKeysCps = c.hudKeysCps;
        sVoiceEnabled = c.voiceEnabled;
        OrphixHud.editorOpen = true;
    }

    private HudLayout layout() { return HudLayout.get(); }

    private HudLayout.Slot sel() {
        return selected == null ? null : layout().slot(selected);
    }

    private int canvasX() { return SIDE_W; }
    private int canvasW() { return Math.max(1, width - SIDE_W); }

    @Override
    protected void init() {
        OrphixHud.editorOpen = true;
        boxes.clear();
        buildControls();
    }

    // ── sidebar controls ──────────────────────────────────────────────────

    private void buildControls() {
        OrphixConfig c = OrphixConfig.get();
        unit = height >= 320 ? 15 : 12;
        listRowH = unit + 2;
        int x = 6, bw = SIDE_W - 12, gap = 2;

        // element list with ON/OFF toggles; clicking a row (left of its toggle) selects it
        listTop = 26;
        int y = listTop;
        for (HudElements.Element el : HudElements.ALL) {
            boolean on = el.enabled(c);
            addRenderableWidget(new OrphixButton(SIDE_W - 44, y, 38, unit, on ? "ON" : "OFF", () -> {
                el.setEnabled(OrphixConfig.get(), !el.enabled(OrphixConfig.get()));
                selected = el.id;
                rebuildWidgets();
            }).primary(on));
            y += listRowH;
        }

        y += 2;
        selLabelY = y;
        y += 12;

        HudLayout.Slot s = sel();
        if (s == null) { hintY = y; return; }

        stepper(x, y, bw, "Scale " + String.format("%.2fx", s.scale),
            () -> adjustSlot(slot -> slot.scale = clamp(slot.scale - 0.05f, 0.5f, 2f)),
            () -> adjustSlot(slot -> slot.scale = clamp(slot.scale + 0.05f, 0.5f, 2f)));
        y += unit + gap;
        stepper(x, y, bw, "Opacity " + Math.round(s.opacity * 100) + "%",
            () -> adjustSlot(slot -> slot.opacity = clamp(slot.opacity - 0.05f, 0.1f, 1f)),
            () -> adjustSlot(slot -> slot.opacity = clamp(slot.opacity + 0.05f, 0.1f, 1f)));
        y += unit + gap;
        stepper(x, y, bw, "X " + Math.round(s.x * 100) + "%",
            () -> adjustSlot(slot -> slot.x = clamp(slot.x - 0.01f, 0f, 1f)),
            () -> adjustSlot(slot -> slot.x = clamp(slot.x + 0.01f, 0f, 1f)));
        y += unit + gap;
        stepper(x, y, bw, "Y " + Math.round(s.y * 100) + "%",
            () -> adjustSlot(slot -> slot.y = clamp(slot.y - 0.01f, 0f, 1f)),
            () -> adjustSlot(slot -> slot.y = clamp(slot.y + 0.01f, 0f, 1f)));
        y += unit + gap;

        int half = (bw - gap) / 2;
        addRenderableWidget(new OrphixButton(x, y, half, unit,
            "BG " + (s.background ? "ON" : "OFF"), () -> {
                s.background = !s.background;
                layout().preset = "Custom";
                rebuildWidgets();
            })
            .primary(s.background));
        addRenderableWidget(new OrphixButton(x + half + gap, y, half, unit,
            s.locked ? "LOCKED" : "LOCK", () -> {
                s.locked = !s.locked;
                rebuildWidgets();
            }).primary(s.locked));
        y += unit + gap;

        y = contextualControls(x, y, bw, gap, c);
        if (y > 0) y += gap; else y = selLabelY + 12 + (unit + gap) * 5;

        addRenderableWidget(new OrphixButton(x, y, bw, unit, "RESET THIS", () -> {
            s.copyFrom(HudLayout.defaults().slot(selected));
            layout().preset = "Custom";
            say("Element reset");
            rebuildWidgets();
        }));
        y += unit + gap;
        addRenderableWidget(new OrphixButton(x, y, bw, unit, "PRESET: " + layout().preset.replace("Orphix Default", "Default"), () -> {
            String[] presets = HudLayout.PRESETS;
            int i = java.util.Arrays.asList(presets).indexOf(layout().preset);
            String next = presets[(i + 1) % presets.length];
            layout().copyFrom(HudLayout.preset(next));
            say(next + " preset applied");
            rebuildWidgets();
        }));
        y += unit + gap;
        addRenderableWidget(new OrphixButton(x, y, half, unit, "GRID " + (gridOn ? "ON" : "OFF"), () -> {
            gridOn = !gridOn;
            rebuildWidgets();
        }).primary(gridOn));
        addRenderableWidget(new OrphixButton(x + half + gap, y, half, unit, "RESET ALL", () -> {
            layout().copyFrom(HudLayout.defaults());
            say("Layout reset");
            rebuildWidgets();
        }));
        y += unit + gap + 2;
        addRenderableWidget(new OrphixButton(x, y, half, unit + 3, "SAVE", () -> finish(true)).primary(true));
        addRenderableWidget(new OrphixButton(x + half + gap, y, half, unit + 3, "CANCEL", () -> finish(false)));
        hintY = y + unit + 8;
    }

    /** Options that belong to the selected element only. Returns the next free y, or -1. */
    private int contextualControls(int x, int y, int bw, int gap, OrphixConfig c) {
        int half = (bw - gap) / 2;
        switch (selected) {
            case HudElements.KEYSTROKES -> {
                int third = (bw - gap * 2) / 3;
                addRenderableWidget(new OrphixButton(x, y, third, unit, "SPACE",
                    () -> { c.hudKeysSpace = !c.hudKeysSpace; rebuildWidgets(); }).primary(c.hudKeysSpace));
                addRenderableWidget(new OrphixButton(x + third + gap, y, third, unit, "SHIFT",
                    () -> { c.hudKeysModifiers = !c.hudKeysModifiers; rebuildWidgets(); }).primary(c.hudKeysModifiers));
                addRenderableWidget(new OrphixButton(x + (third + gap) * 2, y, third, unit, "CPS",
                    () -> { c.hudKeysCps = !c.hudKeysCps; rebuildWidgets(); }).primary(c.hudKeysCps));
                return y + unit;
            }
            case HudElements.HEALTH -> {
                addRenderableWidget(new OrphixButton(x, y, half, unit, c.healthMode, () -> {
                    c.healthMode = "NUMBER".equals(c.healthMode) ? "HEARTS" : "NUMBER";
                    rebuildWidgets();
                }));
                addRenderableWidget(new OrphixButton(x + half + gap, y, half, unit,
                    "NUM " + (c.healthShowNumber ? "ON" : "OFF"),
                    () -> { c.healthShowNumber = !c.healthShowNumber; rebuildWidgets(); })
                    .primary(c.healthShowNumber));
                return y + unit;
            }
            case HudElements.ARMOR -> {
                addRenderableWidget(new OrphixButton(x, y, bw, unit,
                    "DURABILITY % " + (c.armorDurabilityText ? "ON" : "OFF"),
                    () -> { c.armorDurabilityText = !c.armorDurabilityText; rebuildWidgets(); })
                    .primary(c.armorDurabilityText));
                return y + unit;
            }
            case HudElements.INFO -> {
                addRenderableWidget(new OrphixButton(x, y, bw, unit,
                    "GAMERTAG " + (c.hudWatermark ? "ON" : "OFF"),
                    () -> { c.hudWatermark = !c.hudWatermark; rebuildWidgets(); })
                    .primary(c.hudWatermark));
                return y + unit;
            }
            default -> { return -1; }
        }
    }

    /** A [-] [value] [+] row. The value is a disabled button so it aligns with the steppers. */
    private void stepper(int x, int y, int bw, String label, Runnable minus, Runnable plus) {
        int btn = 22;
        addRenderableWidget(new OrphixButton(x, y, btn, unit, "-", minus));
        OrphixButton value = new OrphixButton(x + btn + 2, y, bw - btn * 2 - 4, unit, label, () -> { });
        value.active = false;
        addRenderableWidget(value);
        addRenderableWidget(new OrphixButton(x + bw - btn, y, btn, unit, "+", plus));
    }

    private interface SlotEdit { void apply(HudLayout.Slot slot); }

    private void adjustSlot(SlotEdit edit) {
        HudLayout.Slot s = sel();
        if (s == null) return;
        if (s.locked) { say("Element is locked"); rebuildWidgets(); return; }
        edit.apply(s);
        s.clamp();
        layout().preset = "Custom";
        rebuildWidgets();
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private void say(String message) {
        toast = message;
        toastUntil = System.currentTimeMillis() + 1800;
    }

    // ── rendering ─────────────────────────────────────────────────────────

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        // keep the world visible so the HUD is judged against real gameplay
        g.fill(0, 0, width, height, 0x5C000014);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        Minecraft mc = this.minecraft;
        if (mc != null) {
            drawGrid(g);
            drawElements(g, mc);
            drawSidebar(g);
            drawToast(g);
        }
        // widgets last, so sidebar controls are never painted over
        super.extractRenderState(g);
    }

    private void drawGrid(GuiGraphicsExtractor g) {
        if (!gridOn) return;
        for (int x = canvasX(); x < width; x += 20) g.fill(x, 0, x + 1, height, 0x14FFFFFF);
        for (int y = 0; y < height; y += 20) g.fill(canvasX(), y, width, y + 1, 0x14FFFFFF);
        int cx = canvasX() + canvasW() / 2, cy = height / 2;
        g.fill(cx, 0, cx + 1, height, 0x30B07CFF);
        g.fill(canvasX(), cy, width, cy + 1, 0x30B07CFF);
    }

    private void drawElements(GuiGraphicsExtractor g, Minecraft mc) {
        OrphixConfig c = OrphixConfig.get();
        boxes.clear();
        for (HudElements.Element el : HudElements.ALL) {
            HudLayout.Slot slot = layout().slot(el.id);
            // disabled elements stay visible and editable, just dimmed
            HudLayout.Slot drawSlot = slot;
            if (!el.enabled(c)) {
                drawSlot = slot.copy();
                drawSlot.opacity = Math.max(0.1f, slot.opacity * 0.45f);
            }
            int[] r = OrphixHud.drawElement(g, mc, el, drawSlot, true,
                canvasX(), 0, canvasW(), height);
            if (r[2] <= 0) continue;
            boxes.add(new Box(el, r[0], r[1], r[2], r[3]));
        }

        if (dragging != null || resizing != null) drawGuides(g);

        // selection chrome on top of the live elements
        for (Box b : boxes) {
            boolean isSel = b.el.id.equals(selected);
            boolean hover = b.contains(g.mouseX(), g.mouseY());
            int border = isSel ? ORANGE : hover ? 0x90B07CFF : 0x40FFFFFF;
            outline(g, b.x - 2, b.y - 2, b.w + 4, b.h + 4, border);
            if (isSel) {
                handle(g, b.x, b.y);
                handle(g, b.x + b.w, b.y);
                handle(g, b.x, b.y + b.h);
                handle(g, b.x + b.w, b.y + b.h);
            }
            boolean off = !b.el.enabled(c);
            boolean locked = layout().slot(b.el.id).locked;
            if (isSel || hover || off || locked) {
                String tag = b.el.label + (off ? "  OFF" : "") + (locked ? "  locked" : "");
                int tw = font.width(tag) + 8;
                int tx = Math.max(canvasX(), Math.min(b.x - 2, width - tw));
                int ty = b.y - 16 >= 0 ? b.y - 16 : b.y + b.h + 4;
                g.fill(tx, ty, tx + tw, ty + 12, 0xD0141418);
                g.text(font, tag, tx + 4, ty + 2, off ? MUTED : TEXT, false);
            }
        }
    }

    private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** Corner resize handle, centred on the corner it resizes from. */
    private void handle(GuiGraphicsExtractor g, int cx, int cy) {
        g.fill(cx - 4, cy - 4, cx + 3, cy + 3, 0xFFFFFFFF);
        g.fill(cx - 3, cy - 3, cx + 2, cy + 2, ORANGE);
    }

    /** Alignment guides: canvas centre lines and the edges the element is snapping to. */
    private void drawGuides(GuiGraphicsExtractor g) {
        Box b = boxFor(dragging != null ? dragging : resizing);
        if (b == null) return;
        int cx = canvasX() + canvasW() / 2, cy = height / 2;
        if (Math.abs(b.x + b.w / 2 - cx) <= SNAP) g.fill(cx, 0, cx + 1, height, 0x80B07CFF);
        if (Math.abs(b.y + b.h / 2 - cy) <= SNAP) g.fill(canvasX(), cy, width, cy + 1, 0x80B07CFF);
        if (b.x <= canvasX() + OrphixHud.MARGIN + SNAP) g.fill(canvasX(), 0, canvasX() + 1, height, 0x8022C55E);
        if (b.y <= OrphixHud.MARGIN + SNAP) g.fill(canvasX(), 0, width, 1, 0x8022C55E);
        if (b.x + b.w >= width - OrphixHud.MARGIN - SNAP) g.fill(width - 1, 0, width, height, 0x8022C55E);
        if (b.y + b.h >= height - OrphixHud.MARGIN - SNAP) g.fill(canvasX(), height - 1, width, height, 0x8022C55E);
    }

    private Box boxFor(String id) {
        if (id == null) return null;
        for (Box b : boxes) if (b.el.id.equals(id)) return b;
        return null;
    }

    private void drawSidebar(GuiGraphicsExtractor g) {
        panel(g, 0, 0, SIDE_W, height, 0xE8070714, 0xFF2A1C52);
        OrphixUi.logo(g, 6, 6, 14, 1f);
        OrphixUi.pixelText(g, "HUD EDITOR", 24, 8, 1, 0xFFFFFFFF);

        OrphixConfig c = OrphixConfig.get();
        int y = listTop;
        for (HudElements.Element el : HudElements.ALL) {
            boolean on = el.enabled(c);
            boolean isSel = el.id.equals(selected);
            boolean hover = g.mouseX() >= 4 && g.mouseX() < SIDE_W - 48
                && g.mouseY() >= y && g.mouseY() < y + unit;
            if (isSel) g.fill(4, y, SIDE_W - 4, y + unit, 0xFF2A1C52);
            else if (hover) g.fill(4, y, SIDE_W - 4, y + unit, 0x40B07CFF);
            if (isSel) g.fill(4, y, 6, y + unit, ORANGE);
            g.text(font, el.label, 10, y + (unit - 8) / 2, on ? TEXT : MUTED, false);
            y += listRowH;
        }

        HudElements.Element selEl = HudElements.byId(selected);
        if (selEl != null)
            g.text(font, "Selected: " + selEl.label, 6, selLabelY, MUTED, false);

        if (hintY + 30 < height) {
            g.text(font, "Drag move, corners resize", 6, hintY, MUTED, false);
            g.text(font, "Wheel scale, arrows nudge", 6, hintY + 10, MUTED, false);
            g.text(font, "Esc cancels, SAVE keeps", 6, hintY + 20, MUTED, false);
        }
    }

    private void drawToast(GuiGraphicsExtractor g) {
        if (toast == null || System.currentTimeMillis() > toastUntil) return;
        int w = font.width(toast) + 16;
        int x = canvasX() + (canvasW() - w) / 2, y = 8;
        panel(g, x, y, w, 18, 0xF01A1030, ORANGE);
        g.text(font, toast, x + 8, y + 5, TEXT, false);
    }

    // ── input ─────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();

        if (mx < SIDE_W) {
            // row clicks select; the ON/OFF toggles and other controls are widgets
            if (mx < SIDE_W - 48) {
                int y = listTop;
                for (HudElements.Element el : HudElements.ALL) {
                    if (my >= y && my < y + unit) {
                        selected = el.id;
                        rebuildWidgets();
                        return true;
                    }
                    y += listRowH;
                }
            }
            return super.mouseClicked(event, doubleClick);
        }

        if (event.button() == 0) {
            // resize handles of the selected element first: they sit on its corners
            Box selBox = boxFor(selected);
            if (selBox != null && onHandle(selBox, mx, my)) {
                if (layout().slot(selected).locked) { say("Element is locked"); return true; }
                resizing = selected;
                resizeCx = selBox.x + selBox.w / 2.0;
                resizeCy = selBox.y + selBox.h / 2.0;
                resizeStartDist = Math.max(4, Math.hypot(mx - resizeCx, my - resizeCy));
                resizeStartScale = layout().slot(selected).scale;
                return true;
            }
            // topmost box wins, so overlapping elements stay reachable
            for (int i = boxes.size() - 1; i >= 0; i--) {
                Box b = boxes.get(i);
                if (!b.contains(mx, my)) continue;
                selected = b.el.id;
                rebuildWidgets();
                if (layout().slot(b.el.id).locked) {
                    say("Element is locked");
                } else {
                    dragging = b.el.id;
                    grabX = mx - b.x;
                    grabY = my - b.y;
                    dragW = b.w;
                    dragH = b.h;
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean onHandle(Box b, double mx, double my) {
        int[][] corners = { { b.x, b.y }, { b.x + b.w, b.y }, { b.x, b.y + b.h }, { b.x + b.w, b.y + b.h } };
        for (int[] corner : corners)
            if (Math.abs(mx - corner[0]) <= 6 && Math.abs(my - corner[1]) <= 6) return true;
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (resizing != null) {
            double dist = Math.hypot(event.x() - resizeCx, event.y() - resizeCy);
            HudLayout.Slot s = layout().slot(resizing);
            s.scale = clamp((float) (resizeStartScale * dist / resizeStartDist), 0.5f, 2f);
            layout().preset = "Custom";
            return true;
        }
        if (dragging != null) {
            int x = (int) Math.round(event.x() - grabX);
            int y = (int) Math.round(event.y() - grabY);
            int left = canvasX() + OrphixHud.MARGIN, top = OrphixHud.MARGIN;
            int right = width - OrphixHud.MARGIN - dragW, bottom = height - OrphixHud.MARGIN - dragH;

            // snap to the canvas edges and to the horizontal/vertical centre
            if (Math.abs(x - left) <= SNAP) x = left;
            if (Math.abs(y - top) <= SNAP) y = top;
            if (Math.abs(x - right) <= SNAP) x = right;
            if (Math.abs(y - bottom) <= SNAP) y = bottom;
            int cx = canvasX() + (canvasW() - dragW) / 2, cy = (height - dragH) / 2;
            if (Math.abs(x - cx) <= SNAP) x = cx;
            if (Math.abs(y - cy) <= SNAP) y = cy;
            // then to the grid, when it is on
            if (gridOn) {
                int gx = canvasX() + Math.round((x - canvasX()) / (float) GRID) * GRID;
                int gy = Math.round(y / (float) GRID) * GRID;
                if (Math.abs(x - gx) <= GRID / 2) x = gx;
                if (Math.abs(y - gy) <= GRID / 2) y = gy;
            }
            x = Math.max(canvasX(), Math.min(width - dragW, x));
            y = Math.max(0, Math.min(height - dragH, y));

            HudLayout.Slot s = layout().slot(dragging);
            s.x = HudLayout.fraction(x - canvasX(), dragW, canvasW(), OrphixHud.MARGIN);
            s.y = HudLayout.fraction(y, dragH, height, OrphixHud.MARGIN);
            layout().preset = "Custom";
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null || resizing != null) {
            dragging = null;
            resizing = null;
            rebuildWidgets();   // refresh the Scale / X / Y read-outs
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        HudLayout.Slot s = sel();
        if (s != null && mx >= SIDE_W && dy != 0 && !s.locked) {
            s.scale = clamp(s.scale + (float) Math.signum(dy) * 0.05f, 0.5f, 2f);
            layout().preset = "Custom";
            rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        HudLayout.Slot s = sel();
        Box b = boxFor(selected);
        if (s != null && b != null && !s.locked) {
            int dx = 0, dy = 0;
            switch (event.key()) {
                case 263 -> dx = -1;   // left
                case 262 -> dx = 1;    // right
                case 265 -> dy = -1;   // up
                case 264 -> dy = 1;    // down
                default -> { }
            }
            if (dx != 0 || dy != 0) {
                s.x = HudLayout.fraction(b.x - canvasX() + dx, b.w, canvasW(), OrphixHud.MARGIN);
                s.y = HudLayout.fraction(b.y + dy, b.h, height, OrphixHud.MARGIN);
                layout().preset = "Custom";
                rebuildWidgets();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override public boolean isPauseScreen() { return false; }

    /** Esc and any other close path cancel: unsaved edits are reverted, never half-kept. */
    @Override
    public void onClose() { finish(false); }

    private void finish(boolean save) {
        if (finished) return;
        finished = true;
        OrphixHud.editorOpen = false;
        if (save) {
            layout().save();
            OrphixConfig.get().save();
        } else {
            revert();
        }
        if (minecraft != null) minecraft.gui.setScreen(parent);
    }

    private void revert() {
        layout().copyFrom(snapshot);
        OrphixConfig c = OrphixConfig.get();
        c.hudEnabled = sHudEnabled; c.hudWatermark = sHudWatermark;
        c.armorHud = sArmorHud; c.armorDurabilityText = sArmorDurabilityText;
        c.healthHud = sHealthHud; c.healthShowNumber = sHealthShowNumber; c.healthMode = sHealthMode;
        c.hudPotions = sHudPotions; c.hudKeystrokes = sHudKeystrokes;
        c.hudKeysSpace = sHudKeysSpace; c.hudKeysModifiers = sHudKeysModifiers; c.hudKeysCps = sHudKeysCps;
        c.voiceEnabled = sVoiceEnabled;
        c.save();
    }

    @Override
    public void removed() {
        // Replaced without Save/Cancel (another screen forced its way in): treat as Cancel
        // so the live HUD never keeps half-finished edits.
        if (!finished) {
            finished = true;
            revert();
        }
        OrphixHud.editorOpen = false;
        super.removed();
    }
}
