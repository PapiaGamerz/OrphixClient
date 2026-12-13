package com.orphix.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.orphix.client.cosmetic.Cosmetics;
import com.orphix.client.hud.OrphixHud;
import com.orphix.client.module.Emotes;
import com.orphix.client.module.Zoom;
import com.orphix.client.screen.OrphixButton;
import com.orphix.client.screen.OrphixSettingsScreen;
import com.orphix.client.voice.VoiceManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** ORPHIX Client entry point: settings key, zoom key, HUD, pause-menu button and cosmetics. */
public class OrphixClient implements ClientModInitializer {

    public static final Logger LOG = LoggerFactory.getLogger("ORPHIX");
    private static final KeyMapping.Category CATEGORY =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath("orphix", "orphix"));
    private static KeyMapping zoomKey, settingsKey, voiceMuteKey;
    private static boolean zoomWasDown;

    @Override
    public void onInitializeClient() {
        OrphixConfig.get();
        Cosmetics.init();
        VoiceManager.init();

        zoomKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.zoom", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_C, CATEGORY));
        settingsKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.settings", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT, CATEGORY));
        voiceMuteKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.voice_mute", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_M, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean down = zoomKey.isDown();
            Zoom.update(down && mc.screen == null, down && !zoomWasDown && mc.screen == null);
            zoomWasDown = down;
            while (settingsKey.consumeClick())
                if (mc.screen == null) mc.setScreen(new OrphixSettingsScreen(null));
            while (voiceMuteKey.consumeClick()) {
                VoiceManager vm = VoiceManager.instance();
                if (vm != null && vm.isConnected()) vm.toggleMute();
            }

            // Shift + 1-0 emotes
            if (mc.screen == null && mc.player != null) {
                long wnd = mc.getWindow().getWindow();
                boolean shift = org.lwjgl.glfw.GLFW.glfwGetKey(wnd, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT) == 1
                             || org.lwjgl.glfw.GLFW.glfwGetKey(wnd, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT) == 1;
                if (shift) {
                    int[] keys = {
                        org.lwjgl.glfw.GLFW.GLFW_KEY_1, org.lwjgl.glfw.GLFW.GLFW_KEY_2,
                        org.lwjgl.glfw.GLFW.GLFW_KEY_3, org.lwjgl.glfw.GLFW.GLFW_KEY_4,
                        org.lwjgl.glfw.GLFW.GLFW_KEY_5, org.lwjgl.glfw.GLFW.GLFW_KEY_6,
                        org.lwjgl.glfw.GLFW.GLFW_KEY_7, org.lwjgl.glfw.GLFW.GLFW_KEY_8,
                        org.lwjgl.glfw.GLFW.GLFW_KEY_9, org.lwjgl.glfw.GLFW.GLFW_KEY_0
                    };
                    for (int i = 0; i < keys.length; i++) {
                        if (org.lwjgl.glfw.GLFW.glfwGetKey(wnd, keys[i]) == 1) {
                            Emotes.trigger(i);
                            break;
                        }
                    }
                }
            }
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("orphix", "hud"), new OrphixHud());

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
