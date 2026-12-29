package com.orphix.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** ORPHIX Client settings, saved to config/orphix-client.json. */
public final class OrphixConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static OrphixConfig instance;

    // client
    public boolean customMainMenu = true;
    public boolean customLoadingScreen = true;
    public String preset = "";            // last applied FPS preset

    // zoom
    public boolean zoomHold = true;       // false = toggle
    public double zoomLevel = 4.0;        // 2..10
    public boolean smoothZoom = true;
    public boolean zoomScroll = true;

    /**
     * ORPHIX Fullbright: OFF | AUTO_NIGHT | ALWAYS. Stored by name so the file
     * stays readable. On by default, following the night, so it works without
     * the player having to find a setting first (same default as 1.20/1.21).
     */
    public String fullbrightMode = "AUTO_NIGHT";
    /** How far toward full brightness Fullbright goes, 0-100. */
    public int fullbrightStrength = 100;

    // HUD
    public boolean hudEnabled = true;
    public boolean hudWatermark = true;
    public boolean showBadge = true;
    /** Hearts above other players' heads, under the name. */
    public boolean playerHearts = false;
    /** Draw "18 / 20" after the heart row. */
    public boolean playerHeartsNumber = false;
    public boolean showOwnNameplate = true;
    public boolean showCape = true;
    public boolean hudFps = true;
    public boolean hudCoords = true;
    public boolean hudMemory = false;
    public boolean hudZoom = true;
    /** Legacy info-panel corner; now only seeds the info slot of a fresh/reset layout. */
    public String hudCorner = "TOP_LEFT"; // TOP_LEFT | TOP_RIGHT | BOTTOM_LEFT | BOTTOM_RIGHT
    /** Legacy info-panel scale; now only seeds the info slot of a fresh/reset layout. */
    public double hudScale = 1.0;

    // movable HUD elements (positions live in HudLayout, per profile)
    /** Armor status element: equipped pieces with real durability. */
    public boolean armorHud = true;
    /** Show the durability percentage next to each armor piece. */
    public boolean armorDurabilityText = true;
    /** Health element: real health + absorption hearts, or a number. */
    public boolean healthHud = true;
    /** HEARTS | NUMBER */
    public String healthMode = "HEARTS";
    /** Draw "18 / 20" under the heart row. */
    public boolean healthShowNumber = false;
    /** Potion effects element: real active effects with remaining time. */
    public boolean hudPotions = true;
    /** Keystrokes element: WASD, mouse buttons and optional extra rows. */
    public boolean hudKeystrokes = false;
    /** Keystrokes rows beyond WASD and the mouse buttons. */
    public boolean hudKeysSpace = true;
    public boolean hudKeysModifiers = true;
    /** Show the click rate on the LMB/RMB keys themselves. */
    public boolean hudKeysCps = true;
    /** CPS read-out in the info panel. */
    public boolean hudCps = false;
    /** Ping read-out in the info panel (only when the server reports one). */
    public boolean hudPing = true;
    /** Compass direction read-out in the info panel. */
    public boolean hudDirection = false;

    // voice chat
    public boolean voiceEnabled = true;
    public boolean pushToTalk = false;
    public int voiceInputVolume = 100;
    public int voiceOutputVolume = 100;
    public int voiceActivationThreshold = 30;
    public String voiceInputDevice = "";
    public String voiceOutputDevice = "";
    /**
     * Cloudflare TURN worker URL (cloudflare-turn-worker), e.g.
     * https://orphix-voice.<subdomain>.workers.dev. Empty = no TURN;
     * voice then only works if the backend runs the legacy UDP relay.
     * The launcher Voice page sets this at launch.
     */
    public String voiceWorkerUrl = "";
    /** Shared key for the worker, only if VOICE_SHARED_SECRET is set there. */
    public String voiceWorkerKey = "";

    public static OrphixConfig get() {
        if (instance == null) instance = load();
        return instance;
    }

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("orphix-client.json"); }

    private static OrphixConfig load() {
        try {
            if (Files.exists(file())) {
                try (Reader r = Files.newBufferedReader(file())) {
                    OrphixConfig c = GSON.fromJson(r, OrphixConfig.class);
                    if (c != null) return c.clamp();
                }
            }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read orphix-client.json, using defaults", e);
        }
        OrphixConfig c = new OrphixConfig();
        c.save();
        return c;
    }

    private OrphixConfig clamp() {
        zoomLevel = Math.max(2, Math.min(10, zoomLevel));
        fullbrightStrength = Math.max(0, Math.min(100, fullbrightStrength));
        if (fullbrightMode == null) fullbrightMode = "AUTO_NIGHT";
        hudScale = Math.max(0.5, Math.min(2, hudScale));
        if (hudCorner == null) hudCorner = "TOP_LEFT";
        if (healthMode == null || !("HEARTS".equals(healthMode) || "NUMBER".equals(healthMode)))
            healthMode = "HEARTS";
        if (preset == null) preset = "";
        if (voiceInputDevice == null) voiceInputDevice = "";
        if (voiceOutputDevice == null) voiceOutputDevice = "";
        if (voiceWorkerUrl == null) voiceWorkerUrl = "";
        if (voiceWorkerKey == null) voiceWorkerKey = "";
        voiceInputVolume = Math.max(0, Math.min(200, voiceInputVolume));
        voiceOutputVolume = Math.max(0, Math.min(200, voiceOutputVolume));
        return this;
    }

    public void save() {
        try {
            Files.createDirectories(file().getParent());
            try (Writer w = Files.newBufferedWriter(file())) { GSON.toJson(this, w); }
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not save orphix-client.json", e);
        }
    }
}
