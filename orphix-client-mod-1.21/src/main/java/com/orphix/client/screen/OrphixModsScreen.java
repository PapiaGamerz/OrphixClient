package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.input.MouseButtonEvent;

import static com.orphix.client.screen.OrphixUi.*;

/** Feather-inspired mod menu with category tabs, cards, toggles, and search. */
public class OrphixModsScreen extends Screen {

    private final Screen parent;
    private String activeCategory = "ALL";
    private int scroll;
    private final List<ModCard> cards = new ArrayList<>();

    private record ModCard(String name, String desc, String category,
                           Supplier<Boolean> enabled, Runnable toggle) {}

    public OrphixModsScreen(Screen parent) {
        super(Component.literal("ORPHIX MOD MENU"));
        this.parent = parent;
        buildCards();
    }

    private void buildCards() {
        OrphixConfig c = OrphixConfig.get();
        cards.add(new ModCard("Armor Status", "Show armor durability and protection", "HUD",
            () -> c.armorHud, () -> { c.armorHud = !c.armorHud; c.save(); }));
        cards.add(new ModCard("Health HUD", "Display health info with style", "HUD",
            () -> c.healthHud, () -> { c.healthHud = !c.healthHud; c.save(); }));
        cards.add(new ModCard("Potion Effects", "Show active effects", "HUD",
            () -> c.hudPotions, () -> { c.hudPotions = !c.hudPotions; c.save(); }));
        cards.add(new ModCard("FPS Counter", "Display FPS & Ping", "HUD",
            () -> c.hudFps, () -> { c.hudFps = !c.hudFps; c.save(); }));
        cards.add(new ModCard("CPS Counter", "Show clicks per second", "HUD",
            () -> c.hudCps, () -> { c.hudCps = !c.hudCps; c.save(); }));
        cards.add(new ModCard("Coordinates", "Show your position", "HUD",
            () -> c.hudCoords, () -> { c.hudCoords = !c.hudCoords; c.save(); }));
        cards.add(new ModCard("Keystrokes", "Show pressed keys", "HUD",
            () -> c.hudKeystrokes, () -> { c.hudKeystrokes = !c.hudKeystrokes; c.save(); }));
        cards.add(new ModCard("Custom Crosshair", "Use your own crosshair", "VISUAL",
            () -> !"default".equals(c.crosshairStyle), () -> {
                String[] styles = {"default", "circle", "plus", "dot"};
                int i = java.util.Arrays.asList(styles).indexOf(c.crosshairStyle);
                c.crosshairStyle = styles[(i + 1) % styles.length]; c.save();
            }));
        cards.add(new ModCard("Direction", "Show compass direction", "HUD",
            () -> c.hudDirection, () -> { c.hudDirection = !c.hudDirection; c.save(); }));
        cards.add(new ModCard("Zoom", "Press key to zoom in", "PVP",
            () -> true, () -> {}));
        cards.add(new ModCard("Toggle Sprint", "Sprint without holding key", "PVP",
            () -> true, () -> {}));
        cards.add(new ModCard("Voice Chat", "Talk with other ORPHIX players", "UTILITY",
            () -> c.voiceEnabled, () -> { c.voiceEnabled = !c.voiceEnabled; c.save(); }));
        cards.add(new ModCard("Emotes", "Express yourself in game", "VISUAL",
            () -> c.emotesEnabled, () -> { c.emotesEnabled = !c.emotesEnabled; c.save(); }));
        cards.add(new ModCard("ORPHIX Badge", "Show badge before names", "VISUAL",
            () -> c.showBadge, () -> { c.showBadge = !c.showBadge; c.save(); }));
        cards.add(new ModCard("Own Nameplate", "Show your name in F5", "VISUAL",
            () -> c.showOwnNameplate, () -> { c.showOwnNameplate = !c.showOwnNameplate; c.save(); }));
        cards.add(new ModCard("ORPHIX Cape", "Show ORPHIX capes", "VISUAL",
            () -> c.showCape, () -> { c.showCape = !c.showCape; c.save(); }));
        cards.add(new ModCard("Memory Info", "Show RAM usage in HUD", "UTILITY",
            () -> c.hudMemory, () -> { c.hudMemory = !c.hudMemory; c.save(); }));
        cards.add(new ModCard("Ping Display", "Show latency in HUD", "HUD",
            () -> c.hudPing, () -> { c.hudPing = !c.hudPing; c.save(); }));
    }

    @Override
    protected void init() {
        addRenderableWidget(new OrphixButton(width / 2 - 60, height - 30, 120, 20, "Done", this::onClose));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        scroll = Math.max(0, scroll - (int) Math.signum(v));
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean fromSelf) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == 0) {
            // Category tabs
            String[] cats = {"ALL", "HUD", "PVP", "VISUAL", "UTILITY"};
            int tabX = width / 2 - 160;
            for (String cat : cats) {
                int tw = font.width(cat) + 16;
                if (mouseX >= tabX && mouseX < tabX + tw && mouseY >= 34 && mouseY < 50) {
                    activeCategory = cat;
                    scroll = 0;
                    return true;
                }
                tabX += tw + 6;
            }

            // Card toggle clicks
            List<ModCard> visible = getVisibleCards();
            int cols = Math.max(1, (width - 60) / 180);
            int cardW = (width - 40 - (cols - 1) * 10) / cols;
            int cardH = 48;
            for (int i = scroll * cols; i < visible.size(); i++) {
                int col = (i - scroll * cols) % cols, row = (i - scroll * cols) / cols;
                int cx = 20 + col * (cardW + 10);
                int cy = 60 + row * (cardH + 6);
                if (cy + cardH > height - 40) break;
                // Toggle button area (right side of card)
                int toggleX = cx + cardW - 32;
                if (mouseX >= toggleX && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH) {
                    visible.get(i).toggle.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, fromSelf);
    }

    private List<ModCard> getVisibleCards() {
        if ("ALL".equals(activeCategory)) return cards;
        return cards.stream().filter(c -> c.category.equals(activeCategory)).toList();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF00A0A1A);

        // Header
        OrphixUi.pixelText(g, "ORPHIX MOD MENU", 20, 10, 2, 0xFFFFFFFF);

        // Close button
        int closeX = width - 24;
        g.drawString(font, "X", closeX, 12, MUTED, false);

        // Category tabs
        String[] cats = {"ALL", "HUD", "PVP", "VISUAL", "UTILITY"};
        int tabX = width / 2 - 160;
        for (String cat : cats) {
            int tw = font.width(cat) + 16;
            boolean active = cat.equals(activeCategory);
            int tabBg = active ? ACCENT : 0xFF12122A;
            int tabBorder = active ? ACCENT : 0xFF1E1E3A;
            panel(g, tabX, 34, tw, 16, tabBg, tabBorder);
            g.drawString(font, cat, tabX + 8, 38, active ? 0xFFFFFFFF : MUTED, false);
            tabX += tw + 6;
        }

        // Search hint
        g.drawString(font, "Search mods...", width - font.width("Search mods...") - 20, 38, 0xFF4A4A5A, false);

        // Cards
        List<ModCard> visible = getVisibleCards();
        int cols = Math.max(1, (width - 60) / 180);
        int cardW = (width - 40 - (cols - 1) * 10) / cols;
        int cardH = 48;

        for (int i = scroll * cols; i < visible.size(); i++) {
            int col = (i - scroll * cols) % cols, row = (i - scroll * cols) / cols;
            int cx = 20 + col * (cardW + 10);
            int cy = 60 + row * (cardH + 6);
            if (cy + cardH > height - 40) break;

            ModCard card = visible.get(i);
            boolean on = card.enabled.get();
            boolean hover = mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH;

            panel(g, cx, cy, cardW, cardH, hover ? 0xFF14142A : 0xFF101020, 0xFF1E1E3A);

            // Icon placeholder (category-based color dot)
            int dotColor = switch (card.category) {
                case "HUD" -> 0xFFEF4444;
                case "PVP" -> 0xFFFBBF24;
                case "VISUAL" -> 0xFF8B5CF6;
                default -> 0xFF22C55E;
            };
            g.fill(cx + 10, cy + 10, cx + 22, cy + 22, dotColor);

            // Name and description
            g.drawString(font, card.name, cx + 28, cy + 8, 0xFFFFFFFF, false);
            String desc = card.desc;
            if (font.width(desc) > cardW - 70) desc = desc.substring(0, Math.max(1, (cardW - 80) / 6)) + "..";
            g.drawString(font, desc, cx + 28, cy + 20, MUTED, false);

            // Toggle switch
            int toggleX = cx + cardW - 30;
            int toggleY = cy + cardH / 2 - 5;
            g.fill(toggleX, toggleY, toggleX + 22, toggleY + 12, on ? 0xFF22C55E : 0xFF444450);
            g.fill(on ? toggleX + 13 : toggleX + 2, toggleY + 2,
                on ? toggleX + 20 : toggleX + 9, toggleY + 10, 0xFFFFFFFF);

            // Settings gear
            g.drawString(font, "⚙", cx + cardW - 44, cy + cardH / 2 - 4, MUTED, false);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
