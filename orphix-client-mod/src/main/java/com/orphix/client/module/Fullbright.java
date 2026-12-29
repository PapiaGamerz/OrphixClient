package com.orphix.client.module;

import com.orphix.client.OrphixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;

/**
 * ORPHIX Fullbright: keeps the world readable at night and underground.
 *
 * <p>This brightens only what this client draws. It reads the player's own brightness
 * setting and hands the renderer a higher value, so nothing is written back into the
 * options file and the setting the player chose is still there when Fullbright is
 * turned off. Nothing is sent to the server, no block or player state changes, and
 * no status effect is applied - a server sees exactly the same client either way.
 *
 * <p>In {@link Mode#AUTO_NIGHT} the brightness follows the world: it comes up when
 * the sky darkens or the player goes underground, and settles back by itself. A
 * dimension with no daylight cycle, like the Nether, counts as dark throughout.
 *
 * <p>Same behaviour as the 1.20.1 / 1.21.11 builds; only the clock read differs,
 * because Minecraft 26.4 replaced {@code Level.getDayTime()} with the world clock.
 */
public final class Fullbright {

    public enum Mode {
        OFF("Off"),
        AUTO_NIGHT("Auto at night"),
        ALWAYS("Always on");

        public final String label;
        Mode(String label) { this.label = label; }

        public static Mode of(String name) {
            if (name == null) return OFF;
            for (Mode m : values()) if (m.name().equalsIgnoreCase(name)) return m;
            return OFF;
        }

        public Mode next() { return values()[(ordinal() + 1) % values().length]; }
    }

    /**
     * Gamma at 100% strength. Vanilla's slider stops at 1.0, which still leaves night
     * and caves dim, so strength goes well past vanilla: 8.0 makes unlit areas read
     * as fully lit. Lower strengths stay gentle (see the curve in gamma()).
     */
    private static final double MAX_GAMMA = 8.0;

    /** How much of the way to full brightness a fade has travelled, 0..1. */
    private static volatile double blend;
    private static long lastFrameNanos;

    private Fullbright() {}

    public static Mode mode() {
        return Mode.of(OrphixConfig.get().fullbrightMode);
    }

    public static void setMode(Mode m) {
        OrphixConfig c = OrphixConfig.get();
        c.fullbrightMode = m.name();
        c.save();
    }

    /** Steps the mode on, for the keybind and the settings button. */
    public static Mode cycle() {
        Mode m = mode().next();
        setMode(m);
        return m;
    }

    /**
     * The brightness the renderer should use.
     *
     * @param playerGamma what the player set in Video Settings
     * @return the value to light the world with; the player's own when off
     */
    public static double gamma(double playerGamma) {
        Mode m = mode();
        if (m == Mode.OFF) {
            blend = 0;
            return playerGamma;
        }
        double target = m == Mode.ALWAYS ? 1.0 : (isDark() ? 1.0 : 0.0);

        // Faded rather than switched, so walking into a cave does not flash.
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0 ? 0
            : Math.min((now - lastFrameNanos) / 1_000_000_000.0, 0.25);
        lastFrameNanos = now;
        double step = dt / 0.35;                       // quick fade, still no flash
        blend = target > blend ? Math.min(target, blend + step)
                               : Math.max(target, blend - step);

        double strength = Math.max(0,
            Math.min(1, OrphixConfig.get().fullbrightStrength / 100.0));
        // Exponential curve so each 25% step feels even: 25% ~ vanilla-bright,
        // 50% clearly brighter than vanilla, 100% flat fullbright (gamma 8).
        double full = playerGamma * (1 - strength)
            + Math.pow(MAX_GAMMA, strength) * strength;
        return playerGamma + (full - playerGamma) * blend;
    }

    /** True when this is the sort of place the player would otherwise be squinting. */
    private static boolean isDark() {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || mc.player == null) return false;

        // A dimension without a day cycle - the Nether, the End - is dark all the time.
        if (!level.dimensionType().hasSkyLight()) return true;

        // Below ground, where the time of day does not help.
        var pos = mc.player.blockPosition();
        int sky = level.getBrightness(LightLayer.SKY, pos);
        if (sky <= 8) return true;   // caves, roofs and deep shade count as dark

        // Night, by the world's own clock. 26.4 reads this from the dimension's
        // default world clock instead of the old getDayTime().
        long time = level.getDefaultClockTime() % 24000L;
        return time >= 12800L && time <= 23000L;
    }

    /** Called when the world or dimension changes, so a fade does not carry across. */
    public static void reset() {
        blend = mode() == Mode.ALWAYS ? 1 : 0;
        lastFrameNanos = 0;
    }

    /** True while the world is actually being brightened. */
    public static boolean active() {
        return mode() != Mode.OFF && blend > 0.01;
    }
}
