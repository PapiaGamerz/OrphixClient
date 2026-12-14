package com.orphix.client.screen;

import com.mojang.realmsclient.RealmsMainScreen;
import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * Premium ORPHIX pause screen inspired by Reference 06.
 * Left sidebar with navigation, right panel with mod quick-toggles.
 */
public class OrphixPauseScreen extends Screen {

    private int sideX, sideY, sideW, sideH;
    private int modX, modY, modW, modH;
    private boolean showModPanel;

    public OrphixPauseScreen() {
        super(Component.literal("ORPHIX"));
    }

    @Override
    protected void init() {
        // Sidebar panel (left-center)
        sideW = Math.min(280, width / 3);
        sideH = Math.min(380, height - 40);
        sideX = width / 2 - sideW - (width > 700 ? 40 : 0);
        sideY = (height - sideH) / 2;

        int bw = sideW - 32;
        int bh = 24;
        int gap = 4;
        int left = sideX + 16;
        int y = sideY + 80;

        // Back to Game — primary
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "▶  BACK TO GAME",
            () -> minecraft.setScreen(null)).primary(true));
        y += bh + gap + 4;

        // Navigation buttons with icons
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "⚙  ORPHIX MODS", this::openMods)
            .hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "⚙  ORPHIX SETTINGS",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "👔  WARDROBE",
            () -> {}).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "★  COSMETICS",
            () -> {}).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "✨  SHADERS",
            () -> {}).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "🌐  MULTIPLAYER",
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this))).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Options",
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        y += bh + gap + 8;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "❌  DISCONNECT",
            () -> {
                boolean singleplayer = minecraft.isLocalServer();
                boolean realms = !singleplayer && minecraft.getCurrentServer() != null
                    && minecraft.getCurrentServer().isRealm();
                minecraft.level.disconnect(Component.translatable("multiplayer.disconnect.quitting"));
                if (singleplayer) {
                    minecraft.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(
                        Component.translatable("menu.savingLevel")), false);
                } else if (realms) {
                    minecraft.disconnect(new RealmsMainScreen(new OrphixMenuScreen()), false);
                } else {
                    minecraft.disconnect(new JoinMultiplayerScreen(new OrphixMenuScreen()), false);
                }
            }));

        // Mod quick-toggle panel (right side)
        showModPanel = width > 600;
        if (showModPanel) {
            modW = Math.min(320, width / 3);
            modH = Math.min(300, height - 60);
            modX = sideX + sideW + 20;
            modY = sideY + 20;
        }

        // Player skin preview
        if (width > 500) {
            int pw = 60, ph = 100;
            int skinX = sideX - pw - 20;
            int skinY = sideY + sideH / 2 - ph / 2;
            if (skinX > 10) {
                PlayerSkinWidget skin = new PlayerSkinWidget(pw, ph, minecraft.getEntityModels(),
                    minecraft.getSkinManager().createLookup(minecraft.getGameProfile(), false));
                skin.setPosition(skinX, skinY);
                addRenderableWidget(skin);
            }
        }
    }

    private void openMods() {
        if (FabricLoader.getInstance().isModLoaded("modmenu")) {
            try {
                Class<?> c = Class.forName("com.terraformersmc.modmenu.gui.ModsScreen");
                minecraft.setScreen((Screen) c.getConstructor(Screen.class).newInstance(this));
                return;
            } catch (ReflectiveOperationException ignored) {}
        }
        minecraft.setScreen(new OrphixModsScreen(this));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0x90000010, 0xC0000018);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        // Sidebar panel background
        panel(g, sideX, sideY, sideW, sideH, 0xF00A0A18, 0xFF1E1E3A);
        // Purple accent line at top
        g.fill(sideX + 1, sideY + 1, sideX + sideW - 1, sideY + 3, ACCENT);

        // Logo + branding
        int logoX = sideX + 16;
        int logoY = sideY + 12;
        OrphixUi.logo(g, logoX, logoY, 28, 1f);
        OrphixUi.pixelText(g, "ORPHIX", logoX + 36, logoY + 4, 2, 0xFFFFFFFF);
        OrphixUi.pixelText(g, "CLIENT", logoX + 36, logoY + 22, 1, ACCENT);

        // Player name and status
        String name = minecraft.getUser().getName();
        boolean online = minecraft.getUser().getAccessToken().length() > 2;
        int nameW = font.width(name);
        int dotColor = online ? 0xFF22C55E : 0xFF7C7C9A;
        g.fill(sideX + sideW - 20 - nameW - 10, sideY + 18,
            sideX + sideW - 20 - nameW - 5, sideY + 23, dotColor);
        g.drawString(font, name, sideX + sideW - 20 - nameW, sideY + 16, TEXT, false);
        String accountType = online ? "Microsoft" : "Offline";
        int typeW = font.width(accountType);
        g.drawString(font, accountType, sideX + sideW - 20 - typeW, sideY + 28, MUTED, false);

        // Footer info
        int infoY = sideY + sideH - 22;
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        int fps = minecraft.getFps();
        String version = "Orphix Client v" + OrphixClient.version();
        g.drawString(font, version, sideX + 16, infoY - 10, MUTED, false);
        String info = fps + " FPS  ·  " + usedMb + " MB  ·  MC " + OrphixClient.minecraftVersion();
        g.drawString(font, info, sideX + 16, infoY, MUTED, false);
        g.drawString(font, "Made with ❤ for Gamers", sideX + sideW - font.width("Made with ❤ for Gamers") - 10, infoY, 0xFF4A4A5A, false);

        // Mod quick-toggle panel
        if (showModPanel) renderModPanel(g, mouseX, mouseY);
    }

    private void renderModPanel(GuiGraphics g, int mouseX, int mouseY) {
        panel(g, modX, modY, modW, modH, 0xF00A0A18, 0xFF1E1E3A);

        // Header
        OrphixUi.pixelText(g, "ORPHIX MOD MENU", modX + 16, modY + 10, 1, 0xFFFFFFFF);
        g.fill(modX + 1, modY + 24, modX + modW - 1, modY + 25, 0xFF1E1E3A);

        // Category tabs
        String[] cats = {"ALL", "HUD", "PVP", "VISUAL", "UTILITY"};
        int tabX = modX + 12;
        for (String cat : cats) {
            int tw = font.width(cat) + 12;
            boolean active = cat.equals("ALL");
            int tabBg = active ? ACCENT : 0xFF1A1A28;
            g.fill(tabX, modY + 30, tabX + tw, modY + 44, tabBg);
            g.drawString(font, cat, tabX + 6, modY + 34, active ? 0xFFFFFFFF : MUTED, false);
            tabX += tw + 4;
        }

        // Mod cards
        OrphixConfig c = OrphixConfig.get();
        String[][] mods = {
            {"Armor Status", "Show armor durability and protection", c.armorHud ? "ON" : "OFF"},
            {"FPS Counter", "Display FPS in corner", c.hudFps ? "ON" : "OFF"},
            {"Coordinates", "Show your position", c.hudCoords ? "ON" : "OFF"},
            {"Custom Crosshair", "Use your own crosshair", !"default".equals(c.crosshairStyle) ? "ON" : "OFF"},
            {"Voice Chat", "Talk with other ORPHIX players", c.voiceEnabled ? "ON" : "OFF"},
            {"Emotes", "Express yourself in game", c.emotesEnabled ? "ON" : "OFF"},
        };

        int cardW = (modW - 36) / 2;
        int cardH = 40;
        for (int i = 0; i < mods.length && modY + 54 + (i / 2) * (cardH + 4) + cardH < modY + modH - 4; i++) {
            int col = i % 2, row = i / 2;
            int cx = modX + 12 + col * (cardW + 12);
            int cy = modY + 54 + row * (cardH + 4);
            boolean on = "ON".equals(mods[i][2]);

            panel(g, cx, cy, cardW, cardH, 0xFF101020, 0xFF1E1E3A);
            g.drawString(font, mods[i][0], cx + 8, cy + 6, 0xFFFFFFFF, false);
            g.drawString(font, mods[i][1], cx + 8, cy + 18, MUTED, false);

            // Toggle indicator
            int toggleX = cx + cardW - 28;
            int toggleY = cy + 8;
            g.fill(toggleX, toggleY, toggleX + 20, toggleY + 10, on ? 0xFF22C55E : 0xFF444444);
            g.fill(on ? toggleX + 12 : toggleX + 2, toggleY + 2, on ? toggleX + 18 : toggleX + 8, toggleY + 8, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() { return true; }
}
