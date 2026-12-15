package com.orphix.client.mixin;

import com.orphix.client.module.Emotes;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Uses Shift+1 for a local Wave without also selecting hotbar slot one. */
@Mixin(KeyboardHandler.class)
public abstract class EmoteKeyMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void orphix$waveShortcut(long window, int key, int scanCode, int action,
                                     int modifiers, CallbackInfo ci) {
        if (key != GLFW.GLFW_KEY_1 || action != GLFW.GLFW_PRESS
                || (modifiers & GLFW.GLFW_MOD_SHIFT) == 0) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null) return;
        Emotes.trigger(0);
        ci.cancel();
    }
}
