package com.orphix.client.module;

import com.orphix.client.OrphixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/** Local-only emote pose state. Other players require a compatible network protocol. */
public final class Emotes {
    private static final String[] NAMES = { "Wave", "Clap", "Salute", "Dance", "Bow", "Thumbs Up", "Laugh", "Handshake", "Cheer", "Victory" };
    private static long endsAt;
    private static long startedAt;
    private static int active = -1;
    private Emotes() {}

    public static void trigger(int index) {
        if (!OrphixConfig.get().emotesEnabled || index < 0 || index >= NAMES.length) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        long now = System.currentTimeMillis();
        if (now < endsAt) return;
        active = index; startedAt = now; endsAt = now + (index == 3 ? 4200 : 2400);
    }
    public static void preview(int index) {
        if (index < 0 || index >= NAMES.length) return;
        active = index; startedAt = System.currentTimeMillis(); endsAt = startedAt + 3000;
    }
    public static void cancel() { active = -1; endsAt = 0; }
    public static String[] names() { return NAMES.clone(); }
    public static boolean isActive() { return active >= 0 && System.currentTimeMillis() < endsAt; }
    public static void applyPose(PlayerModel model, AvatarRenderState state) {
        Minecraft mc = Minecraft.getInstance();
        if (active < 0 || System.currentTimeMillis() >= endsAt || mc.player == null || state.id != mc.player.getId()) return;
        float t = (System.currentTimeMillis() - startedAt) / 1000f;
        float fade = Math.min(1f, Math.min(t * 5f, Math.max(0f, (endsAt - System.currentTimeMillis()) / 350f)));
        float wave = (float)Math.sin(t * 11f) * fade;
        switch (active) {
            case 0 -> { model.rightArm.xRot = -2.65f + wave * .40f; model.rightArm.zRot = -.28f; }
            case 1 -> { model.leftArm.xRot = -1.6f; model.rightArm.xRot = -1.6f + wave * .15f; }
            case 2 -> { model.rightArm.xRot = -2.8f; model.rightArm.zRot = -.25f; }
            case 3 -> { model.body.yRot = wave * .18f; model.rightArm.xRot = -1.5f + wave * .2f; model.leftArm.xRot = -1.5f - wave * .2f; }
            case 4 -> { model.body.xRot = .48f * fade; model.head.xRot += .18f * fade; }
            case 5 -> { model.rightArm.xRot = -2.35f; model.rightArm.zRot = -.25f; }
            case 6 -> { model.head.xRot += wave * .12f; model.rightArm.xRot = -1.1f + wave * .12f; }
            case 7 -> { model.rightArm.xRot = -1.45f; model.leftArm.xRot = -1.45f; }
            case 8, 9 -> { model.rightArm.xRot = -2.9f + wave * .12f; model.leftArm.xRot = -2.7f; }
        }
    }
    public static String activeEmote() { return isActive() ? NAMES[active] : null; }
    public static float activeAlpha() {
        if (!isActive()) return 0;
        return Math.min(1f, (endsAt - System.currentTimeMillis()) / 350f);
    }
}
