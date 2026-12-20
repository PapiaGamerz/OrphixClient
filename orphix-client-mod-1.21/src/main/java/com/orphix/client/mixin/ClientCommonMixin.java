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
        if (vm == null || !vm.isConnected()) return;
        // This runs on the render thread while the world is being saved, so the teardown is
        // handed to a worker: leaving voice is never worth a frozen "Saving world" screen,
        // and nothing here needs to finish before the disconnect does.
        Thread t = new Thread(vm::leaveRoom, "orphix-voice-disconnect");
        t.setDaemon(true);
        t.start();
    }
}
