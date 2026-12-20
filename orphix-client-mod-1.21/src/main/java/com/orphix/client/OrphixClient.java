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
    private static KeyMapping zoomKey, settingsKey, voiceMuteKey, voiceSettingsKey, pushToTalkKey;
    private static KeyMapping fullbrightKey;
    private static KeyMapping emoteMenuKey;
    private static boolean zoomWasDown;

    @Override
    public void onInitializeClient() {
        OrphixConfig.get();
        Cosmetics.init();
        VoiceManager.init();

        zoomKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.zoom", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_C, CATEGORY));
        settingsKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.settings", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_O, CATEGORY));
        // B is push-to-talk, so the emote wheel moved to G; both stay rebindable in Controls.
        emoteMenuKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.emotes", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_G, CATEGORY));
        // Fullbright, on a key that is free in vanilla and next to the other ORPHIX bindings.
        fullbrightKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.fullbright", InputConstants.Type.KEYSYM,
                org.lwjgl.glfw.GLFW.GLFW_KEY_N, CATEGORY));
        voiceMuteKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.voice_mute", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_M, CATEGORY));
        pushToTalkKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.push_to_talk", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_B, CATEGORY));
        // Shift is read live, so this binding is the plain V of "Shift + V".
        voiceSettingsKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.voice_settings", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_V, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean down = zoomKey.isDown();
            Zoom.update(down && mc.screen == null, down && !zoomWasDown && mc.screen == null);
            zoomWasDown = down;
            while (settingsKey.consumeClick())
                if (mc.screen == null) mc.setScreen(new OrphixSettingsScreen(null));
            while (emoteMenuKey.consumeClick())
                if (mc.screen == null) mc.setScreen(new com.orphix.client.screen.EmoteWheelScreen(null));
            // Steps Off -> Auto at night -> Always on, and says which it landed on, so the
            // key is usable without opening settings to see what it did.
            while (fullbrightKey.consumeClick()) {
                var mode = com.orphix.client.module.Fullbright.cycle();
                if (mc.player != null) mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("ORPHIX Fullbright: " + mode.label), true);
            }

            while (voiceMuteKey.consumeClick()) {
                VoiceManager vm = VoiceManager.instance();
                if (vm != null && vm.isConnected()) vm.toggleMute();
            }

            // Shift + V opens voice settings. V alone is left to the player's other bindings.
            while (voiceSettingsKey.consumeClick()) {
                if (mc.screen != null) continue;
                var win = mc.getWindow();
                boolean shift =
                    InputConstants.isKeyDown(win, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT)
                    || InputConstants.isKeyDown(win, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT);
                if (shift) mc.setScreen(new com.orphix.client.voice.VoiceSettingsScreen(null));
            }

            // Push to talk: the microphone only transmits while the key is held.
            VoiceManager.setPushToTalkDown(pushToTalkKey.isDown() && mc.screen == null);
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
    public static String pushToTalkKeyName() { return pushToTalkKey == null ? "B" : pushToTalkKey.getTranslatedKeyMessage().getString(); }
    public static String voiceSettingsKeyName() {
        return "Shift + " + (voiceSettingsKey == null ? "V" : voiceSettingsKey.getTranslatedKeyMessage().getString());
    }

    private static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
            .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }
}
