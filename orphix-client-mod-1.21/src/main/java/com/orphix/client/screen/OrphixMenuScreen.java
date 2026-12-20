package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The ORPHIX Client main menu.
 *
 * <p>Laid out from the current scaled GUI size, so the same arrangement holds windowed,
 * maximised and at every GUI Scale. The custom backdrop is drawn aspect-fill — cropped on the
 * long edge rather than stretched, so the landscape never distorts.
 */
public class OrphixMenuScreen extends Screen {

    private static final String COPYRIGHT = "Copyright Mojang AB. Do not distribute!";
    private static final String DISCOVER_URL = "https://orphix.bond";

    private static final Identifier BACKGROUND =
        Identifier.fromNamespaceAndPath("orphix", "textures/gui/menu_background.png");
    private static final int BG_W = 1024, BG_H = 576;

    /** Round icon buttons in the corners. */
    private record IconButton(int x, int y, int size, String glyph, String tooltip, Runnable action) {
        /** Square hitbox, matching exactly what is drawn. */
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + size && my >= y && my < y + size;
        }
    }

    private final java.util.List<IconButton> icons = new java.util.ArrayList<>();
    private int capeX, capeY, capeW, capeH;

    // header metrics, computed once so the layout and the painting can never disagree
    private int logoSize, logoY, titleScale, headerBottom;

    /** Works out where the logo block sits and where it ends. */
    private void measureHeader() {
        logoSize = Math.min(52, Math.max(24, height / 9));
        logoY = Math.max(4, height / 16);
        titleScale = width < 400 ? 2 : 3;
        int titleTop = logoY + logoSize + 4;
        int clientTop = titleTop + titleScale * 8 + 3;
        headerBottom = clientTop + 7 + 8;       // "CLIENT" is one scale-1 row, then breathing room
    }

    public OrphixMenuScreen() { super(Component.literal("ORPHIX Client")); }

    @Override
    protected void init() {
        icons.clear();

        measureHeader();

        int cx = width / 2;
        // Reference proportions: a wide, chunky pill roughly 1/5 of the window wide and
        // about 7% of its height tall, with the cape card half again as tall.
        int bw = Math.min(300, Math.max(170, width / 3));
        int bh = Math.max(22, Math.min(32, height / 14));
        int gap = Math.max(4, bh / 4);

        // Singleplayer, Multiplayer, Discover, Quiz Game, Emotes, then the cape card.
        int capeH0 = bh + 18;
        int stackH = 5 * bh + 4 * gap + gap + capeH0;

        // The stack lives strictly between the header and the Quit row. When that space is
        // too small the buttons shrink to fit — previously the stack simply overflowed and
        // the last entries ended up sitting on top of Quit Game.
        // Quit owns the bottom of the screen; the stack gets whatever is left between the
        // header and it, and shrinks to fit. Nothing is ever positioned outside this budget.
        int quitH = bh;
        int quitY = height - quitH - 12;
        int areaTop = headerBottom;
        int areaBottom = quitY - 14;
        int available = Math.max(60, areaBottom - areaTop);

        while (stackH > available && bh > 14) {
            bh--;
            gap = Math.max(3, bh / 4);
            capeH0 = bh + 14;
            stackH = 5 * bh + 4 * gap + gap + capeH0;
        }
        // Still too tall on a very short window: drop the cape card rather than overlap.
        boolean showCape = stackH <= available;
        if (!showCape) {
            capeH0 = 0;
            stackH = 5 * bh + 4 * gap;
        }

        int top = areaTop + Math.max(0, (available - stackH) / 2);
        if (top + stackH > areaBottom) top = Math.max(areaTop, areaBottom - stackH);

        int y = top;
        int left = cx - bw / 2;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Singleplayer",
            () -> minecraft.setScreen(new SelectWorldScreen(this))).icon("\u25B6"));
        y += bh + gap;

        OrphixButton mp = new OrphixButton(left, y, bw, bh, "Multiplayer",
            () -> minecraft.setScreen(new JoinMultiplayerScreen(this))).icon("\u2630");
        mp.active = minecraft.allowsMultiplayer();
        addRenderableWidget(mp);
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Discover", this::openDiscover).icon("\u25C8"));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "Quiz Game",
            () -> minecraft.setScreen(new QuizGameScreen(this))).icon("?"));
        y += bh + gap;

        addRenderableWidget(new OrphixButton(left, y, bw, bh, "ORPHIX Emotes",
            () -> minecraft.setScreen(new EmoteWheelScreen(this))).icon("\u263A"));
        y += bh + gap + gap;

        // ORPHIX Cape card: taller, with the player's real skin beside it
        capeX = left; capeY = y; capeW = bw; capeH = capeH0;
        y += capeH;
        if (!showCape) capeW = 0;        // drawn and clicked only when it fits

        // corner icon buttons
        int s = Math.max(20, Math.min(28, height / 18)), m = 7;
        icons.add(new IconButton(m, m, s, "\u2191", "Wardrobe",
            () -> minecraft.setScreen(new SkinCustomizationScreen(this, minecraft.options))));
        icons.add(new IconButton(m + s + 5, m, s, "\u25A0", "Profile & skin",
            () -> minecraft.setScreen(new SkinCustomizationScreen(this, minecraft.options))));

        icons.add(new IconButton(width - m - s, m, s, "\u22EF", "More options",
            () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));
        icons.add(new IconButton(width - m - s * 2 - 5, m, s, "\u2699", "ORPHIX settings",
            () -> minecraft.setScreen(new OrphixSettingsScreen(this))));
        icons.add(new IconButton(width - m - s * 3 - 10, m, s, "\u25A3", "Mods", this::openMods));

        // Realms is reachable from the Multiplayer screen. It used to be added here at
        // y + 4 — outside the layout budget — which put it straight on top of Quit Game
        // whenever the window was tall enough for it to appear.

        int quitW = Math.min(190, bw * 3 / 4);
        // anchored to the bottom, clear of the stack by construction
        addRenderableWidget(new OrphixButton(cx - quitW / 2, quitY, quitW, quitH, "Quit Game",
            minecraft::stop).icon("\u23FB"));
    }

    private void openDiscover() {
        net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, DISCOVER_URL, true);
    }

    private void openCape() {
        // The cape claim flow needs backend routes on orphix.bond that are not live yet, so this
        // opens the account page rather than pretending a claim succeeded.
        net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, DISCOVER_URL + "/cape", true);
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

    // ── background ────────────────────────────────────────────────────────

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (OrphixConfig.get().customMenuBackground) drawBackdrop(g);
        else renderPanorama(g, partialTick);

        // dark wash so white type stays readable over the bright sunset
        g.fillGradient(0, 0, width, height, 0x50070614, 0x88070614);
    }

    /**
     * Aspect-fill: scales the image to cover the window and crops the overflow, so the
     * composition is preserved instead of being squashed at unusual aspect ratios.
     */
    private void drawBackdrop(GuiGraphics g) {
        float scale = Math.max(width / (float) BG_W, height / (float) BG_H);
        int drawW = Math.round(BG_W * scale), drawH = Math.round(BG_H * scale);
        int x = (width - drawW) / 2, y = (height - drawH) / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, x, y, 0f, 0f, drawW, drawH, drawW, drawH);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        measureHeader();
        int cx = width / 2;
        OrphixUi.logo(g, cx - logoSize / 2, logoY, logoSize, 1f);
        OrphixUi.pixelGradientCentered(g, "ORPHIX", cx, logoY + logoSize + 4, titleScale,
            0xFFFFFFFF, 0xFFD8C4FF, 1f);
        OrphixUi.pixelCentered(g, "CLIENT", cx, logoY + logoSize + 7 + titleScale * 8, 1, 0xFFB07CFF);

        drawCapeCard(g, mouseX, mouseY);
        drawIcons(g, mouseX, mouseY);

        String ver = "ORPHIX v" + OrphixClient.version();
        g.drawString(font, ver, 6, height - 11, 0xFFB8B0D0, true);
        g.drawString(font, COPYRIGHT, width - font.width(COPYRIGHT) - 6, height - 11, 0xFFB8B0D0, true);
    }



    private void drawCapeCard(GuiGraphics g, int mouseX, int mouseY) {
        if (capeW <= 0) return;
        boolean hover = mouseX >= capeX && mouseX < capeX + capeW
            && mouseY >= capeY && mouseY < capeY + capeH;
        OrphixUi.roundPanel(g, capeX, capeY, capeW, capeH, OrphixButton.RADIUS,
            hover ? 0xE0351F6B : 0xD0251448, 0xFF7C4DD8);
        int textX = capeX + 14;
        g.drawString(font, "ORPHIX Cape", textX, capeY + capeH / 2 - 10, 0xFFFFFFFF, false);
        g.drawString(font, "Link your account", textX, capeY + capeH / 2 + 2, 0xFFB9A6E8, false);
        g.drawString(font, "\u203A", capeX + capeW - 12, capeY + capeH / 2 - 4,
            hover ? 0xFFFFFFFF : 0xFFB9A6E8, false);
    }

    private void drawIcons(GuiGraphics g, int mouseX, int mouseY) {
        for (IconButton b : icons) {
            boolean hover = b.contains(mouseX, mouseY);
            // Square tile with a soft radius: width equals height, as the shortcut tiles must.
            OrphixUi.roundPanel(g, b.x, b.y, b.size, b.size, OrphixButton.RADIUS,
                hover ? 0xE04A2E96 : 0xB0160F30, hover ? ACCENT : 0x60FFFFFF);
            int gw = font.width(b.glyph);
            g.drawString(font, b.glyph, b.x + (b.size - gw) / 2, b.y + (b.size - 8) / 2,
                hover ? 0xFFFFFFFF : 0xFFCFC2F0, false);
            if (hover) {
                int tw = font.width(b.tooltip);
                int tx = Math.max(2, Math.min(width - tw - 6, b.x + b.size / 2 - tw / 2));
                OrphixUi.roundPanel(g, tx - 3, b.y + b.size + 3, tw + 6, 12, OrphixButton.RADIUS, 0xF0160F30, ACCENT);
                g.drawString(font, b.tooltip, tx, b.y + b.size + 5, TEXT, false);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean fromSelf) {
        double mx = event.x(), my = event.y();
        if (event.button() == 0) {
            for (IconButton b : icons) {
                if (b.contains(mx, my)) {
                    minecraft.getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1f));
                    b.action.run();
                    return true;
                }
            }
            if (capeW > 0 && mx >= capeX && mx < capeX + capeW && my >= capeY && my < capeY + capeH) {
                openCape();
                return true;
            }
        }
        return super.mouseClicked(event, fromSelf);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { }
}
