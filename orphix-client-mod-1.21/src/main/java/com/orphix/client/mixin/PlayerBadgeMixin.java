package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.cosmetic.Cosmetics;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ORPHIX badge: puts the small ORPHIX logo in front of ORPHIX players' names (client side only). */
@Mixin(Player.class)
public abstract class PlayerBadgeMixin {

    private static final net.minecraft.network.chat.FontDescription BADGE_FONT =
        new net.minecraft.network.chat.FontDescription.Resource(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("orphix", "badge"));

    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void orphix$badge(CallbackInfoReturnable<Component> cir) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide() || !OrphixConfig.get().showBadge) return;
        if (!Cosmetics.isOrphixUser(self.getUUID())) return;
        // The badge is a real image glyph from the orphix:badge font, not the word "ORPHIX".
        // Without that font the private-use codepoint renders as a missing-character box.
        cir.setReturnValue(Component.empty()
            .append(Component.literal("\ue0f0")
                .withStyle(style -> style.withFont(BADGE_FONT).withColor(ChatFormatting.WHITE)))
            .append(Component.literal(" "))
            .append(cir.getReturnValue()));
    }
}
