package com.orphix.client.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Minecraft-style hearts drawn from fills, so they need no texture atlas and stay crisp at
 * any GUI scale. Each heart is 9x8 source pixels and can be drawn full, half or empty.
 */
public final class Hearts {

    public static final int W = 9, H = 8, SPACING = 8;

    /** 1 = heart body, 0 = outside. */
    private static final String[] SHAPE = {
        ".##...##.",
        "#########",
        "#########",
        "#########",
        ".#######.",
        "..#####..",
        "...###...",
        "....#....",
    };

    /** Heart colours for the states the game can put the player in. */
    public static final int RED = 0xFFFF2B2B, RED_DARK = 0xFFA81414;
    public static final int GOLD = 0xFFFFD24A, GOLD_DARK = 0xFFB4860C;
    public static final int POISON = 0xFF7BB341, POISON_DARK = 0xFF4A6E24;
    public static final int WITHER = 0xFF3A3A42, WITHER_DARK = 0xFF18181C;
    public static final int EMPTY = 0xFF2B2B33, EMPTY_EDGE = 0xFF14141A;

    private Hearts() {}

    /**
     * Draws one heart.
     *
     * @param fill 0 = empty, 1 = half, 2 = full
     */
    public static void draw(GuiGraphicsExtractor g, int x, int y, int fill, int bright, int dark, float alpha) {
        int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
        if (a <= 0) return;
        int emptyC = (Math.round(a * 0.85f) << 24) | (EMPTY & 0xFFFFFF);
        int edgeC = (Math.round(a * 0.85f) << 24) | (EMPTY_EDGE & 0xFFFFFF);
        int brightC = (a << 24) | (bright & 0xFFFFFF);
        int darkC = (a << 24) | (dark & 0xFFFFFF);

        for (int r = 0; r < H; r++) {
            String row = SHAPE[r];
            for (int c = 0; c < W; c++) {
                if (row.charAt(c) != '#') continue;
                boolean covered = fill == 2 || (fill == 1 && c < W / 2);
                int color;
                if (!covered) color = (r == 0 || r == H - 1) ? edgeC : emptyC;
                // the top-left pixels read as the highlight, the bottom rows as the shade
                else if (r <= 1 && c <= 2) color = brightC;
                else if (r >= H - 3) color = darkC;
                else color = brightC;
                g.fill(x + c, y + r, x + c + 1, y + r + 1, color);
            }
        }
    }

    /** Number of hearts needed for a health value (two health points per heart). */
    public static int count(float health) {
        return Math.max(0, (int) Math.ceil(health / 2f));
    }

    /** 0, 1 or 2 for heart {@code index} given the current health. */
    public static int fillFor(int index, float health) {
        float remaining = health - index * 2f;
        if (remaining >= 2f) return 2;
        if (remaining >= 1f) return 1;
        return 0;
    }
}
