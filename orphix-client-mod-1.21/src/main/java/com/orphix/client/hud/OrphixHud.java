package com.orphix.client.hud;

import com.orphix.client.OrphixConfig;
import com.orphix.client.module.Emotes;
import com.orphix.client.module.Zoom;
import com.orphix.client.voice.VoiceHud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** ORPHIX HUD: info panel, armor status, emote popup, and custom crosshair. */
public class OrphixHud implements HudElement {

    @Override
    public void render(GuiGraphics g, net.minecraft.client.DeltaTracker tick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        OrphixConfig c = OrphixConfig.get();

        // \u2500\u2500 info panel \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500
        if (c.hudEnabled) renderInfoPanel(g, mc, c);

        // \u2500\u2500 armor HUD \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500
        if (c.armorHud) renderArmorHud(g, mc);

        // \u2500\u2500 emote popup \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500
        renderEmotePopup(g, mc);

        // \u2500\u2500 custom crosshair \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500
        if (!"default".equals(c.crosshairStyle) && mc.screen == null && !mc.options.hideGui)
            renderCrosshair(g, mc, c.crosshairStyle);

        // ── voice chat indicator ─────────────────────────────────────────
        if (c.voiceEnabled && mc.screen == null)
            VoiceHud.render(g, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    private void renderInfoPanel(GuiGraphics g, Minecraft mc, OrphixConfig c) {
        List<String> lines = new ArrayList<>();
        if (c.hudWatermark) lines.add("\ue0f0 " + mc.getUser().getName());
        if (c.hudFps) lines.add("FPS " + mc.getFps());
        if (c.hudCoords) lines.add(String.format("XYZ %d / %d / %d", mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
        if (c.hudMemory) {
            Runtime rt = Runtime.getRuntime();
            lines.add(String.format("MEM %d / %d MB", (rt.totalMemory() - rt.freeMemory()) >> 20, rt.maxMemory() >> 20));
        }
        if (c.hudZoom && Zoom.active()) lines.add(String.format("ZOOM %.1fx", Zoom.displayLevel()));
        if (lines.isEmpty()) return;

        var font = mc.font;
        int lineH = 12, w = 0;
        for (String s : lines) w = Math.max(w, font.width(s));
        int boxW = w + 10, boxH = lines.size() * lineH + 4;
        float scale = (float) c.hudScale;
        int sw = Math.round(g.guiWidth() / scale), sh = Math.round(g.guiHeight() / scale);
        boolean right = c.hudCorner.endsWith("RIGHT"), bottom = c.hudCorner.startsWith("BOTTOM");
        int x = right ? sw - boxW - 4 : 4;
        int y = bottom ? sh - boxH - 4 : 4;

        g.pose().pushMatrix();
        g.pose().scale(scale, scale);
        g.fill(x, y, x + boxW, y + boxH, 0x90111114);
        g.fill(x, y, x + 2, y + boxH, 0xFFF97316);
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i);
            g.drawString(font, s, x + 6, y + 3 + i * lineH, s.startsWith("ZOOM") ? 0xFFF97316 : s.startsWith("\ue0f0") ? 0xFFFFFFFF : 0xFFE8E8EC, true);
        }
        g.pose().popMatrix();
    }

    private void renderArmorHud(GuiGraphics g, Minecraft mc) {
        var font = mc.font;
        int sw = g.guiWidth(), sh = g.guiHeight();

        EquipmentSlot[] slots = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };
        ItemStack offhand = mc.player.getOffhandItem();

        int panelW = 22, panelH = slots.length * 20 + (offhand.isEmpty() ? 4 : 24);
        int px = sw - panelW - 6, py = sh / 2 - panelH / 2;

        g.fill(px - 2, py - 2, px + panelW + 2, py + panelH + 2, 0x70111114);
        g.fill(px + panelW, py - 2, px + panelW + 2, py + panelH + 2, 0xAFF97316);

        int iy = py;
        for (EquipmentSlot slot : slots) {
            ItemStack stack = mc.player.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                g.renderItem(stack, px, iy);
                if (stack.isDamageableItem()) {
                    int max = stack.getMaxDamage(), dmg = stack.getDamageValue();
                    float pct = 1f - (float) dmg / max;
                    int barColor = pct > 0.6f ? 0xFF22C55E : pct > 0.3f ? 0xFFFBBF24 : 0xFFEF4444;
                    int barW = Math.round(14 * pct);
                    g.fill(px + 3, iy + 14, px + 3 + 14, iy + 16, 0xFF333333);
                    g.fill(px + 3, iy + 14, px + 3 + barW, iy + 16, barColor);
                }
            }
            iy += 20;
        }

        if (!offhand.isEmpty()) {
            g.fill(px, iy, px + panelW, iy + 1, 0x40FFFFFF);
            iy += 4;
            g.renderItem(offhand, px, iy);
        }
    }

    private void renderEmotePopup(GuiGraphics g, Minecraft mc) {
        String emote = Emotes.activeEmote();
        if (emote == null) return;

        var font = mc.font;
        float alpha = Emotes.activeAlpha();
        int a = Math.round(alpha * 255);
        int textColor = (a << 24) | 0xFFFFFF;
        int bgColor = (Math.round(alpha * 0x90) << 24) | 0x111114;

        int tw = font.width(emote);
        int cx = g.guiWidth() / 2;
        int y = g.guiHeight() / 2 - 50;

        g.fill(cx - tw / 2 - 10, y - 4, cx + tw / 2 + 10, y + 14, bgColor);
        g.fill(cx - tw / 2 - 10, y - 4, cx - tw / 2 - 8, y + 14, (a << 24) | 0xF97316);
        g.drawString(font, emote, cx - tw / 2, y, textColor, true);
    }

    private void renderCrosshair(GuiGraphics g, Minecraft mc, String style) {
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        int color = 0xDDFFFFFF;
        int glow = 0x40F97316;

        switch (style) {
            case "circle" -> {
                for (int angle = 0; angle < 360; angle += 6) {
                    double rad = Math.toRadians(angle);
                    int x = cx + (int) Math.round(5 * Math.cos(rad));
                    int y = cy + (int) Math.round(5 * Math.sin(rad));
                    g.fill(x, y, x + 1, y + 1, color);
                }
                g.fill(cx, cy, cx + 1, cy + 1, 0xFFF97316);
            }
            case "plus" -> {
                g.fill(cx - 5, cy, cx + 6, cy + 1, color);
                g.fill(cx, cy - 5, cx + 1, cy + 6, color);
                g.fill(cx - 6, cy - 1, cx + 7, cy + 2, glow);
                g.fill(cx - 1, cy - 6, cx + 2, cy + 7, glow);
            }
            case "dot" -> {
                g.fill(cx - 1, cy - 1, cx + 2, cy + 2, color);
                g.fill(cx - 2, cy - 2, cx + 3, cy + 3, glow);
            }
        }
    }
}
