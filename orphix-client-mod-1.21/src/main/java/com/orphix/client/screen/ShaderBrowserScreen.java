package com.orphix.client.screen;

import com.orphix.client.OrphixClient;
import com.orphix.client.shader.ShaderDownloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * The in-game shader store: search Modrinth, download a pack into {@code shaderpacks} and have
 * Iris pick it up without leaving the game.
 *
 * <p>Network calls run on a worker thread and the result is applied back on the client thread,
 * so the render thread never blocks on a download. Only packs published for the running
 * Minecraft version are listed, and an archive that is not a shader pack is refused by
 * {@link ShaderDownloads} rather than written into the folder.
 */
public class ShaderBrowserScreen extends Screen {

    private final Screen parent;

    private EditBox searchBox;
    private List<ShaderDownloads.Pack> results = new ArrayList<>();
    private List<String> installed = new ArrayList<>();
    private String status = "";
    private boolean busy;
    private int scroll;

    private int px, py, pw, ph, listTop, rowH = 34;

    public ShaderBrowserScreen(Screen parent) {
        super(Component.literal("Shaders"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 24, 420);
        ph = Math.min(height - 24, 260);
        px = (width - pw) / 2;
        py = (height - ph) / 2;

        installed = ShaderDownloads.installed();

        searchBox = new EditBox(font, px + 12, py + 30, pw - 90, 18, Component.literal("Search"));
        searchBox.setHint(Component.literal("Search shader packs\u2026"));
        searchBox.setResponder(s -> { });
        addRenderableWidget(searchBox);

        addRenderableWidget(new OrphixButton(px + pw - 72, py + 30, 60, 18, "Search",
            () -> runSearch(searchBox.getValue())).primary(true));

        listTop = py + 56;

        addRenderableWidget(new OrphixButton(px + 12, py + ph - 26, 76, 18, "Folder", () -> {
            try {
                java.awt.Desktop.getDesktop().open(ShaderDownloads.shaderpacks().toFile());
            } catch (Exception e) {
                status = "Could not open the shaderpacks folder.";
            }
        }));
        addRenderableWidget(new OrphixButton(px + pw - 76, py + ph - 26, 64, 18, "Done",
            this::onClose));

        if (results.isEmpty() && !busy) runSearch("");
    }

    /** Fetches on a worker, applies on the client thread. */
    private void runSearch(String query) {
        if (busy) return;
        busy = true;
        status = "Searching\u2026";
        new Thread(() -> {
            try {
                List<ShaderDownloads.Pack> found = ShaderDownloads.search(query, 30);
                minecraft.execute(() -> {
                    results = found;
                    scroll = 0;
                    busy = false;
                    status = found.isEmpty()
                        ? "No shader packs found for Minecraft " + ShaderDownloads.mcVersion() + "."
                        : found.size() + " packs for Minecraft " + ShaderDownloads.mcVersion();
                });
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                minecraft.execute(() -> {
                    busy = false;
                    status = e.getMessage() == null ? "Search failed." : e.getMessage();
                });
            }
        }, "orphix-shader-search").start();
    }

    private void download(ShaderDownloads.Pack pack) {
        if (busy) return;
        busy = true;
        status = "Downloading " + pack.title() + "\u2026";
        new Thread(() -> {
            try {
                ShaderDownloads.install(pack, msg -> minecraft.execute(() -> status = msg));
                minecraft.execute(() -> {
                    installed = ShaderDownloads.installed();
                    busy = false;
                });
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                OrphixClient.LOG.warn("Shader download failed", e);
                minecraft.execute(() -> {
                    busy = false;
                    status = e.getMessage() == null ? "Download failed." : e.getMessage();
                });
            }
        }, "orphix-shader-download").start();
    }

    private int rows() { return Math.max(1, (py + ph - 34 - listTop) / rowH); }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int max = Math.max(0, results.size() - rows());
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(dy)));
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean fromSelf) {
        double mx = event.x(), my = event.y();
        if (event.button() == 0 && !busy) {
            for (int i = scroll; i < Math.min(results.size(), scroll + rows()); i++) {
                int y = listTop + (i - scroll) * rowH;
                int bx = px + pw - 78, bw = 62;
                if (mx >= bx && mx <= bx + bw && my >= y + 7 && my <= y + 25) {
                    download(results.get(i));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, fromSelf);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0x90000010, 0xD0000018);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        OrphixUi.roundPanel(g, px, py, pw, ph, OrphixButton.RADIUS, 0xF00A0A18, 0xFF56359A);
        g.fill(px + 10, py + 1, px + pw - 10, py + 3, ACCENT);
        OrphixUi.pixelText(g, "SHADERS", px + 12, py + 10, 2, 0xFFFFFFFF);

        int listBottom = py + ph - 34;
        g.enableScissor(px + 8, listTop, px + pw - 8, listBottom);
        for (int i = scroll; i < Math.min(results.size(), scroll + rows()); i++) {
            ShaderDownloads.Pack p = results.get(i);
            int y = listTop + (i - scroll) * rowH;
            OrphixUi.panel(g, px + 10, y + 2, pw - 20, rowH - 6, SURFACE, BORDER);

            String title = trim(p.title(), pw - 110);
            g.drawString(font, title, px + 16, y + 7, TEXT, false);
            String by = trim("by " + p.author() + "  \u00b7  " + fmt(p.downloads()) + " downloads", pw - 110);
            g.drawString(font, by, px + 16, y + 18, MUTED, false);

            boolean have = isInstalled(p);
            int bx = px + pw - 78;
            OrphixUi.roundPanel(g, bx, y + 7, 62, 18, 6,
                have ? 0xFF1E1E3A : 0xFF56359A, have ? 0xFF2A2A4A : 0xFF8B5CF6);
            String label = have ? "Installed" : "Download";
            g.drawString(font, label, bx + (62 - font.width(label)) / 2, y + 12,
                have ? MUTED : 0xFFFFFFFF, false);
        }
        g.disableScissor();

        if (!status.isBlank())
            g.drawString(font, trim(status, pw - 24), px + 12, py + ph - 42,
                busy ? ACCENT : MUTED, false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    /** A pack counts as installed when a file whose name starts with its title is present. */
    private boolean isInstalled(ShaderDownloads.Pack p) {
        String key = p.title().toLowerCase().replace(" ", "");
        for (String f : installed)
            if (f.toLowerCase().replace(" ", "").replace("_", "").startsWith(key.replace("_", "")))
                return true;
        return false;
    }

    private String trim(String s, int max) {
        String out = s == null ? "" : s;
        while (font.width(out) > max && out.length() > 3) out = out.substring(0, out.length() - 1);
        return out;
    }

    private static String fmt(int n) {
        if (n >= 1_000_000) return (n / 100_000) / 10.0 + "M";
        if (n >= 1_000) return (n / 100) / 10.0 + "k";
        return String.valueOf(n);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
