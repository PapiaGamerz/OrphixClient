package com.orphix.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.orphix.client.OrphixClient;
import com.orphix.client.cosmetic.Cosmetics;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ORPHIX cosmetics: cape texture, Nova Skin override, and local skin for offline players. */
@Mixin(AbstractClientPlayer.class)
public class AbstractClientPlayerMixin {

    @Unique private static volatile ClientAsset.Texture orphix$localSkin;
    @Unique private static volatile PlayerModelType orphix$localModel;
    @Unique private static final AtomicBoolean orphix$localLoaded = new AtomicBoolean(false);

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void orphix$cosmetics(CallbackInfoReturnable<PlayerSkin> cir) {
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        UUID uuid = self.getUUID();
        PlayerSkin s = cir.getReturnValue();
        ClientAsset.Texture body = s.body();
        ClientAsset.Texture cape = s.cape();
        ClientAsset.Texture elytra = s.elytra();
        PlayerModelType model = s.model();
        boolean changed = false;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && uuid.equals(mc.player.getUUID())) {
            orphix$ensureLocalSkin();
            if (orphix$localSkin != null) {
                body = orphix$localSkin;
                model = orphix$localModel != null ? orphix$localModel : model;
                changed = true;
            }
        }

        ClientAsset.Texture novaSkin = Cosmetics.novaSkinFor(uuid);
        if (novaSkin != null) { body = novaSkin; changed = true; }

        ClientAsset.Texture orphixCape = Cosmetics.capeFor(uuid);
        if (orphixCape != null) { cape = orphixCape; elytra = elytra != null ? elytra : orphixCape; changed = true; }

        if (changed) cir.setReturnValue(new PlayerSkin(body, cape, elytra, model, s.secure()));
    }

    @Unique
    private static void orphix$ensureLocalSkin() {
        if (orphix$localLoaded.getAndSet(true)) return;
        try {
            Path configDir = FabricLoader.getInstance().getConfigDir().resolve("orphix");
            Path skinFile = configDir.resolve("local-skin.png");
            if (!Files.isRegularFile(skinFile)) return;
            byte[] png = Files.readAllBytes(skinFile);
            Path metaFile = configDir.resolve("local-skin.json");
            boolean slim = false;
            if (Files.isRegularFile(metaFile)) {
                String meta = Files.readString(metaFile);
                slim = meta.contains("\"slim\":true");
            }
            final boolean isSlim = slim;
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                try {
                    NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
                    Identifier id = Identifier.fromNamespaceAndPath("orphix", "local_skin");
                    mc.getTextureManager().registerProvider(id, new ExternalTextureProvider(
                        TextureResources.from2dImage(id::toString, img)));
                    orphix$localSkin = new ClientAsset.ResourceTexture(id);
                    orphix$localModel = isSlim ? PlayerModelType.SLIM : PlayerModelType.WIDE;
                    OrphixClient.LOG.info("Local skin loaded ({})", isSlim ? "slim" : "classic");
                } catch (Exception e) {
                    OrphixClient.LOG.warn("Could not load local skin", e);
                }
            });
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read local-skin.png", e);
        }
    }
}
