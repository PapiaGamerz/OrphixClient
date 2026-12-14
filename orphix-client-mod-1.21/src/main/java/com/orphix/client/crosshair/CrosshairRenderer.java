package com.orphix.client.crosshair;

import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix3x2fStack;

/**
 * Draws a crosshair out of plain rectangles, so it needs no texture and batches into the HUD's
 * existing draw call. Geometry is built in sub-pixel units and scaled down by the pose matrix,
 * which is what lets fractional sizes and thicknesses come out smooth at any GUI scale.
 */
public final class CrosshairRenderer {

    /** Sub-pixel units per GUI pixel. */
    private static final int SS = 4;

    private CrosshairRenderer() {}

    public static void draw(GuiGraphics g, int cx, int cy, CrosshairSettings s, float spread) {
        draw(g, cx, cy, s, spread, 1f);
    }

    /** extraScale multiplies the crosshair's own scale; the editor uses it to blow previews up. */
    public static void draw(GuiGraphics g, int cx, int cy, CrosshairSettings s, float spread, float extraScale) {
        if ("default".equals(s.style)) return;

        int alpha = Math.round(Math.max(0f, Math.min(1f, s.opacity)) * 255f);
        if (alpha <= 0) return;
        int main = (alpha << 24) | (s.color & 0xFFFFFF);

        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        float k = s.scale * extraScale / SS;
        pose.scale(k, k);

        if (s.outline) {
            int oa = Math.round(alpha * 0.85f);
            int outline = (oa << 24) | (s.outlineColor & 0xFFFFFF);
            shape(g, s, spread, s.outlineThickness * SS, outline);
        }
        shape(g, s, spread, 0f, main);

        pose.popMatrix();
    }

    // ── shapes ────────────────────────────────────────────────────────────

    /** Draws the whole crosshair grown outwards by {@code inflate} units; the outline pass is this with inflate > 0. */
    private static void shape(GuiGraphics g, CrosshairSettings s, float spread, float inflate, int argb) {
        float len = s.size * SS;
        float thick = s.thickness * SS;
        float gap = (s.gap + spread) * SS;

        switch (s.style) {
            case "circle" -> {
                ring(g, len, thick + inflate * 2, argb);
                if (s.centerDot) disc(g, thick + inflate, argb);
            }
            case "square" -> {
                box(g, len, thick, inflate, argb);
                if (s.centerDot) disc(g, thick + inflate, argb);
            }
            case "dot" -> disc(g, len / 2f + inflate, argb);
            case "cross" -> {
                arms(g, gap, len, thick, inflate, argb);
                if (s.centerDot) disc(g, thick + inflate, argb);
            }
            case "plus" -> {
                arms(g, 0, len + gap, thick, inflate, argb);
                if (s.centerDot) disc(g, thick + inflate, argb);
            }
            case "feather" -> {
                ring(g, len, thick + inflate * 2, argb);
                float tickFrom = len + thick / 2f + gap;
                ticks(g, tickFrom, len * 0.55f, thick, inflate, argb);
                disc(g, thick * 0.8f + inflate, argb);
            }
            case "custom" -> {
                if (s.customCircle) ring(g, len, thick + inflate * 2, argb);
                if (s.innerLines) arms(g, gap, len, thick, inflate, argb);
                if (s.outerLines) ticks(g, gap + len + gap, len * 0.5f, thick, inflate, argb);
                if (s.centerDot) disc(g, thick + inflate, argb);
            }
            default -> { }
        }
    }

    /** The four arms, each starting {@code gap} out from the centre. */
    private static void arms(GuiGraphics g, float gap, float len, float thick, float inf, int argb) {
        float h = thick / 2f + inf;
        float a = gap - inf, b = gap + len + inf;
        rect(g, -h, -b, h, -a, argb);   // up
        rect(g, -h, a, h, b, argb);     // down
        rect(g, -b, -h, -a, h, argb);   // left
        rect(g, a, -h, b, h, argb);     // right
    }

    /** Four short marks sitting further out than the arms. */
    private static void ticks(GuiGraphics g, float from, float len, float thick, float inf, int argb) {
        arms(g, from, len, thick, inf, argb);
    }

    /** Square outline of half-extent {@code r} drawn with stroke {@code thick}. */
    private static void box(GuiGraphics g, float r, float thick, float inf, int argb) {
        float o = r + inf, i = r - thick - inf;
        if (i < 0) { rect(g, -o, -o, o, o, argb); return; }
        rect(g, -o, -o, o, i == 0 ? o : -i, argb);  // top
        rect(g, -o, i, o, o, argb);                 // bottom
        rect(g, -o, -i, -i, i, argb);               // left
        rect(g, i, -i, o, i, argb);                 // right
    }

    /** A filled circle, drawn as one horizontal span per row. */
    private static void disc(GuiGraphics g, float r, int argb) {
        if (r <= 0) return;
        int ri = Math.max(1, Math.round(r));
        for (int y = -ri; y < ri; y++) {
            float yc = y + 0.5f;
            float half = (float) Math.sqrt(Math.max(0, (float) ri * ri - yc * yc));
            if (half < 0.5f) continue;
            rect(g, -half, y, half, y + 1, argb);
        }
    }

    /**
     * A ring of mid-radius {@code r} and width {@code thick}, as at most two spans per row.
     * Span-per-row keeps this O(radius) rather than O(radius squared).
     */
    private static void ring(GuiGraphics g, float r, float thick, int argb) {
        float outer = r + thick / 2f, inner = r - thick / 2f;
        if (outer <= 0) return;
        if (inner <= 0) { disc(g, outer, argb); return; }

        int ro = Math.max(1, Math.round(outer));
        float ri = inner;
        for (int y = -ro; y < ro; y++) {
            float yc = y + 0.5f;
            float xo = (float) Math.sqrt(Math.max(0, (float) ro * ro - yc * yc));
            if (xo < 0.5f) continue;
            if (Math.abs(yc) >= ri) {
                rect(g, -xo, y, xo, y + 1, argb);
            } else {
                float xi = (float) Math.sqrt(Math.max(0, ri * ri - yc * yc));
                rect(g, -xo, y, -xi, y + 1, argb);
                rect(g, xi, y, xo, y + 1, argb);
            }
        }
    }

    /** Rounds a sub-pixel rectangle outward so thin strokes never vanish. */
    private static void rect(GuiGraphics g, float x1, float y1, float x2, float y2, int argb) {
        int ix1 = Math.round(x1), iy1 = Math.round(y1);
        int ix2 = Math.round(x2), iy2 = Math.round(y2);
        if (ix2 <= ix1) ix2 = ix1 + 1;
        if (iy2 <= iy1) iy2 = iy1 + 1;
        g.fill(ix1, iy1, ix2, iy2, argb);
    }

    // ── dynamic spread ────────────────────────────────────────────────────

    /** Extra gap, in GUI pixels, while the attack cooldown refills and while the player is moving. */
    public static float spreadFor(net.minecraft.client.player.LocalPlayer player, CrosshairSettings s) {
        if (!s.dynamic || player == null) return 0f;
        float spread = (1f - player.getAttackStrengthScale(0f)) * 4f;
        if (player.isSprinting()) spread += 1.5f;
        if (!player.onGround()) spread += 1.5f;
        return spread;
    }
}
