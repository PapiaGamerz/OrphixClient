package com.orphix.client.screen;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/** Simple list of loaded mods (used when Mod Menu is not installed). */
public class OrphixModsScreen extends Screen {

    private final Screen parent;
    private final List<ModContainer> mods;
    private int scroll;

    public OrphixModsScreen(Screen parent) {
        super(Component.literal("Mods"));
        this.parent = parent;
        this.mods = FabricLoader.getInstance().getAllMods().stream()
            .filter(m -> !m.getMetadata().getId().startsWith("fabric-") || m.getMetadata().getId().equals("fabric-api"))
            .filter(m -> !List.of("java", "minecraft", "fabricloader", "mixinextras").contains(m.getMetadata().getId()))
            .sorted(Comparator.comparing(m -> m.getMetadata().getName().toLowerCase()))
            .toList();
    }

    @Override
    protected void init() {
        addRenderableWidget(new OrphixButton(width / 2 - 60, height - 30, 120, 20, "Done", this::onClose));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        scroll = Math.max(0, Math.min(Math.max(0, mods.size() - rows()), scroll - (int) Math.signum(v)));
        return true;
    }

    private int rows() { return Math.max(1, (height - 80) / 22); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF0111114);
        g.drawString(font, "Mods  ·  " + mods.size() + " loaded", width / 2 - 150, 16, 0xFFFFFFFF, false);
        int y = 36;
        for (int i = scroll; i < Math.min(mods.size(), scroll + rows()); i++) {
            var md = mods.get(i).getMetadata();
            panel(g, width / 2 - 150, y, 300, 20, SURFACE, BORDER);
            g.drawString(font, md.getName(), width / 2 - 142, y + 6, TEXT, false);
            String v = md.getVersion().getFriendlyString();
            g.drawString(font, v, width / 2 + 142 - font.width(v), y + 6, MUTED, false);
            y += 22;
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
