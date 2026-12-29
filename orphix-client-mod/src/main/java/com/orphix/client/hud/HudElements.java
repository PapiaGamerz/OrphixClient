package com.orphix.client.hud;

import com.orphix.client.OrphixConfig;
import com.orphix.client.module.Zoom;
import com.orphix.client.voice.VoiceHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.effect.MobEffectInstance;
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
 * editor never draws a mock-up, it draws the real element. When an element has nothing real
 * to show right now (no armor worn, no potion effects, voice not connected), the editor
 * draws a labelled placeholder instead of inventing data, so the element stays selectable,
 * draggable and resizable even while it is invisible in game.
 */
public final class HudElements {

    public static final String INFO = "info", ARMOR = "armor", HEALTH = "health",
        POTIONS = "potions", KEYSTROKES = "keystrokes", VOICE = "voice";

    private static final int BG = 0x90080818, ACCENT = 0xFF8B5CF6, TEXT = 0xFFEAEAF4, MUTED = 0xFF8B8B9A;

    private HudElements() {}

    /** One positionable HUD element. */
    public abstract static class Element {
        public final String id, label, category;
        protected Element(String id, String label, String category) {
            this.id = id; this.label = label; this.category = category;
        }
        /** Whether the player has this element switched on. */
        public abstract boolean enabled(OrphixConfig c);
        /** Switches the element on or off (the editor's ON/OFF toggles). */
        public abstract void setEnabled(OrphixConfig c, boolean on);
        /** Whether it has anything real to show right now (armor with no armor equipped: no). */
        public boolean visible(Minecraft mc) { return true; }
        /** Size in unscaled GUI pixels; {0, 0} when there is nothing to draw. */
        public abstract int[] measure(Minecraft mc);
        public abstract void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot);
        /** Why the element is empty right now, shown on its editor placeholder. */
        public String placeholderHint(Minecraft mc) { return "Nothing to show right now"; }
        /** Smallest editor box for this element, so placeholders stay grabbable. */
        protected int[] editorMin() { return new int[] { 64, 24 }; }
        /** Box size inside the editor: the exact real size, or the placeholder size when empty. */
        public int[] editorSize(Minecraft mc) {
            int[] m = measure(mc);
            return m[0] > 0 && m[1] > 0 ? m : editorMin();
        }
        /**
         * Editor rendering: the real element when it has real data, otherwise a labelled
         * placeholder. Disabled elements are drawn too (the editor dims them), so turning
         * something off never makes it uneditable.
         */
        public void drawEditor(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            int[] m = measure(mc);
            if (visible(mc) && m[0] > 0 && m[1] > 0) draw(g, mc, x, y, slot);
            else placeholder(g, mc, x, y, slot);
        }
        /** Dashed, labelled stand-in. Carries no numbers: nothing here is game data. */
        protected void placeholder(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            int[] s = editorSize(mc);
            int w = s[0], h = s[1];
            g.fill(x, y, x + w, y + h, fade(0x70111118, slot.opacity));
            dashedOutline(g, x, y, w, h, fade(ACCENT, slot.opacity));
            g.text(mc.font, label, x + 6, y + 4, fade(TEXT, slot.opacity), true);
            if (h >= 24)
                g.text(mc.font, truncate(mc, placeholderHint(mc), w - 12), x + 6, y + 15,
                    fade(MUTED, slot.opacity), true);
        }
    }

    private static void dashedOutline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        for (int i = 0; i < w; i += 8) {
            int seg = Math.min(4, w - i);
            g.fill(x + i, y, x + i + seg, y + 1, color);
            g.fill(x + i, y + h - 1, x + i + seg, y + h, color);
        }
        for (int i = 0; i < h; i += 8) {
            int seg = Math.min(4, h - i);
            g.fill(x, y + i, x + 1, y + i + seg, color);
            g.fill(x + w - 1, y + i, x + w, y + i + seg, color);
        }
    }

    private static String truncate(Minecraft mc, String s, int maxW) {
        if (mc.font.width(s) <= maxW) return s;
        while (s.length() > 1 && mc.font.width(s + "..") > maxW) s = s.substring(0, s.length() - 1);
        return s + "..";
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

    private static void box(GuiGraphicsExtractor g, HudLayout.Slot slot, int x, int y, int w, int h) {
        if (!slot.background) return;
        g.fill(x, y, x + w, y + h, fade(BG, slot.opacity));
        g.fill(x, y, x + 2, y + h, fade(ACCENT, slot.opacity));
    }

    // ── INFO PANEL ────────────────────────────────────────────────────────

    private static List<String> infoLines(Minecraft mc, OrphixConfig c) {
        List<String> lines = new ArrayList<>();
        if (mc.player == null) return lines;

        if (c.hudWatermark) lines.add("\ue0f0 " + mc.getUser().getName());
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
        @Override public boolean visible(Minecraft mc) {
            return !infoLines(mc, OrphixConfig.get()).isEmpty();
        }
        @Override public String placeholderHint(Minecraft mc) {
            return mc.player == null ? "No player in world" : "All read-outs are off";
        }
        @Override protected int[] editorMin() { return new int[] { 110, 40 }; }

        @Override public int[] measure(Minecraft mc) {
            List<String> lines = infoLines(mc, OrphixConfig.get());
            if (lines.isEmpty()) return new int[] { 0, 0 };
            int w = 0;
            for (String s : lines) w = Math.max(w, mc.font.width(s));
            return new int[] { w + 12, lines.size() * 12 + 4 };
        }

        @Override public void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            List<String> lines = infoLines(mc, OrphixConfig.get());
            int[] m = measure(mc);
            if (m[0] <= 0) return;
            box(g, slot, x, y, m[0], m[1]);
            for (int i = 0; i < lines.size(); i++) {
                String s = lines.get(i);
                int color = s.startsWith("ZOOM") || s.startsWith("PING") ? ACCENT
                    : s.startsWith("\ue0f0") ? 0xFFFFFFFF : TEXT;
                g.text(mc.font, s, x + 6, y + 3 + i * 12, fade(color, slot.opacity), true);
            }
        }
    };

    // ── ARMOR ─────────────────────────────────────────────────────────────

    private static final EquipmentSlot[] ARMOR_SLOTS =
        { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };
    private static final String[] ARMOR_LABELS = { "HELM", "CHEST", "LEGS", "BOOTS" };
    private static final int ARMOR_ROW_H = 18, ARMOR_MAX_W = 168;

    private static boolean wearingAnything(Minecraft mc) {
        if (mc.player == null) return false;
        for (EquipmentSlot s : ARMOR_SLOTS) if (!mc.player.getItemBySlot(s).isEmpty()) return true;
        return !mc.player.getOffhandItem().isEmpty();
    }

    /** One armor row: slot label, the real stack (possibly empty) and its durability fraction. */
    private record ArmorRow(String label, ItemStack stack) {
        boolean damageable() { return !stack.isEmpty() && stack.isDamageableItem() && stack.getMaxDamage() > 0; }
        float pct() { return damageable() ? 1f - stack.getDamageValue() / (float) stack.getMaxDamage() : -1f; }
        String name() {
            if (stack.isEmpty()) return "empty";
            String n = stack.getHoverName().getString();
            return stack.getCount() > 1 ? n + " x" + stack.getCount() : n;
        }
    }

    private static List<ArmorRow> armorRows(Minecraft mc) {
        List<ArmorRow> rows = new ArrayList<>();
        if (mc.player == null) return rows;
        for (int i = 0; i < ARMOR_SLOTS.length; i++)
            rows.add(new ArmorRow(ARMOR_LABELS[i], mc.player.getItemBySlot(ARMOR_SLOTS[i])));
        if (!mc.player.getOffhandItem().isEmpty())
            rows.add(new ArmorRow("OFFHAND", mc.player.getOffhandItem()));
        return rows;
    }

    public static final Element ARMOR_HUD = new Element(ARMOR, "Armor Status", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.armorHud; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.armorHud = on; }
        @Override public boolean visible(Minecraft mc) { return wearingAnything(mc); }
        @Override public String placeholderHint(Minecraft mc) {
            return mc.player == null ? "No player in world" : "No armor equipped";
        }
        @Override protected int[] editorMin() { return new int[] { 118, ARMOR_ROW_H * 4 + 4 }; }

        @Override public int[] measure(Minecraft mc) {
            List<ArmorRow> rows = armorRows(mc);
            if (rows.isEmpty()) return new int[] { 0, 0 };
            OrphixConfig c = OrphixConfig.get();
            int w = 104;
            for (ArmorRow r : rows) {
                int rowW = mc.font.width(r.label() + "  " + r.name()) + 12;
                if (c.armorDurabilityText && r.damageable())
                    rowW += mc.font.width(Math.round(r.pct() * 100) + "%") + 8;
                w = Math.max(w, rowW);
            }
            return new int[] { Math.min(w, ARMOR_MAX_W), rows.size() * ARMOR_ROW_H + 4 };
        }

        @Override public void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            List<ArmorRow> rows = armorRows(mc);
            int[] m = measure(mc);
            if (m[0] <= 0) return;
            OrphixConfig c = OrphixConfig.get();
            box(g, slot, x, y, m[0], m[1]);

            int iy = y + 2;
            for (ArmorRow r : rows) {
                boolean empty = r.stack().isEmpty();
                String pctText = c.armorDurabilityText && r.damageable()
                    ? Math.round(r.pct() * 100) + "%" : null;
                int pctW = pctText == null ? 0 : mc.font.width(pctText) + 8;
                String text = truncate(mc, r.label() + "  " + r.name(), m[0] - 12 - pctW);
                g.text(mc.font, text, x + 6, iy + 1, fade(empty ? MUTED : TEXT, slot.opacity), true);
                if (r.damageable()) {
                    float pct = Math.max(0f, Math.min(1f, r.pct()));
                    int barColor = pct > 0.6f ? 0xFF22C55E : pct > 0.3f ? 0xFFFBBF24 : 0xFFEF4444;
                    int barW = m[0] - 12;
                    g.fill(x + 6, iy + 12, x + 6 + barW, iy + 15, fade(0xFF2A2A33, slot.opacity));
                    g.fill(x + 6, iy + 12, x + 6 + Math.round(barW * pct), iy + 15, fade(barColor, slot.opacity));
                    if (pctText != null)
                        g.text(mc.font, pctText, x + m[0] - 6 - mc.font.width(pctText), iy + 1,
                            fade(barColor, slot.opacity), true);
                }
                iy += ARMOR_ROW_H;
            }
        }

        /** Empty slots are real state, so the editor shows the actual rows, not a stand-in. */
        @Override public void drawEditor(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            if (mc.player != null) draw(g, mc, x, y, slot);
            else placeholder(g, mc, x, y, slot);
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

    /** {health hearts, capacity hearts, absorption hearts}, from the real attributes. */
    private static int[] heartGrid(Minecraft mc) {
        if (mc.player == null) return new int[] { 0, 0, 0 };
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
        @Override public String placeholderHint(Minecraft mc) { return "No player in world"; }
        @Override protected int[] editorMin() { return new int[] { 92, 30 }; }

        @Override public int[] measure(Minecraft mc) {
            if (mc.player == null) return new int[] { 0, 0 };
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
            int cols = Math.min(PER_ROW, total);
            int rows = (total + PER_ROW - 1) / PER_ROW;
            int w = cols * Hearts.SPACING + (Hearts.W - Hearts.SPACING) + 8;
            int h = rows * (Hearts.H + 2) + 2 + (c.healthShowNumber ? 10 : 0);
            return new int[] { w, h };
        }

        @Override public void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            if (mc.player == null) return;
            OrphixConfig c = OrphixConfig.get();
            int[] m = measure(mc);
            if (m[0] <= 0) return;

            if ("NUMBER".equals(c.healthMode)) {
                box(g, slot, x, y, m[0], m[1]);
                String s = healthText(mc);
                float pct = mc.player.getHealth() / Math.max(1f, mc.player.getMaxHealth());
                int color = pct > 0.5f ? 0xFF22C55E : pct > 0.25f ? 0xFFFBBF24 : 0xFFEF4444;
                g.text(mc.font, s, x + 6, y + 3, fade(color, slot.opacity), true);
                return;
            }

            box(g, slot, x, y, m[0], m[1]);
            int[] grid = heartGrid(mc);
            int capacity = grid[1], absorb = grid[2];
            float health = Math.min(mc.player.getHealth(), mc.player.getMaxHealth());
            float absorption = mc.player.getAbsorptionAmount();
            int[] col = heartColors(mc);

            int drawn = 0;
            // health hearts (full/half/empty from the real value), then gold absorption
            // hearts (likewise, so half an absorption heart shows as half), wrapping per row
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
                g.text(mc.font, healthText(mc), x + 4, y + 2 + rows * (Hearts.H + 2),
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
        @Override public String placeholderHint(Minecraft mc) {
            return mc.player == null ? "No player in world" : "No active effects";
        }
        @Override protected int[] editorMin() { return new int[] { 118, 30 }; }

        @Override public int[] measure(Minecraft mc) {
            if (mc.player == null) return new int[] { 0, 0 };
            Collection<MobEffectInstance> effects = mc.player.getActiveEffects();
            if (effects.isEmpty()) return new int[] { 0, 0 };
            int w = 0;
            for (MobEffectInstance e : effects) w = Math.max(w, mc.font.width(effectText(e)));
            return new int[] { w + 12, effects.size() * 14 + 4 };
        }

        @Override public void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
            if (mc.player == null) return;
            Collection<MobEffectInstance> effects = mc.player.getActiveEffects();
            if (effects.isEmpty()) return;
            int[] m = measure(mc);
            box(g, slot, x, y, m[0], m[1]);
            int ey = y + 3;
            for (MobEffectInstance effect : effects) {
                int color = effect.getEffect().value().getColor();
                color = color == 0 ? ACCENT : 0xFF000000 | color;
                g.text(mc.font, effectText(effect), x + 6, ey, fade(color, slot.opacity), true);
                ey += 14;
            }
        }
    };

    private static String effectText(MobEffectInstance effect) {
        String id = effect.getEffect().value().getDescriptionId();
        String name = id.contains(".") ? id.substring(id.lastIndexOf('.') + 1) : id;
        StringBuilder pretty = new StringBuilder();
        for (String word : name.split("_")) {
            if (word.isEmpty()) continue;
            if (pretty.length() > 0) pretty.append(' ');
            pretty.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        int amp = effect.getAmplifier();
        String level = amp > 0 ? " " + toRoman(amp + 1) : "";
        return pretty + level + "  " + durationText(effect.getDuration());
    }

    /** Remaining time from the effect's real tick count; negative means it never expires. */
    private static String durationText(int ticks) {
        if (ticks < 0) return "inf";
        int seconds = (ticks + 19) / 20;
        return String.format("%d:%02d", seconds / 60, seconds % 60);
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

        @Override public void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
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

    private static void key(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int w, String label,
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
        g.text(mc.font, text, x + (w - tw) / 2, y + (KEY - 8) / 2,
            fade(0xFFFFFFFF, slot.opacity), true);
    }

    // ── VOICE INDICATOR ───────────────────────────────────────────────────

    public static final Element VOICE_HUD = new Element(VOICE, "Voice Indicator", "HUD") {
        @Override public boolean enabled(OrphixConfig c) { return c.voiceEnabled; }
        @Override public void setEnabled(OrphixConfig c, boolean on) { c.voiceEnabled = on; }
        @Override public boolean visible(Minecraft mc) { return VoiceHud.active(); }
        @Override public String placeholderHint(Minecraft mc) { return "Voice not connected"; }
        @Override protected int[] editorMin() { return new int[] { 110, 30 }; }
        @Override public int[] measure(Minecraft mc) { return VoiceHud.measure(mc); }
        @Override public void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y, HudLayout.Slot slot) {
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
