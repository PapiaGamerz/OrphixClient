package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.screen.OrphixLoading;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ORPHIX loading screen for 1.20.1. Only drawing calls are changed: LoadingOverlay#render also
 * finishes the reload (fade out, onFinish), and that logic is left untouched.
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

    @Redirect(method = "render", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/platform/GlStateManager;_clearColor(FFFF)V"))
    private void orphix$clearColor(float r, float g, float b, float a) {
        if (OrphixConfig.get().customLoadingScreen) {
            int c = OrphixLoading.BG;
            com.mojang.blaze3d.platform.GlStateManager._clearColor(((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, a);
        } else com.mojang.blaze3d.platform.GlStateManager._clearColor(r, g, b, a);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIFFIIII)V"))
    private void orphix$hideMojangLogo(GuiGraphics g, ResourceLocation id, int x, int y, int w, int h, float u, float v,
                                       int rw, int rh, int tw, int th) {
        if (!OrphixConfig.get().customLoadingScreen) g.blit(id, x, y, w, h, u, v, rw, rh, tw, th);
    }

    @Inject(method = "drawProgressBar", at = @At("HEAD"), cancellable = true)
    private void orphix$draw(GuiGraphics g, int x0, int y0, int x1, int y1, float alpha, CallbackInfo ci) {
        if (!OrphixConfig.get().customLoadingScreen) return;
        ci.cancel();
        OrphixLoading.draw(g, currentProgress, fadeOutStart > -1L, alpha);
    }
}
