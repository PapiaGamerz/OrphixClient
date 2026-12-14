package com.orphix.client.screen;

import com.mojang.realmsclient.RealmsMainScreen;
import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

public class OrphixPauseScreen extends Screen {

    private int sideX, sideY, sideW, sideH;

    public OrphixPauseScreen() {
        super(Component.literal("ORPHIX"));
    }

    @Override
    protected void init() {
        int bh = 20;
        int gap = 2;
        int headerH = 42;
        int footerH = 20;
        int buttonCount = 7;
        int contentH = headerH + (bh + gap) * buttonCount + 8 + footerH;

        sideW = Math.min(200, Math.max(140, width / 3));
        sideH = Math.min(contentH, height - 20);
        sideX = (width - sideW) / 2;
        sideY = (height - sideH) / 2;

        int bw = sideW - 16;
        int left = sideX + 8;
        int y = sideY + headerH;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "BACK TO GAME",
            () -> minecraft.setScreen(null)).primary(true));
        y += bh + gap + 4;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "ORPHIX MODS", this::openMods).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "ORPHIX SETTINGS",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "MULTIPLAYER",
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this))).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "OPTIONS",
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "OPEN TO LAN",
            () -> minecraft.setScreen(new net.minecraft.client.gui.screens.ShareToLanScreen(this))).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "DISCONNECT",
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
        // Panel background
        panel(g, sideX, sideY, sideW, sideH, 0xF00A0A18, 0xFF1E1E3A);
        g.fill(sideX + 1, sideY + 1, sideX + sideW - 1, sideY + 3, ACCENT);

        // Logo + player name header
        int logoX = sideX + 8;
        int logoY = sideY + 8;
        OrphixUi.logo(g, logoX, logoY, 18, 1f);
        OrphixUi.pixelText(g, "ORPHIX", logoX + 22, logoY + 1, 2, 0xFFFFFFFF);
        OrphixUi.pixelText(g, "CLIENT", logoX + 22, logoY + 14, 1, ACCENT);

        String name = minecraft.getUser().getName();
        boolean online = minecraft.getUser().getAccessToken().length() > 2;
        int dotColor = online ? 0xFF22C55E : 0xFF7C7C9A;
        g.fill(logoX, sideY + 30, logoX + 4, sideY + 34, dotColor);
        g.drawString(font, name, logoX + 7, sideY + 30, TEXT, false);

        // Footer
        int infoY = sideY + sideH - 14;
        String version = "ORPHIX v" + OrphixClient.version();
        g.drawString(font, version, sideX + 8, infoY, MUTED, false);

        // Buttons on top
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() { return true; }
}
