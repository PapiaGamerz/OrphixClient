package com.orphix.client.screen;

import net.minecraft.client.gui.GuiGraphics;

import java.util.HashMap;
import java.util.Map;

/** Drawing helpers that need no textures or fonts (safe while resources are still loading). */
public final class OrphixUi {

    public static final int BG = 0xFF0A0A1A, SURFACE = 0xFF0E0E1E, SURFACE2 = 0xFF12122A, BORDER = 0xFF1E1E3A;
    public static final int ACCENT = 0xFF8B5CF6, ACCENT_DARK = 0xFF7C3AED, TEXT = 0xFFEAEAF4, MUTED = 0xFF7C7C9A;
    @Deprecated public static final int ORANGE = ACCENT, ORANGE_DARK = ACCENT_DARK;

    private OrphixUi() {}

    public static int alpha(int argb, float a) {
        int al = Math.round(((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, a)));
        return (al << 24) | (argb & 0xFFFFFF);
    }

    /** Rectangle with 1px cut corners (reads as rounded at GUI scale). */
    public static void panel(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x + 1, y, x + w - 1, y + h, border);
        g.fill(x, y + 1, x + w, y + h - 1, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }


    // ── rounded shapes ────────────────────────────────────────────────────

    /**
     * How far a rounded corner is inset on a given row.
     * Uses a circle so the curve reads as a true radius rather than a chamfer.
     */
    private static int cornerInset(int row, int radius) {
        if (row >= radius) return 0;
        float dy = radius - row - 0.5f;
        return radius - (int) Math.ceil(Math.sqrt(Math.max(0f, radius * radius - dy * dy)) - 0.001f);
    }

    /** Filled rectangle with genuinely rounded corners, drawn one span per row. */
    public static void roundRect(GuiGraphics g, int x, int y, int w, int h, int radius, int argb) {
        if (w <= 0 || h <= 0) return;
        radius = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        for (int row = 0; row < h; row++) {
            int inset = cornerInset(Math.min(row, h - 1 - row), radius);
            g.fill(x + inset, y + row, x + w - inset, y + row + 1, argb);
        }
    }

    /** Rounded rectangle with a one-pixel border. */
    public static void roundPanel(GuiGraphics g, int x, int y, int w, int h, int radius, int fill, int border) {
        roundRect(g, x, y, w, h, radius, border);
        roundRect(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, radius - 1), fill);
    }

    /** Pill: a rounded rectangle whose corners are as round as the height allows. */
    public static void pill(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        roundPanel(g, x, y, w, h, h / 2, fill, border);
    }

    /** Circle centred in the given square box. */
    public static void circle(GuiGraphics g, int x, int y, int size, int fill, int border) {
        roundPanel(g, x, y, size, size, size / 2, fill, border);
    }

    // ── ORPHIX bolt mark (pixel art, 10x14 cells) ─────────────────────────

    private static final String[] UNUSED_BOLT = {
        "......####",
        ".....####.",
        "....####..",
        "...####...",
        "..####....",
        ".#########",
        "#########.",
        "....####..",
        "...####...",
        "..####....",
        ".####.....",
        "####......",
        "###.......",
        "##........",
    };

    /** The ORPHIX logo (hexagon + cube); size = edge in GUI pixels. Uses fills only. */
    public static void logo(GuiGraphics g, int x, int y, int size, float a) {
        int n = OrphixLogoArt.SIZE;
        int[] r = OrphixLogoArt.RUNS;
        for (int i = 0; i < r.length; i += 4) {
            int x0 = x + r[i] * size / n, x1 = x + (r[i] + r[i + 2]) * size / n;
            int y0 = y + r[i + 1] * size / n, y1 = y + (r[i + 1] + 1) * size / n;
            if (x1 > x0 && y1 > y0) g.fill(x0, y0, x1, y1, alpha(r[i + 3], a));
        }
    }

    public static final int CYAN = 0xFF14D8FF, PURPLE = 0xFFB07CFF;

    /** Mixes two ARGB colours (t = 0..1). */
    public static int mix(int c1, int c2, float t) {
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int v1 = (c1 >>> sh) & 0xFF, v2 = (c2 >>> sh) & 0xFF;
            r |= Math.round(v1 + (v2 - v1) * t) << sh;
        }
        return r;
    }

    /** Pixel-font text with a left-to-right colour gradient, centred on cx. */
    public static void pixelGradientCentered(GuiGraphics g, String s, int cx, int y, int scale, int c1, int c2, float a) {
        int x = cx - pixelWidth(s, scale) / 2;
        for (int i = 0; i < s.length(); i++) {
            float t = s.length() <= 1 ? 0 : (float) i / (s.length() - 1);
            pixelText(g, String.valueOf(s.charAt(i)), x + i * 6 * scale, y, scale, alpha(mix(c1, c2, t), a));
        }
    }

    // ── 5x7 pixel font ────────────────────────────────────────────────────

    private static final Map<Character, String[]> GLYPHS = new HashMap<>();
    static {
        GLYPHS.put('A', new String[]{".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"});
        GLYPHS.put('B', new String[]{"####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."});
        GLYPHS.put('C', new String[]{".####", "#....", "#....", "#....", "#....", "#....", ".####"});
        GLYPHS.put('D', new String[]{"####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."});
        GLYPHS.put('E', new String[]{"#####", "#....", "#....", "####.", "#....", "#....", "#####"});
        GLYPHS.put('F', new String[]{"#####", "#....", "#....", "####.", "#....", "#....", "#...."});
        GLYPHS.put('G', new String[]{".####", "#....", "#....", "#.###", "#...#", "#...#", ".###."});
        GLYPHS.put('H', new String[]{"#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"});
        GLYPHS.put('I', new String[]{"#####", "..#..", "..#..", "..#..", "..#..", "..#..", "#####"});
        GLYPHS.put('J', new String[]{"....#", "....#", "....#", "....#", "#...#", "#...#", ".###."});
        GLYPHS.put('K', new String[]{"#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"});
        GLYPHS.put('L', new String[]{"#....", "#....", "#....", "#....", "#....", "#....", "#####"});
        GLYPHS.put('M', new String[]{"#...#", "##.##", "#.#.#", "#...#", "#...#", "#...#", "#...#"});
        GLYPHS.put('N', new String[]{"#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"});
        GLYPHS.put('O', new String[]{".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."});
        GLYPHS.put('P', new String[]{"####.", "#...#", "#...#", "####.", "#....", "#....", "#...."});
        GLYPHS.put('Q', new String[]{".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"});
        GLYPHS.put('R', new String[]{"####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"});
        GLYPHS.put('S', new String[]{".####", "#....", "#....", ".###.", "....#", "....#", "####."});
        GLYPHS.put('T', new String[]{"#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."});
        GLYPHS.put('U', new String[]{"#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."});
        GLYPHS.put('V', new String[]{"#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."});
        GLYPHS.put('W', new String[]{"#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"});
        GLYPHS.put('X', new String[]{"#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"});
        GLYPHS.put('Y', new String[]{"#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."});
        GLYPHS.put('Z', new String[]{"#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"});
        GLYPHS.put('0', new String[]{".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."});
        GLYPHS.put('1', new String[]{"..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."});
        GLYPHS.put('2', new String[]{".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"});
        GLYPHS.put('3', new String[]{"####.", "....#", "....#", ".###.", "....#", "....#", "####."});
        GLYPHS.put('4', new String[]{"#...#", "#...#", "#...#", "#####", "....#", "....#", "....#"});
        GLYPHS.put('5', new String[]{"#####", "#....", "####.", "....#", "....#", "#...#", ".###."});
        GLYPHS.put('6', new String[]{".###.", "#....", "#....", "####.", "#...#", "#...#", ".###."});
        GLYPHS.put('7', new String[]{"#####", "....#", "...#.", "..#..", "..#..", "..#..", "..#.."});
        GLYPHS.put('8', new String[]{".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."});
        GLYPHS.put('9', new String[]{".###.", "#...#", "#...#", ".####", "....#", "....#", ".###."});
        GLYPHS.put('%', new String[]{"##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##"});
        GLYPHS.put('.', new String[]{".....", ".....", ".....", ".....", ".....", ".##..", ".##.."});
        GLYPHS.put(':', new String[]{".....", ".##..", ".##..", ".....", ".##..", ".##..", "....."});
        GLYPHS.put('-', new String[]{".....", ".....", ".....", "#####", ".....", ".....", "....."});
        GLYPHS.put('+', new String[]{".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."});
        GLYPHS.put('/', new String[]{"....#", "....#", "...#.", "..#..", ".#...", "#....", "#...."});
        GLYPHS.put(' ', new String[]{".....", ".....", ".....", ".....", ".....", ".....", "....."});
    }

    public static int pixelWidth(String s, int scale) { return s.length() * 6 * scale - scale; }

    /** Draws upper-case text with the built-in pixel font; returns the width. */
    public static int pixelText(GuiGraphics g, String s, int x, int y, int scale, int color) {
        int cx = x;
        for (char ch : s.toUpperCase().toCharArray()) {
            String[] rows = GLYPHS.getOrDefault(ch, GLYPHS.get(' '));
            for (int r = 0; r < 7; r++)
                for (int c = 0; c < 5; c++)
                    if (rows[r].charAt(c) == '#')
                        g.fill(cx + c * scale, y + r * scale, cx + (c + 1) * scale, y + (r + 1) * scale, color);
            cx += 6 * scale;
        }
        return cx - x - scale;
    }

    public static void pixelCentered(GuiGraphics g, String s, int cx, int y, int scale, int color) {
        pixelText(g, s, cx - pixelWidth(s, scale) / 2, y, scale, color);
    }
}
