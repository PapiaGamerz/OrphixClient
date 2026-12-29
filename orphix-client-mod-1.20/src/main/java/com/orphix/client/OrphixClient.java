package com.orphix.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.orphix.client.cosmetic.Cosmetics;
import com.orphix.client.friends.FriendsClient;
import com.orphix.client.screen.FriendsScreen;
import com.orphix.client.hud.OrphixHud;
import com.orphix.client.module.Zoom;
import com.orphix.client.screen.HudEditorScreen;
import com.orphix.client.screen.OrphixButton;
import com.orphix.client.screen.OrphixSettingsScreen;
import com.orphix.client.voice.VoiceManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** ORPHIX Client entry point: settings key, zoom key, HUD, pause-menu button and cosmetics. */
public class OrphixClient implements ClientModInitializer {

    public static final Logger LOG = LoggerFactory.getLogger("ORPHIX");
    private static final String CATEGORY = "key.categories.orphix";
    private static KeyMapping zoomKey, settingsKey, voiceMuteKey, pushToTalkKey, fullbrightKey, hudEditorKey, friendsKey;
    private static boolean zoomWasDown;
    private static boolean wasInWorld;

    @Override
    public void onInitializeClient() {
        OrphixConfig.get();
        Cosmetics.init();
        FriendsClient.init();
        VoiceManager.init();

        zoomKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.zoom", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_C, CATEGORY));
        settingsKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.settings", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT, CATEGORY));
        voiceMuteKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.voice_mute", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_M, CATEGORY));
        pushToTalkKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.push_to_talk", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_V, CATEGORY));
        // Same key as the 1.21 build (N), so muscle memory carries between versions.
        fullbrightKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.fullbright", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_N, CATEGORY));
        hudEditorKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.hud_editor", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_H, CATEGORY));
        // Friends/chat, on J (free in vanilla). Rebindable in Controls.
        friendsKey = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.orphix.friends", InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_J, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean down = zoomKey.isDown();
            Zoom.update(down && mc.screen == null, down && !zoomWasDown && mc.screen == null);
            zoomWasDown = down;
            while (settingsKey.consumeClick())
                if (mc.screen == null) mc.setScreen(new OrphixSettingsScreen(null));
            while (hudEditorKey.consumeClick())
                if (mc.screen == null && mc.player != null) mc.setScreen(new HudEditorScreen(null));
            while (friendsKey.consumeClick())
                if (mc.screen == null) mc.setScreen(new FriendsScreen(null));
            while (fullbrightKey.consumeClick()) {
                var mode = com.orphix.client.module.Fullbright.cycle();
                if (mc.player != null) mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("ORPHIX Fullbright: " + mode.label), true);
            }
            while (voiceMuteKey.consumeClick()) {
                VoiceManager vm = VoiceManager.instance();
                if (vm != null && vm.isConnected()) vm.toggleMute();
            }
            // Push to talk: the microphone only transmits while the key is held.
            VoiceManager.setPushToTalkDown(pushToTalkKey.isDown() && mc.screen == null);
            // Voice auto-joins when a world/server is entered and leaves with
            // it. This was missing on 1.20/26.4 (only 1.21 had a login mixin),
            // so voice never connected on launch there. joinRoom is
            // idempotent, so duplicate triggers are harmless.
            boolean inWorld = mc.player != null;
            if (inWorld && !wasInWorld) {
                VoiceManager vm = VoiceManager.instance();
                if (vm != null) vm.joinRoom((short) 0);
            } else if (!inWorld && wasInWorld) {
                VoiceManager vm = VoiceManager.instance();
                if (vm != null) vm.leaveRoom();
            }
            wasInWorld = inWorld;
        });

        OrphixHud hud = new OrphixHud();
        HudRenderCallback.EVENT.register((g, tickDelta) -> hud.render(g));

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
    public static String hudEditorKeyName() { return hudEditorKey == null ? "H" : hudEditorKey.getTranslatedKeyMessage().getString(); }

    private static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
            .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }
}
