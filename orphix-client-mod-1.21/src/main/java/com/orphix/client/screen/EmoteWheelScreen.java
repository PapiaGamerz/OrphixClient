package com.orphix.client.screen;

import com.orphix.client.module.Emotes;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/** In-game emote picker; Wave is free and all animations are local client poses. */
public final class EmoteWheelScreen extends Screen {
    private int px, py, pw, ph;
    public EmoteWheelScreen(Screen parent) { super(Component.literal("ORPHIX Emotes")); }
    @Override protected void init() {
        pw = Math.min(440, width - 20); ph = Math.min(258, height - 20);
        px = (width - pw) / 2; py = (height - ph) / 2;
        int gap = 6, cols = 2, bw = (pw - 30 - gap) / cols, bh = 27;
        String[] names = Emotes.names();
        for (int i = 0; i < names.length; i++) {
            final int index = i; int x = px + 12 + (i % cols) * (bw + gap); int y = py + 42 + (i / cols) * (bh + 5);
            addRenderableWidget(new OrphixButton(x, y, bw, bh, (i == 0 ? "FREE  " : "") + names[i], () -> {
                Emotes.preview(index);
            }).primary(i == 0));
        }
        addRenderableWidget(new OrphixButton(px + 12, py + ph - 34, (pw - 30) / 2, 24, "STOP ANIMATION", Emotes::cancel));
        addRenderableWidget(new OrphixButton(px + 18 + (pw - 30) / 2, py + ph - 34, (pw - 30) / 2, 24, "CLOSE", () -> onClose()));
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x80070716);
    }
    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        panel(g, px, py, pw, ph, 0xF00A0A18, 0xFF7944D8);
        g.drawString(font, "ORPHIX EMOTES", px + 14, py + 13, 0xFFFFFFFF, false);
        g.drawString(font, "Local animation preview · Shift+1 = FREE Wave", px + 14, py + ph - 48, 0xFFBDB1E8, false);
        super.render(g, mx, my, pt);
    }
    @Override public boolean isPauseScreen() { return false; }
}
