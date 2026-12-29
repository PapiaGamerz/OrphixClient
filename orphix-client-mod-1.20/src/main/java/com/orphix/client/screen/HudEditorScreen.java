package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import com.orphix.client.hud.HudElements;
import com.orphix.client.hud.HudLayout;
import com.orphix.client.hud.OrphixHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX HUD editor.
 *
 * <p>Elements are drawn by their real render code, not by a mock-up, so what is dragged is
 * what will be on screen in game. Every element is present, including switched-off and
 * currently-empty ones, which show a labelled placeholder (see {@link HudElements}) so they
 * can still be selected, moved and resized. Positions are written back to {@link HudLayout}
 * as fractions of the free space, which is what makes a layout survive a resize or a GUI
 * Scale change.
 *
 * <p>Nothing is persisted while editing: "Save &amp; Done" writes the layout and the element
 * on/off toggles, "Cancel" (or Esc) restores the snapshot taken when the editor opened.
 */
public class HudEditorScreen extends Screen {

    private final Screen parent;

    /** An element's on-screen rectangle this frame, recomputed every render. */
    private record Box(HudElements.Element el, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Box> boxes = new ArrayList<>();
    private final java.util.List<Renderable> widgets = new java.util.ArrayList<>();
    private String selected = HudElements.INFO;
    private String dragging;
    private double grabX, grabY;
    private int dragW, dragH;

    // corner-handle resize state
    private String resizing;
    private int anchorX, anchorY, resizeSignX, resizeSignY;
    private int resizeUnscaledW, resizeUnscaledH;
    private float resizeStartScale;
    private double resizeStartDist;

    private int guideX = -1, guideY = -1;   // snap guide lines, -1 = none
    private boolean gridOn = true;
    private String toast;
    private long toastUntil;

    // cancel snapshot: layout plus the config toggles this screen can flip
    private final HudLayout snapshotLayout;
    private final boolean snapHudEnabled, snapHealthHud, snapArmorHud,
        snapHudPotions, snapHudKeystrokes, snapVoiceEnabled;
    private boolean finished;   // saved or cancelled; removed() reverts if neither happened

    private static final int SIDE_W = 156;
    private static final int SNAP = 6;      // pixels of pull toward an edge, centre or element
    private static final int GRID = 20;     // drawn grid spacing; positions snap to GRID / 2

    // sidebar metrics, recomputed from the screen height in buildControls()
    private int bh, gap, headerH, listY, listRowH, selLabelY;
    private int scaleY, opacityY, xY, yY, bgY, gridY, presetY, resetAllY, saveY, cancelY;
    private OrphixButton bgButton, lockButton, gridButton, presetButton;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("ORPHIX HUD Editor"));
        this.parent = parent;
        snapshotLayout = HudLayout.get().snapshot();
        OrphixConfig c = OrphixConfig.get();
        snapHudEnabled = c.hudEnabled;
        snapHealthHud = c.healthHud;
        snapArmorHud = c.armorHud;
        snapHudPotions = c.hudPotions;
        snapHudKeystrokes = c.hudKeystrokes;
        snapVoiceEnabled = c.voiceEnabled;
    }

    private HudLayout layout() { return HudLayout.get(); }

    private HudLayout.Slot sel() {
        return selected == null ? null : layout().slot(selected);
    }

    private HudElements.Element selElement() { return HudElements.byId(selected); }

    @Override
    protected void init() {
        OrphixHud.editorOpen = true;
        dragging = null;
        resizing = null;
        guideX = guideY = -1;
        buildControls();
    }

    private <T extends net.minecraft.client.gui.components.AbstractWidget> T addWidget(T w) {
        widgets.add(w);
        return addRenderableWidget(w);
    }

    private void buildControls() {
        clearWidgets();
        widgets.clear();
        // Compact metrics on short screens so every control stays on the sidebar.
        headerH = height < 260 ? 16 : height < 320 ? 18 : 22;
        listRowH = height < 260 ? 12 : height < 320 ? 13 : height < 440 ? 15 : 16;
        gap = height < 320 ? 1 : 2;
        bh = Math.max(11, Math.min(16,
            (height - headerH - 2 - 6 * listRowH - 11 - 6 - gap * 10) / 10));

        listY = headerH + 2;
        selLabelY = listY + 6 * listRowH + gap;
        scaleY = selLabelY + 11 + gap;
        opacityY = scaleY + bh + gap;
        xY = opacityY + bh + gap;
        yY = xY + bh + gap;
        bgY = yY + bh + gap;
        gridY = bgY + bh + gap;

        cancelY = height - 6 - bh;
        saveY = cancelY - gap - bh;
        resetAllY = saveY - gap - bh;
        presetY = resetAllY - gap - bh;

        int x = 6, w = SIDE_W - 12;
        int plusX = SIDE_W - 6 - 18, minusX = plusX - 20;
        stepButton(minusX, scaleY, "-", () -> adjustScale(-0.05f));
        stepButton(plusX, scaleY, "+", () -> adjustScale(0.05f));
        stepButton(minusX, opacityY, "-", () -> adjustOpacity(-0.05f));
        stepButton(plusX, opacityY, "+", () -> adjustOpacity(0.05f));
        stepButton(minusX, xY, "-", () -> nudge(-step(), 0));
        stepButton(plusX, xY, "+", () -> nudge(step(), 0));
        stepButton(minusX, yY, "-", () -> nudge(0, -step()));
        stepButton(plusX, yY, "+", () -> nudge(0, step()));

        bgButton = new OrphixButton(x, bgY, 62, bh, "", () -> {
            HudLayout.Slot s = sel();
            if (s != null) { s.background = !s.background; layout().preset = "Custom"; }
        });
        addWidget(bgButton);
        lockButton = new OrphixButton(x + 66, bgY, w - 66, bh, "", () -> {
            HudLayout.Slot s = sel();
            if (s != null) s.locked = !s.locked;
        });
        addWidget(lockButton);

        gridButton = new OrphixButton(x, gridY, 62, bh, "", () -> gridOn = !gridOn);
        addWidget(gridButton);
        addWidget(new OrphixButton(x + 66, gridY, w - 66, bh, "RESET THIS", () -> {
            if (selected == null) return;
            layout().slots.put(selected, HudLayout.defaults().slot(selected));
            layout().preset = "Custom";
            say("Element reset");
        }));

        presetButton = new OrphixButton(x, presetY, w, bh, "", this::cyclePreset);
        addWidget(presetButton);
        addWidget(new OrphixButton(x, resetAllY, w, bh, "RESET ALL", () -> {
            layout().copyFrom(HudLayout.defaults());
            say("Layout reset");
        }));
        addWidget(new OrphixButton(x, saveY, w, bh, "SAVE & DONE", this::saveAndClose).primary(true));
        addWidget(new OrphixButton(x, cancelY, w, bh, "CANCEL", this::cancel));
        refreshButtonLabels();
    }

    private void stepButton(int x, int y, String label, Runnable action) {
        addWidget(new OrphixButton(x, y, 18, bh, label, action));
    }

    private static int step() { return hasShiftDown() ? 10 : 1; }

    /** Button labels that mirror live state; refreshed per frame so drags stay in sync. */
    private void refreshButtonLabels() {
        HudLayout.Slot s = sel();
        if (bgButton != null) bgButton.setMessage(Component.literal("BG: " + (s != null && s.background ? "ON" : "OFF")));
        if (lockButton != null) lockButton.setMessage(Component.literal(s != null && s.locked ? "LOCKED" : "UNLOCKED"));
        if (gridButton != null) gridButton.setMessage(Component.literal("GRID: " + (gridOn ? "ON" : "OFF")));
        if (presetButton != null) presetButton.setMessage(Component.literal("PRESET: " + layout().preset.toUpperCase()));
    }

    private void say(String message) {
        toast = message;
        toastUntil = System.currentTimeMillis() + 1800;
    }

    private void cyclePreset() {
        String[] presets = HudLayout.PRESETS;
        int i = -1;
        for (int k = 0; k < presets.length; k++) if (presets[k].equals(layout().preset)) i = k;
        // From a Custom layout the cycle starts again at the first (or last) preset.
        int next = i < 0 ? (hasShiftDown() ? presets.length - 1 : 0)
            : hasShiftDown() ? (i - 1 + presets.length) % presets.length
            : (i + 1) % presets.length;
        layout().copyFrom(HudLayout.preset(presets[next]));
        say(presets[next] + " preset applied");
    }

    private void adjustScale(float delta) {
        HudLayout.Slot s = sel();
        if (s == null) return;
        if (s.locked) { say("Element is locked"); return; }
        s.scale = Math.max(0.5f, Math.min(2f, s.scale + delta));
        layout().preset = "Custom";
    }

    private void adjustOpacity(float delta) {
        HudLayout.Slot s = sel();
        if (s == null) return;
        s.opacity = Math.max(0.1f, Math.min(1f, s.opacity + delta));
        layout().preset = "Custom";
    }

    /** Moves the selected element by whole pixels (X/Y buttons and arrow keys). */
    private void nudge(int dx, int dy) {
        HudLayout.Slot s = sel();
        Box b = selected == null ? null : boxFor(selected);
        if (s == null || b == null) return;
        if (s.locked) { say("Element is locked"); return; }
        int x = clampPos(b.x + dx, b.w, width);
        int y = clampPos(b.y + dy, b.h, height);
        s.x = HudLayout.fraction(x, b.w, width, 4);
        s.y = HudLayout.fraction(y, b.h, height, 4);
        layout().preset = "Custom";
    }

    private static int clampPos(int pos, int size, int screen) {
        int max = screen - 4 - size;
        return max <= 4 ? Math.max(0, (screen - size) / 2) : Math.max(4, Math.min(max, pos));
    }

    // ── save / cancel ─────────────────────────────────────────────────────

    private void saveAndClose() {
        finished = true;
        OrphixHud.editorOpen = false;
        layout().clamp();
        layout().save();
        OrphixConfig.get().save();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    private void revert() {
        layout().copyFrom(snapshotLayout);
        OrphixConfig c = OrphixConfig.get();
        c.hudEnabled = snapHudEnabled;
        c.healthHud = snapHealthHud;
        c.armorHud = snapArmorHud;
        c.hudPotions = snapHudPotions;
        c.hudKeystrokes = snapHudKeystrokes;
        c.voiceEnabled = snapVoiceEnabled;
    }

    private void cancel() {
        finished = true;
        OrphixHud.editorOpen = false;
        revert();
        // Nothing was persisted during editing, but write the restored state anyway so a
        // cancel is a cancel even if some other path saved in between.
        layout().save();
        OrphixConfig.get().save();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    // ── rendering ─────────────────────────────────────────────────────────

    @Override
    public void renderBackground(GuiGraphics g) {
        // Keep the world visible so the HUD is judged against real gameplay.
        g.fill(0, 0, width, height, 0x66000014);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = this.minecraft;
        if (mc == null) return;
        // Deliberately not super.render(): it redraws the background over the elements
        // and renders widgets before the sidebar, which then paints over the buttons.
        // Order here: dim, grid, sidebar panel, elements, selection, sidebar text,
        // toast, and the widgets last of all.
        g.fill(0, 0, width, height, 0x66000014);
        if (gridOn) drawGrid(g);
        g.fill(0, 0, SIDE_W, height, 0xE8070714);
        g.fill(SIDE_W - 1, 0, SIDE_W, height, 0xFF2A1C52);

        // Every element, on or off, visible or empty: placeholders cover the last two.
        // Drawn over the sidebar panel so a top-left element is not hidden behind it;
        // the sidebar text and widgets below still paint (and click) on top of it.
        boxes.clear();
        for (HudElements.Element el : HudElements.ALL) {
            int[] r = OrphixHud.drawElement(g, mc, el, true);
            if (r[2] <= 0) continue;
            boxes.add(new Box(el, r[0], r[1], r[2], r[3]));
        }

        drawSelection(g, mouseX, mouseY);
        if (guideX >= 0) g.fill(guideX, 0, guideX + 1, height, 0xA0B07CFF);
        if (guideY >= 0) g.fill(0, guideY, width, guideY + 1, 0xA0B07CFF);
        drawSidebar(g, mouseX, mouseY);
        drawToast(g);

        refreshButtonLabels();
        for (Renderable r : widgets) r.render(g, mouseX, mouseY, partialTick);
    }

    private void drawGrid(GuiGraphics g) {
        for (int x = SIDE_W; x < width; x += GRID) g.fill(x, 0, x + 1, height, 0x14FFFFFF);
        for (int y = 0; y < height; y += GRID) g.fill(SIDE_W, y, width, y + 1, 0x14FFFFFF);
        g.fill(width / 2, 0, width / 2 + 1, height, 0x30B07CFF);
        g.fill(SIDE_W, height / 2, width, height / 2 + 1, 0x30B07CFF);
    }

    private void drawSelection(GuiGraphics g, int mouseX, int mouseY) {
        OrphixConfig c = OrphixConfig.get();
        for (Box b : boxes) {
            boolean isSel = b.el.id.equals(selected);
            boolean hover = b.contains(mouseX, mouseY);
            int border = isSel ? ORANGE
                : hover ? 0x90B07CFF
                : !b.el.enabled(c) ? 0x60EF4444 : 0x40FFFFFF;
            outline(g, b.x - 2, b.y - 2, b.w + 4, b.h + 4, border);
            if (isSel) {
                handle(g, b.x, b.y);
                handle(g, b.x + b.w, b.y);
                handle(g, b.x, b.y + b.h);
                handle(g, b.x + b.w, b.y + b.h);
            }
            if (isSel || hover) {
                String tag = b.el.label + (layout().slot(b.el.id).locked ? " (locked)" : "");
                int tw = font.width(tag) + 8;
                int tx = Math.max(0, Math.min(width - tw, b.x));
                int ty = b.y >= 16 ? b.y - 15 : b.y + b.h + 4;
                g.fill(tx, ty, tx + tw, ty + 12, 0xD0111118);
                g.drawString(font, tag, tx + 4, ty + 2, isSel ? 0xFFFFFFFF : TEXT, false);
            }
        }
    }

    private void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** Corner resize handle, centred on the corner it resizes from. */
    private void handle(GuiGraphics g, int cx, int cy) {
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF111114);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, ORANGE);
    }

    private Box boxFor(String id) {
        for (Box b : boxes) if (b.el.id.equals(id)) return b;
        return null;
    }

    private void drawSidebar(GuiGraphics g, int mouseX, int mouseY) {
        OrphixUi.logo(g, 6, Math.max(1, (headerH - 14) / 2), 14, 1f);
        OrphixUi.pixelText(g, "HUD EDITOR", 24, Math.max(1, headerH / 2 - 3), 1, 0xFFFFFFFF);

        OrphixConfig c = OrphixConfig.get();
        for (int i = 0; i < HudElements.ALL.size(); i++) {
            HudElements.Element el = HudElements.ALL.get(i);
            int y = listY + i * listRowH;
            boolean on = el.enabled(c);
            boolean isSel = el.id.equals(selected);
            boolean hover = mouseX >= 4 && mouseX < SIDE_W - 4 && mouseY >= y && mouseY < y + listRowH;
            if (isSel) g.fill(4, y, SIDE_W - 4, y + listRowH, 0xFF2A1C52);
            else if (hover) g.fill(4, y, SIDE_W - 4, y + listRowH, 0x40B07CFF);
            if (isSel) g.fill(4, y, 6, y + listRowH, ORANGE);
            g.drawString(font, el.label, 10, y + (listRowH - 8) / 2, on ? TEXT : 0xFF6B6B78, false);
            // ON/OFF toggle pill; clicking it flips the element (see mouseClicked)
            int px = SIDE_W - 38, pw = 32, ph = listRowH - 2;
            panel(g, px, y + 1, pw, ph, on ? 0xFF2A1C52 : 0xFF1A1A20, on ? ORANGE : 0xFF3A3A44);
            String t = on ? "ON" : "OFF";
            g.drawString(font, t, px + (pw - font.width(t)) / 2, y + (listRowH - 8) / 2,
                on ? 0xFFFFFFFF : MUTED, false);
        }

        HudElements.Element el = selElement();
        HudLayout.Slot s = sel();
        if (el != null) g.drawString(font, el.label, 6, selLabelY + 1, 0xFFFFFFFF, false);
        if (s != null) {
            Box b = boxFor(selected);
            int bx = b != null ? b.x : 0, by = b != null ? b.y : 0;
            label(g, "Scale " + String.format("%.2fx", s.scale), scaleY);
            label(g, "Opacity " + Math.round(s.opacity * 100) + "%", opacityY);
            label(g, "X " + bx, xY);
            label(g, "Y " + by, yY);
        }

        // Hints in the spare sidebar space on tall screens, one line on the canvas otherwise.
        int hintsY = gridY + bh + 10;
        if (presetY - hintsY >= 74) {
            String[] hints = { "Drag to move", "Corner handles resize", "Wheel: scale",
                "Arrows: nudge", "Shift: x10 step", "G: grid on/off", "Esc: cancel" };
            for (int i = 0; i < hints.length; i++)
                g.drawString(font, hints[i], 6, hintsY + i * 10, MUTED, false);
        } else {
            String hint = "Drag move - handles resize - wheel scale - arrows nudge (Shift x10) - Esc cancel";
            if (font.width(hint) > width - SIDE_W - 12) hint = "Drag - wheel scale - Esc cancel";
            g.drawString(font, hint, width - font.width(hint) - 6, height - 12, MUTED, true);
        }
    }

    private void label(GuiGraphics g, String text, int rowY) {
        g.drawString(font, text, 6, rowY + (bh - 8) / 2, TEXT, false);
    }

    private void drawToast(GuiGraphics g) {
        if (toast == null || System.currentTimeMillis() > toastUntil) return;
        int w = font.width(toast) + 16;
        int x = Math.max(SIDE_W + 4, (width + SIDE_W - w) / 2), y = 8;
        panel(g, x, y, w, 18, 0xF01A1030, ORANGE);
        g.drawString(font, toast, x + 8, y + 5, TEXT, false);
    }

    // ── input ─────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);

        if (mx < SIDE_W) {
            // element list rows first: right-hand pill toggles, the rest selects
            for (int i = 0; i < HudElements.ALL.size(); i++) {
                int y = listY + i * listRowH;
                if (my < y || my >= y + listRowH) continue;
                HudElements.Element el = HudElements.ALL.get(i);
                selected = el.id;
                if (mx >= SIDE_W - 38) {
                    OrphixConfig c = OrphixConfig.get();
                    el.setEnabled(c, !el.enabled(c));
                    say(el.label + (el.enabled(c) ? " ON" : " OFF"));
                }
                return true;
            }
            // then the sidebar widgets; if none was hit, an element overlapping the
            // sidebar can still be grabbed below
            if (super.mouseClicked(mx, my, button)) return true;
        }

        // corner handles of the selected element resize it (opposite corner anchored)
        Box selBox = selected == null ? null : boxFor(selected);
        if (selBox != null) {
            int[][] corners = {
                { selBox.x, selBox.y }, { selBox.x + selBox.w, selBox.y },
                { selBox.x, selBox.y + selBox.h }, { selBox.x + selBox.w, selBox.y + selBox.h } };
            for (int i = 0; i < corners.length; i++) {
                if (Math.abs(mx - corners[i][0]) > 6 || Math.abs(my - corners[i][1]) > 6) continue;
                HudLayout.Slot s = sel();
                if (s.locked) { say("Element is locked"); return true; }
                int[] opposite = corners[3 - i];
                anchorX = opposite[0];
                anchorY = opposite[1];
                resizeSignX = corners[i][0] >= anchorX ? 1 : -1;
                resizeSignY = corners[i][1] >= anchorY ? 1 : -1;
                int[] unscaled = OrphixHud.elementSize(minecraft, selBox.el, true);
                resizeUnscaledW = Math.max(1, unscaled[0]);
                resizeUnscaledH = Math.max(1, unscaled[1]);
                resizeStartScale = s.scale;
                resizeStartDist = Math.max(8, Math.hypot(mx - anchorX, my - anchorY));
                resizing = selected;
                return true;
            }
        }

        // topmost box wins, so overlapping elements stay reachable
        for (int i = boxes.size() - 1; i >= 0; i--) {
            Box b = boxes.get(i);
            if (!b.contains(mx, my)) continue;
            selected = b.el.id;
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
        return mx < SIDE_W ? false : super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (resizing != null) {
            HudLayout.Slot s = layout().slot(resizing);
            double dist = Math.hypot(mx - anchorX, my - anchorY);
            float scale = (float) Math.max(0.5, Math.min(2, resizeStartScale * dist / resizeStartDist));
            if (gridOn) scale = Math.round(scale / 0.05f) * 0.05f;
            s.scale = Math.max(0.5f, Math.min(2f, scale));
            int w = Math.round(resizeUnscaledW * s.scale);
            int h = Math.round(resizeUnscaledH * s.scale);
            int x = clampPos(resizeSignX > 0 ? anchorX : anchorX - w, w, width);
            int y = clampPos(resizeSignY > 0 ? anchorY : anchorY - h, h, height);
            s.x = HudLayout.fraction(x, w, width, 4);
            s.y = HudLayout.fraction(y, h, height, 4);
            guideX = resizeSignX > 0 ? x + w : x;
            guideY = resizeSignY > 0 ? y + h : y;
            layout().preset = "Custom";
            return true;
        }
        if (dragging != null) {
            int x = (int) Math.round(mx - grabX);
            int y = (int) Math.round(my - grabY);
            int[] sx = snapAxis(x, dragW, width, true);
            int[] sy = snapAxis(y, dragH, height, false);
            x = clampPos(sx[0], dragW, width);
            y = clampPos(sy[0], dragH, height);
            guideX = sx[1];
            guideY = sy[1];
            HudLayout.Slot s = layout().slot(dragging);
            s.x = HudLayout.fraction(x, dragW, width, 4);
            s.y = HudLayout.fraction(y, dragH, height, 4);
            layout().preset = "Custom";
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    /**
     * Snaps one axis to the screen edges, the screen centre, or another element's edges
     * (aligned or flush against it), falling back to the grid when it is on.
     *
     * @return {snapped position, guide line position or -1}
     */
    private int[] snapAxis(int pos, int size, int screen, boolean horizontal) {
        List<int[]> candidates = new ArrayList<>();
        candidates.add(new int[] { 4, 4 });
        candidates.add(new int[] { screen - 4 - size, screen - 4 });
        candidates.add(new int[] { (screen - size) / 2, screen / 2 });
        for (Box o : boxes) {
            if (o.el.id.equals(dragging)) continue;
            int oPos = horizontal ? o.x : o.y;
            int oSize = horizontal ? o.w : o.h;
            candidates.add(new int[] { oPos, oPos });                    // aligned start
            candidates.add(new int[] { oPos + oSize - size, oPos + oSize }); // aligned end
            candidates.add(new int[] { oPos - size, oPos });             // flush before
            candidates.add(new int[] { oPos + oSize, oPos + oSize });    // flush after
        }
        int best = Integer.MAX_VALUE, bestPos = pos, bestGuide = -1;
        for (int[] cand : candidates) {
            int d = Math.abs(cand[0] - pos);
            if (d <= SNAP && d < best) { best = d; bestPos = cand[0]; bestGuide = cand[1]; }
        }
        if (bestGuide >= 0) return new int[] { bestPos, bestGuide };
        if (gridOn) return new int[] { Math.round(pos / (GRID / 2f)) * (GRID / 2), -1 };
        return new int[] { pos, -1 };
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging != null || resizing != null) {
            dragging = null;
            resizing = null;
            guideX = guideY = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= SIDE_W && delta != 0) {
            // scale the element under the cursor, or the selected one over empty canvas
            String target = selected;
            for (int i = boxes.size() - 1; i >= 0; i--) {
                if (boxes.get(i).contains(mx, my)) { target = boxes.get(i).el.id; break; }
            }
            if (target != null) {
                selected = target;
                adjustScale(delta > 0 ? 0.05f : -0.05f);
                return true;
            }
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { cancel(); return true; }
        if (keyCode == GLFW.GLFW_KEY_G) { gridOn = !gridOn; return true; }
        int step = step();
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> { nudge(-step, 0); return true; }
            case GLFW.GLFW_KEY_RIGHT -> { nudge(step, 0); return true; }
            case GLFW.GLFW_KEY_UP -> { nudge(0, -step); return true; }
            case GLFW.GLFW_KEY_DOWN -> { nudge(0, step); return true; }
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> { adjustScale(0.05f); return true; }
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> { adjustScale(-0.05f); return true; }
            default -> { return super.keyPressed(keyCode, scanCode, modifiers); }
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() { cancel(); }

    @Override
    public void removed() {
        OrphixHud.editorOpen = false;
        // Replaced without Save/Cancel (disconnect, another screen): treat as cancel.
        if (!finished) revert();
        super.removed();
    }
}
