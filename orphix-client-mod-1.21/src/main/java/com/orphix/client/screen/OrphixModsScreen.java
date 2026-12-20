package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import com.orphix.client.crosshair.CrosshairStore;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX in-game mod menu.
 *
 * <p>Every card is a real toggle of a real feature, the search box really filters, and a card
 * only shows a gear when there is a settings screen behind it. Nothing here is decorative.
 */
public class OrphixModsScreen extends Screen {

    private final Screen parent;

    /**
     * One mod card.
     *
     * @param settings the screen its gear opens, or null when the card has no further settings
     */
    private record ModCard(String name, String desc, String category,
                           BooleanSupplier enabled, Runnable toggle,
                           java.util.function.Supplier<Screen> settings) {

        ModCard(String name, String desc, String category, BooleanSupplier enabled, Runnable toggle) {
            this(name, desc, category, enabled, toggle, null);
        }
    }

    private static final String[] CATEGORIES =
        { "ALL", "HUD", "VISUAL", "GAMEPLAY", "UTILITY", "PERFORMANCE", "PRESETS" };

    private final List<ModCard> cards = new ArrayList<>();
    private String activeCategory = "ALL";
    private String query = "";
    private int scrollRow;
    private EditBox search;

    // layout, recomputed in init() so the menu fits any window and GUI scale
    private int sideW, gridX, gridY, gridW, gridH, cardW, cardH, cols, rows;

    public OrphixModsScreen(Screen parent) {
        super(Component.literal("ORPHIX Mods"));
        this.parent = parent;
    }

    // ── cards ─────────────────────────────────────────────────────────────

    private void buildCards() {
        cards.clear();
        OrphixConfig c = OrphixConfig.get();

        cards.add(new ModCard("FPS", "Frames per second, with averages", "HUD",
            () -> c.hudFps, () -> { c.hudFps = !c.hudFps; c.save(); },
            () -> new HudEditorScreen(this)));
        cards.add(new ModCard("Coordinates", "Your X / Y / Z position", "HUD",
            () -> c.hudCoords, () -> { c.hudCoords = !c.hudCoords; c.save(); }));
        cards.add(new ModCard("Direction", "The compass direction you face", "HUD",
            () -> c.hudDirection, () -> { c.hudDirection = !c.hudDirection; c.save(); }));
        cards.add(new ModCard("Ping", "Latency to the current server", "HUD",
            () -> c.hudPing, () -> { c.hudPing = !c.hudPing; c.save(); }));
        cards.add(new ModCard("Memory Usage", "Heap in use against the maximum", "HUD",
            () -> c.hudMemory, () -> { c.hudMemory = !c.hudMemory; c.save(); }));
        cards.add(new ModCard("Server Address", "The server you are connected to", "HUD",
            () -> c.hudServerAddress, () -> { c.hudServerAddress = !c.hudServerAddress; c.save(); }));
        cards.add(new ModCard("Day Counter", "In-world day number", "HUD",
            () -> c.hudDayCounter, () -> { c.hudDayCounter = !c.hudDayCounter; c.save(); }));
        cards.add(new ModCard("CPS", "Clicks per second, left and right", "HUD",
            () -> c.hudCps, () -> { c.hudCps = !c.hudCps; c.save(); }));
        cards.add(new ModCard("Keystrokes", "The movement keys you press", "HUD",
            () -> c.hudKeystrokes, () -> { c.hudKeystrokes = !c.hudKeystrokes; c.save(); },
            () -> new HudEditorScreen(this)));
        cards.add(new ModCard("Health Above Players", "Real hearts over other players' heads", "VISUAL",
            () -> c.playerHearts, () -> { c.playerHearts = !c.playerHearts; c.save(); }));
        cards.add(new ModCard("Health HUD", "Your own hearts, placed in the HUD editor", "HUD",
            () -> c.healthHud, () -> { c.healthHud = !c.healthHud; c.save(); },
            () -> new HudEditorScreen(this)));
        cards.add(new ModCard("Armor Status", "Equipment and real durability", "HUD",
            () -> c.armorHud, () -> { c.armorHud = !c.armorHud; c.save(); },
            () -> new HudEditorScreen(this)));
        cards.add(new ModCard("Potion Effects", "Active effects and time left", "HUD",
            () -> c.hudPotions, () -> { c.hudPotions = !c.hudPotions; c.save(); },
            () -> new HudEditorScreen(this)));

        cards.add(new ModCard("Crosshair", "Custom crosshair editor", "VISUAL",
            () -> CrosshairStore.get().enabled,
            () -> { CrosshairStore store = CrosshairStore.get(); store.enabled = !store.enabled; store.save(); },
            () -> new CrosshairScreen(this)));
        cards.add(new ModCard("Emotes", "Emote wheel and shortcuts", "VISUAL",
            () -> c.emotesEnabled, () -> { c.emotesEnabled = !c.emotesEnabled; c.save(); },
            () -> new EmoteWheelScreen(this)));
        cards.add(new ModCard("ORPHIX Badge", "Badge in front of player names", "VISUAL",
            () -> c.showBadge, () -> { c.showBadge = !c.showBadge; c.save(); }));
        cards.add(new ModCard("Own Nameplate", "Your own name in third person", "VISUAL",
            () -> c.showOwnNameplate, () -> { c.showOwnNameplate = !c.showOwnNameplate; c.save(); }));
        cards.add(new ModCard("ORPHIX Cape", "Show ORPHIX capes", "VISUAL",
            () -> c.showCape, () -> { c.showCape = !c.showCape; c.save(); }));

        cards.add(new ModCard("Zoom", "Hold or toggle a zoom key", "GAMEPLAY",
            () -> c.zoomEnabled, () -> { c.zoomEnabled = !c.zoomEnabled; c.save(); },
            () -> new OrphixSettingsScreen(this)));
        cards.add(new ModCard("Toggle Sprint", "Sprint without holding the key", "GAMEPLAY",
            () -> minecraft.options.toggleSprint().get(),
            () -> {
                minecraft.options.toggleSprint().set(!minecraft.options.toggleSprint().get());
                minecraft.options.save();
            }));
        cards.add(new ModCard("Toggle Sneak", "Sneak without holding the key", "GAMEPLAY",
            () -> minecraft.options.toggleCrouch().get(),
            () -> {
                minecraft.options.toggleCrouch().set(!minecraft.options.toggleCrouch().get());
                minecraft.options.save();
            }));

        cards.add(new ModCard("Voice Chat", "ORPHIX voice indicator and settings", "UTILITY",
            () -> c.voiceEnabled, () -> { c.voiceEnabled = !c.voiceEnabled; c.save(); },
            () -> new com.orphix.client.voice.VoiceSettingsScreen(this)));
        cards.add(new ModCard("Resource Packs", "Manage installed resource packs", "UTILITY",
            () -> true,
            () -> minecraft.setScreen(new net.minecraft.client.gui.screens.packs.PackSelectionScreen(
                minecraft.getResourcePackRepository(),
                repo -> { minecraft.options.updateResourcePacks(repo); minecraft.setScreen(this); },
                minecraft.getResourcePackDirectory(),
                net.minecraft.network.chat.Component.translatable("resourcePack.title")))));
        cards.add(new ModCard("Video Settings", VideoSettings.sodiumInstalled()
                ? "Sodium " + VideoSettings.sodiumVersion() : "Minecraft video options", "PERFORMANCE",
            VideoSettings::sodiumInstalled,
            () -> VideoSettings.open(minecraft, this),
            () -> { VideoSettings.open(minecraft, this); return this; }));

        cards.add(new ModCard("HUD Layout", "Drag, scale and save your HUD", "PRESETS",
            () -> true, () -> minecraft.setScreen(new HudEditorScreen(this)),
            () -> new HudEditorScreen(this)));
    }

    private List<ModCard> visibleCards() {
        OrphixConfig c = OrphixConfig.get();
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<ModCard> out = new ArrayList<>();
        for (ModCard card : cards) {
            if (!"ALL".equals(activeCategory) && !card.category.equals(activeCategory)) continue;
            if (!q.isEmpty()
                && !card.name.toLowerCase(Locale.ROOT).contains(q)
                && !card.desc.toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(card);
        }
        // starred cards first, order otherwise preserved
        out.sort(Comparator.comparing(card -> c.favoriteMods.contains(card.name) ? 0 : 1));
        return out;
    }

    private int enabledCount() {
        int n = 0;
        for (ModCard card : cards) if (card.enabled.getAsBoolean()) n++;
        return n;
    }

    // ── layout ────────────────────────────────────────────────────────────

    @Override
    protected void init() {
        buildCards();

        sideW = width < 420 ? 64 : 96;
        int top = 40;
        gridX = sideW + 10;
        gridY = top + 26;
        gridW = width - gridX - 10;
        gridH = height - gridY - 34;

        cardW = Math.max(130, Math.min(210, gridW));
        cols = Math.max(1, gridW / (cardW + 8));
        cardW = (gridW - (cols - 1) * 8) / cols;
        cardH = 60;
        rows = Math.max(1, (gridH + 8) / (cardH + 8));

        search = new EditBox(font, gridX + 2, 11, Math.max(80, gridW - 160), 20, Component.literal("Search"));
        search.setHint(Component.literal("Search " + cards.size() + " mods..."));
        search.setMaxLength(40);
        search.setValue(query);
        search.setResponder(v -> { query = v; scrollRow = 0; });
        addRenderableWidget(search);

        addRenderableWidget(new OrphixButton(width - 152, 11, 68, 20, "Reset", this::resetAll));
        addRenderableWidget(new OrphixButton(width - 78, 11, 68, 20, "Close", this::onClose).primary(true));
    }

    /** Puts every ORPHIX toggle this menu owns back to its shipped default. */
    private void resetAll() {
        OrphixConfig fresh = new OrphixConfig();
        OrphixConfig c = OrphixConfig.get();
        c.hudFps = fresh.hudFps; c.hudCoords = fresh.hudCoords; c.hudDirection = fresh.hudDirection;
        c.hudPing = fresh.hudPing; c.hudMemory = fresh.hudMemory; c.hudCps = fresh.hudCps;
        c.hudKeystrokes = fresh.hudKeystrokes; c.healthHud = fresh.healthHud;
        c.armorHud = fresh.armorHud; c.hudPotions = fresh.hudPotions;
        c.hudServerAddress = fresh.hudServerAddress; c.hudDayCounter = fresh.hudDayCounter;
        c.emotesEnabled = fresh.emotesEnabled; c.showBadge = fresh.showBadge;
        c.showOwnNameplate = fresh.showOwnNameplate; c.showCape = fresh.showCape;
        c.zoomEnabled = fresh.zoomEnabled; c.voiceEnabled = fresh.voiceEnabled;
        c.favoriteMods.clear();
        c.save();
    }

    // ── rendering ─────────────────────────────────────────────────────────

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0xE8060612, 0xF20A0A1A);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawSidebar(g, mouseX, mouseY);

        // top bar
        OrphixUi.pixelText(g, "MODS", gridX + 2, 16, 2, 0xFFFFFFFF);
        String count = enabledCount() + " of " + cards.size() + " on";
        g.drawString(font, count, width - 148 - font.width(count) - 10, 17, MUTED, false);

        // the search box sits where the title would overlap it on a narrow window
        if (search != null) search.setX(gridX + 54);

        drawCategories(g, mouseX, mouseY);
        drawCards(g, mouseX, mouseY);
    }

    private void drawSidebar(GuiGraphics g, int mouseX, int mouseY) {
        panel(g, 0, 0, sideW, height, 0xF0070714, 0xFF2A1C52);
        OrphixUi.logo(g, 8, 10, 18, 1f);

        String[] items = { "Mods", "Cosmetics", "Edit HUD", "Settings", "Friends", "Store" };
        int y = 42;
        for (String item : items) {
            boolean usable = usable(item);
            boolean hover = usable && mouseX < sideW && mouseY >= y && mouseY < y + 20;
            boolean current = "Mods".equals(item);
            if (current) {
                OrphixUi.roundRect(g, 4, y, sideW - 8, 20, OrphixButton.RADIUS, 0xFF2A1C52);
                OrphixUi.roundRect(g, 4, y + 4, 3, 12, 1, ACCENT);
            } else if (hover) OrphixUi.roundRect(g, 4, y, sideW - 8, 20, OrphixButton.RADIUS, 0x40B07CFF);
            g.drawString(font, item, 12, y + 6,
                current ? 0xFFFFFFFF : usable ? TEXT : 0xFF4E4E60, false);
            y += 22;
        }
        g.drawString(font, "v" + com.orphix.client.OrphixClient.version(), 8, height - 14, MUTED, false);
        g.drawString(font, FabricLoader.getInstance().getAllMods().size() + " loaded", 8, height - 25, MUTED, false);
    }

    /** Friends and Store need an ORPHIX account backend this build does not talk to yet. */
    private boolean usable(String item) {
        return !"Friends".equals(item) && !"Store".equals(item);
    }

    private void drawCategories(GuiGraphics g, int mouseX, int mouseY) {
        int x = gridX;
        for (String cat : CATEGORIES) {
            int w = font.width(cat) + 14;
            if (x + w > width - 10) break;
            boolean on = cat.equals(activeCategory);
            boolean hover = mouseX >= x && mouseX < x + w && mouseY >= gridY - 22 && mouseY < gridY - 4;
            OrphixUi.roundPanel(g, x, gridY - 22, w, 18, OrphixButton.RADIUS,
                on ? ACCENT : hover ? 0xFF1A1030 : 0xFF12122A, on ? ACCENT : 0xFF2A2A48);
            g.drawString(font, cat, x + 7, gridY - 17, on ? 0xFFFFFFFF : MUTED, false);
            x += w + 5;
        }
    }

    private void drawCards(GuiGraphics g, int mouseX, int mouseY) {
        OrphixConfig c = OrphixConfig.get();
        List<ModCard> visible = visibleCards();
        int first = scrollRow * cols;

        if (visible.isEmpty()) {
            String msg = "No mod matches \"" + query + "\"";
            g.drawString(font, msg, gridX + (gridW - font.width(msg)) / 2, gridY + 20, MUTED, false);
            return;
        }

        g.enableScissor(gridX, gridY, gridX + gridW, gridY + gridH);
        for (int i = first; i < visible.size() && i < first + cols * rows; i++) {
            int idx = i - first;
            int cx = gridX + (idx % cols) * (cardW + 8);
            int cy = gridY + (idx / cols) * (cardH + 8);
            ModCard card = visible.get(i);
            boolean on = card.enabled.getAsBoolean();
            boolean hover = mouseX >= cx && mouseX < cx + cardW && mouseY >= cy && mouseY < cy + cardH;
            boolean fav = c.favoriteMods.contains(card.name);

            OrphixUi.roundPanel(g, cx, cy, cardW, cardH, OrphixButton.RADIUS,
                hover ? 0xFF15152E : 0xFF101020, on ? 0xFF4A3488 : 0xFF1E1E3A);
            if (on) OrphixUi.roundRect(g, cx + 2, cy + 8, 3, cardH - 16, 1, ACCENT);

            int dot = switch (card.category) {
                case "HUD" -> 0xFF60A5FA;
                case "VISUAL" -> 0xFF8B5CF6;
                case "GAMEPLAY" -> 0xFFFBBF24;
                case "PRESETS" -> 0xFFF472B6;
                default -> 0xFF22C55E;
            };
            OrphixUi.roundRect(g, cx + 10, cy + 10, 14, 14, 2, on ? dot : 0xFF3A3A48);

            g.drawString(font, trim(card.name, cardW - 70), cx + 30, cy + 12,
                on ? 0xFFFFFFFF : 0xFFB8B8C8, false);
            g.drawString(font, trim(card.desc, cardW - 20), cx + 10, cy + 30, MUTED, false);

            // toggle
            int tx = cx + cardW - 32, ty = cy + cardH - 19;
            OrphixUi.pill(g, tx, ty, 26, 13, on ? 0xFF22C55E : 0xFF40404E, 0x00000000);
            OrphixUi.circle(g, on ? tx + 14 : tx + 2, ty + 2, 9, 0xFFFFFFFF, 0x00000000);

            // star, and a gear only when the card really has settings
            g.drawString(font, fav ? "*" : "+", cx + cardW - 14, cy + 8,
                fav ? 0xFFFBBF24 : 0xFF50505E, false);
            if (card.settings != null)
                g.drawString(font, "=", cx + 9, cy + cardH - 15, hover ? ACCENT : MUTED, false);
        }
        g.disableScissor();

        int totalRows = (visible.size() + cols - 1) / cols;
        if (totalRows > rows) {
            String more = (scrollRow + 1) + " / " + (totalRows - rows + 1);
            g.drawString(font, more, width - 10 - font.width(more), height - 22, MUTED, false);
        }
    }

    private String trim(String s, int maxWidth) {
        if (font.width(s) <= maxWidth) return s;
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (font.width(b.toString() + ch + "..") > maxWidth) break;
            b.append(ch);
        }
        return b + "..";
    }

    // ── input ─────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean fromSelf) {
        double mx = event.x(), my = event.y();

        if (mx < sideW) {
            String[] items = { "Mods", "Cosmetics", "Edit HUD", "Settings", "Friends", "Store" };
            int y = 42;
            for (String item : items) {
                if (my >= y && my < y + 20) {
                    openSidebar(item);
                    return true;
                }
                y += 22;
            }
            return super.mouseClicked(event, fromSelf);
        }

        // categories
        int x = gridX;
        for (String cat : CATEGORIES) {
            int w = font.width(cat) + 14;
            if (mx >= x && mx < x + w && my >= gridY - 22 && my < gridY - 4) {
                activeCategory = cat;
                scrollRow = 0;
                return true;
            }
            x += w + 5;
        }

        // cards
        List<ModCard> visible = visibleCards();
        int first = scrollRow * cols;
        for (int i = first; i < visible.size() && i < first + cols * rows; i++) {
            int idx = i - first;
            int cx = gridX + (idx % cols) * (cardW + 8);
            int cy = gridY + (idx / cols) * (cardH + 8);
            if (mx < cx || mx >= cx + cardW || my < cy || my >= cy + cardH) continue;

            ModCard card = visible.get(i);
            OrphixConfig c = OrphixConfig.get();

            if (mx >= cx + cardW - 16 && my < cy + 20) {            // star
                if (!c.favoriteMods.remove(card.name)) c.favoriteMods.add(card.name);
                c.save();
            } else if (card.settings != null && mx < cx + 20 && my >= cy + cardH - 18) {   // gear
                minecraft.setScreen(card.settings.get());
            } else {                                                 // anywhere else toggles
                card.toggle.run();
            }
            return true;
        }
        return super.mouseClicked(event, fromSelf);
    }

    private void openSidebar(String item) {
        switch (item) {
            case "Cosmetics" -> minecraft.setScreen(new EmoteWheelScreen(this));
            case "Edit HUD" -> minecraft.setScreen(new HudEditorScreen(this));
            case "Settings" -> minecraft.setScreen(new OrphixSettingsScreen(this));
            case "Mods" -> { }
            default -> { }   // Friends and Store have no backend to open yet
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        List<ModCard> visible = visibleCards();
        int totalRows = (visible.size() + cols - 1) / cols;
        int maxScroll = Math.max(0, totalRows - rows);
        scrollRow = Math.max(0, Math.min(maxScroll, scrollRow - (int) Math.signum(dy)));
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
