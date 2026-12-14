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

    // HUD
    public boolean hudEnabled = true;
    public boolean hudWatermark = true;
    public boolean showBadge = true;
    public boolean showOwnNameplate = true;
    public boolean showCape = true;
    public boolean hudFps = true;
    public boolean hudCoords = true;
    public boolean hudMemory = false;
    public boolean hudZoom = true;
    public String hudCorner = "TOP_LEFT"; // TOP_LEFT | TOP_RIGHT | BOTTOM_LEFT | BOTTOM_RIGHT
    public double hudScale = 1.0;

    // armor HUD
    public boolean armorHud = true;

    // health HUD
    public boolean healthHud = true;

    // CPS counter
    public boolean hudCps = false;

    // ping
    public boolean hudPing = true;

    // potion effects
    public boolean hudPotions = true;

    // keystrokes
    public boolean hudKeystrokes = false;

    // direction
    public boolean hudDirection = false;

    // crosshair
    public String crosshairStyle = "default"; // default | circle | plus | dot

    // PVP
    public boolean showHitbox = false;
    public boolean playerHearts = false;
    public boolean zoomEnabled = true;

    // emotes
    public boolean emotesEnabled = true;

    // voice chat
    public boolean voiceEnabled = true;
    public boolean pushToTalk = false;
    public int voiceInputVolume = 100;
    public int voiceOutputVolume = 100;
    public int voiceActivationThreshold = 30;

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
        hudScale = Math.max(0.5, Math.min(2, hudScale));
        if (hudCorner == null) hudCorner = "TOP_LEFT";
        if (preset == null) preset = "";
        if (crosshairStyle == null) crosshairStyle = "default";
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
