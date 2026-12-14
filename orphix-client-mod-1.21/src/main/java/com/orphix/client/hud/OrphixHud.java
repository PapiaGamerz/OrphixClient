package com.orphix.client.hud;

import com.orphix.client.OrphixConfig;
import com.orphix.client.module.Emotes;
import com.orphix.client.module.Zoom;
import com.orphix.client.voice.VoiceHud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/** ORPHIX HUD: info panel, armor, health, CPS, ping, potions, keystrokes, emotes, crosshair. */
public class OrphixHud implements HudElement {

    private static final ConcurrentLinkedDeque<Long> leftClicks = new ConcurrentLinkedDeque<>();
    private static final ConcurrentLinkedDeque<Long> rightClicks = new ConcurrentLinkedDeque<>();

    public static void onLeftClick() { leftClicks.add(System.currentTimeMillis()); }
    public static void onRightClick() { rightClicks.add(System.currentTimeMillis()); }

    private static int cps(ConcurrentLinkedDeque<Long> q) {
        long now = System.currentTimeMillis();
        while (!q.isEmpty() && now - q.peekFirst() > 1000) q.pollFirst();
        return q.size();
    }

    @Override
    public void render(GuiGraphics g, net.minecraft.client.DeltaTracker tick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        OrphixConfig c = OrphixConfig.get();

        if (c.hudEnabled) renderInfoPanel(g, mc, c);
        if (c.armorHud) renderArmorHud(g, mc);
        if (c.healthHud && mc.screen == null) renderHealthHud(g, mc);
        if (c.hudPotions && mc.screen == null) renderPotionHud(g, mc);
        if (c.hudKeystrokes && mc.screen == null) renderKeystrokes(g, mc);
        renderEmotePopup(g, mc);
        if (!"default".equals(c.crosshairStyle) && mc.screen == null && !mc.options.hideGui)
            renderCrosshair(g, mc, c.crosshairStyle);
        if (c.voiceEnabled && mc.screen == null)
            VoiceHud.render(g, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    private void renderInfoPanel(GuiGraphics g, Minecraft mc, OrphixConfig c) {
        List<String> lines = new ArrayList<>();
        if (c.hudWatermark) lines.add(" " + mc.getUser().getName());
        if (c.hudFps) lines.add("FPS " + mc.getFps());
        if (c.hudPing) {
            var info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(mc.player.getUUID()) : null;
            if (info != null) lines.add("PING " + info.getLatency() + " ms");
        }
        if (c.hudCps) lines.add("CPS " + cps(leftClicks) + " | " + cps(rightClicks));
        if (c.hudCoords) lines.add(String.format("XYZ %d / %d / %d", mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
        if (c.hudDirection) {
            String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
            int idx = (int) ((mc.player.getYRot() % 360 + 360 + 22.5) / 45) % 8;
            lines.add("DIR " + dirs[idx]);
        }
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
        g.fill(x, y, x + boxW, y + boxH, 0x90080818);
        g.fill(x, y, x + 2, y + boxH, 0xFF8B5CF6);
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i);
            int color = s.startsWith("ZOOM") || s.startsWith("PING") ? 0xFF8B5CF6
                : s.startsWith("") ? 0xFFFFFFFF : 0xFFEAEAF4;
            g.drawString(font, s, x + 6, y + 3 + i * lineH, color, true);
        }
        g.pose().popMatrix();
    }

    private void renderArmorHud(GuiGraphics g, Minecraft mc) {
        var font = mc.font;
        int sw = g.guiWidth(), sh = g.guiHeight();

        EquipmentSlot[] slots = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };
        boolean hasArmor = false;
        for (EquipmentSlot s : slots) if (!mc.player.getItemBySlot(s).isEmpty()) { hasArmor = true; break; }
        ItemStack offhand = mc.player.getOffhandItem();
        if (!hasArmor && offhand.isEmpty()) return;

        int panelW = 22, panelH = slots.length * 20 + (offhand.isEmpty() ? 4 : 24);
        int px = sw - panelW - 6, py = sh / 2 - panelH / 2;

        g.fill(px - 2, py - 2, px + panelW + 2, py + panelH + 2, 0x70080818);
        g.fill(px + panelW, py - 2, px + panelW + 2, py + panelH + 2, 0xAF8B5CF6);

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

    private void renderHealthHud(GuiGraphics g, Minecraft mc) {
        var font = mc.font;
        int sw = g.guiWidth();
        float health = mc.player.getHealth();
        float maxHealth = mc.player.getMaxHealth();
        float absorption = mc.player.getAbsorptionAmount();

        int bx = sw / 2 + 95, by = g.guiHeight() - 50;
        int bw = 60, bh = 16;
        g.fill(bx, by, bx + bw, by + bh, 0x80080818);
        g.fill(bx, by, bx + 1, by + bh, 0xFF8B5CF6);

        String hp = String.format("%.0f/%.0f", health, maxHealth);
        g.drawString(font, hp, bx + 4, by + 4, health > maxHealth * 0.3f ? 0xFF22C55E : 0xFFEF4444, true);
        if (absorption > 0) {
            g.drawString(font, String.format("+%.0f", absorption), bx + 4 + font.width(hp) + 4, by + 4, 0xFFFBBF24, true);
        }
    }

    private void renderPotionHud(GuiGraphics g, Minecraft mc) {
        Collection<MobEffectInstance> effects = mc.player.getActiveEffects();
        if (effects.isEmpty()) return;

        var font = mc.font;
        int sw = g.guiWidth();
        int x = sw - 6, y = 30;

        for (MobEffectInstance effect : effects) {
            String name = effect.getEffect().value().getDescriptionId();
            String shortName = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : name;
            shortName = shortName.substring(0, 1).toUpperCase() + shortName.substring(1);
            if (shortName.length() > 12) shortName = shortName.substring(0, 10) + "..";

            int amp = effect.getAmplifier();
            String level = amp > 0 ? " " + toRoman(amp + 1) : "";
            String dur = MobEffectUtil.formatDuration(effect, 1f, mc.level.tickRateManager().tickrate()).getString();

            String text = shortName + level + " " + dur;
            int tw = font.width(text);
            int lx = x - tw - 8;

            g.fill(lx, y, x, y + 12, 0x80080818);
            int color = effect.getEffect().value().getColor();
            if (color == 0) color = 0xFF8B5CF6;
            else color = 0xFF000000 | color;
            g.drawString(font, text, lx + 4, y + 2, color, true);
            y += 14;
        }
    }

    private static String toRoman(int n) {
        return switch (n) {
            case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    private void renderKeystrokes(GuiGraphics g, Minecraft mc) {
        int sw = g.guiWidth(), sh = g.guiHeight();
        int bx = sw / 2 - 80, by = sh - 70;
        int ks = 18, gap = 2;

        boolean w = mc.options.keyUp.isDown(), a = mc.options.keyLeft.isDown(),
            s = mc.options.keyDown.isDown(), d = mc.options.keyRight.isDown(),
            space = mc.options.keyJump.isDown(), shift = mc.options.keySprint.isDown(),
            lmb = mc.options.keyAttack.isDown(), rmb = mc.options.keyUse.isDown();

        drawKey(g, mc, bx + ks + gap, by, ks, "W", w);
        drawKey(g, mc, bx, by + ks + gap, ks, "A", a);
        drawKey(g, mc, bx + ks + gap, by + ks + gap, ks, "S", s);
        drawKey(g, mc, bx + (ks + gap) * 2, by + ks + gap, ks, "D", d);

        int mbW = (ks * 3 + gap * 2 - gap) / 2;
        drawKey(g, mc, bx, by + (ks + gap) * 2, mbW, "LMB", lmb);
        drawKey(g, mc, bx + mbW + gap, by + (ks + gap) * 2, mbW, "RMB", rmb);
    }

    private void drawKey(GuiGraphics g, Minecraft mc, int x, int y, int size, String label, boolean pressed) {
        int bg = pressed ? 0xC08B5CF6 : 0x80080818;
        int border = pressed ? 0xFF8B5CF6 : 0xFF1E1E3A;
        g.fill(x, y, x + size, y + size, border);
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, bg);
        int tw = mc.font.width(label);
        g.drawString(mc.font, label, x + (size - tw) / 2, y + (size - 8) / 2, 0xFFFFFFFF, true);
    }

    private void renderEmotePopup(GuiGraphics g, Minecraft mc) {
        String emote = Emotes.activeEmote();
        if (emote == null) return;

        var font = mc.font;
        float alpha = Emotes.activeAlpha();
        int a = Math.round(alpha * 255);
        int textColor = (a << 24) | 0xFFFFFF;
        int bgColor = (Math.round(alpha * 0x90) << 24) | 0x080818;

        int tw = font.width(emote);
        int cx = g.guiWidth() / 2;
        int y = g.guiHeight() / 2 - 50;

        g.fill(cx - tw / 2 - 10, y - 4, cx + tw / 2 + 10, y + 14, bgColor);
        g.fill(cx - tw / 2 - 10, y - 4, cx - tw / 2 - 8, y + 14, (a << 24) | 0x8B5CF6);
        g.drawString(font, emote, cx - tw / 2, y, textColor, true);
    }

    private void renderCrosshair(GuiGraphics g, Minecraft mc, String style) {
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
        int color = 0xDDFFFFFF;
        int glow = 0x408B5CF6;

        switch (style) {
            case "circle" -> {
                for (int angle = 0; angle < 360; angle += 6) {
                    double rad = Math.toRadians(angle);
                    int x = cx + (int) Math.round(5 * Math.cos(rad));
                    int y = cy + (int) Math.round(5 * Math.sin(rad));
                    g.fill(x, y, x + 1, y + 1, color);
                }
                g.fill(cx, cy, cx + 1, cy + 1, 0xFF8B5CF6);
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
