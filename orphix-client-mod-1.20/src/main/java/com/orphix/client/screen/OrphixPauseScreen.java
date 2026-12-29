package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.network.chat.Component;

import static com.orphix.client.screen.OrphixUi.*;

public class OrphixPauseScreen extends Screen {

    private int sideX, sideY, sideW, sideH;
    private int modX, modY, modW, modH;
    private boolean showModPanel;

    public OrphixPauseScreen() {
        super(Component.literal("ORPHIX"));
    }

    @Override
    protected void init() {
        sideW = Math.min(280, width / 3);
        sideH = Math.min(380, height - 40);
        sideX = width / 2 - sideW - (width > 700 ? 40 : 0);
        sideY = (height - sideH) / 2;

        int bw = sideW - 32;
        int bh = 24, gap = 4, left = sideX + 16;
        int y = sideY + 80;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "▶  BACK TO GAME",
            () -> minecraft.setScreen(null)).primary(true));
        y += bh + gap + 4;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "⚙  ORPHIX MODS", this::openMods).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "⚙  ORPHIX SETTINGS",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))).hint(">"));
        y += bh + gap;
        addRenderableWidget(new OrphixButton(left, y, bw, bh, "ORPHIX FRIENDS",
            () -> minecraft.setScreen(new FriendsScreen(this))).hint(">"));
        y += bh + gap;

        int halfW = (bw - 6) / 2;
        addRenderableWidget(new OrphixButton(left, y, halfW, bh, "Advancements",
            () -> minecraft.setScreen(new AdvancementsScreen(minecraft.player.connection.getAdvancements()))));
        addRenderableWidget(new OrphixButton(left + halfW + 6, y, halfW, bh, "Statistics",
            () -> minecraft.setScreen(new StatsScreen(this, minecraft.player.getStats()))));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, halfW, bh, "Options",
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        addRenderableWidget(new OrphixButton(left + halfW + 6, y, halfW, bh, "Open to LAN",
            () -> minecraft.setScreen(new net.minecraft.client.gui.screens.ShareToLanScreen(this))));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "🌐  MULTIPLAYER",
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this))).hint(">"));
        y += bh + gap + 8;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "❌  DISCONNECT",
            () -> {
                // The game's own leave sequence. Without ClientLevel.disconnect() first, the
                // client level never learns it is going away and the integrated server's
                // shutdown waits on it, leaving the game stuck on "Saving world".
                boolean singleplayer = minecraft.isLocalServer();
                if (minecraft.level != null) minecraft.level.disconnect();
                if (singleplayer) {
                    minecraft.clearLevel(new net.minecraft.client.gui.screens.GenericDirtMessageScreen(
                        Component.translatable("menu.savingLevel")));
                    minecraft.setScreen(new OrphixMenuScreen());
                } else {
                    minecraft.clearLevel();
                    minecraft.setScreen(new JoinMultiplayerScreen(new OrphixMenuScreen()));
                }
            }));

        showModPanel = width > 600;
        if (showModPanel) {
            modW = Math.min(320, width / 3);
            modH = Math.min(300, height - 60);
            modX = sideX + sideW + 20;
            modY = sideY + 20;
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
    public void renderBackground(GuiGraphics g) {
        g.fillGradient(0, 0, width, height, 0x90000010, 0xC0000018);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);

        panel(g, sideX, sideY, sideW, sideH, 0xF00A0A18, 0xFF1E1E3A);
        g.fill(sideX + 1, sideY + 1, sideX + sideW - 1, sideY + 3, ORANGE);

        int logoX = sideX + 16, logoY = sideY + 12;
        OrphixUi.logo(g, logoX, logoY, 28, 1f);
        OrphixUi.pixelText(g, "ORPHIX", logoX + 36, logoY + 4, 2, 0xFFFFFFFF);
        OrphixUi.pixelText(g, "CLIENT", logoX + 36, logoY + 22, 1, ORANGE);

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

        int infoY = sideY + sideH - 22;
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        int fps = minecraft.getFps();
        String version = "Orphix Client v" + OrphixClient.version();
        g.drawString(font, version, sideX + 16, infoY - 10, MUTED, false);
        String info = fps + " FPS  ·  " + usedMb + " MB  ·  MC " + OrphixClient.minecraftVersion();
        g.drawString(font, info, sideX + 16, infoY, MUTED, false);

        if (showModPanel) renderModPanel(g, mouseX, mouseY);
    }

    private void renderModPanel(GuiGraphics g, int mouseX, int mouseY) {
        panel(g, modX, modY, modW, modH, 0xF00A0A18, 0xFF1E1E3A);

        OrphixUi.pixelText(g, "ORPHIX MOD MENU", modX + 16, modY + 10, 1, 0xFFFFFFFF);
        g.fill(modX + 1, modY + 24, modX + modW - 1, modY + 25, 0xFF1E1E3A);

        String[] cats = {"ALL", "HUD", "PVP", "VISUAL", "UTILITY"};
        int tabX = modX + 12;
        for (String cat : cats) {
            int tw = font.width(cat) + 12;
            boolean active = cat.equals("ALL");
            int tabBg = active ? ORANGE : 0xFF1A1A28;
            g.fill(tabX, modY + 30, tabX + tw, modY + 44, tabBg);
            g.drawString(font, cat, tabX + 6, modY + 34, active ? 0xFFFFFFFF : MUTED, false);
            tabX += tw + 4;
        }

        OrphixConfig c = OrphixConfig.get();
        String[][] mods = {
            {"FPS Counter", "Display FPS", c.hudFps ? "ON" : "OFF"},
            {"Coordinates", "Show position", c.hudCoords ? "ON" : "OFF"},
            {"Voice Chat", "Talk with players", c.voiceEnabled ? "ON" : "OFF"},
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

            int toggleX = cx + cardW - 28;
            int toggleY = cy + 8;
            g.fill(toggleX, toggleY, toggleX + 20, toggleY + 10, on ? 0xFF22C55E : 0xFF444444);
            g.fill(on ? toggleX + 12 : toggleX + 2, toggleY + 2, on ? toggleX + 18 : toggleX + 8, toggleY + 8, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() { return true; }
}
