package com.orphix.client.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where each ORPHIX HUD element sits, and how big it is.
 *
 * <p>Positions are stored as fractions of the free space (0 = flush left/top, 1 = flush
 * right/bottom), never as pixels. That is what makes a layout survive a window resize, a
 * different monitor or a change of Minecraft's GUI Scale: the element is placed again from
 * the fraction every frame, so it can never end up off-screen or overlapping the edge.
 *
 * <p>One file per launcher profile ({@code config/orphix-hud-<profile>.json}), so each
 * profile keeps its own arrangement.
 */
public final class HudLayout {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static HudLayout instance;

    /** One movable HUD element. */
    public static final class Slot {
        public float x, y;             // 0..1 of the free space on each axis
        public float scale = 1f;       // 0.5..2
        public float opacity = 1f;     // 0.1..1
        public boolean background = true;
        public boolean locked = false;

        public Slot() { }

        public Slot(float x, float y) { this.x = x; this.y = y; }

        public Slot copy() {
            Slot s = new Slot(x, y);
            s.scale = scale; s.opacity = opacity; s.background = background; s.locked = locked;
            return s;
        }

        /** Copies every field from another slot, keeping this instance live. */
        public void copyFrom(Slot other) {
            x = other.x; y = other.y; scale = other.scale; opacity = other.opacity;
            background = other.background; locked = other.locked;
        }

        public void clamp() {
            x = Math.max(0f, Math.min(1f, x));
            y = Math.max(0f, Math.min(1f, y));
            scale = Math.max(0.5f, Math.min(2f, scale));
            opacity = Math.max(0.1f, Math.min(1f, opacity));
        }
    }

    public String preset = "Orphix Default";
    public Map<String, Slot> slots = new LinkedHashMap<>();

    /**
     * Fresh layout: the ORPHIX default arrangement. The info panel starts where the legacy
     * fixed-corner HUD used to sit ({@code hudCorner} / {@code hudScale} in the config), so
     * upgrading to the movable HUD does not move anything the player already placed.
     */
    public static HudLayout defaults() {
        HudLayout l = new HudLayout();
        l.preset = "Orphix Default";
        Slot info = new Slot(0f, 0f);
        OrphixConfig c = OrphixConfig.get();
        if (c.hudCorner != null) {
            info.x = c.hudCorner.endsWith("RIGHT") ? 1f : 0f;
            info.y = c.hudCorner.startsWith("BOTTOM") ? 1f : 0f;
        }
        info.scale = (float) Math.max(0.5, Math.min(2, c.hudScale));
        l.slots.put(HudElements.INFO, info);
        l.slots.put(HudElements.ARMOR, new Slot(1f, 0.5f));
        // Clear of the hotbar: sitting at 0.86 put the hearts on top of the inventory row.
        l.slots.put(HudElements.HEALTH, new Slot(0.5f, 0.62f));
        l.slots.put(HudElements.POTIONS, new Slot(1f, 0.08f));
        l.slots.put(HudElements.KEYSTROKES, new Slot(0.04f, 0.78f));
        l.slots.put(HudElements.VOICE, new Slot(0.5f, 0.02f));
        return l;
    }

    /** The built-in preset names, in the order the editor cycles through them. */
    public static final String[] PRESETS = { "Orphix Default", "PvP", "Survival", "Minimal", "Performance" };

    /** The named built-in presets from the ORPHIX HUD editor. */
    public static HudLayout preset(String name) {
        HudLayout l = defaults();
        l.preset = name;
        switch (name) {
            case "PvP" -> {
                l.slots.get(HudElements.INFO).scale = 0.9f;
                l.slots.get(HudElements.HEALTH).y = 0.58f;
                l.slots.get(HudElements.KEYSTROKES).x = 0.02f;
                l.slots.get(HudElements.KEYSTROKES).y = 0.62f;
                l.slots.get(HudElements.ARMOR).y = 0.42f;
            }
            case "Survival" -> {
                l.slots.get(HudElements.INFO).x = 0f;
                l.slots.get(HudElements.POTIONS).y = 0.04f;
                l.slots.get(HudElements.HEALTH).y = 0.64f;
            }
            case "Minimal" -> {
                for (Slot s : l.slots.values()) { s.background = false; s.opacity = 0.75f; s.scale = 0.9f; }
            }
            case "Performance" -> {
                for (Slot s : l.slots.values()) { s.background = false; s.scale = 0.85f; }
                l.slots.get(HudElements.INFO).opacity = 1f;
            }
            default -> { }
        }
        return l;
    }

    public Slot slot(String id) {
        Slot s = slots.get(id);
        if (s == null) {
            Slot d = defaults().slots.get(id);
            s = d != null ? d : new Slot(0f, 0f);
            slots.put(id, s);
        }
        return s;
    }

    /**
     * Turns a slot fraction into a pixel position for an element of the given size.
     * Clamped so an element is always fully inside the scaled GUI, whatever the resolution.
     */
    public static int place(float fraction, int elementSize, int screenSize, int margin) {
        int free = screenSize - elementSize - margin * 2;
        if (free <= 0) return Math.max(0, (screenSize - elementSize) / 2);
        return margin + Math.round(free * Math.max(0f, Math.min(1f, fraction)));
    }

    /** The inverse of {@link #place}: the fraction that would put an element at this pixel. */
    public static float fraction(int pixel, int elementSize, int screenSize, int margin) {
        int free = screenSize - elementSize - margin * 2;
        if (free <= 0) return 0.5f;
        return Math.max(0f, Math.min(1f, (pixel - margin) / (float) free));
    }

    // ── persistence ───────────────────────────────────────────────────────

    public static HudLayout get() {
        if (instance == null) instance = load();
        return instance;
    }

    /** Drops the cached layout so the next read picks up a different profile's file. */
    public static void invalidate() { instance = null; }

    private static Path file() {
        String p = OrphixClient.profileName().replaceAll("[^A-Za-z0-9._-]", "_");
        return FabricLoader.getInstance().getConfigDir().resolve("orphix-hud-" + p + ".json");
    }

    private static HudLayout load() {
        try {
            Path f = file();
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f)) {
                    HudLayout l = GSON.fromJson(r, HudLayout.class);
                    if (l != null && l.slots != null) return l.migrate().clamp();
                }
            }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read the ORPHIX HUD layout, using defaults", e);
        }
        // No layout file yet: defaults() migrates the info panel from the legacy
        // hudCorner/hudScale config values, so the first movable layout matches the old HUD.
        HudLayout l = defaults();
        l.save();
        return l;
    }

    /** Old default y values for the health widget, all of which sat over the hotbar. */
    private static final float[] HEALTH_OVER_HOTBAR = { 0.86f, 0.80f, 0.88f };

    /**
     * Moves the health widget off the hotbar for layouts saved before it was repositioned.
     *
     * <p>Only applied when the saved position is still one of the old defaults: a player who
     * dragged the hearts somewhere themselves keeps exactly where they put them.
     */
    private HudLayout migrate() {
        Slot health = slots.get(HudElements.HEALTH);
        if (health == null) return this;
        for (float old : HEALTH_OVER_HOTBAR) {
            if (Math.abs(health.y - old) < 0.001f) {
                health.y = defaults().slots.get(HudElements.HEALTH).y;
                save();
                break;
            }
        }
        return this;
    }

    public HudLayout clamp() {
        HudLayout d = defaults();
        for (Map.Entry<String, Slot> e : d.slots.entrySet())
            slots.putIfAbsent(e.getKey(), e.getValue());
        slots.values().forEach(Slot::clamp);
        if (preset == null) preset = "Custom";
        return this;
    }

    /** A deep copy, for the editor's Cancel button. */
    public HudLayout snapshot() {
        HudLayout l = new HudLayout();
        l.copyFrom(this);
        return l;
    }

    /** Replaces every slot with another layout's, keeping this instance live for the HUD. */
    public void copyFrom(HudLayout other) {
        preset = other.preset;
        slots.clear();
        for (Map.Entry<String, Slot> e : other.slots.entrySet()) slots.put(e.getKey(), e.getValue().copy());
    }

    public void save() {
        clamp();
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f)) { GSON.toJson(this, w); }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not save the ORPHIX HUD layout", e);
        }
    }
}
