package com.orphix.client.mixin;

import com.orphix.client.crosshair.CrosshairRenderer;
import com.orphix.client.crosshair.CrosshairSettings;
import com.orphix.client.crosshair.CrosshairStore;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the vanilla crosshair with the ORPHIX one. Cancelling the vanilla method rather than
 * drawing over it is what keeps the two from showing at once; leaving it uncancelled is also how
 * the "Default" style restores Minecraft's own crosshair exactly.
 */
@Mixin(Gui.class)
public class CrosshairMixin {

    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void orphix$crosshair(GuiGraphics g, DeltaTracker tick, CallbackInfo ci) {
        CrosshairStore store = CrosshairStore.get();
        if (!store.enabled) return;

        CrosshairSettings s = store.current;
        if ("default".equals(s.style)) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        if (store.firstPersonOnly && !mc.options.getCameraType().isFirstPerson()) return;
        if (mc.screen != null) {
            if (store.hideInMenus) { ci.cancel(); return; }
            if (store.hideWhenChatOpen && mc.screen instanceof ChatScreen) { ci.cancel(); return; }
        }

        float spread = CrosshairRenderer.spreadFor(mc.player, s);
        g.nextStratum();
        CrosshairRenderer.draw(g, g.guiWidth() / 2, g.guiHeight() / 2, s, spread);
        ci.cancel();
    }
}
