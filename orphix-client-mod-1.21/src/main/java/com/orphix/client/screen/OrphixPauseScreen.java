package com.orphix.client.screen;

import com.mojang.realmsclient.RealmsMainScreen;
import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.StatsScreen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * Custom ORPHIX pause screen that replaces the vanilla Game Menu entirely.
 * Keeps all vanilla destinations accessible while giving the ORPHIX look.
 */
public class OrphixPauseScreen extends Screen {

    private long openTime;
    private int panelX, panelY, panelW, panelH;

    public OrphixPauseScreen() {
        super(Component.literal("ORPHIX"));
    }

    @Override
    protected void init() {
        openTime = System.currentTimeMillis();

        panelW = Math.min(360, width - 40);
        panelH = Math.min(320, height - 40);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;

        int bw = panelW - 32;
        int bh = 20;
        int gap = 4;
        int left = panelX + 16;
        int y = panelY + 52;

        // Main buttons
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Back to Game",
            () -> minecraft.setScreen(null)).primary(true));
        y += bh + gap;

        // Two columns
        int halfW = (bw - 6) / 2;
        addRenderableWidget(new OrphixButton(left, y, halfW, bh, "Advancements",
            () -> minecraft.setScreen(new AdvancementsScreen(minecraft.player.connection.getAdvancements(), this))));
        addRenderableWidget(new OrphixButton(left + halfW + 6, y, halfW, bh, "Statistics",
            () -> minecraft.setScreen(new StatsScreen(this, minecraft.player.getStats()))));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, halfW, bh, "ORPHIX Settings",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this)))
            .hint(OrphixClient.settingsKeyName()));
        addRenderableWidget(new OrphixButton(left + halfW + 6, y, halfW, bh, "Mods",
            this::openMods).hint(String.valueOf(FabricLoader.getInstance().getAllMods().size())));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, halfW, bh, "Options",
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        addRenderableWidget(new OrphixButton(left + halfW + 6, y, halfW, bh, "Open to LAN",
            () -> minecraft.setScreen(new net.minecraft.client.gui.screens.ShareToLanScreen(this))));
        y += bh + gap + 8;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Save and Quit to Title",
            () -> {
                boolean singleplayer = minecraft.isLocalServer();
                boolean realms = !singleplayer && minecraft.getCurrentServer() != null
                    && minecraft.getCurrentServer().isRealm();
                minecraft.level.disconnect();
                if (singleplayer) {
                    minecraft.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.translatable("menu.savingLevel")));
                } else if (realms) {
                    minecraft.disconnect();
                    minecraft.setScreen(new RealmsMainScreen(new OrphixMenuScreen()));
                } else {
                    minecraft.disconnect();
                    minecraft.setScreen(new JoinMultiplayerScreen(new OrphixMenuScreen()));
                }
            }));

        // Player skin preview on the right if screen is wide enough
        if (width > 500) {
            int pw = 60, ph = 100;
            int skinX = panelX + panelW + 16;
            int skinY = panelY + panelH / 2 - ph / 2;
            if (skinX + pw + 20 < width) {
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
        // Dim the game world behind the menu
        g.fillGradient(0, 0, width, height, 0x90000000, 0xC0000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        // Panel background
        panel(g, panelX, panelY, panelW, panelH, 0xF0101014, 0xFF2A2A30);
        // Orange accent line at top of panel
        g.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + 3, ORANGE);

        // Logo + branding
        int logoX = panelX + 16;
        int logoY = panelY + 10;
        OrphixUi.logo(g, logoX, logoY, 24, 1f);
        OrphixUi.pixelText(g, "ORPHIX", logoX + 30, logoY + 2, 2, 0xFFFFFFFF);
        OrphixUi.pixelText(g, "CLIENT", logoX + 30, logoY + 18, 1, ORANGE);

        // Session info at bottom of panel
        int infoY = panelY + panelH - 24;
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        int fps = minecraft.getFps();
        String info = fps + " FPS  ·  " + usedMb + " MB  ·  MC " + OrphixClient.minecraftVersion();
        g.drawString(font, info, panelX + 16, infoY, MUTED, false);

        // Player name in top right of panel
        String name = minecraft.getUser().getName();
        int nameW = font.width(name);
        boolean online = minecraft.getUser().getAccessToken().length() > 2;
        int dotColor = online ? 0xFF22C55E : 0xFF8B8B9A;
        g.fill(panelX + panelW - 20 - nameW - 10, panelY + 16, panelX + panelW - 20 - nameW - 5, panelY + 21, dotColor);
        g.drawString(font, name, panelX + panelW - 20 - nameW, panelY + 14, TEXT, false);
        String accountType = online ? "Microsoft" : "Offline";
        int typeW = font.width(accountType);
        g.drawString(font, accountType, panelX + panelW - 20 - typeW, panelY + 26, MUTED, false);
    }

    @Override
    public boolean isPauseScreen() { return true; }
}
