package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Own nameplate: vanilla never draws your own name. With "Show own nameplate" on, your name
 * (with the ORPHIX badge) is drawn above your character in third person (F5), never in first
 * person, never while the HUD is hidden (F1) and never while you are invisible.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class OwnNameplateMixin {
    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("RETURN"), cancellable = true)
    private void orphix$ownName(LivingEntity entity, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || !OrphixConfig.get().showOwnNameplate) return;
        Minecraft mc = Minecraft.getInstance();
        if (entity != mc.player || mc.options.getCameraType().isFirstPerson()) return;
        if (!Minecraft.renderNames() || entity.isInvisible()) return;
        cir.setReturnValue(true);
    }
}
