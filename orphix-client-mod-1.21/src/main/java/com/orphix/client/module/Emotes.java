package com.orphix.client.module;

import com.orphix.client.OrphixConfig;
import net.minecraft.client.Minecraft;

/**
 * In-game emote system: Shift+1 through Shift+0 triggers emote animations.
 * The emote text is displayed in chat as an action message.
 */
public final class Emotes {

    private static final String[] EMOTE_NAMES = {
        "Wave", "Thumbs Up", "Clap", "Heart", "GG",
        "Dance", "Laugh", "Salute", "Facepalm", "Flex"
    };
    private static final String[] EMOTE_ICONS = {
        "👋", "👍", "👏", "❤", "🏆",
        "🕺", "😂", "🫡", "🤦", "💪"
    };

    private static String lastEmote = null;
    private static long lastEmoteTime = 0;
    private static long showUntil = 0;

    private Emotes() {}

    public static void trigger(int index) {
        if (!OrphixConfig.get().emotesEnabled) return;
        if (index < 0 || index >= EMOTE_NAMES.length) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;

        long now = System.currentTimeMillis();
        if (now - lastEmoteTime < 1500) return;
        lastEmoteTime = now;

        lastEmote = EMOTE_ICONS[index] + " " + EMOTE_NAMES[index];
        showUntil = now + 2000;

        mc.player.connection.sendChat("* " + EMOTE_NAMES[index] + " " + EMOTE_ICONS[index]);
    }

    public static String[] names() { return EMOTE_NAMES.clone(); }

    public static String activeEmote() {
        if (lastEmote != null && System.currentTimeMillis() < showUntil) return lastEmote;
        return null;
    }

    public static float activeAlpha() {
        if (lastEmote == null) return 0;
        long remaining = showUntil - System.currentTimeMillis();
        if (remaining <= 0) return 0;
        if (remaining < 400) return remaining / 400f;
        return 1f;
    }
}
