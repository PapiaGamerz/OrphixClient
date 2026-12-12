package com.orphix.client.mixin;

import com.orphix.client.cosmetic.Cosmetics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ORPHIX cape: replaces the cape texture for players with an equipped ORPHIX cape. */
@Mixin(AbstractClientPlayer.class)
public class AbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void orphix$cape(CallbackInfoReturnable<PlayerSkin> cir) {
        ClientAsset.Texture cape = Cosmetics.capeFor(((AbstractClientPlayer) (Object) this).getUUID());
        if (cape == null) return;
        PlayerSkin s = cir.getReturnValue();
        cir.setReturnValue(new PlayerSkin(s.body(), cape, s.elytra() != null ? s.elytra() : cape, s.model(), s.secure()));
    }
}
