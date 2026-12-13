package com.orphix.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.orphix.client.OrphixClient;
import com.orphix.client.cosmetic.Cosmetics;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/** ORPHIX cosmetics: cape texture, Nova Skin override, and local skin for offline players. */
@Mixin(AbstractClientPlayer.class)
public class AbstractClientPlayerMixin {

    @Unique private static volatile ResourceLocation orphix$localSkin;
    @Unique private static final AtomicBoolean orphix$localLoaded = new AtomicBoolean(false);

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
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && self.getUUID().equals(mc.player.getUUID())) {
            orphix$ensureLocalSkin();
            if (orphix$localSkin != null) { cir.setReturnValue(orphix$localSkin); return; }
        }
        ResourceLocation nova = Cosmetics.novaSkinFor(self.getUUID());
        if (nova != null) cir.setReturnValue(nova);
    }

    @Unique
    private static void orphix$ensureLocalSkin() {
        if (orphix$localLoaded.getAndSet(true)) return;
        try {
            Path configDir = FabricLoader.getInstance().getConfigDir().resolve("orphix");
            Path skinFile = configDir.resolve("local-skin.png");
            if (!Files.isRegularFile(skinFile)) return;
            byte[] png = Files.readAllBytes(skinFile);
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                try {
                    NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
                    DynamicTexture dt = new DynamicTexture(img);
                    ResourceLocation id = new ResourceLocation("orphix", "local_skin");
                    mc.getTextureManager().register(id, dt);
                    orphix$localSkin = id;
                    OrphixClient.LOG.info("Local skin loaded");
                } catch (Exception e) {
                    OrphixClient.LOG.warn("Could not load local skin", e);
                }
            });
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read local-skin.png", e);
        }
    }
}
