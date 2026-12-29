package com.orphix.client.hud;

import com.orphix.client.OrphixConfig;
import com.orphix.client.module.Emotes;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix3x2fStack;

/**
 * ORPHIX HUD.
 *
 * <p>Every movable element lives in {@link HudElements}; this class only decides whether to draw
 * one, works out where the saved layout puts it at the current resolution, and applies the slot's
 * scale. Because the position comes from a fraction of the free space, the same layout is correct
 * maximised, windowed, at any aspect ratio and at any Minecraft GUI Scale.
 */
public class OrphixHud implements HudElement {

    /** Set by the HUD editor so the live HUD does not draw twice while the editor is open. */
    public static boolean editorOpen = false;

    private static boolean lastAttack, lastUse;

    /** Element ids already reported, so a per-frame failure is logged once rather than every frame. */
    private static final java.util.Set<String> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void warnOnce(String id, Throwable t) {
        if (WARNED.add(id))
            com.orphix.client.OrphixClient.LOG.warn("ORPHIX HUD element '{}' failed to draw; it is skipped this frame", id, t);
    }

    public static void onLeftClick() { HudElements.onLeftClick(); }
    public static void onRightClick() { HudElements.onRightClick(); }

    @Override
    public void render(GuiGraphics g, net.minecraft.client.DeltaTracker tick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.options.hideGui) return;

        OrphixConfig c = OrphixConfig.get();
        trackClicks(mc);

        if (!editorOpen) {
            boolean inScreen = mc.screen != null;
            for (HudElements.Element el : HudElements.ALL) {
                if (!el.enabled(c)) continue;
                // the info panel stays up in menus; the gameplay read-outs do not
                if (inScreen && !HudElements.INFO.equals(el.id)) continue;
                if (!el.visible(mc)) continue;
                drawElement(g, mc, el, false);
            }
        }

        renderEmotePopup(g, mc);
    }

    /** Draws one element at its saved slot. Shared with the HUD editor's live preview. */
    public static int[] drawElement(GuiGraphics g, Minecraft mc, HudElements.Element el, boolean forEditor) {
        HudLayout.Slot slot = HudLayout.get().slot(el.id);
        int[] size = forEditor ? el.editorSize(mc) : el.measure(mc);
        if (size[0] <= 0 || size[1] <= 0) return new int[] { 0, 0, 0, 0 };

        float s = slot.scale;
        int scaledW = Math.round(size[0] * s), scaledH = Math.round(size[1] * s);
        int screenW = g.guiWidth(), screenH = g.guiHeight();
        int x = HudLayout.place(slot.x, scaledW, screenW, 4);
        int y = HudLayout.place(slot.y, scaledH, screenH, 4);

        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        try {
            pose.translate(x, y);
            pose.scale(s, s);
            if (forEditor && (!el.enabled(OrphixConfig.get()) || !el.visible(mc)
                    || el.measure(mc)[0] <= 0)) {
                String state = !el.enabled(OrphixConfig.get()) ? "OFF - click ON to enable"
                    : mc.player == null ? "join a world to preview"
                    : "nothing to show right now";
                HudElements.drawPlaceholder(g, mc, el, slot, size[0], size[1], state);
            } else {
                el.draw(g, mc, 0, 0, slot);
            }
        } catch (Throwable t) {
            // One failing element must not leave the HUD's matrix pushed: everything drawn after
            // it in the same frame — the crosshair included — would inherit this element's scale,
            // and the scales would compound element by element until the HUD was unreadable.
            warnOnce(el.id, t);
        } finally {
            pose.popMatrix();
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

    private void renderEmotePopup(GuiGraphics g, Minecraft mc) {
        String emote = Emotes.activeEmote();
        if (emote == null) return;

        var font = mc.font;
        float alpha = Emotes.activeAlpha();
        int a = Math.round(alpha * 255);
        int textColor = (a << 24) | 0xFFFFFF;
        int bgColor = (Math.round(alpha * 0x90) << 24) | 0x080818;

        int tw = font.width(emote);
        int cx = g.guiWidth() / 2;
        int y = g.guiHeight() / 2 - 50;

        g.fill(cx - tw / 2 - 10, y - 4, cx + tw / 2 + 10, y + 14, bgColor);
        g.fill(cx - tw / 2 - 10, y - 4, cx - tw / 2 - 8, y + 14, (a << 24) | 0x8B5CF6);
        g.drawString(font, emote, cx - tw / 2, y, textColor, true);
    }
}
