package com.orphix.client.crosshair;

/** One crosshair's appearance. Plain fields so Gson round-trips it for presets and import/export. */
public class CrosshairSettings {

    /** Style ids in the order the editor shows them. */
    public static final String[] STYLES = {
        "circle", "square", "dot", "cross", "feather", "default", "plus", "custom"
    };

    public static String label(String style) {
        return switch (style) {
            case "circle" -> "Circle";
            case "square" -> "Square";
            case "dot" -> "Dot";
            case "cross" -> "Cross";
            case "feather" -> "Feather";
            case "default" -> "Default";
            case "plus" -> "Plus";
            case "custom" -> "Custom";
            default -> style;
        };
    }

    public String style = "cross";

    public float size = 4f;            // arm length, or radius for circle/square
    public float thickness = 1.5f;     // stroke width
    public float gap = 2f;             // distance from centre to the start of each arm
    public float opacity = 1f;         // 0..1
    public float scale = 1f;           // whole-crosshair multiplier

    public int color = 0xB886FF;       // RGB, no alpha
    public boolean outline = true;
    public int outlineColor = 0x000000;
    public float outlineThickness = 1f;

    public boolean centerDot = false;
    public boolean innerLines = true;  // the four arms
    public boolean outerLines = false; // short ticks further out
    public boolean customCircle = false;

    public boolean dynamic = false;    // widen the gap while the attack cooldown refills

    public CrosshairSettings copy() {
        CrosshairSettings s = new CrosshairSettings();
        s.style = style;
        s.size = size; s.thickness = thickness; s.gap = gap; s.opacity = opacity; s.scale = scale;
        s.color = color; s.outline = outline; s.outlineColor = outlineColor; s.outlineThickness = outlineThickness;
        s.centerDot = centerDot; s.innerLines = innerLines; s.outerLines = outerLines; s.customCircle = customCircle;
        s.dynamic = dynamic;
        return s;
    }

    /** Keeps values inside the ranges the editor offers, so a hand-edited or imported file cannot break rendering. */
    public CrosshairSettings clamp() {
        if (style == null) style = "cross";
        boolean known = false;
        for (String s : STYLES) if (s.equals(style)) { known = true; break; }
        if (!known) style = "cross";

        size = clampF(size, 0.5f, 20f);
        thickness = clampF(thickness, 0.5f, 8f);
        gap = clampF(gap, 0f, 16f);
        opacity = clampF(opacity, 0.05f, 1f);
        scale = clampF(scale, 0.25f, 4f);
        outlineThickness = clampF(outlineThickness, 0.5f, 4f);
        color &= 0xFFFFFF;
        outlineColor &= 0xFFFFFF;
        return this;
    }

    private static float clampF(float v, float lo, float hi) {
        if (Float.isNaN(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    /** The ORPHIX default: a purple cross that reads clearly on light and dark terrain. */
    public static CrosshairSettings defaults() {
        return new CrosshairSettings();
    }
}
