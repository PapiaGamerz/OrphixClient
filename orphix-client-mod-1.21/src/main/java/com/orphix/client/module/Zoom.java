package com.orphix.client.module;

import com.orphix.client.OrphixConfig;

/** Smooth zoom: the camera FOV is divided by {@link #factor()} (see CameraMixin). */
public final class Zoom {

    private static boolean active;
    private static double target = 1, current = 1;
    private static double scrollLevel = -1;
    private static long lastNanos;

    private Zoom() {}

    public static boolean active() { return active; }

    /** Called every client tick with the key state. */
    public static void update(boolean keyDown, boolean keyPressedThisTick) {
        OrphixConfig c = OrphixConfig.get();
        if (!c.zoomEnabled) { active = false; scrollLevel = -1; return; }
        if (c.zoomHold) active = keyDown;
        else if (keyPressedThisTick) active = !active;
        if (!active) scrollLevel = -1;
    }

    /** Mouse wheel while zooming changes the level (when enabled). Returns true if consumed. */
    public static boolean scroll(double amount) {
        OrphixConfig c = OrphixConfig.get();
        if (!active || !c.zoomScroll || amount == 0) return false;
        double level = scrollLevel < 0 ? c.zoomLevel : scrollLevel;
        scrollLevel = Math.max(1.5, Math.min(30, level * (amount > 0 ? 1.2 : 1 / 1.2)));
        return true;
    }

    /** Current zoom divisor, eased per frame when smooth zoom is on. */
    public static double factor() {
        OrphixConfig c = OrphixConfig.get();
        target = active ? (scrollLevel > 0 ? scrollLevel : c.zoomLevel) : 1;
        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0.016 : Math.min(0.1, (now - lastNanos) / 1e9);
        lastNanos = now;
        if (!c.smoothZoom) current = target;
        else current += (target - current) * (1 - Math.exp(-dt * 14));
        if (Math.abs(current - target) < 0.001) current = target;
        return current;
    }

    public static double displayLevel() { return active ? (scrollLevel > 0 ? scrollLevel : OrphixConfig.get().zoomLevel) : 1; }
}
