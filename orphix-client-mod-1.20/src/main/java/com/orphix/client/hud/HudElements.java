package com.orphix.client.hud;

import com.orphix.client.OrphixConfig;
import com.orphix.client.module.Zoom;
import com.orphix.client.voice.VoiceHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * The movable ORPHIX HUD elements.
 *
 * <p>Every element can both measure itself and draw itself at a given position, which is what
 * lets the same code render during gameplay and inside the HUD editor's drag handles — the
 * editor never draws a mock-up, it draws the real element. The one exception is an element
 * that is switched off or has nothing real to show right now (no armor equipped, no potion
 * effects, voice not connected): the editor draws a labelled placeholder for it instead, so
 * it stays visible, selectable and draggable without inventing data.
 */
public final class HudElements {

    public static final String INFO = "info", ARMOR = "armor", HEALTH = "health",
        POTIONS = "potions", KEYSTROKES = "keystrokes", VOICE = "voice";

    private static final int BG = 0x90080818, ACCENT = 0xFF8B5CF6, TEXT = 0xFFEAEAF4;

    private HudElements() {}

    /** One positionable HUD element. */
    public abstract static class Element {
        public final String id, label, category;
        protected Element(String id, String label, String category) {
            this.id = id; this.label = label; this.category = category;
        }
        /** Whether the player has this element switched on. */
        public abstract boolean enabled(OrphixConfig c);
        /** Switches this element on or off in the config (the editor's ON/OFF toggle). */
        public abstract void setEnabled(OrphixConfig c, boolean on);
        /** Whether it has anything real to show right now (armor with none equipped: nothing). */
        public boolean visible(Minecraft mc) { return true; }
        /** Size in unscaled GUI pixels; {0,0} when there is nothing to draw. */
        public abstract int[] measure(Minecraft mc);
        public abstract void draw(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot);

        /** Why the editor is showing a placeholder, when the element is on but empty. */
        protected String emptyNote() { return "nothing to show"; }

        /**
         * Placeholder size for the editor when the element is off or has nothing to show.
         * Never smaller than the real element, so positioning the placeholder positions
         * the real thing, and always big enough for its two label lines.
         */
        public int[] editorSize(Minecraft mc) {
            int[] m = measure(mc);
            int w = Math.max(m[0], Math.max(mc.font.width(label), mc.font.width(emptyNote())) + 16);
            return new int[] { Math.max(w, 64), Math.max(m[1], 26) };
        }

        /**
         * The editor's stand-in for an element that is off or empty: a labelled box at the
         * element's real size. Deliberately no sample numbers — a placeholder that looks
         * like live data would be fake data.
         */
        public void drawPlaceholder(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            int[] m = editorSize(mc);
            boolean on = enabled(OrphixConfig.get());
            float a = slot.opacity;
            g.fill(x, y, x + m[0], y + m[1], fade(0x70111118, a));
            // dashed-feeling edge: solid corners, so it reads as "not really here"
            int edge = fade(on ? 0xFF8B8B9A : 0xFFEF4444, a);
            g.fill(x, y, x + m[0], y + 1, edge);
            g.fill(x, y + m[1] - 1, x + m[0], y + m[1], edge);
            g.fill(x, y, x + 1, y + m[1], edge);
            g.fill(x + m[0] - 1, y, x + m[0], y + m[1], edge);
            g.drawString(mc.font, label, x + 6, y + 4, fade(TEXT, a), true);
            g.drawString(mc.font, on ? emptyNote() : "OFF", x + 6, y + 15,
                fade(on ? 0xFF8B8B9A : 0xFFEF4444, a), true);
        }
    }

    // ── click tracking for CPS ────────────────────────────────────────────

    private static final ConcurrentLinkedDeque<Long> leftClicks = new ConcurrentLinkedDeque<>();
    private static final ConcurrentLinkedDeque<Long> rightClicks = new ConcurrentLinkedDeque<>();

    public static void onLeftClick() { leftClicks.add(System.currentTimeMillis()); }
    public static void onRightClick() { rightClicks.add(System.currentTimeMillis()); }

    private static int cps(ConcurrentLinkedDeque<Long> q) {
        long now = System.currentTimeMillis();
        while (!q.isEmpty() && now - q.peekFirst() > 1000) q.pollFirst();
        return q.size();
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private static int fade(int argb, float a) {
        int al = Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, a)));
        return (al << 24) | (argb & 0xFFFFFF);
    }

    private static void box(GuiGraphics g, HudLayout.Slot slot, int x, int y, int w, int h) {
        if (!slot.background) return;
        g.fill(x, y, x + w, y + h, fade(BG, slot.opacity));
        g.fill(x, y, x + 2, y + h, fade(ACCENT, slot.opacity));
    }

    // ── INFO PANEL ────────────────────────────────────────────────────────

    private static List<String> infoLines(Minecraft mc, OrphixConfig c) {
        List<String> lines = new ArrayList<>();
        if (mc.player == null) return lines;

        // Watermark: the real session username, never a hardcoded name.
        if (c.hudWatermark && mc.getUser() != null && !mc.getUser().getName().isBlank())
            lines.add("\ue0f0 " + mc.getUser().getName());
        if (c.hudFps) lines.add("FPS " + mc.getFps());
        if (c.hudPing) {
            var info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(mc.player.getUUID()) : null;
            if (info != null) lines.add("PING " + info.getLatency() + " ms");
        }
        if (c.hudCps) lines.add("CPS " + cps(leftClicks) + " | " + cps(rightClicks));
        if (c.hudCoords) lines.add(String.format("XYZ %d / %d / %d",
            mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
        if (c.hudDirection) {
            String[] dirs = { "S", "SW", "W", "NW", "N", "NE", "E", "SE" };
            int idx = (int) ((mc.player.getYRot() % 360 + 360 + 22.5) / 45) % 8;
            lines.add("DIR " + dirs[idx]);
        }
        if (c.hudMemory) {
            Runtime rt = Runtime.getRuntime();
            lines.add(String.format("MEM %d / %d MB",
                (rt.totalMemory() - rt.freeMemory()) >> 20, rt.maxMemory() >> 20));
        }
        if (c.hudZoom && Zoom.active()) lines.add(String.format("ZOOM %.1fx", Zoom.displayLevel()));
        return lines;
    }

    public static final Element INFO_PANEL = new Element(INFO, "Info Panel", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.hudEnabled; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.hudEnabled = on; }
        @Override public boolean visible(Minecraft mc) { return !infoLines(mc, OrphixConfig.get()).isEmpty(); }
        @Override protected String emptyNote() { return "no read-outs on"; }

        @Override public int[] measure(Minecraft mc) {
            List<String> lines = infoLines(mc, OrphixConfig.get());
            if (lines.isEmpty()) return new int[] { 0, 0 };
            int w = 0;
            for (String s : lines) w = Math.max(w, mc.font.width(s));
            return new int[] { w + 12, lines.size() * 12 + 4 };
        }

        @Override public void draw(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            List<String> lines = infoLines(mc, OrphixConfig.get());
            int[] m = measure(mc);
            if (m[0] <= 0) return;
            box(g, slot, x, y, m[0], m[1]);
            Font font = mc.font;
            for (int i = 0; i < lines.size(); i++) {
                String s = lines.get(i);
                int color = s.startsWith("ZOOM") || s.startsWith("PING") ? ACCENT
                    : s.startsWith("\ue0f0") ? 0xFFFFFFFF : TEXT;
                g.drawString(font, s, x + 7, y + 3 + i * 12, fade(color | 0xFF000000, slot.opacity), true);
            }
        }
    };

    // ── ARMOR ─────────────────────────────────────────────────────────────

    private static final EquipmentSlot[] ARMOR_SLOTS =
        { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };

    private static boolean wearingAnything(Minecraft mc) {
        if (mc.player == null) return false;
        for (EquipmentSlot s : ARMOR_SLOTS) if (!mc.player.getItemBySlot(s).isEmpty()) return true;
        return !mc.player.getOffhandItem().isEmpty();
    }

    public static final Element ARMOR_HUD = new Element(ARMOR, "Armor Status", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.armorHud; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.armorHud = on; }
        @Override public boolean visible(Minecraft mc) { return wearingAnything(mc); }
        @Override protected String emptyNote() { return "not equipped"; }

        @Override public int[] measure(Minecraft mc) {
            OrphixConfig c = OrphixConfig.get();
            int w = c.armorDurabilityText ? 48 : 24;
            int rows = ARMOR_SLOTS.length + (mc.player != null && !mc.player.getOffhandItem().isEmpty() ? 1 : 0);
            return new int[] { w, rows * 20 + 4 };
        }

        @Override public void draw(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            if (mc.player == null) return;
            OrphixConfig c = OrphixConfig.get();
            int[] m = measure(mc);
            box(g, slot, x, y, m[0], m[1]);

            int iy = y + 2;
            List<ItemStack> stacks = new ArrayList<>();
            for (EquipmentSlot s : ARMOR_SLOTS) stacks.add(mc.player.getItemBySlot(s));
            if (!mc.player.getOffhandItem().isEmpty()) stacks.add(mc.player.getOffhandItem());

            for (ItemStack stack : stacks) {
                if (!stack.isEmpty()) {
                    g.renderItem(stack, x + 4, iy);
                    if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
                        int max = stack.getMaxDamage();
                        float pct = 1f - stack.getDamageValue() / (float) max;
                        int barColor = pct > 0.6f ? 0xFF22C55E : pct > 0.3f ? 0xFFFBBF24 : 0xFFEF4444;
                        g.fill(x + 4, iy + 17, x + 20, iy + 19, fade(0xFF2A2A33, slot.opacity));
                        g.fill(x + 4, iy + 17, x + 4 + Math.round(16 * pct), iy + 19, fade(barColor, slot.opacity));
                        if (c.armorDurabilityText) {
                            String pctText = Math.round(pct * 100) + "%";
                            g.drawString(mc.font, pctText, x + 24, iy + 5,
                                fade(barColor, slot.opacity), true);
                        }
                    } else if (c.armorDurabilityText && stack.getCount() > 1) {
                        g.drawString(mc.font, "x" + stack.getCount(), x + 24, iy + 5,
                            fade(TEXT, slot.opacity), true);
                    }
                }
                iy += 20;
            }
        }
    };

    // ── HEALTH ────────────────────────────────────────────────────────────

    /** Heart colours for the player's current state. */
    private static int[] heartColors(Minecraft mc) {
        if (mc.player == null) return new int[] { Hearts.RED, Hearts.RED_DARK };
        if (mc.player.hasEffect(MobEffects.WITHER)) return new int[] { Hearts.WITHER, Hearts.WITHER_DARK };
        if (mc.player.hasEffect(MobEffects.POISON)) return new int[] { Hearts.POISON, Hearts.POISON_DARK };
        return new int[] { Hearts.RED, Hearts.RED_DARK };
    }

    /** Hearts per row, so a high max-health player wraps instead of running off the screen. */
    private static final int PER_ROW = 10;

    private static int[] heartGrid(Minecraft mc) {
        if (mc.player == null) return new int[] { 0, 0, 0 };
        // Driven by the real attributes, never a hardcoded 20.
        int health = Hearts.count(Math.min(mc.player.getHealth(), mc.player.getMaxHealth()));
        int capacity = Hearts.count(mc.player.getMaxHealth());
        int absorb = Hearts.count(mc.player.getAbsorptionAmount());
        return new int[] { health, capacity, absorb };
    }

    public static final Element HEALTH_HUD = new Element(HEALTH, "Health", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.healthHud; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.healthHud = on; }

        @Override public boolean visible(Minecraft mc) {
            return mc.player != null && mc.player.getMaxHealth() > 0;
        }
        @Override protected String emptyNote() { return "no player"; }

        @Override public int[] measure(Minecraft mc) {
            OrphixConfig c = OrphixConfig.get();
            if ("NUMBER".equals(c.healthMode)) {
                String s = healthText(mc);
                // Reserve room for a full-health readout so the box does not resize
                // (and jump, on right-anchored slots) as the digits change.
                int w = Math.max(mc.font.width(s), mc.font.width("20 / 20")) + 12;
                return new int[] { w, 14 };
            }
            int[] grid = heartGrid(mc);
            // Reserve at least one full row of ten hearts: absorption hearts coming
            // and going must not resize the box and shift the whole element.
            int total = Math.max(PER_ROW, grid[1] + grid[2]);
            if (mc.player == null) return new int[] { 0, 0 };
            int cols = Math.min(PER_ROW, total);
            int rows = (total + PER_ROW - 1) / PER_ROW;
            int w = cols * Hearts.SPACING + (Hearts.W - Hearts.SPACING) + 8;
            int h = rows * (Hearts.H + 2) + 2 + (c.healthShowNumber ? 10 : 0);
            return new int[] { w, h };
        }

        @Override public void draw(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            if (mc.player == null) return;
            OrphixConfig c = OrphixConfig.get();
            int[] m = measure(mc);
            if (m[0] <= 0) return;

            if ("NUMBER".equals(c.healthMode)) {
                box(g, slot, x, y, m[0], m[1]);
                String s = healthText(mc);
                float pct = mc.player.getHealth() / Math.max(1f, mc.player.getMaxHealth());
                int color = pct > 0.5f ? 0xFF22C55E : pct > 0.25f ? 0xFFFBBF24 : 0xFFEF4444;
                g.drawString(mc.font, s, x + 6, y + 3, fade(color, slot.opacity), true);
                return;
            }

            box(g, slot, x, y, m[0], m[1]);
            int[] grid = heartGrid(mc);
            int capacity = grid[1], absorb = grid[2];
            float health = Math.min(mc.player.getHealth(), mc.player.getMaxHealth());
            float absorption = mc.player.getAbsorptionAmount();
            int[] col = heartColors(mc);

            int drawn = 0;
            // health hearts, then absorption hearts, wrapping every PER_ROW
            for (int i = 0; i < capacity; i++, drawn++) {
                int hx = x + 4 + (drawn % PER_ROW) * Hearts.SPACING;
                int hy = y + 2 + (drawn / PER_ROW) * (Hearts.H + 2);
                Hearts.draw(g, hx, hy, Hearts.fillFor(i, health), col[0], col[1], slot.opacity);
            }
            for (int i = 0; i < absorb; i++, drawn++) {
                int hx = x + 4 + (drawn % PER_ROW) * Hearts.SPACING;
                int hy = y + 2 + (drawn / PER_ROW) * (Hearts.H + 2);
                Hearts.draw(g, hx, hy, Hearts.fillFor(i, absorption), Hearts.GOLD, Hearts.GOLD_DARK, slot.opacity);
            }

            if (c.healthShowNumber) {
                int rows = Math.max(1, (capacity + absorb + PER_ROW - 1) / PER_ROW);
                g.drawString(mc.font, healthText(mc), x + 4, y + 2 + rows * (Hearts.H + 2),
                    fade(TEXT, slot.opacity), true);
            }
        }
    };

    private static String healthText(Minecraft mc) {
        if (mc.player == null) return "0 / 0";
        String s = fmt(mc.player.getHealth()) + " / " + fmt(mc.player.getMaxHealth());
        float ab = mc.player.getAbsorptionAmount();
        if (ab > 0) s += "  +" + fmt(ab);
        return s;
    }

    private static String fmt(float v) {
        return Math.abs(v - Math.round(v)) < 0.05f ? String.valueOf(Math.round(v)) : String.format("%.1f", v);
    }

    // ── POTIONS ───────────────────────────────────────────────────────────

    public static final Element POTION_HUD = new Element(POTIONS, "Potion Effects", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.hudPotions; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.hudPotions = on; }
        @Override public boolean visible(Minecraft mc) {
            return mc.player != null && !mc.player.getActiveEffects().isEmpty();
        }
        @Override protected String emptyNote() { return "no active effects"; }

        @Override public int[] measure(Minecraft mc) {
            if (mc.player == null) return new int[] { 0, 0 };
            Collection<MobEffectInstance> effects = mc.player.getActiveEffects();
            if (effects.isEmpty()) return new int[] { 0, 0 };
            int w = 0;
            for (MobEffectInstance e : effects) w = Math.max(w, mc.font.width(effectText(e)));
            return new int[] { w + 10, effects.size() * 14 + 2 };
        }

        @Override public void draw(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            if (mc.player == null) return;
            Collection<MobEffectInstance> effects = mc.player.getActiveEffects();
            if (effects.isEmpty()) return;
            int[] m = measure(mc);
            box(g, slot, x, y, m[0], m[1]);
            int ey = y + 2;
            for (MobEffectInstance effect : effects) {
                int color = effect.getEffect().getColor();
                color = color == 0 ? ACCENT : 0xFF000000 | color;
                g.drawString(mc.font, effectText(effect), x + 6, ey, fade(color, slot.opacity), true);
                ey += 14;
            }
        }
    };

    private static String effectText(MobEffectInstance effect) {
        // The real localised effect name, e.g. "Speed", not the raw description id.
        String name = Component.translatable(effect.getEffect().getDescriptionId()).getString();
        if (name.length() > 14) name = name.substring(0, 12) + "..";
        int amp = effect.getAmplifier();
        String level = amp > 0 ? " " + toRoman(amp + 1) : "";
        String dur = MobEffectUtil.formatDuration(effect, 1f).getString();
        return name + level + " " + dur;
    }

    private static String toRoman(int n) {
        return switch (n) {
            case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    // ── KEYSTROKES ────────────────────────────────────────────────────────

    private static final int KEY = 18, KEY_GAP = 2;

    public static final Element KEYSTROKE_HUD = new Element(KEYSTROKES, "Keystrokes", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.hudKeystrokes; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.hudKeystrokes = on; }

        /** Rows: WASD (two), mouse, then whichever of space / sneak / sprint are switched on. */
        private int rows(OrphixConfig c) {
            int n = 3;
            if (c.hudKeysSpace) n++;
            if (c.hudKeysModifiers) n++;
            return n;
        }

        @Override public int[] measure(Minecraft mc) {
            int w = KEY * 3 + KEY_GAP * 2;
            int r = rows(OrphixConfig.get());
            return new int[] { w, KEY * r + KEY_GAP * (r - 1) };
        }

        @Override public void draw(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            var o = mc.options;
            OrphixConfig c = OrphixConfig.get();
            int full = KEY * 3 + KEY_GAP * 2;
            int step = KEY + KEY_GAP;
            int row = 0;

            key(g, mc, x + step, y, KEY, "W", o.keyUp.isDown(), slot);
            row++;
            key(g, mc, x, y + step * row, KEY, "A", o.keyLeft.isDown(), slot);
            key(g, mc, x + step, y + step * row, KEY, "S", o.keyDown.isDown(), slot);
            key(g, mc, x + step * 2, y + step * row, KEY, "D", o.keyRight.isDown(), slot);
            row++;

            // The click counts live on the buttons they belong to, so one glance gives both
            // what is held and how fast it is being clicked.
            int mbW = (full - KEY_GAP) / 2;
            String left = c.hudKeysCps ? "LMB " + cps(leftClicks) : "LMB";
            String right = c.hudKeysCps ? "RMB " + cps(rightClicks) : "RMB";
            key(g, mc, x, y + step * row, mbW, left, o.keyAttack.isDown(), slot);
            key(g, mc, x + mbW + KEY_GAP, y + step * row, mbW, right, o.keyUse.isDown(), slot);
            row++;

            if (c.hudKeysSpace) {
                key(g, mc, x, y + step * row, full, "SPACE", o.keyJump.isDown(), slot);
                row++;
            }
            if (c.hudKeysModifiers) {
                int halfW = (full - KEY_GAP) / 2;
                key(g, mc, x, y + step * row, halfW, "SHIFT", o.keyShift.isDown(), slot);
                key(g, mc, x + halfW + KEY_GAP, y + step * row, halfW, "CTRL",
                    o.keySprint.isDown(), slot);
            }
        }
    };

    private static void key(GuiGraphics g, Minecraft mc, int x, int y, int w, String label,
                            boolean pressed, HudLayout.Slot slot) {
        int bg = pressed ? 0xC08B5CF6 : 0x80080818;
        int border = pressed ? ACCENT : 0xFF1E1E3A;
        g.fill(x, y, x + w, y + KEY, fade(border, slot.opacity));
        g.fill(x + 1, y + 1, x + w - 1, y + KEY - 1, fade(bg, slot.opacity));
        // "LMB 12" on a narrow key would otherwise run past its edge into the next one.
        String text = label;
        while (mc.font.width(text) > w - 4 && text.length() > 1)
            text = text.substring(0, text.length() - 1);
        int tw = mc.font.width(text);
        g.drawString(mc.font, text, x + (w - tw) / 2, y + (KEY - 8) / 2,
            fade(0xFFFFFFFF, slot.opacity), true);
    }

    // ── VOICE INDICATOR ───────────────────────────────────────────────────

    public static final Element VOICE_HUD = new Element(VOICE, "Voice Indicator", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.voiceEnabled; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.voiceEnabled = on; }
        @Override public boolean visible(Minecraft mc) { return VoiceHud.active(); }
        @Override protected String emptyNote() { return "not connected"; }
        @Override public int[] measure(Minecraft mc) { return VoiceHud.measure(mc); }
        @Override public void draw(GuiGraphics g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            VoiceHud.drawAt(g, x, y, slot.opacity, slot.background);
        }
    };

    /** Every movable element, in the order the editor lists them. */
    public static final List<Element> ALL = List.of(
        INFO_PANEL, HEALTH_HUD, ARMOR_HUD, POTION_HUD, KEYSTROKE_HUD, VOICE_HUD);

    public static Element byId(String id) {
        for (Element e : ALL) if (e.id.equals(id)) return e;
        return null;
    }
}
