package com.orphix.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.orphix.client.OrphixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class PlayerHeartsMixin {

    @Inject(method = "renderNameTag", at = @At("TAIL"))
    private void orphix$renderHearts(Entity entity, Component text, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, float partialTick, CallbackInfo ci) {
        if (!(entity instanceof Player player)) return;
        if (!OrphixConfig.get().playerHearts) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (player == mc.player && mc.options.getCameraType().isFirstPerson()) return;

        float health = player.getHealth();
        float maxHealth = player.getMaxHealth();
        int fullHearts = (int) Math.ceil(maxHealth / 2.0);
        float currentHearts = health / 2.0f;

        Font font = mc.font;
        float entityH = entity.getBbHeight() + 0.5f;

        poseStack.pushPose();
        poseStack.translate(0, entityH + 0.3, 0);
        Quaternionf camRot = mc.gameRenderer.getMainCamera().rotation();
        poseStack.mulPose(camRot);
        float scale = -0.02f;
        poseStack.scale(scale, scale, scale);

        int totalW = fullHearts * 8;
        int startX = -totalW / 2;
        int y = 0;

        for (int i = 0; i < fullHearts; i++) {
            int x = startX + i * 8;
            int heartColor;
            if (i + 1 <= (int) currentHearts) {
                heartColor = 0xFFFF4444;
            } else if (i < currentHearts) {
                heartColor = 0xFFFF8888;
            } else {
                heartColor = 0xFF444444;
            }
            font.drawInBatch("❤", x, y, heartColor, false, poseStack.last().pose(), bufferSource, Font.DisplayMode.NORMAL, 0, packedLight);
        }

        String hp = String.format("%.0f/%.0f", health, maxHealth);
        int tw = font.width(hp);
        font.drawInBatch(hp, -tw / 2.0f, y + 10, 0xFFCCCCCC, false, poseStack.last().pose(), bufferSource, Font.DisplayMode.NORMAL, 0x40000000, packedLight);

        poseStack.popPose();
    }
}
