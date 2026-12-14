package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import com.orphix.client.crosshair.CrosshairRenderer;
import com.orphix.client.crosshair.CrosshairSettings;
import com.orphix.client.crosshair.CrosshairStore;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;

import static com.orphix.client.screen.OrphixUi.*;

/** The ORPHIX crosshair editor: styles, shape controls, a live preview, presets and advanced rules. */
public class CrosshairScreen extends Screen {

    private enum Tab {
        STYLE("Style"), ADVANCED("Advanced"), PRESETS("Presets");
        final String label; Tab(String l) { label = l; }
    }

    private static final int[] SWATCHES = {
        0xFFFFFF, 0xB886FF, 0x8B5CF6, 0x6D28D9, 0xFF4D4D, 0xFF8A3D,
        0xFFD93D, 0x7CFF6B, 0x3DFFD1, 0x3DA5FF, 0xFF6BD6, 0x111111,
    };

    private static Tab lastTab = Tab.STYLE;

    private final Screen parent;
    private Tab tab = lastTab;
    private int px, py, pw, ph, cx, cy, cw;
    private int previewY, previewH;

    /** 0 = closed, 1 = editing the main colour, 2 = editing the outline colour. */
    private int picker;
    private int pickerDrag = -1;

    private EditBox nameBox;
    private String toast = "";
    private long toastUntil;

    public CrosshairScreen(Screen parent) {
        super(Component.literal("Crosshair Settings"));
        this.parent = parent;
    }

    private static CrosshairStore store() { return CrosshairStore.get(); }
    private static CrosshairSettings cfg() { return store().current; }

    // ── layout ────────────────────────────────────────────────────────────

    @Override
    protected void init() {
        pw = Math.min(width - 20, 500);
        ph = Math.min(height - 20, 356);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int sideW = 96;
        cx = px + sideW + 12;
        cy = py + 40;
        cw = pw - sideW - 24;

        int ty = py + 40;
        for (Tab t : Tab.values()) {
            addRenderableWidget(new OrphixButton(px + 8, ty, sideW - 12, 18, t.label,
                () -> { tab = t; lastTab = t; picker = 0; rebuildWidgets(); }).primary(t == tab));
            ty += 21;
        }
        ty += 6;
        addRenderableWidget(new OrphixButton(px + 8, ty, sideW - 12, 18,
            store().enabled ? "Crosshair: ON" : "Crosshair: OFF", () -> {
                store().enabled = !store().enabled; store().save(); rebuildWidgets();
            }).primary(store().enabled));

        addRenderableWidget(new OrphixButton(px + 8, py + ph - 26, sideW - 12, 18, "Done", this::onClose));

        switch (tab) {
            case STYLE -> styleTab();
            case ADVANCED -> advancedTab();
            case PRESETS -> presetsTab();
        }
    }

    private void styleTab() {
        CrosshairSettings s = cfg();
        int gw = (cw - 12) / 4;
        String[] styles = CrosshairSettings.STYLES;
        for (int i = 0; i < styles.length; i++) {
            String id = styles[i];
            int gx = cx + (i % 4) * (gw + 4);
            int gy = cy + 10 + (i / 4) * 34;
            addRenderableWidget(new StyleButton(gx, gy, gw, 30, id, () -> {
                s.style = id; store().save(); rebuildWidgets();
            }, () -> s.style.equals(id)));
        }

        int y = cy + 84, half = (cw - 6) / 2;
        boolean shape = !"default".equals(s.style);

        slider(cx, y, half, 0.5, 20, s.size, v -> String.format("Size: %.1f", v), v -> s.size = (float) (double) v, shape);
        slider(cx + half + 6, y, half, 0.5, 8, s.thickness, v -> String.format("Thickness: %.1f", v), v -> s.thickness = (float) (double) v, shape);
        y += 22;
        slider(cx, y, half, 0, 16, s.gap, v -> String.format("Gap: %.1f", v), v -> s.gap = (float) (double) v, shape);
        slider(cx + half + 6, y, half, 0.05, 1, s.opacity, v -> String.format("Opacity: %d%%", Math.round(v * 100)), v -> s.opacity = (float) (double) v, shape);
        y += 22;
        slider(cx, y, half, 0.25, 4, s.scale, v -> String.format("Scale: %.2fx", v), v -> s.scale = (float) (double) v, shape);
        slider(cx + half + 6, y, half, 0.5, 4, s.outlineThickness, v -> String.format("Outline width: %.1f", v), v -> s.outlineThickness = (float) (double) v, shape && s.outline);
        y += 22;

        addRenderableWidget(new OrphixButton(cx, y, half, 20, "Color", () -> { picker = 1; rebuildWidgets(); }).active(shape));
        addRenderableWidget(new OrphixButton(cx + half + 6, y, half, 20, "Outline: " + onOff(s.outline), () -> {
            s.outline = !s.outline; store().save(); rebuildWidgets();
        }).active(shape));
        y += 22;

        if ("custom".equals(s.style)) {
            int third = (cw - 12) / 3;
            toggle(cx, y, third, () -> "Dot: " + onOff(s.centerDot), () -> s.centerDot = !s.centerDot);
            toggle(cx + third + 6, y, third, () -> "Lines: " + onOff(s.innerLines), () -> s.innerLines = !s.innerLines);
            toggle(cx + (third + 6) * 2, y, third, () -> "Ring: " + onOff(s.customCircle), () -> s.customCircle = !s.customCircle);
            y += 22;
            toggle(cx, y, half, () -> "Outer ticks: " + onOff(s.outerLines), () -> s.outerLines = !s.outerLines);
            toggle(cx + half + 6, y, half, () -> "Dynamic: " + onOff(s.dynamic), () -> s.dynamic = !s.dynamic);
        } else {
            toggle(cx, y, half, () -> "Center dot: " + onOff(s.centerDot), () -> s.centerDot = !s.centerDot);
            toggle(cx + half + 6, y, half, () -> "Dynamic: " + onOff(s.dynamic), () -> s.dynamic = !s.dynamic);
        }
        y += 26;

        previewY = y;
        previewH = Math.max(34, py + ph - 32 - y);
        int by = py + ph - 26;
        int bw = (cw - 6) / 2;
        addRenderableWidget(new OrphixButton(cx, by, bw, 18, "Reset Default", () -> {
            store().resetCurrent(); flash("Reset to the ORPHIX default"); rebuildWidgets();
        }));
        addRenderableWidget(new OrphixButton(cx + bw + 6, by, bw, 18, "Apply Changes", () -> {
            cfg().clamp(); store().save(); flash("Saved");
        }).primary(true));
    }

    private void advancedTab() {
        CrosshairStore st = store();
        OrphixConfig c = OrphixConfig.get();
        int y = cy + 6;
        toggle(cx, y, cw, () -> "Hide crosshair in menus: " + onOff(st.hideInMenus), () -> st.hideInMenus = !st.hideInMenus);
        y += 23;
        toggle(cx, y, cw, () -> "Hide while chat is open: " + onOff(st.hideWhenChatOpen), () -> st.hideWhenChatOpen = !st.hideWhenChatOpen);
        y += 23;
        toggle(cx, y, cw, () -> "First person only: " + onOff(st.firstPersonOnly), () -> st.firstPersonOnly = !st.firstPersonOnly);
        y += 23;
        toggle(cx, y, cw, () -> "Dynamic crosshair: " + onOff(cfg().dynamic), () -> cfg().dynamic = !cfg().dynamic);
        y += 23;
        addRenderableWidget(new OrphixButton(cx, y, cw, 20,
            "Separate settings per profile: " + onOff(c.crosshairPerProfile), () -> {
                c.crosshairPerProfile = !c.crosshairPerProfile;
                c.save();
                CrosshairStore.invalidate();
                flash(c.crosshairPerProfile ? "Now using this profile's own crosshair" : "Now using the shared crosshair");
                rebuildWidgets();
            }));
        y += 26;

        previewY = y;
        previewH = Math.max(34, py + ph - 10 - y);
    }

    private void presetsTab() {
        CrosshairStore st = store();
        int y = cy + 6;

        nameBox = new EditBox(font, cx, y, cw - 106, 18, Component.literal("Preset name"));
        nameBox.setMaxLength(28);
        nameBox.setHint(Component.literal("Preset name"));
        addRenderableWidget(nameBox);
        addRenderableWidget(new OrphixButton(cx + cw - 100, y, 100, 18, "Save Current", () -> {
            String n = nameBox.getValue().trim();
            if (n.isEmpty()) { flash("Type a name first"); return; }
            st.savePreset(n);
            nameBox.setValue("");
            flash("Saved preset \"" + n + "\"");
            rebuildWidgets();
        }).primary(true));
        y += 24;

        List<String> names = st.presetNames();
        int rows = Math.min(names.size(), 5);
        for (int i = 0; i < rows; i++) {
            String n = names.get(i);
            addRenderableWidget(new OrphixButton(cx, y, cw - 150, 18, n, () -> {
                st.loadPreset(n); flash("Loaded \"" + n + "\""); rebuildWidgets();
            }));
            addRenderableWidget(new OrphixButton(cx + cw - 146, y, 70, 18, "Rename", () -> {
                String to = nameBox == null ? "" : nameBox.getValue().trim();
                if (to.isEmpty()) { flash("Type the new name above first"); return; }
                st.renamePreset(n, to);
                nameBox.setValue("");
                flash("Renamed to \"" + to + "\"");
                rebuildWidgets();
            }));
            addRenderableWidget(new OrphixButton(cx + cw - 72, y, 72, 18, "Delete", () -> {
                st.deletePreset(n); flash("Deleted \"" + n + "\""); rebuildWidgets();
            }));
            y += 21;
        }
        if (names.isEmpty()) y += 12;
        y += 6;

        int half = (cw - 6) / 2;
        addRenderableWidget(new OrphixButton(cx, y, half, 18, "Export to clipboard", () -> {
            minecraft.keyboardHandler.setClipboard(st.exportCurrent());
            flash("Crosshair copied to the clipboard");
        }));
        addRenderableWidget(new OrphixButton(cx + half + 6, y, half, 18, "Import from clipboard", () -> {
            if (st.importCurrent(minecraft.keyboardHandler.getClipboard())) {
                flash("Imported");
                rebuildWidgets();
            } else {
                flash("The clipboard does not hold an ORPHIX crosshair");
            }
        }));
        y += 24;

        previewY = y;
        previewH = Math.max(34, py + ph - 10 - y);
    }

    // ── drawing ───────────────────────────────────────────────────────────

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        panel(g, px, py, pw, ph, 0xF00A0A1A, 0xFF1E1E3A);
        g.fill(px + 1, py + 1, px + 97, py + ph - 1, 0xFF080818);
        OrphixUi.logo(g, px + 8, py + 8, 20, 1f);
        OrphixUi.pixelText(g, "ORPHIX", px + 33, py + 11, 1, 0xFFFFFFFF);
        g.drawString(font, "Crosshair", px + 33, py + 20, MUTED, false);

        g.drawString(font, "Crosshair Settings", cx, py + 12, 0xFFFFFFFF, false);
        g.drawString(font, subtitle(), cx, py + 24, MUTED, false);

        if (tab == Tab.STYLE) g.drawString(font, "Crosshair Style", cx, cy, MUTED, false);
        if (tab == Tab.PRESETS && store().presetNames().isEmpty())
            g.drawString(font, "No presets yet — name one above and press Save Current.", cx, cy + 34, MUTED, false);

        super.render(g, mouseX, mouseY, partialTick);

        drawPreview(g);

        if (System.currentTimeMillis() < toastUntil) {
            int tw = font.width(toast);
            int tx = px + (pw - tw) / 2, ty = py + ph - 46;
            panel(g, tx - 8, ty - 5, tw + 16, 18, 0xF0160B2E, ACCENT);
            g.drawString(font, toast, tx, ty, 0xFFEADFFF, false);
        }

        if (picker != 0) drawPicker(g, mouseX, mouseY);
    }

    private String subtitle() {
        return switch (tab) {
            case STYLE -> "Pick a style, then shape it — changes apply at once";
            case ADVANCED -> "When the crosshair shows, and where it is saved";
            case PRESETS -> "Save, load and share your crosshairs";
        };
    }

    /** A stylised sky-and-ground scene so the crosshair is judged against real contrast, not flat grey. */
    private void drawPreview(GuiGraphics g) {
        if (previewH <= 0) return;
        int x1 = cx, x2 = cx + cw, y1 = previewY, y2 = previewY + previewH;
        g.drawString(font, "Preview", x1, y1 - 10, MUTED, false);
        panel(g, x1, y1, cw, previewH, 0xFF0C0C20, BORDER);

        int ix1 = x1 + 1, iy1 = y1 + 1, ix2 = x2 - 1, iy2 = y2 - 1;
        g.enableScissor(ix1, iy1, ix2, iy2);
        int horizon = iy1 + (iy2 - iy1) * 3 / 5;
        g.fillGradient(ix1, iy1, ix2, horizon, 0xFF2B1B55, 0xFFC2642F);
        g.fillGradient(ix1, horizon, ix2, iy2, 0xFF2E5230, 0xFF17301B);

        int sunX = ix1 + (ix2 - ix1) / 4, sunY = horizon - 12;
        g.fill(sunX - 7, sunY - 7, sunX + 7, sunY + 7, 0xFFFFD98A);

        // blocky treeline, so the crosshair sits over both light sky and dark ground
        for (int i = 0; i < 9; i++) {
            int bx = ix1 + i * (ix2 - ix1) / 9;
            int bw = Math.max(4, (ix2 - ix1) / 9 - 2);
            int bh = 6 + ((i * 37) % 13);
            g.fill(bx, horizon - bh, bx + bw, horizon, 0xFF1D3A22);
        }
        g.fill(ix1, horizon, ix2, horizon + 1, 0xFF0F2413);

        if (store().enabled && !"default".equals(cfg().style)) {
            float extra = Math.min(3.2f, Math.max(1.6f, previewH / 34f));
            CrosshairRenderer.draw(g, (ix1 + ix2) / 2, (iy1 + iy2) / 2, cfg(), 0f, extra);
        } else {
            String msg = store().enabled ? "Minecraft's own crosshair" : "Crosshair turned off";
            g.drawString(font, msg, (ix1 + ix2) / 2 - font.width(msg) / 2, (iy1 + iy2) / 2 - 4, 0xFFEADFFF, true);
        }
        g.disableScissor();
    }

    // ── colour picker ─────────────────────────────────────────────────────

    private int pickerX() { return cx + 4; }
    private int pickerY() { return cy + 50; }
    private int pickerW() { return Math.min(cw - 8, 232); }
    private int pickerH() { return 118; }

    private int pickedColor() { return picker == 2 ? cfg().outlineColor : cfg().color; }

    private void setPickedColor(int rgb) {
        if (picker == 2) cfg().outlineColor = rgb & 0xFFFFFF;
        else cfg().color = rgb & 0xFFFFFF;
        store().save();
    }

    private void drawPicker(GuiGraphics g, int mouseX, int mouseY) {
        int x = pickerX(), y = pickerY(), w = pickerW(), h = pickerH();
        g.fill(px + 1, py + 1, px + pw - 1, py + ph - 1, 0xB0000000);
        panel(g, x, y, w, h, 0xF8140A2C, ACCENT);

        int col = pickedColor();
        g.drawString(font, picker == 2 ? "Outline colour" : "Crosshair colour", x + 8, y + 7, 0xFFFFFFFF, false);
        String hex = String.format("#%06X", col);
        g.drawString(font, hex, x + w - 8 - font.width(hex), y + 7, 0xFFEADFFF, false);
        panel(g, x + w - 16 - font.width(hex) - 14, y + 5, 12, 11, 0xFF000000 | col, BORDER);

        String[] ch = {"R", "G", "B"};
        for (int i = 0; i < 3; i++) {
            int by = y + 22 + i * 16;
            int v = (col >> (16 - i * 8)) & 0xFF;
            g.drawString(font, ch[i], x + 8, by + 2, MUTED, false);
            int bx1 = x + 20, bx2 = x + w - 34;
            g.fill(bx1, by, bx2, by + 10, 0xFF0A0A1A);
            int fillTo = bx1 + (bx2 - bx1) * v / 255;
            int bar = switch (i) { case 0 -> 0xFFFF5555; case 1 -> 0xFF55FF55; default -> 0xFF5599FF; };
            g.fill(bx1, by, fillTo, by + 10, bar);
            g.fill(fillTo - 1, by - 1, fillTo + 1, by + 11, 0xFFFFFFFF);
            String num = String.valueOf(v);
            g.drawString(font, num, x + w - 28, by + 2, 0xFFEADFFF, false);
        }

        int sy = y + 74;
        g.drawString(font, "Swatches", x + 8, sy - 10, MUTED, false);
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = x + 8 + (i % 12) * 17;
            boolean on = (SWATCHES[i] & 0xFFFFFF) == col;
            panel(g, sx, sy, 15, 15, 0xFF000000 | SWATCHES[i], on ? 0xFFFFFFFF : BORDER);
        }

        int cyb = y + h - 20;
        boolean hover = mouseX >= x + w - 60 && mouseX < x + w - 8 && mouseY >= cyb && mouseY < cyb + 15;
        panel(g, x + w - 60, cyb, 52, 15, hover ? ACCENT : 0xC00A0A18, hover ? ACCENT : 0x30FFFFFF);
        g.drawString(font, "Close", x + w - 44, cyb + 4, 0xFFFFFFFF, false);
    }

    private boolean pickerClick(double mx, double my, boolean drag) {
        int x = pickerX(), y = pickerY(), w = pickerW(), h = pickerH();

        for (int i = 0; i < 3; i++) {
            int by = y + 22 + i * 16;
            int bx1 = x + 20, bx2 = x + w - 34;
            if ((drag ? pickerDrag == i : my >= by - 2 && my < by + 12) && (drag || (mx >= bx1 - 2 && mx < bx2 + 2))) {
                int v = (int) Math.round(Math.max(0, Math.min(1, (mx - bx1) / (double) (bx2 - bx1))) * 255);
                int col = pickedColor();
                int shift = 16 - i * 8;
                setPickedColor((col & ~(0xFF << shift)) | (v << shift));
                pickerDrag = i;
                return true;
            }
        }
        if (drag) return pickerDrag >= 0;

        int sy = y + 74;
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = x + 8 + (i % 12) * 17;
            if (mx >= sx && mx < sx + 15 && my >= sy && my < sy + 15) { setPickedColor(SWATCHES[i]); return true; }
        }
        int cyb = y + h - 20;
        if (mx >= x + w - 60 && mx < x + w - 8 && my >= cyb && my < cyb + 15) { picker = 0; rebuildWidgets(); return true; }
        if (mx < x || mx >= x + w || my < y || my >= y + h) { picker = 0; rebuildWidgets(); return true; }
        return true;
    }

    // ── input ─────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean fromSelf) {
        if (picker != 0 && event.button() == 0) {
            pickerDrag = -1;
            return pickerClick(event.x(), event.y(), false);
        }
        return super.mouseClicked(event, fromSelf);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (picker != 0 && pickerDrag >= 0) return pickerClick(event.x(), event.y(), true);
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        pickerDrag = -1;
        return super.mouseReleased(event);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        cfg().clamp();
        store().save();
        minecraft.setScreen(parent);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private void flash(String msg) { toast = msg; toastUntil = System.currentTimeMillis() + 2200; }

    private static String onOff(boolean b) { return b ? "ON" : "OFF"; }

    private void toggle(int x, int y, int w, Supplier<String> label, Runnable flip) {
        OrphixButton[] ref = new OrphixButton[1];
        ref[0] = new OrphixButton(x, y, w, 20, label.get(), () -> {
            flip.run();
            store().save();
            ref[0].setMessage(Component.literal(label.get()));
        });
        addRenderableWidget(ref[0]);
    }

    private void slider(int x, int y, int w, double min, double max, double v,
                        DoubleFunction<String> label, Consumer<Double> set, boolean enabled) {
        Slider s = new Slider(x, y, w, min, max, v, label, set);
        s.active = enabled;
        addRenderableWidget(s);
    }

    /** Slider over [min, max] that writes straight through to the live crosshair. */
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
        @Override protected void applyValue() { set.accept(real()); CrosshairStore.get().save(); }
    }

    /** A style tile that draws the crosshair it selects, rather than a label alone. */
    private static final class StyleButton extends OrphixButton {
        private final String style;
        private final Supplier<Boolean> selected;

        StyleButton(int x, int y, int w, int h, String style, Runnable action, Supplier<Boolean> selected) {
            super(x, y, w, h, "", action);
            this.style = style;
            this.selected = selected;
        }

        @Override
        protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean on = selected.get();
            boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
            panel(g, x, y, w, h, on ? 0xFF2A1458 : hover ? 0xE01A1030 : 0xC00A0A18, on ? ACCENT : hover ? ACCENT : 0x30FFFFFF);

            var font = net.minecraft.client.Minecraft.getInstance().font;
            String name = CrosshairSettings.label(style);
            g.drawString(font, name, x + (w - font.width(name)) / 2, y + h - 10, on ? 0xFFFFFFFF : TEXT, false);

            if ("default".equals(style)) {
                int ix = x + w / 2, iy = y + 10;
                g.fill(ix - 5, iy - 1, ix - 2, iy + 1, 0xFFE8E8F2);
                g.fill(ix + 2, iy - 1, ix + 5, iy + 1, 0xFFE8E8F2);
                g.fill(ix - 1, iy - 5, ix + 1, iy - 2, 0xFFE8E8F2);
                g.fill(ix - 1, iy + 2, ix + 1, iy + 5, 0xFFE8E8F2);
            } else {
                CrosshairSettings icon = CrosshairSettings.defaults();
                icon.style = style;
                icon.size = "dot".equals(style) ? 4f : 4.5f;
                icon.thickness = 1.2f;
                icon.gap = 2f;
                icon.scale = 1f;
                icon.outline = false;
                icon.centerDot = "feather".equals(style);
                icon.innerLines = true;
                icon.customCircle = "custom".equals(style);
                icon.outerLines = "custom".equals(style);
                icon.color = on ? 0xD8B4FF : 0xE8E8F2;
                CrosshairRenderer.draw(g, x + w / 2, y + 10, icon, 0f, 1f);
            }
        }
    }
}
