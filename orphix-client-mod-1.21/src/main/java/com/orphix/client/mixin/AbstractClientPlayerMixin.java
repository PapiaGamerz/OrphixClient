package com.orphix.client.mixin;

import com.orphix.client.cosmetic.Cosmetics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ORPHIX cosmetics: cape texture and Nova Skin override for players. */
@Mixin(AbstractClientPlayer.class)
public class AbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void orphix$cosmetics(CallbackInfoReturnable<PlayerSkin> cir) {
        UUID uuid = ((AbstractClientPlayer) (Object) this).getUUID();
        PlayerSkin s = cir.getReturnValue();
        ClientAsset.Texture body = s.body();
        ClientAsset.Texture cape = s.cape();
        ClientAsset.Texture elytra = s.elytra();
        boolean changed = false;

        ClientAsset.Texture novaSkin = Cosmetics.novaSkinFor(uuid);
        if (novaSkin != null) { body = novaSkin; changed = true; }

        ClientAsset.Texture orphixCape = Cosmetics.capeFor(uuid);
        if (orphixCape != null) { cape = orphixCape; elytra = elytra != null ? elytra : orphixCape; changed = true; }

        if (changed) cir.setReturnValue(new PlayerSkin(body, cape, elytra, s.model(), s.secure()));
    }
}
