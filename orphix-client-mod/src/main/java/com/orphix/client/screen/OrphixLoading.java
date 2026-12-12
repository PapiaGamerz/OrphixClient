package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * Draws the ORPHIX loading screen over Minecraft's resource loading. Only textures-free
 * primitives are used, because fonts and textures are still loading at this point.
 * The percentage is Minecraft's real resource-reload progress; earlier stages are shown
 * as completed steps (they finished before the game window could draw anything).
 */
public final class OrphixLoading {

    public static final int BG = 0xFF111114;

    private static final String[] STAGES = {
        "INITIALIZING ORPHIX CLIENT",
        "LOADING MINECRAFT",
        "INITIALIZING FABRIC",
        "LOADING ORPHIX MODULES",
        "INITIALIZING GAME RESOURCES",
        "PREPARING GAME SCREEN",
    };

    private OrphixLoading() {}

    public static void draw(GuiGraphicsExtractor g, float progress, boolean finishing, float a) {
        int w = g.guiWidth(), h = g.guiHeight();
        int cx = w / 2;
        int big = h >= 300 ? 2 : 1;

        // soft orange glow + faint grid
        for (int i = 0; i < 6; i++) {
            int r = 40 + i * 22;
            g.fill(cx - r * 2, h / 2 - 40 - r / 2, cx + r * 2, h / 2 - 40 + r / 2, alpha(i % 2 == 0 ? 0x0C14D8FF : 0x0CB07CFF, a));
        }
        for (int x = 0; x < w; x += 24) g.fill(x, 0, x + 1, h, alpha(0x08FFFFFF, a));
        for (int y = 0; y < h; y += 24) g.fill(0, y, w, y + 1, alpha(0x08FFFFFF, a));

        // logo + name
        int logo = 48 * big;
        int top = h / 2 - logo - 34 * big;
        OrphixUi.logo(g, cx - logo / 2, top, logo, a);
        OrphixUi.pixelGradientCentered(g, "ORPHIX", cx, top + logo + 10 * big, 3 * big, OrphixUi.CYAN, OrphixUi.PURPLE, a);
        OrphixUi.pixelCentered(g, "C L I E N T", cx, top + logo + 10 * big + 26 * big, big, alpha(0xFF9AA0AE, a));

        // progress bar
        int barW = Math.min(260 * big, w - 40), barH = 4 * big;
        int bx = cx - barW / 2, by = top + logo + 56 * big;
        int stage = finishing || progress >= 0.999f ? 5 : 4;
        String label = STAGES[stage] + (stage == 4 ? "  " + Math.round(progress * 100) + "%" : "");
        OrphixUi.pixelCentered(g, label, cx, by - 12 * big, big, alpha(TEXT, a));
        g.fill(bx - 1, by - 1, bx + barW + 1, by + barH + 1, alpha(BORDER, a));
        g.fill(bx, by, bx + barW, by + barH, alpha(0xFF1C1C22, a));
        int fillW = Math.round(barW * Math.max(0, Math.min(1, progress)));
        for (int i = 0; i < fillW; i += 2) g.fill(bx + i, by, bx + Math.min(fillW, i + 2), by + barH, alpha(OrphixUi.mix(OrphixUi.CYAN, OrphixUi.PURPLE, (float) i / barW), a));

        // stage checklist (bottom-left)
        int lx = 14, ly = h - 14 - STAGES.length * 11;
        for (int i = 0; i < STAGES.length; i++) {
            boolean done = i < stage;
            boolean active = i == stage;
            int y = ly + i * 11;
            if (done) g.fill(lx, y, lx + 7, y + 7, alpha(OrphixUi.CYAN, a));
            else {
                g.fill(lx, y, lx + 7, y + 7, alpha(active ? OrphixUi.PURPLE : 0xFF3A3A44, a));
                g.fill(lx + 1, y + 1, lx + 6, y + 6, alpha(BG, a));
            }
            OrphixUi.pixelText(g, STAGES[i], lx + 12, y, 1, alpha(done ? MUTED : active ? 0xFFFFFFFF : 0xFF55555F, a));
        }

        // session info (bottom-right)
        String[] info = {
            "PROFILE " + OrphixClient.profileName(),
            "MINECRAFT " + OrphixClient.minecraftVersion() + "  FABRIC " + OrphixClient.loaderVersion(),
            "NOT AN OFFICIAL MINECRAFT PRODUCT",
        };
        for (int i = 0; i < info.length; i++) {
            int tw = OrphixUi.pixelWidth(info[i], 1);
            OrphixUi.pixelText(g, info[i], w - 14 - tw, h - 14 - (info.length - i) * 11 + 4, 1,
                alpha(i == 2 ? 0xFF55555F : MUTED, a));
        }
    }
}
