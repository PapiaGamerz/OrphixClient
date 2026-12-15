package com.orphix.client.screen;

import com.mojang.realmsclient.RealmsMainScreen;
import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/** Compact, responsive ORPHIX in-game menu. Every entry opens a real game screen/action. */
public class OrphixPauseScreen extends Screen {

    private int panelX, panelY, panelW, panelH;

    public OrphixPauseScreen() { super(Component.literal("ORPHIX")); }

    @Override
    protected void init() {
        panelW = Math.min(500, width - 24);
        int side = Math.max(0, (panelW - 30) / 2);
        int full = panelW - 24;
        int gap = 6;
        int bh = height < 260 ? 19 : 23;
        int header = 42;
        int rowGap = 5;
        panelH = header + 28 + rowGap + bh + 4 * (bh + gap) + bh + 26;
        panelH = Math.min(panelH, height - 12);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;

        int left = panelX + 12;
        int y = panelY + header;
        addRenderableWidget(new OrphixButton(left, y, full, 28, "BACK TO GAME", () -> minecraft.setScreen(null))
            .primary(true).hint("▶"));
        y += 28 + rowGap;

        addRenderableWidget(new OrphixButton(left, y, full, bh, "BACK TO ORPHIX HOME",
            minecraft::stop).hint("Save & exit"));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, side, bh, "ORPHIX MODS", this::openMods).hint("›"));
        addRenderableWidget(new OrphixButton(left + side + gap, y, side, bh, "ORPHIX SETTINGS",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))).hint("›"));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, side, bh, "WARDROBE",
            () -> minecraft.setScreen(new SkinCustomizationScreen(this, minecraft.options))).hint("›"));
        addRenderableWidget(new OrphixButton(left + side + gap, y, side, bh, "COSMETICS & EMOTES",
            () -> minecraft.setScreen(new EmoteWheelScreen(this))).hint("›"));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, side, bh, "VOICE CHAT",
            () -> minecraft.setScreen(new com.orphix.client.voice.VoiceSettingsScreen(this))).hint("Settings"));
        addRenderableWidget(new OrphixButton(left + side + gap, y, side, bh, "SHADERS", this::openShaders)
            .hint(FabricLoader.getInstance().isModLoaded("iris") ? "›" : "Iris required")
            .active(FabricLoader.getInstance().isModLoaded("iris")));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, side, bh, "MULTIPLAYER",
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this))).hint("›"));
        addRenderableWidget(new OrphixButton(left + side + gap, y, side, bh, "SETTINGS",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))).hint("›"));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, full, bh, "DISCONNECT", this::disconnect));
    }

    private void disconnect() {
        boolean singleplayer = minecraft.isLocalServer();
        boolean realms = !singleplayer && minecraft.getCurrentServer() != null
            && minecraft.getCurrentServer().isRealm();
        if (minecraft.level != null)
            minecraft.level.disconnect(Component.translatable("multiplayer.disconnect.quitting"));
        if (singleplayer) {
            minecraft.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(
                Component.translatable("menu.savingLevel")), false);
        } else if (realms) {
            minecraft.disconnect(new RealmsMainScreen(new OrphixMenuScreen()), false);
        } else {
            minecraft.disconnect(new JoinMultiplayerScreen(new OrphixMenuScreen()), false);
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
        g.fillGradient(0, 0, width, height, 0x90000010, 0xD0000018);
        // Light purple edge glow keeps the paused world visible behind the glass-style panel.
        g.fill(0, 0, width, 2, 0x408B5CF6);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        panel(g, panelX, panelY, panelW, panelH, 0xF00A0A18, 0xFF56359A);
        g.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + 3, ACCENT);

        int logoX = panelX + 12;
        int logoY = panelY + 8;
        OrphixUi.logo(g, logoX, logoY, 22, 1f);
        OrphixUi.pixelText(g, "ORPHIX", logoX + 29, logoY + 1, 2, 0xFFFFFFFF);
        OrphixUi.pixelText(g, "CLIENT", logoX + 30, logoY + 16, 1, ACCENT);
        String player = minecraft.getUser().getName();
        int playerW = font.width(player);
        g.drawString(font, player, panelX + panelW - playerW - 12, panelY + 16, TEXT, false);
        g.drawString(font, "Paused  ·  ORPHIX v" + OrphixClient.version(), panelX + 12,
            panelY + panelH - 13, MUTED, false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override public boolean isPauseScreen() { return true; }
}
