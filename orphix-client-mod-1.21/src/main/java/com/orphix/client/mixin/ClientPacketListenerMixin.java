package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.voice.VoiceManager;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void orphix$autoJoinVoice(ClientboundLoginPacket pkt, CallbackInfo ci) {
        if (!OrphixConfig.get().voiceEnabled) return;
        VoiceManager vm = VoiceManager.instance();
        if (vm != null) vm.joinRoom((short) 0);
    }

    @Inject(method = "onDisconnect", at = @At("HEAD"))
    private void orphix$autoLeaveVoice(DisconnectionDetails details, CallbackInfo ci) {
        VoiceManager vm = VoiceManager.instance();
        if (vm != null && vm.isConnected()) vm.leaveRoom();
    }
}
