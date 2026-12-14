package com.orphix.client.hud;

import com.orphix.client.OrphixConfig;
import com.orphix.client.module.Zoom;
import com.orphix.client.voice.VoiceHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/** Small, optional ORPHIX HUD: FPS, coordinates, memory and zoom level. */
public class OrphixHud {

    public void render(GuiGraphics g) {
        OrphixConfig c = OrphixConfig.get();
        Minecraft mc = Minecraft.getInstance();
        if (!c.hudEnabled || mc.player == null) return;

        List<String> lines = new ArrayList<>();
        if (c.hudWatermark) lines.add("\ue0f0 " + mc.getUser().getName());
        if (c.hudFps) lines.add("FPS " + mc.getFps());
        if (c.hudCoords) lines.add(String.format("XYZ %d / %d / %d", mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
        if (c.hudMemory) {
            Runtime rt = Runtime.getRuntime();
            lines.add(String.format("MEM %d / %d MB", (rt.totalMemory() - rt.freeMemory()) >> 20, rt.maxMemory() >> 20));
        }
        if (c.hudZoom && Zoom.active()) lines.add(String.format("ZOOM %.1fx", Zoom.displayLevel()));
        if (lines.isEmpty()) return;

        var font = mc.font;
        int lineH = 12, w = 0;
        for (String s : lines) w = Math.max(w, font.width(s));
        int boxW = w + 10, boxH = lines.size() * lineH + 4;
        float scale = (float) c.hudScale;
        int sw = Math.round(g.guiWidth() / scale), sh = Math.round(g.guiHeight() / scale);
        boolean right = c.hudCorner.endsWith("RIGHT"), bottom = c.hudCorner.startsWith("BOTTOM");
        int x = right ? sw - boxW - 4 : 4;
        int y = bottom ? sh - boxH - 4 - (right ? 0 : 0) : 4;

        g.pose().pushPose();
        g.pose().scale(scale, scale, 1f);
        g.fill(x, y, x + boxW, y + boxH, 0x90111114);
        g.fill(x, y, x + 2, y + boxH, 0xFF8B5CF6);
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i);
            g.drawString(font, s, x + 6, y + 3 + i * lineH, s.startsWith("ZOOM") ? 0xFF8B5CF6 : s.startsWith("\ue0f0") ? 0xFFFFFFFF : 0xFFE8E8EC, true);
        }
        g.pose().popPose();

        // voice chat indicator
        if (c.voiceEnabled && mc.screen == null)
            VoiceHud.render(g, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }
}
