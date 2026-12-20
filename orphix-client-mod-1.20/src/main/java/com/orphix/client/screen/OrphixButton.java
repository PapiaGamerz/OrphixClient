package com.orphix.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/** Flat ORPHIX-styled button: dark panel, orange when primary/selected, orange edge on hover. */
public class OrphixButton extends AbstractButton {

    private final Runnable action;
    private boolean primary;
    private String hint;

    public OrphixButton(int x, int y, int w, int h, String label, Runnable action) {
        super(x, y, w, h, Component.literal(label));
        this.action = action;
    }

    public OrphixButton primary(boolean p) { this.primary = p; return this; }
    public OrphixButton hint(String h) { this.hint = h; return this; }

    @Override public void onPress() { action.run(); }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hover = active && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int fill = !active ? 0xC0141418 : primary ? (hover ? 0xFFFB923C : ORANGE) : (hover ? 0xE0241A12 : 0xC0141418);
        int border = primary ? fill : hover ? ORANGE : 0x40FFFFFF;
        panel(g, x, y, w, h, fill, border);
        if (hover && !primary) g.fill(x + 1, y + 2, x + 3, y + h - 2, ORANGE);
        var font = Minecraft.getInstance().font;
        int color = !active ? 0xFF6B6B78 : primary ? 0xFFFFFFFF : TEXT;
        // The hint owns the right-hand end of the button, so the label is cut to what is left
        // of it. Drawing the full label regardless printed the two on top of each other on any
        // row where the label was long.
        String label = getMessage().getString();
        int textX = x + 12 + (hover && !primary ? 2 : 0);

        // Same rule as the 1.21 button: keep the label whole and drop the hint when both
        // cannot fit, rather than printing one across the other.
        int hintW = hint == null ? 0 : font.width(hint) + 10;
        boolean showHint = hint != null;
        if (showHint && (x + w - hintW - 6 - textX) < font.width(label)) {
            showHint = false;
            hintW = 0;
        }
        int avail = x + w - hintW - 6 - textX;

        if (avail > 12 && font.width(label) > avail) {
            StringBuilder b = new StringBuilder();
            for (char c : label.toCharArray()) {
                if (font.width(b.toString() + c + "..") > avail) break;
                b.append(c);
            }
            label = b + "..";
        }
        g.drawString(font, label, textX, y + (h - 8) / 2, color, false);

        if (showHint) {
            int hw = font.width(hint);
            g.drawString(font, hint, x + w - 10 - hw, y + (h - 8) / 2, primary ? 0xFFEDE4FF : MUTED, false);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
}
