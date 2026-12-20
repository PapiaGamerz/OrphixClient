package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.cosmetic.Cosmetics;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ORPHIX badge: puts the small ORPHIX logo in front of ORPHIX players' names (client side only). */
@Mixin(Player.class)
public abstract class PlayerBadgeMixin {

    private static final FontDescription BADGE_FONT = new FontDescription.Resource(Identifier.fromNamespaceAndPath("orphix", "badge"));
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void orphix$badge(CallbackInfoReturnable<Component> cir) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide() || !OrphixConfig.get().showBadge) return;
        if (!Cosmetics.isOrphixUser(self.getUUID())) return;
        cir.setReturnValue(Component.empty()
            .append(Component.literal("\ue0f0 ").withStyle(s -> s.withFont(BADGE_FONT)
                .applyFormat(ChatFormatting.WHITE)))
            .append(cir.getReturnValue()));
    }
}
