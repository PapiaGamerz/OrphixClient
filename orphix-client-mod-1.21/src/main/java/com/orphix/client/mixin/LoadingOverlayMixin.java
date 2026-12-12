package com.orphix.client.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.orphix.client.OrphixConfig;
import com.orphix.client.screen.OrphixLoading;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ORPHIX loading screen for 1.21.11. Only drawing calls are changed: LoadingOverlay#render
 * also finishes the reload (fade out, onFinish), and that logic is left untouched.
 */
@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayMixin {
    @Shadow private float currentProgress;
    @Shadow private long fadeOutStart;

    @Redirect(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/LoadingOverlay;replaceAlpha(II)I"))
    private int orphix$background(int color, int alpha) {
        return (alpha << 24) | ((OrphixConfig.get().customLoadingScreen ? OrphixLoading.BG : color) & 0xFFFFFF);
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearColorTexture(Lcom/mojang/blaze3d/textures/GpuTexture;I)V"), index = 1)
    private int orphix$clearColor(int color) {
        return OrphixConfig.get().customLoadingScreen ? OrphixLoading.BG : color;
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIIIII)V"))
    private void orphix$hideMojangLogo(GuiGraphics g, RenderPipeline p, Identifier id, int x, int y, float u, float v,
                                       int w, int h, int rw, int rh, int tw, int th, int color) {
        if (!OrphixConfig.get().customLoadingScreen) g.blit(p, id, x, y, u, v, w, h, rw, rh, tw, th, color);
    }

    @Inject(method = "drawProgressBar", at = @At("HEAD"), cancellable = true)
    private void orphix$draw(GuiGraphics g, int x0, int y0, int x1, int y1, float alpha, CallbackInfo ci) {
        if (!OrphixConfig.get().customLoadingScreen) return;
        ci.cancel();
        OrphixLoading.draw(g, currentProgress, fadeOutStart > -1L, alpha);
    }
}
