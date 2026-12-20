package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import com.orphix.client.hud.HudElements;
import com.orphix.client.hud.HudLayout;
import com.orphix.client.hud.OrphixHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX HUD editor.
 *
 * <p>Elements are drawn by their real render code, not by a mock-up, so what is dragged is what
 * will be on screen in game. Positions are written back to {@link HudLayout} as fractions of the
 * free space, which is what makes a layout survive a resize or a GUI Scale change.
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
    private String selected;
    private String dragging;
    private double grabX, grabY;
    private int dragW, dragH;
    private String toast;
    private long toastUntil;

    private static final int SIDE_W = 118;
    private static final int SNAP = 6;      // pixels of pull toward an edge or the centre

    public HudEditorScreen(Screen parent) {
        super(Component.literal("ORPHIX HUD Editor"));
        this.parent = parent;
    }

    private HudLayout layout() { return HudLayout.get(); }

    private HudLayout.Slot sel() {
        return selected == null ? null : layout().slot(selected);
    }

    @Override
    protected void init() {
        OrphixHud.editorOpen = true;
        boxes.clear();
        if (selected == null && !HudElements.ALL.isEmpty()) selected = HudElements.ALL.get(0).id;
        buildControls();
    }

    private void buildControls() {
        clearWidgets();
        int x = 6;
        int bw = SIDE_W - 12;
        int bh = 16;
        int y = height - 6 - bh;

        addRenderableWidget(new OrphixButton(x, y, bw, bh, "DONE", this::onClose).primary(true));
        y -= bh + 4;
        addRenderableWidget(new OrphixButton(x, y, bw, bh, "RESET ALL", () -> {
            layout().copyFrom(HudLayout.defaults());
            layout().save();
            say("Layout reset");
        }));
        y -= bh + 4;

        // presets
        String[] presets = { "Orphix Default", "PvP", "Survival", "Minimal", "Performance" };
        for (int i = presets.length - 1; i >= 0; i--) {
            final String p = presets[i];
            y -= bh + 3;
            addRenderableWidget(new OrphixButton(x, y, bw, bh, p.toUpperCase(), () -> {
                layout().copyFrom(HudLayout.preset(p));
                layout().save();
                say(p + " preset applied");
            }).primary(p.equals(layout().preset)));
        }

        // per-element controls, under the element list
        HudLayout.Slot s = sel();
        if (s == null) return;
        int cy = 6 + HudElements.ALL.size() * 18 + 10;
        addRenderableWidget(new OrphixButton(x, cy, bw, bh,
            "SCALE " + String.format("%.2fx", s.scale), () -> {
                s.scale = s.scale >= 1.95f ? 0.5f : Math.min(2f, s.scale + 0.1f);
                layout().preset = "Custom";
                buildControls();
            }));
        cy += bh + 3;
        addRenderableWidget(new OrphixButton(x, cy, bw, bh,
            "OPACITY " + Math.round(s.opacity * 100) + "%", () -> {
                s.opacity = s.opacity >= 0.99f ? 0.2f : Math.min(1f, s.opacity + 0.2f);
                layout().preset = "Custom";
                buildControls();
            }));
        cy += bh + 3;
        addRenderableWidget(new OrphixButton(x, cy, bw, bh,
            "BACKGROUND " + (s.background ? "ON" : "OFF"), () -> {
                s.background = !s.background;
                layout().preset = "Custom";
                buildControls();
            }));
        cy += bh + 3;
        addRenderableWidget(new OrphixButton(x, cy, bw, bh,
            s.locked ? "LOCKED" : "UNLOCKED", () -> {
                s.locked = !s.locked;
                buildControls();
            }));
        cy += bh + 3;

        // Options that belong to one module only. Keystrokes is the one with parts a player
        // wants to switch on and off, and the editor is where they are already looking at it,
        // so the rows are toggled here rather than only in the settings screen.
        if (HudElements.KEYSTROKES.equals(selected)) {
            OrphixConfig kc = OrphixConfig.get();
            addRenderableWidget(new OrphixButton(x, cy, bw, bh,
                "SPACE ROW " + (kc.hudKeysSpace ? "ON" : "OFF"), () -> {
                    kc.hudKeysSpace = !kc.hudKeysSpace;
                    kc.save();
                    buildControls();
                }));
            cy += bh + 3;
            addRenderableWidget(new OrphixButton(x, cy, bw, bh,
                "SHIFT/CTRL " + (kc.hudKeysModifiers ? "ON" : "OFF"), () -> {
                    kc.hudKeysModifiers = !kc.hudKeysModifiers;
                    kc.save();
                    buildControls();
                }));
            cy += bh + 3;
            addRenderableWidget(new OrphixButton(x, cy, bw, bh,
                "CPS ON KEYS " + (kc.hudKeysCps ? "ON" : "OFF"), () -> {
                    kc.hudKeysCps = !kc.hudKeysCps;
                    kc.save();
                    buildControls();
                }));
            cy += bh + 3;
        }

        addRenderableWidget(new OrphixButton(x, cy, bw, bh, "RESET THIS", () -> {
            HudLayout.Slot d = HudLayout.defaults().slot(selected);
            s.x = d.x; s.y = d.y; s.scale = d.scale; s.opacity = d.opacity;
            s.background = d.background; s.locked = false;
            layout().preset = "Custom";
            buildControls();
            say("Element reset");
        }));
    }

    private void say(String message) {
        toast = message;
        toastUntil = System.currentTimeMillis() + 1800;
        buildControls();
    }

    // ── rendering ─────────────────────────────────────────────────────────

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // keep the world visible so the HUD is judged against real gameplay
        g.fill(0, 0, width, height, 0x5C000014);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Minecraft mc = this.minecraft;
        if (mc == null) return;
        OrphixConfig c = OrphixConfig.get();

        boxes.clear();
        for (HudElements.Element el : HudElements.ALL) {
            if (!el.enabled(c)) continue;
            int[] r = OrphixHud.drawElement(g, mc, el, true);
            if (r[2] <= 0) continue;
            boxes.add(new Box(el, r[0], r[1], r[2], r[3]));
        }

        // selection chrome on top of the live elements
        for (Box b : boxes) {
            boolean isSel = b.el.id.equals(selected);
            boolean hover = b.contains(mouseX, mouseY);
            int border = isSel ? ACCENT : hover ? 0x90B07CFF : 0x40FFFFFF;
            outline(g, b.x - 2, b.y - 2, b.w + 4, b.h + 4, border);
            if (isSel) {
                handle(g, b.x - 2, b.y - 2);
                handle(g, b.x + b.w - 2, b.y - 2);
                handle(g, b.x - 2, b.y + b.h - 2);
                handle(g, b.x + b.w - 2, b.y + b.h - 2);
                if (layout().slot(b.el.id).locked)
                    g.drawString(font, "locked", b.x, b.y - 12, 0xFFFBBF24, true);
            }
        }

        if (dragging != null) drawGuides(g);
        drawSidebar(g, mouseX, mouseY);
        drawToast(g);
    }

    private void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void handle(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 3, y + 3, ACCENT);
    }

    /** Alignment guides: screen centre lines and the edges the element is snapping to. */
    private void drawGuides(GuiGraphics g) {
        Box b = boxFor(dragging);
        if (b == null) return;
        int cx = width / 2, cy = height / 2;
        if (Math.abs(b.x + b.w / 2 - cx) <= SNAP) g.fill(cx, 0, cx + 1, height, 0x80B07CFF);
        if (Math.abs(b.y + b.h / 2 - cy) <= SNAP) g.fill(0, cy, width, cy + 1, 0x80B07CFF);
        if (b.x <= 6) g.fill(0, 0, 1, height, 0x8022C55E);
        if (b.y <= 6) g.fill(0, 0, width, 1, 0x8022C55E);
        if (b.x + b.w >= width - 6) g.fill(width - 1, 0, width, height, 0x8022C55E);
        if (b.y + b.h >= height - 6) g.fill(0, height - 1, width, height, 0x8022C55E);
    }

    private Box boxFor(String id) {
        for (Box b : boxes) if (b.el.id.equals(id)) return b;
        return null;
    }

    private void drawSidebar(GuiGraphics g, int mouseX, int mouseY) {
        panel(g, 0, 0, SIDE_W, height, 0xE8070714, 0xFF2A1C52);
        OrphixUi.logo(g, 6, 6, 14, 1f);
        OrphixUi.pixelText(g, "HUD EDITOR", 24, 8, 1, 0xFFFFFFFF);

        int y = 24;
        for (HudElements.Element el : HudElements.ALL) {
            boolean on = el.enabled(OrphixConfig.get());
            boolean isSel = el.id.equals(selected);
            boolean hover = mouseX >= 4 && mouseX < SIDE_W - 4 && mouseY >= y && mouseY < y + 16;
            int bg = isSel ? 0xFF2A1C52 : hover ? 0x40B07CFF : 0x00000000;
            if (bg != 0) g.fill(4, y, SIDE_W - 4, y + 16, bg);
            if (isSel) g.fill(4, y, 6, y + 16, ACCENT);
            g.drawString(font, el.label, 10, y + 4, on ? TEXT : 0xFF5A5A6E, false);
            y += 18;
        }

        g.drawString(font, "Drag to move", 6, height - 112, MUTED, false);
        g.drawString(font, "Wheel: scale", 6, height - 102, MUTED, false);
        g.drawString(font, "Arrows: nudge", 6, height - 92, MUTED, false);
    }

    private void drawToast(GuiGraphics g) {
        if (toast == null || System.currentTimeMillis() > toastUntil) return;
        int w = font.width(toast) + 16;
        int x = (width + SIDE_W - w) / 2, y = 8;
        panel(g, x, y, w, 18, 0xF01A1030, ACCENT);
        g.drawString(font, toast, x + 8, y + 5, TEXT, false);
    }

    // ── input ─────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean fromSelf) {
        double mx = event.x(), my = event.y();

        if (mx < SIDE_W) {
            int y = 24;
            for (HudElements.Element el : HudElements.ALL) {
                if (my >= y && my < y + 16) {
                    selected = el.id;
                    buildControls();
                    return true;
                }
                y += 18;
            }
            return super.mouseClicked(event, fromSelf);
        }

        if (event.button() == 0) {
            // topmost box wins, so overlapping elements stay reachable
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
        if (dragging != null) {
            int x = (int) Math.round(event.x() - grabX);
            int y = (int) Math.round(event.y() - grabY);

            // snap to the screen edges and to the horizontal/vertical centre
            if (Math.abs(x - 4) <= SNAP) x = 4;
            if (Math.abs(y - 4) <= SNAP) y = 4;
            if (Math.abs(x + dragW - (width - 4)) <= SNAP) x = width - 4 - dragW;
            if (Math.abs(y + dragH - (height - 4)) <= SNAP) y = height - 4 - dragH;
            if (Math.abs(x + dragW / 2 - width / 2) <= SNAP) x = (width - dragW) / 2;
            if (Math.abs(y + dragH / 2 - height / 2) <= SNAP) y = (height - dragH) / 2;

            HudLayout.Slot s = layout().slot(dragging);
            s.x = HudLayout.fraction(x, dragW, width, 4);
            s.y = HudLayout.fraction(y, dragH, height, 4);
            layout().preset = "Custom";
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            dragging = null;
            layout().save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        HudLayout.Slot s = sel();
        if (s != null && mx >= SIDE_W && dy != 0) {
            s.scale = Math.max(0.5f, Math.min(2f, s.scale + (float) dy * 0.05f));
            layout().preset = "Custom";
            buildControls();
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        HudLayout.Slot s = sel();
        Box b = selected == null ? null : boxFor(selected);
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
                s.x = HudLayout.fraction(b.x + dx, b.w, width, 4);
                s.y = HudLayout.fraction(b.y + dy, b.h, height, 4);
                layout().preset = "Custom";
                layout().save();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        OrphixHud.editorOpen = false;
        layout().clamp();
        layout().save();
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        OrphixHud.editorOpen = false;
        super.removed();
    }
}
