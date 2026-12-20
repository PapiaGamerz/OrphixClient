package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Real hearts above a player's head, drawn on the line with their name.
 *
 * <p>The hearts are glyphs from the {@code orphix:hearts} bitmap font, so they render wherever
 * Minecraft draws the name tag — including third person and F5 — without hooking the entity
 * renderer, which has been rewritten repeatedly across 1.21.x.
 *
 * <p>Heart count comes from the player's live attributes, so a modified maximum health reads
 * correctly instead of being forced to ten hearts.
 */
@Mixin(Player.class)
public abstract class PlayerHealthTagMixin {

    private static final FontDescription HEART_FONT =
        new FontDescription.Resource(Identifier.fromNamespaceAndPath("orphix", "hearts"));

    private static final String FULL = "\ue100", HALF = "\ue101", EMPTY = "\ue102";

    /** Beyond this many hearts the row is replaced by a count, so the tag stays readable. */
    private static final int MAX_DRAWN_HEARTS = 10;

    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void orphix$healthTag(CallbackInfoReturnable<Component> cir) {
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide() || !OrphixConfig.get().playerHearts) return;
        if (self.isSpectator()) return;

        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player == null) return;
        // Your own hearts only when your own nameplate is drawn at all (third person, F5).
        if (self.getUUID().equals(mc.player.getUUID()) && !OrphixConfig.get().showOwnNameplate) return;

        float health = self.getHealth();
        float max = self.getMaxHealth();
        if (max <= 0) return;
        float absorption = self.getAbsorptionAmount();

        Component hearts = hearts(health, max);

        // name on top, hearts underneath it, the way a nameplate reads
        var line = Component.empty().append(cir.getReturnValue())
            .append(Component.literal("\n"))
            .append(hearts);

        if (absorption > 0)
            line.append(Component.literal(" +" + trim(absorption)).withStyle(ChatFormatting.GOLD));

        cir.setReturnValue(line);
    }

    /** A row of heart glyphs, or a compact count when the player has an unusual maximum. */
    private static Component hearts(float health, float max) {
        int maxHalves = Math.max(1, Math.round(max));
        int halves = Math.max(0, Math.min(maxHalves, Math.round(health)));

        if (maxHalves > MAX_DRAWN_HEARTS * 2) {
            float ratio = health / max;
            ChatFormatting color = ratio > 0.5f ? ChatFormatting.GREEN
                : ratio > 0.25f ? ChatFormatting.YELLOW : ChatFormatting.RED;
            return Component.empty()
                .append(Component.literal(FULL).withStyle(s -> s.withFont(HEART_FONT)))
                .append(Component.literal(" " + trim(health) + "/" + trim(max)).withStyle(color));
        }

        int fullHearts = halves / 2;
        boolean halfHeart = halves % 2 == 1;
        int totalHearts = (maxHalves + 1) / 2;

        StringBuilder sb = new StringBuilder();
        sb.append(FULL.repeat(fullHearts));
        if (halfHeart) sb.append(HALF);
        sb.append(EMPTY.repeat(Math.max(0, totalHearts - fullHearts - (halfHeart ? 1 : 0))));

        Component row = Component.literal(sb.toString()).withStyle(s -> s.withFont(HEART_FONT));
        if (!OrphixConfig.get().playerHeartsNumber) return row;
        return Component.empty().append(row)
            .append(Component.literal(" " + trim(health) + " / " + trim(max))
                .withStyle(ChatFormatting.GRAY));
    }

    private static String trim(float v) {
        return Math.abs(v - Math.round(v)) < 0.05f
            ? String.valueOf(Math.round(v)) : String.format("%.1f", v);
    }
}
