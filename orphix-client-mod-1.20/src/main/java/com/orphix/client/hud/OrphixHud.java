package com.orphix.client.hud;

import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * ORPHIX HUD.
 *
 * <p>Every movable element lives in {@link HudElements}; this class only decides whether to
 * draw one, works out where the saved layout puts it at the current resolution, and applies
 * the slot's scale. Because the position comes from a fraction of the free space, the same
 * layout is correct maximised, windowed, at any aspect ratio and at any Minecraft GUI Scale.
 */
public class OrphixHud {

    /** Set by the HUD editor so the live HUD does not draw twice while the editor is open. */
    public static boolean editorOpen = false;

    private static boolean lastAttack, lastUse;

    /** Element ids already reported, so a per-frame failure is logged once rather than every frame. */
    private static final java.util.Set<String> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void warnOnce(String id, Throwable t) {
        if (WARNED.add(id))
            OrphixClient.LOG.warn("ORPHIX HUD element '{}' failed to draw; it is skipped this frame", id, t);
    }

    public static void onLeftClick() { HudElements.onLeftClick(); }
    public static void onRightClick() { HudElements.onRightClick(); }

    /** Called from HudRenderCallback every frame. */
    public void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.options.hideGui) return;

        OrphixConfig c = OrphixConfig.get();
        trackClicks(mc);

        if (editorOpen) return;
        boolean inScreen = mc.screen != null;
        for (HudElements.Element el : HudElements.ALL) {
            if (!el.enabled(c)) continue;
            // the info panel stays up in menus; the gameplay read-outs do not
            if (inScreen && !HudElements.INFO.equals(el.id)) continue;
            if (!el.visible(mc)) continue;
            drawElement(g, mc, el, false);
        }
    }

    /**
     * Whether the editor would show a placeholder for this element: it is switched off, or
     * it has nothing real to show right now. Placeholders keep disabled/invisible elements
     * selectable and draggable in the editor instead of vanishing from it.
     */
    public static boolean showingPlaceholder(Minecraft mc, HudElements.Element el) {
        if (!el.enabled(OrphixConfig.get())) return true;
        if (!el.visible(mc)) return true;
        int[] m = el.measure(mc);
        return m[0] <= 0 || m[1] <= 0;
    }

    /** Unscaled size {@link #drawElement} will use for this element (placeholder-aware). */
    public static int[] elementSize(Minecraft mc, HudElements.Element el, boolean forEditor) {
        return forEditor && showingPlaceholder(mc, el) ? el.editorSize(mc) : el.measure(mc);
    }

    /**
     * Draws one element at its saved slot. Shared with the HUD editor's live preview.
     *
     * @return {x, y, scaledWidth, scaledHeight} in GUI pixels, or zeros if nothing was drawn
     */
    public static int[] drawElement(GuiGraphics g, Minecraft mc, HudElements.Element el, boolean forEditor) {
        HudLayout.Slot slot = HudLayout.get().slot(el.id);
        boolean placeholder = forEditor && showingPlaceholder(mc, el);
        int[] size = placeholder ? el.editorSize(mc) : el.measure(mc);
        if (size[0] <= 0 || size[1] <= 0) return new int[] { 0, 0, 0, 0 };

        float s = slot.scale;
        int scaledW = Math.round(size[0] * s), scaledH = Math.round(size[1] * s);
        int screenW = g.guiWidth(), screenH = g.guiHeight();
        int x = HudLayout.place(slot.x, scaledW, screenW, 4);
        int y = HudLayout.place(slot.y, scaledH, screenH, 4);

        g.pose().pushPose();
        try {
            g.pose().translate(x, y, 0);
            g.pose().scale(s, s, 1f);
            if (placeholder) el.drawPlaceholder(g, mc, 0, 0, slot);
            else el.draw(g, mc, 0, 0, slot);
        } catch (Throwable t) {
            // One failing element must not leave the pose stack pushed: everything drawn
            // after it in the same frame would inherit this element's scale, and the
            // scales would compound element by element until the HUD was unreadable.
            warnOnce(el.id, t);
        } finally {
            g.pose().popPose();
        }

        return new int[] { x, y, scaledW, scaledH };
    }

    /**
     * CPS from the attack/use key edges. Sampled once a frame, which is accurate for human
     * clicking rates and costs nothing; it is not a raw input hook.
     */
    private void trackClicks(Minecraft mc) {
        if (mc.screen != null) { lastAttack = false; lastUse = false; return; }
        boolean attack = mc.options.keyAttack.isDown();
        boolean use = mc.options.keyUse.isDown();
        if (attack && !lastAttack) HudElements.onLeftClick();
        if (use && !lastUse) HudElements.onRightClick();
        lastAttack = attack;
        lastUse = use;
    }
}
