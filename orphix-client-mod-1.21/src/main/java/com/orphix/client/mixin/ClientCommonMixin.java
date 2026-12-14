package com.orphix.client.mixin;

import com.orphix.client.voice.VoiceManager;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonMixin {

    @Inject(method = "onDisconnect", at = @At("HEAD"))
    private void orphix$autoLeaveVoice(DisconnectionDetails details, CallbackInfo ci) {
        VoiceManager vm = VoiceManager.instance();
        if (vm != null && vm.isConnected()) vm.leaveRoom();
    }
}
