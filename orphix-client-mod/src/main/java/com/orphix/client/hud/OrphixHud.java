package com.orphix.client.hud;

import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ORPHIX HUD.
 *
 * <p>Every movable element lives in {@link HudElements}; this class only decides whether to
 * draw one, works out where the saved layout puts it at the current resolution, and applies
 * the slot's scale. Because the position comes from a fraction of the free space, the same
 * layout is correct maximised, windowed, at any aspect ratio and at any Minecraft GUI Scale.
 */
public class OrphixHud implements HudElement {

    /** Set by the HUD editor so the live HUD does not draw twice while the editor is open. */
    public static boolean editorOpen = false;

    /** Margin kept between an element and the screen edge, in GUI pixels. */
    public static final int MARGIN = 4;

    private static boolean lastAttack, lastUse;

    /** Element ids already reported, so a per-frame failure is logged once rather than every frame. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private static void warnOnce(String id, Throwable t) {
        if (WARNED.add(id))
            OrphixClient.LOG.warn("ORPHIX HUD element '{}' failed to draw; it is skipped this frame", id, t);
    }

    public static void onLeftClick() { HudElements.onLeftClick(); }
    public static void onRightClick() { HudElements.onRightClick(); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        OrphixConfig c = OrphixConfig.get();
        trackClicks(mc);

        if (editorOpen) return;
        boolean inScreen = mc.gui.screen() != null;
        for (HudElements.Element el : HudElements.ALL) {
            if (!el.enabled(c)) continue;
            // the info panel stays up in menus; the gameplay read-outs do not
            if (inScreen && !HudElements.INFO.equals(el.id)) continue;
            if (!el.visible(mc)) continue;
            drawElement(g, mc, el, false);
        }
    }

    /** Draws one element at its saved slot. Shared with the HUD editor's live preview. */
    public static int[] drawElement(GuiGraphicsExtractor g, Minecraft mc, HudElements.Element el,
                                    boolean forEditor) {
        return drawElement(g, mc, el, HudLayout.get().slot(el.id), forEditor,
            0, 0, g.guiWidth(), g.guiHeight());
    }

    /**
     * Draws one element inside a viewport area and returns its on-screen box
     * {x, y, width, height} (scaled). The editor passes the canvas right of its sidebar as
     * the area, so no element is ever hidden under the sidebar while editing; the stored
     * fractions are the same ones gameplay uses against the full screen.
     *
     * @param slot the slot to draw with — the live one, or a dimmed copy for a disabled
     *             element in the editor
     */
    public static int[] drawElement(GuiGraphicsExtractor g, Minecraft mc, HudElements.Element el,
                                    HudLayout.Slot slot, boolean forEditor,
                                    int areaX, int areaY, int areaW, int areaH) {
        int[] size = forEditor ? el.editorSize(mc) : el.measure(mc);
        if (size[0] <= 0 || size[1] <= 0) return new int[] { 0, 0, 0, 0 };

        float s = slot.scale;
        int scaledW = Math.round(size[0] * s), scaledH = Math.round(size[1] * s);
        int x = areaX + HudLayout.place(slot.x, scaledW, areaW, MARGIN);
        int y = areaY + HudLayout.place(slot.y, scaledH, areaH, MARGIN);

        g.pose().pushMatrix();
        try {
            g.pose().scale(s, s);
            // Draw at the scaled-down coordinates so the element lands on (x, y) once the
            // matrix is applied. Rounding here can shift it by at most half a GUI pixel.
            int dx = Math.round(x / s), dy = Math.round(y / s);
            if (forEditor) el.drawEditor(g, mc, dx, dy, slot);
            else el.draw(g, mc, dx, dy, slot);
        } catch (Throwable t) {
            // One failing element must not leave the HUD's matrix pushed: everything drawn
            // after it in the same frame — the crosshair included — would inherit this
            // element's scale, and the scales would compound element by element.
            warnOnce(el.id, t);
        } finally {
            g.pose().popMatrix();
        }

        return new int[] { x, y, scaledW, scaledH };
    }

    /**
     * CPS from the attack/use key edges. Sampled once a frame, which is accurate for human
     * clicking rates and costs nothing; it is not a raw input hook.
     */
    private void trackClicks(Minecraft mc) {
        if (mc.gui.screen() != null) { lastAttack = false; lastUse = false; return; }
        boolean attack = mc.options.keyAttack.isDown();
        boolean use = mc.options.keyUse.isDown();
        if (attack && !lastAttack) HudElements.onLeftClick();
        if (use && !lastUse) HudElements.onRightClick();
        lastAttack = attack;
        lastUse = use;
    }
}
