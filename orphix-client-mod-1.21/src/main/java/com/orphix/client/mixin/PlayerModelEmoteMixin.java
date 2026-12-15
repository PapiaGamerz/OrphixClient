package com.orphix.client.mixin;

import com.orphix.client.module.Emotes;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public class PlayerModelEmoteMixin {
    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void orphix$pose(AvatarRenderState state, CallbackInfo ci) {
        Emotes.applyPose((PlayerModel)(Object)this, state);
    }
}
