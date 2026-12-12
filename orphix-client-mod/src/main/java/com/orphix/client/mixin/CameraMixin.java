package com.orphix.client.mixin;

import com.orphix.client.module.Zoom;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom: narrows the world FOV (the hand / HUD FOV is untouched). */
@Mixin(Camera.class)
public class CameraMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void orphix$zoom(CallbackInfoReturnable<Float> cir) {
        double f = Zoom.factor();
        if (f != 1) cir.setReturnValue((float) (cir.getReturnValueF() / f));
    }
}
