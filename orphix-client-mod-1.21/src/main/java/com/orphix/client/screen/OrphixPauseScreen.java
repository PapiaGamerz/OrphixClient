package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX in-game menu.
 *
 * <p>Sized like the vanilla pause menu rather than filling the window: buttons are the vanilla
 * 20px tall and at most 204px wide, and the whole panel is laid out from the current scaled GUI
 * size, so it looks the same maximised, windowed and at every GUI Scale.
 */
public class OrphixPauseScreen extends Screen {

    /**
     * The panel is deliberately smaller than the vanilla pause menu: it carries twice as many
     * buttons, so at vanilla's size it filled the screen and hid the world behind it.
     */
    private static final int BTN_H = 19, BTN_W = 182, HALF_GAP = 4;

    private int panelX, panelY, panelW, panelH;

    public OrphixPauseScreen() { super(Component.literal("ORPHIX")); }

    @Override
    protected void init() {
        boolean tight = height < 260;
        int bh = tight ? 16 : BTN_H;
        int gap = tight ? 2 : 3;
        int header = tight ? 24 : 30;
        int footer = tight ? 8 : 11;

        int full = Math.min(BTN_W, width - 48);
        int half = (full - HALF_GAP) / 2;

        // The two headline rows carry a 1.5x label (12px tall), so they get extra height;
        // everything below stays at the compact size.
        int bigH = bh + 5;
        int rows = 6 /* paired rows */ + 1 /* disconnect */;
        panelW = full + 18;
        panelH = header + 2 * bigH + rows * bh + (rows + 1) * gap + footer + 4;
        panelH = Math.min(panelH, height - 8);
        panelX = (width - panelW) / 2;
        panelY = Math.max(4, (height - panelH) / 2);

        int left = panelX + 9;
        int y = panelY + header;

        addRenderableWidget(new OrphixButton(left, y, full, bigH, "Back to Game",
            () -> minecraft.setScreen(null)).primary(true).big().hint("Esc"));
        y += bigH + gap;

        addRenderableWidget(new OrphixButton(left, y, full, bigH, "Back to Menu", this::backToHome)
            .big()
            .hint(minecraft.isLocalServer() ? "Save & exit" : "Disconnect"));
        y += bigH + gap;

        addRenderableWidget(new OrphixButton(left, y, half, bh, "Mods", this::openMods));
        addRenderableWidget(new OrphixButton(left + half + HALF_GAP, y, half, bh, "Settings",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, half, bh, "Edit HUD",
            () -> minecraft.setScreen(new HudEditorScreen(this))));
        addRenderableWidget(new OrphixButton(left + half + HALF_GAP, y, half, bh, "Wardrobe",
            () -> minecraft.setScreen(new SkinCustomizationScreen(this, minecraft.options))));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, half, bh, "Emotes",
            () -> minecraft.setScreen(new EmoteWheelScreen(this))));
        addRenderableWidget(new OrphixButton(left + half + HALF_GAP, y, half, bh, "Voice Chat",
            () -> minecraft.setScreen(new com.orphix.client.voice.VoiceSettingsScreen(this))));
        y += bh + gap;

        boolean iris = FabricLoader.getInstance().isModLoaded("iris");
        addRenderableWidget(new OrphixButton(left, y, half, bh, "Shaders", this::openShaders)
            .hint(iris ? null : "Iris required").active(iris));
        // Downloading works whether or not Iris is present: the pack lands in shaderpacks and
        // Iris picks it up as soon as it is installed.
        addRenderableWidget(new OrphixButton(left + half + HALF_GAP, y, half, bh, "Get Shaders",
            () -> minecraft.setScreen(new ShaderBrowserScreen(this))).hint("Download"));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, half, bh, "Video",
            () -> VideoSettings.open(minecraft, this)).hint(VideoSettings.sodiumInstalled() ? "Sodium" : null));
        addRenderableWidget(new OrphixButton(left + half + HALF_GAP, y, half, bh, "Friends",
            () -> minecraft.setScreen(new FriendsScreen(this))));
        y += bh + gap;

        // Minecraft's own screens, opened on the normal screen stack so closing them returns
        // here without touching the world or the server connection. Controls lists the
        // keybinds of every installed mod, zoom included.
        addRenderableWidget(new OrphixButton(left, y, half, bh, "Options...",
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        addRenderableWidget(new OrphixButton(left + half + HALF_GAP, y, half, bh, "Controls...",
            () -> minecraft.setScreen(
                new net.minecraft.client.gui.screens.options.controls.ControlsScreen(
                    this, minecraft.options))));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, full, bh,
            minecraft.isLocalServer() ? "Save and Quit to Title" : "Disconnect", this::backToHome));
    }

    /**
     * Leaves the world the way vanilla does: singleplayer is saved to completion behind the
     * "Saving level" screen before the menu appears, multiplayer disconnects cleanly. The game
     * itself is never closed.
     */
    private void backToHome() {
        // This has to follow the game's own leave sequence. Calling the low-level
        // Minecraft.disconnect(Screen, boolean) skips ClientLevel.disconnect(), so the client
        // level never learns it is going away and the integrated server's shutdown waits on it
        // - which is why the game sat on "Saving world" forever. Vanilla's own pause screen
        // calls disconnectFromWorld(DEFAULT_QUIT_MESSAGE); the only part not reused here is its
        // last step, which opens the vanilla title screen instead of the ORPHIX home screen.
        if (minecraft.level != null) minecraft.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
        if (minecraft.isLocalServer()) minecraft.disconnectWithSavingScreen();
        else minecraft.disconnectWithProgressScreen();
        minecraft.setScreen(new OrphixMenuScreen());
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
        g.fill(0, 0, width, 2, 0x408B5CF6);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        OrphixUi.roundPanel(g, panelX, panelY, panelW, panelH, OrphixButton.RADIUS, 0xF00A0A18, 0xFF56359A);
        g.fill(panelX + 10, panelY + 1, panelX + panelW - 10, panelY + 3, ACCENT);

        int logoSize = height < 250 ? 16 : 20;
        int logoX = panelX + 12, logoY = panelY + 8;
        OrphixUi.logo(g, logoX, logoY, logoSize, 1f);
        OrphixUi.pixelText(g, "ORPHIX", logoX + logoSize + 7, logoY + 2, 2, 0xFFFFFFFF);

        String player = playerName();
        if (player != null)
            g.drawString(font, player, panelX + panelW - font.width(player) - 12, logoY + 4, TEXT, false);
        String foot = "Paused  ·  ORPHIX v" + OrphixClient.version();
        g.drawString(font, foot, panelX + 12, panelY + panelH - 12, MUTED, false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override public boolean isPauseScreen() { return true; }

    /** The username of the account actually signed in, read live. */
    private String playerName() {
        try {
            var profile = minecraft.getGameProfile();
            if (profile != null && profile.name() != null && !profile.name().isBlank())
                return profile.name();
        } catch (Exception ignored) { }
        var user = minecraft.getUser();
        return user == null ? null : user.getName();
    }
}
