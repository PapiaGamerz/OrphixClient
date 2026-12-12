package com.orphix.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.orphix.client.cosmetic.Cosmetics;
import com.orphix.client.hud.OrphixHud;
import com.orphix.client.module.Zoom;
import com.orphix.client.screen.OrphixButton;
import com.orphix.client.screen.OrphixSettingsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** ORPHIX Client entry point: settings key, zoom key, HUD, pause-menu button and cosmetics. */
public class OrphixClient implements ClientModInitializer {

    public static final Logger LOG = LoggerFactory.getLogger("ORPHIX");
    private static final KeyMapping.Category CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath("orphix", "orphix"));
    private static KeyMapping zoomKey, settingsKey;
    private static boolean zoomWasDown;

    @Override
    public void onInitializeClient() {
        OrphixConfig.get();
        Cosmetics.init();

        zoomKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.orphix.zoom", InputConstants.Type.KEYBOARD, InputConstants.KEY_C, CATEGORY));
        settingsKey = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.orphix.settings", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean down = zoomKey.isDown();
            Zoom.update(down && mc.gui.screen() == null, down && !zoomWasDown && mc.gui.screen() == null);
            zoomWasDown = down;
            while (settingsKey.consumeClick())
                if (mc.gui.screen() == null) mc.gui.setScreen(new OrphixSettingsScreen(null));
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("orphix", "hud"), new OrphixHud());

        // "ORPHIX Settings" button in the pause menu
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof PauseScreen)
                Screens.getWidgets(screen).add(new OrphixButton(6, 6, 110, 18, "ORPHIX Settings",
                    () -> mc.gui.setScreen(new OrphixSettingsScreen(screen))));
        });

        LOG.info("ORPHIX Client {} ready (profile: {})", version(), profileName());
    }

    public static String version() { return modVersion("orphix"); }
    public static String minecraftVersion() { return modVersion("minecraft"); }
    public static String loaderVersion() { return modVersion("fabricloader"); }

    /** Profile name passed by ORPHIX Launcher (-Dorphix.profile=...). */
    public static String profileName() {
        String p = System.getProperty("orphix.profile");
        return p == null || p.isBlank() ? "DEFAULT" : p;
    }

    public static String zoomKeyName() { return zoomKey == null ? "C" : zoomKey.getTranslatedKeyMessage().getString(); }
    public static String settingsKeyName() { return settingsKey == null ? "RSHIFT" : settingsKey.getTranslatedKeyMessage().getString(); }

    private static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
            .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }
}
