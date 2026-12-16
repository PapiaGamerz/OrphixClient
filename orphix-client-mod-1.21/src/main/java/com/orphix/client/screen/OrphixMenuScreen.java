package com.orphix.client.screen;

import com.mojang.realmsclient.RealmsMainScreen;
import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/** Responsive ORPHIX title screen with working Minecraft destinations. */
public class OrphixMenuScreen extends Screen {

    private static final String COPYRIGHT = "Copyright Mojang AB. Do not distribute!";
    private int copyrightX, copyrightY, copyrightW;
    private int centerX, centerW, heroY, logoW, logoH, actionY, actionH, actionGap;
    private boolean showSidePanels;

    public OrphixMenuScreen() { super(Component.literal("ORPHIX Client")); }

    @Override
    protected void init() {
        clearWidgets();
        showSidePanels = width >= 900 && height >= 390;
        int sideW = showSidePanels ? Math.min(174, width / 5) : 0;
        centerW = showSidePanels ? Math.min(360, width - sideW * 2 - 70) : Math.min(380, width - 32);
        centerX = (width - centerW) / 2;
        heroY = Math.max(42, height / 2 - 174);
        logoW = Math.min(300, Math.max(190, centerW - 20));
        logoH = logoW / 3;
        actionY = heroY + logoH + 39;
        actionH = height < 350 ? 20 : 25;
        actionGap = height < 350 ? 4 : 6;
        int buttonW = Math.min(360, centerW);

        // Compact top navigation. Every tab opens a real Minecraft/ORPHIX screen.
        int navX = Math.max(166, width / 2 - 154);
        int navY = 14;
        int navH = 25;
        addRenderableWidget(new OrphixButton(navX, navY, 62, navH, "PLAY",
            () -> minecraft.setScreen(new SelectWorldScreen(this))).primary(true));
        navX += 68;
        addRenderableWidget(new OrphixButton(navX, navY, 62, navH, "MODS", this::openMods));
        navX += 68;
        boolean iris = FabricLoader.getInstance().isModLoaded("iris");
        addRenderableWidget(new OrphixButton(navX, navY, 72, navH, "SHADERS", this::openShaders)
            .active(iris).hint(iris ? null : "IRIS"));
        navX += 78;
        addRenderableWidget(new OrphixButton(navX, navY, 80, navH, "SETTINGS",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))));

        addRenderableWidget(new OrphixButton(centerX, actionY, buttonW, actionH, "SINGLEPLAYER",
            () -> minecraft.setScreen(new SelectWorldScreen(this))).primary(true).hint("PLAY"));
        int y = actionY + actionH + actionGap;
        addRenderableWidget(new OrphixButton(centerX, y, buttonW, actionH, "MULTIPLAYER",
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this))).hint("SERVERS"));
        y += actionH + actionGap;
        addRenderableWidget(new OrphixButton(centerX, y, buttonW, actionH, "ORPHIX MODS", this::openMods)
            .hint(FabricLoader.getInstance().getAllMods().size() + " LOADED"));
        y += actionH + actionGap;
        OrphixButton realms = new OrphixButton(centerX, y, buttonW, actionH, "MINECRAFT REALMS",
            () -> minecraft.setScreen(new RealmsMainScreen(this)));
        realms.active(minecraft.allowsRealms()).hint(minecraft.allowsRealms() ? "OPEN" : "UNAVAILABLE");
        addRenderableWidget(realms);

        if (showSidePanels) {
            int panelY = Math.max(64, height / 2 - 128);
            int panelH = Math.min(264, height - panelY - 34);
            int leftX = 18;
            int skinW = 76, skinH = Math.min(144, panelH - 78);
            PlayerSkinWidget skin = new PlayerSkinWidget(skinW, skinH, minecraft.getEntityModels(),
                minecraft.getSkinManager().createLookup(minecraft.getGameProfile(), false));
            skin.setPosition(leftX + (sideW - skinW) / 2, panelY + 56);
            addRenderableWidget(skin);
            int wardrobeY = panelY + panelH - 34;
            addRenderableWidget(new OrphixButton(leftX + 12, wardrobeY, sideW - 24, 25, "WARDROBE",
                () -> minecraft.setScreen(new SkinCustomizationScreen(this, minecraft.options))).hint("SKIN"));
        }
    }

    private void openMods() {
        if (FabricLoader.getInstance().isModLoaded("modmenu")) {
            try {
                Class<?> c = Class.forName("com.terraformersmc.modmenu.gui.ModsScreen");
                minecraft.setScreen((Screen) c.getConstructor(Screen.class).newInstance(this));
                return;
            } catch (ReflectiveOperationException ignored) { }
        }
        minecraft.setScreen(new OrphixModsScreen(this));
    }

    private void openShaders() {
        if (!FabricLoader.getInstance().isModLoaded("iris")) return;
        try {
            Class<?> apiType = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object api = apiType.getMethod("getInstance").invoke(null);
            Object screen = apiType.getMethod("openMainIrisScreenObj", Object.class).invoke(api, this);
            if (screen instanceof Screen irisScreen) {
                minecraft.setScreen(irisScreen);
                return;
            }
        } catch (ReflectiveOperationException e) {
            OrphixClient.LOG.warn("Iris was detected but its shader screen could not be opened", e);
        }
        minecraft.setScreen(new OptionsScreen(this, minecraft.options));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderPanorama(g, partialTick);
        g.fillGradient(0, 0, width, height, 0x65070818, 0xC70A0818);
        // Purple side washes echo the Orphix launcher while keeping Minecraft panorama visible.
        int glow = (int) (0x20 + 0x12 * (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 900.0)));
        g.fillGradient(0, 0, width / 3, height, (glow << 24) | 0x6826B5, 0x00000000);
        g.fillGradient(width * 2 / 3, 0, width, height, 0x00000000, (glow << 24) | 0x301070);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // glass header
        panel(g, 12, 10, width - 24, 34, 0xB20B0A1B, 0x506F55C7);
        brandLogo(g, 22, 13, 136, 28);

        // hero logo and tagline
        int centerLogoX = centerX + (centerW - logoW) / 2;
        brandLogo(g, centerLogoX, heroY, logoW, logoH);
        g.fill(centerX + centerW / 4, heroY + logoH + 12, centerX + centerW * 3 / 4,
            heroY + logoH + 13, 0x809A65F5);
        g.drawCenteredString(font, "DREAM  •  BUILD  •  PLAY", centerX + centerW / 2,
            heroY + logoH + 19, 0xFFE9DFFF);

        // player preview card
        if (showSidePanels) {
            int sideW = Math.min(174, width / 5);
            int panelY = Math.max(64, height / 2 - 128);
            int panelH = Math.min(264, height - panelY - 34);
            int x = 18;
            panel(g, x, panelY, sideW, panelH, 0xB90A091A, 0xB05D43A8);
            panel(g, x + 10, panelY + 10, sideW - 20, 25, 0xB5161228, 0x6058418E);
            g.drawString(font, "YOUR CHARACTER", x + 18, panelY + 18, TEXT, false);
            g.drawCenteredString(font, minecraft.getUser().getName(), x + sideW / 2,
                panelY + panelH - 52, 0xFFD7C7FF);
            g.drawCenteredString(font, minecraft.getUser().getAccessToken().length() > 2
                ? "MICROSOFT ACCOUNT" : "LOCAL PROFILE", x + sideW / 2,
                panelY + panelH - 42, MUTED);

            int rightX = width - sideW - 18;
            panel(g, rightX, panelY, sideW, panelH, 0xB90A091A, 0xB05D43A8);
            g.drawString(font, "GAME PROFILE", rightX + 12, panelY + 14, TEXT, false);
            g.fill(rightX + 12, panelY + 31, rightX + sideW - 12, panelY + 32, 0x604A3C76);
            info(g, "Minecraft", OrphixClient.minecraftVersion(), rightX + 12, panelY + 44, sideW - 24);
            info(g, "Fabric", OrphixClient.loaderVersion(), rightX + 12, panelY + 68, sideW - 24);
            info(g, "Loaded mods", Integer.toString(FabricLoader.getInstance().getAllMods().size()),
                rightX + 12, panelY + 92, sideW - 24);
            info(g, "Profile", OrphixClient.profileName(), rightX + 12, panelY + 116, sideW - 24);
            panel(g, rightX + 12, panelY + panelH - 37, sideW - 24, 24, 0xA20E241A, 0x6042AA72);
            g.fill(rightX + 21, panelY + panelH - 28, rightX + 27, panelY + panelH - 22, 0xFF35D07F);
            g.drawString(font, "READY TO PLAY", rightX + 33, panelY + panelH - 29, 0xFFE3F8E9, false);
        }

        // live performance badge; values come from Minecraft, no placeholder stats.
        panel(g, 12, height - 29, 126, 22, 0xB90A091A, 0x805D43A8);
        g.drawString(font, "FPS " + minecraft.getFps(), 22, height - 21, 0xFFE7D9FF, false);
        String version = "ORPHIX CLIENT v" + OrphixClient.version();
        g.drawCenteredString(font, version, width / 2, height - 13, 0xFFD4C8ED);
        copyrightW = font.width(COPYRIGHT);
        copyrightX = width - copyrightW - 8;
        copyrightY = height - 12;
        boolean hover = mouseX >= copyrightX && mouseX <= copyrightX + copyrightW
            && mouseY >= copyrightY - 2 && mouseY < copyrightY + 10;
        g.drawString(font, COPYRIGHT, copyrightX, copyrightY, hover ? 0xFFFFFFFF : 0xFF9290A8, false);
        if (hover) g.fill(copyrightX, copyrightY + 9, copyrightX + copyrightW, copyrightY + 10, 0xFFFFFFFF);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private void info(GuiGraphics g, String label, String value, int x, int y, int maxWidth) {
        g.drawString(font, label, x, y, MUTED, false);
        int valueW = font.width(value);
        String shown = value;
        while (font.width(shown) > maxWidth && shown.length() > 3)
            shown = shown.substring(0, shown.length() - 2) + "…";
        g.drawString(font, shown, x, y + 10, TEXT, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.x() >= copyrightX && event.x() <= copyrightX + copyrightW
                && event.y() >= copyrightY - 2 && event.y() < copyrightY + 10) {
            minecraft.setScreen(new CreditsAndAttributionScreen(this));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
}