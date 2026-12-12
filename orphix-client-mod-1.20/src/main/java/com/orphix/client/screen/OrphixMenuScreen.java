package com.orphix.client.screen;

import com.mojang.realmsclient.RealmsMainScreen;
import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.PanoramaRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

/** ORPHIX Client main menu (replaces the vanilla title screen; every vanilla destination is kept). */
public class OrphixMenuScreen extends Screen {

    private static final String COPYRIGHT = "Copyright Mojang AB. Do not distribute!";
    private int copyrightX, copyrightY, copyrightW;
    private static final PanoramaRenderer PANORAMA = new PanoramaRenderer(TitleScreen.CUBE_MAP);

    public OrphixMenuScreen() { super(Component.literal("ORPHIX Client")); }

    @Override
    protected void init() {
        int left = Math.max(24, width / 14);
        int bw = Math.min(220, width / 3);
        int bh = 20, gap = 5;
        int y = Math.max(70, height / 2 - 78);

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Singleplayer",
            () -> minecraft.setScreen(new SelectWorldScreen(this))).primary(true));
        y += bh + gap;
        OrphixButton mp = new OrphixButton(left, y, bw, bh, "Multiplayer",
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this)));
        mp.active = minecraft.allowsMultiplayer();
        addRenderableWidget(mp);
        y += bh + gap;
        OrphixButton realms = new OrphixButton(left, y, bw, bh, "Minecraft Realms",
            () -> minecraft.setScreen(new RealmsMainScreen(this)));
        realms.active = minecraft.allowsRealms();
        addRenderableWidget(realms);
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Mods", this::openMods)
            .hint(FabricLoader.getInstance().getAllMods().size() + " loaded"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "ORPHIX Settings",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))).hint(OrphixClient.settingsKeyName()));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Options",
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        y += bh + gap + 8;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Quit Game", minecraft::stop));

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

    private void drawBackground(GuiGraphics g, float partialTick) {
        PANORAMA.render(partialTick, 1f);
        // legibility gradient: dark on the menu side, clear in the middle
        g.fillGradient(0, 0, width, height, 0x80111114, 0xC0111114);
        int half = width / 2;
        for (int i = 0; i < half; i += 4) {
            int a = (int) (0xE0 * (1 - (double) i / half));
            g.fill(i, 0, i + 4, height, (a << 24) | 0x0B0B0D);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawBackground(g, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        int left = Math.max(24, width / 14);

        // brand
        OrphixUi.logo(g, left, 20, 30, 1f);
        OrphixUi.pixelText(g, "ORPHIX", left + 38, 22, 2, 0xFFFFFFFF);
        OrphixUi.pixelText(g, "CLIENT", left + 38, 40, 1, ORANGE);

        int y = Math.max(70, height / 2 - 78) - 14;
        g.drawString(font, "Welcome back, " + minecraft.getUser().getName(), left, y, MUTED, false);

        // account card under the player preview
        if (width > 420) {
            int pw = Math.min(110, width / 6), ph = Math.min(180, height / 2);
            int px = width - pw - Math.max(40, width / 9);
            int cy = height / 2 + ph / 2 - 4;
            int cw = Math.max(pw + 40, 150), cx = px + pw / 2 - cw / 2;
            panel(g, cx, cy, cw, 34, 0xD0141418, 0x40FFFFFF);
            g.drawString(font, minecraft.getUser().getName(), cx + 8, cy + 6, 0xFFFFFFFF, false);
            boolean online = minecraft.getUser().getAccessToken().length() > 2;
            g.drawString(font, online ? "Microsoft account" : "Offline account", cx + 8, cy + 19, MUTED, false);
            g.fill(cx + cw - 12, cy + 8, cx + cw - 7, cy + 13, online ? 0xFF22C55E : 0xFF6B6B78);
        }

        // footer: version + Mojang copyright / credits (kept as required)
        g.drawString(font, "ORPHIX Client " + OrphixClient.version() + "  ·  Minecraft " + OrphixClient.minecraftVersion()
            + "  ·  Fabric " + OrphixClient.loaderVersion(), 6, height - 12, 0xFF8B8B9A, false);
        copyrightW = font.width(COPYRIGHT);
        copyrightX = width - copyrightW - 6;
        copyrightY = height - 12;
        boolean hover = mouseX >= copyrightX && mouseY >= copyrightY - 2 && mouseY < copyrightY + 10;
        g.drawString(font, COPYRIGHT, copyrightX, copyrightY, hover ? 0xFFFFFFFF : 0xFF8B8B9A, false);
        if (hover) g.fill(copyrightX, copyrightY + 9, copyrightX + copyrightW, copyrightY + 10, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (mx >= copyrightX && mx <= copyrightX + copyrightW
                && my >= copyrightY - 2 && my < copyrightY + 10) {
            minecraft.setScreen(new CreditsAndAttributionScreen(this));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
}
