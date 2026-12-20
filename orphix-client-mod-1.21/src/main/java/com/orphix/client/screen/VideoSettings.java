package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;

/**
 * Opens the best video settings screen the installed mods provide.
 *
 * <p>Sodium replaces Minecraft's video options with its own, far larger set. Reaching it
 * reflectively keeps ORPHIX compiling and running whether or not Sodium is installed, and the
 * vanilla screen is used as the fallback rather than inventing options that do nothing.
 */
public final class VideoSettings {

    private VideoSettings() {}

    public static boolean sodiumInstalled() {
        return FabricLoader.getInstance().isModLoaded("sodium");
    }

    public static boolean irisInstalled() {
        return FabricLoader.getInstance().isModLoaded("iris");
    }

    /** Sodium's version, for showing the player what is actually installed. */
    public static String sodiumVersion() {
        return FabricLoader.getInstance().getModContainer("sodium")
            .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
    }

    /** What the Video Settings button should say right now. */
    public static String label() {
        return sodiumInstalled() ? "Video Settings (Sodium)" : "Video Settings";
    }

    public static String hint() {
        return sodiumInstalled() ? "Sodium " + sodiumVersion() : "vanilla";
    }

    /**
     * Opens Sodium's video settings when available, otherwise Minecraft's own.
     * Never throws: a Sodium version with a different entry point falls back cleanly.
     */
    public static void open(Minecraft mc, Screen parent) {
        if (sodiumInstalled()) {
            Screen screen = sodiumScreen(parent);
            if (screen != null) {
                mc.setScreen(screen);
                return;
            }
            OrphixClient.LOG.warn("Sodium is installed but its video screen could not be opened; "
                + "falling back to the vanilla video settings");
        }
        mc.setScreen(new VideoSettingsScreen(parent, mc, mc.options));
    }

    private static Screen sodiumScreen(Screen parent) {
        // Sodium 0.6+ through 0.8.x
        Screen s = tryCreate("net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen", parent);
        if (s != null) return s;
        // Sodium 0.5 and older used a different package
        return tryCreate("me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI", parent);
    }

    private static Screen tryCreate(String className, Screen parent) {
        try {
            Class<?> c = Class.forName(className);
            Object screen = c.getMethod("createScreen", Screen.class).invoke(null, parent);
            return screen instanceof Screen s ? s : null;
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            return null;
        } catch (ReflectiveOperationException e) {
            OrphixClient.LOG.warn("Could not open {}", className, e);
            return null;
        }
    }
}
