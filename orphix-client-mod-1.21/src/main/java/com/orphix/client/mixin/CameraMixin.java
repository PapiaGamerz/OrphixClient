package com.orphix.client.mixin;

import com.orphix.client.module.Zoom;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom: narrows the world FOV only (the hand uses getFov(..., false) and is untouched). */
@Mixin(GameRenderer.class)
public class CameraMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void orphix$zoom(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
        if (!useFovSetting) return;
        double f = Zoom.factor();
        if (f != 1) cir.setReturnValue((float) (cir.getReturnValueF() / f));
    }
}
