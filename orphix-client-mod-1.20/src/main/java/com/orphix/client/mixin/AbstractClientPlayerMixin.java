package com.orphix.client.mixin;

import com.orphix.client.cosmetic.Cosmetics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ORPHIX cosmetics: cape texture and Nova Skin override for players. */
@Mixin(AbstractClientPlayer.class)
public class AbstractClientPlayerMixin {
    @Inject(method = "getCloakTextureLocation", at = @At("RETURN"), cancellable = true)
    private void orphix$cape(CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation cape = Cosmetics.capeFor(((AbstractClientPlayer) (Object) this).getUUID());
        if (cape != null) cir.setReturnValue(cape);
    }

    @Inject(method = "getElytraTextureLocation", at = @At("RETURN"), cancellable = true)
    private void orphix$elytra(CallbackInfoReturnable<ResourceLocation> cir) {
        if (cir.getReturnValue() != null) return;
        ResourceLocation cape = Cosmetics.capeFor(((AbstractClientPlayer) (Object) this).getUUID());
        if (cape != null) cir.setReturnValue(cape);
    }

    @Inject(method = "getSkinTextureLocation", at = @At("RETURN"), cancellable = true)
    private void orphix$novaSkin(CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation nova = Cosmetics.novaSkinFor(((AbstractClientPlayer) (Object) this).getUUID());
        if (nova != null) cir.setReturnValue(nova);
    }
}
