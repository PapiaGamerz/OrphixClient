package com.orphix.client.crosshair;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Saved crosshairs: the live one, the named presets, and where they are stored on disk. */
public final class CrosshairStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static CrosshairStore instance;
    private static String loadedFrom;

    public boolean enabled = true;
    public boolean hideInMenus = true;
    public boolean hideWhenChatOpen = false;
    public boolean firstPersonOnly = true;

    public CrosshairSettings current = CrosshairSettings.defaults();
    public Map<String, CrosshairSettings> presets = new LinkedHashMap<>();

    // ── loading ───────────────────────────────────────────────────────────

    public static CrosshairStore get() {
        String want = path().toString();
        if (instance == null || !want.equals(loadedFrom)) {
            instance = load();
            loadedFrom = want;
        }
        return instance;
    }

    /** Called when the per-profile toggle flips, so the next get() reads the other file. */
    public static void invalidate() { instance = null; loadedFrom = null; }

    private static Path path() {
        Path dir = FabricLoader.getInstance().getConfigDir();
        if (OrphixConfig.get().crosshairPerProfile) {
            String p = OrphixClient.profileName().replaceAll("[^A-Za-z0-9._-]", "_");
            return dir.resolve("orphix-crosshair-" + p + ".json");
        }
        return dir.resolve("orphix-crosshair.json");
    }

    private static CrosshairStore load() {
        try {
            Path f = path();
            if (Files.exists(f)) {
                try (Reader r = Files.newBufferedReader(f)) {
                    CrosshairStore s = GSON.fromJson(r, CrosshairStore.class);
                    if (s != null) return s.normalise();
                }
            }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read the crosshair file, using defaults", e);
        }
        CrosshairStore s = new CrosshairStore().normalise();
        s.save();
        return s;
    }

    private CrosshairStore normalise() {
        if (current == null) current = CrosshairSettings.defaults();
        current.clamp();
        if (presets == null) presets = new LinkedHashMap<>();
        presets.values().removeIf(java.util.Objects::isNull);
        presets.values().forEach(CrosshairSettings::clamp);
        if (presets.isEmpty()) builtins();
        return this;
    }

    /** The starter presets, so the editor is never empty on a fresh install. */
    private void builtins() {
        CrosshairSettings dot = CrosshairSettings.defaults();
        dot.style = "dot"; dot.thickness = 2f; dot.color = 0xFFFFFF;
        presets.put("Pin Dot", dot);

        CrosshairSettings ring = CrosshairSettings.defaults();
        ring.style = "circle"; ring.size = 5f; ring.thickness = 1f; ring.color = 0xB886FF;
        presets.put("Orphix Ring", ring);

        CrosshairSettings pvp = CrosshairSettings.defaults();
        pvp.style = "cross"; pvp.size = 4f; pvp.gap = 3f; pvp.thickness = 1.5f;
        pvp.color = 0x7CFF6B; pvp.centerDot = true; pvp.dynamic = true;
        presets.put("PvP Dynamic", pvp);
    }

    public void save() {
        try {
            Path f = path();
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f)) { GSON.toJson(this, w); }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not save the crosshair file", e);
        }
    }

    // ── presets ───────────────────────────────────────────────────────────

    public List<String> presetNames() { return new ArrayList<>(presets.keySet()); }

    /** Stores a copy of the live crosshair under this name, replacing any preset already using it. */
    public void savePreset(String name) {
        if (name == null || name.isBlank()) return;
        presets.put(name.trim(), current.copy().clamp());
        save();
    }

    public void loadPreset(String name) {
        CrosshairSettings s = presets.get(name);
        if (s != null) { current = s.copy().clamp(); save(); }
    }

    public void deletePreset(String name) {
        if (presets.remove(name) != null) save();
    }

    /** Keeps the preset's position in the list, which a remove-then-put would lose. */
    public void renamePreset(String from, String to) {
        if (to == null || to.isBlank() || !presets.containsKey(from)) return;
        String name = to.trim();
        if (name.equals(from)) return;
        Map<String, CrosshairSettings> rebuilt = new LinkedHashMap<>();
        presets.forEach((k, v) -> rebuilt.put(k.equals(from) ? name : k, v));
        presets = rebuilt;
        save();
    }

    public void resetCurrent() {
        current = CrosshairSettings.defaults();
        save();
    }

    // ── import / export ───────────────────────────────────────────────────

    /** The live crosshair as a one-line JSON string, for the clipboard. */
    public String exportCurrent() {
        return new Gson().toJson(current);
    }

    /** Reads a crosshair exported by exportCurrent; returns false if the text is not one. */
    public boolean importCurrent(String json) {
        try {
            CrosshairSettings s = GSON.fromJson(json, CrosshairSettings.class);
            if (s == null || s.style == null) return false;
            current = s.clamp();
            save();
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
