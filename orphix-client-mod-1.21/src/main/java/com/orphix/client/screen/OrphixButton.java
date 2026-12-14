package com.orphix.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/** Flat ORPHIX-styled button: dark panel, purple when primary/selected, purple edge on hover. */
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
    public OrphixButton active(boolean a) { this.active = a; return this; }

    @Override public void onPress(InputWithModifiers input) { action.run(); }

    @Override
    protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hover = active && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int fill = !active ? 0xC00A0A18 : primary ? (hover ? 0xFFA78BFA : ACCENT) : (hover ? 0xE01A1030 : 0xC00A0A18);
        int border = primary ? fill : hover ? ACCENT : 0x30FFFFFF;
        panel(g, x, y, w, h, fill, border);
        if (hover && !primary) g.fill(x + 1, y + 2, x + 3, y + h - 2, ACCENT);
        var font = Minecraft.getInstance().font;
        int color = !active ? 0xFF6B6B78 : primary ? 0xFFFFFFFF : TEXT;
        g.drawString(font, getMessage(), x + 12 + (hover && !primary ? 2 : 0), y + (h - 8) / 2, color, false);
        if (hint != null) {
            int hw = font.width(hint);
            g.drawString(font, hint, x + w - 10 - hw, y + (h - 8) / 2, primary ? 0xFFFFE8D6 : MUTED, false);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
}
