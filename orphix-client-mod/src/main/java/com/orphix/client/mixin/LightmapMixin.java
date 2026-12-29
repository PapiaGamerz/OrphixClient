package com.orphix.client.mixin;

import com.orphix.client.module.Fullbright;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

/**
 * Hands the lightmap a brighter value when ORPHIX Fullbright is on.
 *
 * <p>The player's own brightness setting is read and returned unchanged when
 * Fullbright is off, and is never written to. That is the point of doing it here
 * rather than by setting the option: the value in Video Settings stays exactly as
 * the player left it, so turning Fullbright off restores their lighting with
 * nothing to undo. Nothing is sent to the server and no block, player or effect
 * state changes.
 *
 * <p>Minecraft 26.4 has no {@code LightTexture} any more: the lightmap inputs are
 * gathered by {@code LightmapRenderStateExtractor.extract}, which reads
 * {@code Options.gamma()} into {@code LightmapRenderState.brightness} (minus the
 * darkness effect). The method reads other options that are also doubles, so the
 * slice narrows the redirect to the read that follows {@code Options.gamma()}.
 * Without it the darkness effect scale would be brightened as well, which is a
 * different thing entirely.
 */
@Mixin(LightmapRenderStateExtractor.class)
public class LightmapMixin {

    @Redirect(
        method = "extract",
        slice = @Slice(
            from = @At(value = "INVOKE",
                target = "Lnet/minecraft/client/Options;gamma()Lnet/minecraft/client/OptionInstance;")),
        at = @At(value = "INVOKE",
                 target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;",
                 ordinal = 0))
    private Object orphix$brighten(OptionInstance<?> option) {
        Object value = option.get();
        // Defensive: if a future version changes what this reads, leave it alone
        // rather than brightening something that is not the gamma.
        if (!(value instanceof Double gamma)) return value;
        return Fullbright.gamma(gamma);
    }
}
