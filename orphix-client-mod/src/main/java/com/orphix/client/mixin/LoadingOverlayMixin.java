package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.screen.OrphixLoading;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ORPHIX loading screen. In 26.4 LoadingOverlay#extractRenderState only draws (fading and
 * finishing happen in tick/update), so replacing the drawing cannot affect game loading.
 */
@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayMixin {

    @Shadow private float currentProgress;
    @Shadow private long fadeOutStart;

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/screens/LoadingOverlay;replaceAlpha(II)I"))
    private int orphix$background(int color, int alpha) {
        return OrphixConfig.get().customLoadingScreen ? (alpha << 24) | (OrphixLoading.BG & 0xFFFFFF) : (alpha << 24) | (color & 0xFFFFFF);
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/ARGB;setVector4fFromARGB32(Lorg/joml/Vector4f;I)Lorg/joml/Vector4f;"))
    private Vector4f orphix$clearColor(Vector4f vec, int color) {
        return ARGB.setVector4fFromARGB32(vec, OrphixConfig.get().customLoadingScreen ? OrphixLoading.BG : color);
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIIIII)V"))
    private void orphix$hideMojangLogo(GuiGraphicsExtractor g, GuiPipeline p, Identifier id, int x, int y, float u, float v,
                                       int w, int h, int rw, int rh, int tw, int th, int color) {
        if (!OrphixConfig.get().customLoadingScreen) g.blit(p, id, x, y, u, v, w, h, rw, rh, tw, th, color);
    }

    @Inject(method = "extractProgressBar", at = @At("HEAD"), cancellable = true)
    private void orphix$draw(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float alpha, CallbackInfo ci) {
        if (!OrphixConfig.get().customLoadingScreen) return;
        ci.cancel();
        OrphixLoading.draw(g, currentProgress, fadeOutStart > -1L, alpha);
    }
}
