package com.orphix.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX button: a rectangular box with a small, constant corner radius.
 *
 * <p>Deliberately not a pill. Every button in the Java menus uses the same {@link #RADIUS},
 * whatever its height, so the navigation reads as one set of boxes rather than a mix of
 * rounded and square controls.
 */
public class OrphixButton extends AbstractButton {

    /** The one corner radius every ORPHIX box control uses. */
    public static final int RADIUS = 3;

    private final Runnable action;
    private boolean primary;
    private String hint;
    private String icon;
    private boolean centered = true;
    private float labelScale = 1f;

    public OrphixButton(int x, int y, int w, int h, String label, Runnable action) {
        super(x, y, w, h, Component.literal(label));
        this.action = action;
    }

    public OrphixButton primary(boolean p) { this.primary = p; return this; }
    public OrphixButton hint(String h) { this.hint = h; return this; }
    public OrphixButton active(boolean a) { this.active = a; return this; }
    /** A short glyph drawn in a round badge on the left, like the menu references. */
    public OrphixButton icon(String i) { this.icon = i; return this; }
    /** Left-aligns the label; the default is centred. */
    public OrphixButton leftAligned() { this.centered = false; return this; }

    /**
     * Draws the label larger than the rest, for the one or two buttons a screen is really
     * about. The hint beside it stays at the normal size, so the pairing reads as a heading
     * with a note rather than two labels competing.
     */
    public OrphixButton big() { this.labelScale = 1.25f; return this; }

    @Override public void onPress(InputWithModifiers input) { action.run(); }

    @Override
    protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hover = active && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;

        int fill = !active ? 0x90101020
            : primary ? (hover ? 0xFFA78BFA : ACCENT)
            : (hover ? 0xE02A1B55 : 0xC0141228);
        int border = !active ? 0x40FFFFFF
            : primary ? (hover ? 0xFFC4B5FD : ACCENT_DARK)
            : (hover ? ACCENT : 0x55FFFFFF);

        OrphixUi.roundPanel(g, x, y, w, h, RADIUS, fill, border);

        var font = Minecraft.getInstance().font;
        int color = !active ? 0xFF6B6B78 : primary ? 0xFFFFFFFF : hover ? 0xFFFFFFFF : TEXT;
        int textY = y + (h - 8) / 2;

        int iconSpace = 0;
        if (icon != null && h >= 14) {
            int d = h - 8;
            int ix = x + 6;
            // square icon tile, matching the box language of the button itself
            OrphixUi.roundRect(g, ix, y + 4, d, d, 2, primary ? 0x50FFFFFF : 0x552A1B55);
            int gw = font.width(icon);
            g.drawString(font, icon, ix + (d - gw) / 2, y + (h - 8) / 2, color, false);
            iconSpace = d + 10;
        }

        String label = getMessage().getString();

        // A hint is a nicety; the label is the point. On a narrow button the two cannot both
        // fit, and drawing them anyway printed one over the other. So the hint is dropped
        // whenever keeping it would leave the label less room than it needs.
        int hintW = hint == null ? 0 : font.width(hint) + 10;
        boolean showHint = hint != null;
        if (showHint) {
            int needed = Math.round(font.width(label) * labelScale) + 12;
            if (w - iconSpace - hintW < needed) { showHint = false; hintW = 0; }
        }
        // Room for the label alone: the hint and a little breathing space are already spoken
        // for, and a scaled label spends that room faster.
        int avail = w - iconSpace - hintW - 12;
        if (labelScale != 1f) avail = Math.round(avail / labelScale);
        if (font.width(label) > avail && avail > 12) {
            StringBuilder b = new StringBuilder();
            for (char c : label.toCharArray()) {
                if (font.width(b.toString() + c + "..") > avail) break;
                b.append(c);
            }
            label = b + "..";
        }

        // The label is centred in what is left after the icon and the hint, not in the whole
        // button. Centring across the full width let a wide label run under the hint, which is
        // how "Back to Menu" and "Save & exit" ended up printed on top of each other.
        int inner = Math.max(0, w - iconSpace - hintW);

        if (labelScale != 1f) {
            // Drawn through a scaled pose, so its box is measured in scaled pixels too.
            int lw = Math.round(font.width(label) * labelScale);
            int lh = Math.round(8 * labelScale);
            int bx = centered
                ? x + iconSpace + (inner - lw) / 2
                : x + iconSpace + (icon != null ? 0 : 12);
            int by = y + (h - lh) / 2;

            g.pose().pushMatrix();
            g.pose().translate(bx, by);
            g.pose().scale(labelScale, labelScale);
            g.drawString(font, label, 0, 0, color, false);
            g.pose().popMatrix();
        } else {
            int textX = centered
                ? x + iconSpace + (inner - font.width(label)) / 2
                : x + iconSpace + (icon != null ? 0 : 12);
            g.drawString(font, label, textX, textY, color, false);
        }

        if (showHint) {
            int hw = font.width(hint);
            g.drawString(font, hint, x + w - 10 - hw, textY,
                primary ? 0xFFEDE4FF : hover ? 0xFFB9A6E8 : MUTED, false);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
}
