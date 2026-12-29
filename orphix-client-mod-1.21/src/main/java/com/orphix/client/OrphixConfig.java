package com.orphix.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.glfw.GLFW;

/** ORPHIX Client settings, saved to config/orphix-client.json. */
public final class OrphixConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static OrphixConfig instance;

    // client
    public boolean customMainMenu = true;
    /** Use the ORPHIX landscape behind the main menu instead of Minecraft's panorama. */
    public boolean customMenuBackground = true;
    public boolean customLoadingScreen = true;
    public String preset = "";            // last applied FPS preset

    // zoom
    public boolean zoomHold = true;       // false = toggle
    public double zoomLevel = 4.0;        // 2..10
    public boolean smoothZoom = true;
    public boolean zoomScroll = true;

    // HUD
    public boolean hudEnabled = true;
    /** Draw the ORPHIX logo at the top of the HUD info panel (never the player's name). */
    public boolean hudLogo = true;
    /** Logo height in GUI pixels. */
    public int hudLogoSize = 12;
    /** Show the real Minecraft username beside the logo (never a hardcoded name). */
    public boolean hudPlayerName = true;

    // quiz game
    /** Best ORPHIX Quiz Game score out of a ten-question round. */
    public int quizBestScore = 0;
    public boolean showBadge = true;
    public boolean showOwnNameplate = true;
    public boolean showCape = true;
    /** Animated capes. Off makes every cape render as its first, static frame. */
    public boolean capeAnimation = true;
    /** Keystrokes rows beyond WASD and the mouse buttons. */
    public boolean hudKeysSpace = true;
    public boolean hudKeysModifiers = true;
    /** Show the click rate on the LMB/RMB keys themselves. */
    public boolean hudKeysCps = true;
    /**
     * ORPHIX Fullbright: OFF | AUTO_NIGHT | ALWAYS. Stored by name so the file stays readable.
     *
     * <p>On by default, following the night. The point of the feature is that a player never
     * has to think about it: they log in, night falls, and they can still see. Shipping it off
     * would mean every player had to find a setting before it did anything.
     */
    public String fullbrightMode = "AUTO_NIGHT";
    /** How far toward full brightness Fullbright goes, 0-100. */
    public int fullbrightStrength = 100;
    public boolean hudFps = true;
    public boolean hudCoords = true;
    public boolean hudMemory = false;
    public boolean hudZoom = true;
    public String hudCorner = "TOP_LEFT"; // TOP_LEFT | TOP_RIGHT | BOTTOM_LEFT | BOTTOM_RIGHT
    public double hudScale = 1.0;

    // armor HUD
    public boolean armorHud = true;
    public boolean armorDurabilityText = true;

    // health HUD
    public boolean healthHud = true;
    /** HEARTS | NUMBER */
    public String healthMode = "HEARTS";
    public boolean healthShowNumber = false;

    // CPS counter
    public boolean hudCps = false;

    // ping
    public boolean hudPing = true;

    // extra info-panel read-outs
    public boolean hudFpsDetail = false;   // average / minimum / maximum FPS
    public boolean hudServerAddress = false;
    public boolean hudDayCounter = false;

    // potion effects
    public boolean hudPotions = true;

    // keystrokes
    public boolean hudKeystrokes = false;

    // direction
    public boolean hudDirection = false;

    // crosshair — the crosshair itself lives in orphix-crosshair*.json, see CrosshairStore
    public boolean crosshairPerProfile = false;

    // PVP
    public boolean showHitbox = false;
    public boolean playerHearts = false;
    /** Draw "18 / 20" after the heart row above a player's head. */
    public boolean playerHeartsNumber = false;
    public boolean zoomEnabled = true;

    // emotes
    public boolean emotesEnabled = true;
    /** Number-row keys used with Shift; Wave is always slot zero. */
    public int[] emoteKeys = { GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_3, GLFW.GLFW_KEY_4,
        GLFW.GLFW_KEY_5, GLFW.GLFW_KEY_6, GLFW.GLFW_KEY_7, GLFW.GLFW_KEY_8, GLFW.GLFW_KEY_9, GLFW.GLFW_KEY_0 };

    // mod menu
    /** Names of the mod cards the player has starred, shown first in the ORPHIX mod menu. */
    public java.util.List<String> favoriteMods = new java.util.ArrayList<>();

    // voice chat
    public boolean voiceEnabled = true;
    public boolean pushToTalk = false;
    public int voiceInputVolume = 100;
    public int voiceOutputVolume = 100;
    public int voiceActivationThreshold = 30;
    /** Empty means "let the system choose the default device". */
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
        hudLogoSize = Math.max(6, Math.min(32, hudLogoSize));
        if (healthMode == null || !("HEARTS".equals(healthMode) || "NUMBER".equals(healthMode)))
            healthMode = "HEARTS";
        if (preset == null) preset = "";
        if (favoriteMods == null) favoriteMods = new java.util.ArrayList<>();
        if (voiceInputDevice == null) voiceInputDevice = "";
        if (voiceOutputDevice == null) voiceOutputDevice = "";
        if (voiceWorkerUrl == null) voiceWorkerUrl = "";
        if (voiceWorkerKey == null) voiceWorkerKey = "";
        voiceInputVolume = Math.max(0, Math.min(200, voiceInputVolume));
        voiceOutputVolume = Math.max(0, Math.min(200, voiceOutputVolume));
        if (emoteKeys == null || emoteKeys.length != 10) emoteKeys = new OrphixConfig().emoteKeys;
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < emoteKeys.length; i++) {
            if (emoteKeys[i] < GLFW.GLFW_KEY_0 || emoteKeys[i] > GLFW.GLFW_KEY_9 || !seen.add(emoteKeys[i]))
                emoteKeys[i] = new OrphixConfig().emoteKeys[i];
        }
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
