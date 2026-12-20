package com.orphix.client.cosmetic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.orphix.client.OrphixClient;
import com.orphix.client.OrphixConfig;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Frame-based animation for ORPHIX capes.
 *
 * <p>A cape may ship a description beside it at {@code assets/orphix/capes/<id>.json}:
 *
 * <pre>{@code
 * { "frametime": 2, "frames": ["entity/my_cape", "entity/my_cape_1", ...] }
 * }</pre>
 *
 * <p>{@code frametime} is how many game ticks each frame is held, so the whole cycle lasts
 * {@code frames * frametime} ticks. A cape with no description, or with a single frame, is an
 * ordinary static texture: the fallback is not a special case, it is the same path with one
 * frame in it.
 *
 * <p>The frames are plain textures, so Minecraft's own resource manager loads and frees them.
 * Nothing is uploaded per frame and no GPU memory is allocated while rendering - picking a
 * frame is an array index against the game clock.
 */
public final class CapeAnimation {

    /** One cape's frames, already resolved to textures. */
    private record Animation(List<ClientAsset.Texture> frames, int frametime) {
        ClientAsset.Texture at(long tick) {
            if (frames.size() == 1) return frames.get(0);
            int i = (int) ((tick / Math.max(1, frametime)) % frames.size());
            return frames.get(i);
        }
    }

    /** Read once per cape id; a missing description is remembered too, so it is not re-read. */
    private static final Map<String, Animation> CACHE = new ConcurrentHashMap<>();

    private CapeAnimation() {}

    /**
     * The texture to draw for a cape right now.
     *
     * @param capeId  the cape's id, e.g. {@code orphix_founder}
     * @param fallback the cape's static texture, used when it has no animation or animation
     *                 is turned off
     */
    public static ClientAsset.Texture current(String capeId, ClientAsset.Texture fallback) {
        if (capeId == null) return fallback;
        if (!OrphixConfig.get().capeAnimation) return fallback;

        Animation a = CACHE.computeIfAbsent(capeId, CapeAnimation::load);
        if (a.frames().isEmpty()) return fallback;

        // The game clock, so every player's cape animates together and nothing needs a timer.
        var mc = net.minecraft.client.Minecraft.getInstance();
        long tick = mc.level != null ? mc.level.getGameTime()
            : System.currentTimeMillis() / 50;      // menus and the preview still move
        return a.at(tick);
    }

    /** True when this cape has more than one frame to show. */
    public static boolean isAnimated(String capeId) {
        if (capeId == null) return false;
        return CACHE.computeIfAbsent(capeId, CapeAnimation::load).frames().size() > 1;
    }

    /** Forgets what was read, for a resource reload. */
    public static void reload() { CACHE.clear(); }

    private static Animation load(String capeId) {
        String path = "/assets/orphix/capes/" + capeId + ".json";
        try (InputStream in = CapeAnimation.class.getResourceAsStream(path)) {
            if (in == null) return new Animation(List.of(), 1);   // static cape, nothing to read

            JsonObject o = JsonParser.parseReader(
                new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();

            int frametime = o.has("frametime") ? Math.max(1, o.get("frametime").getAsInt()) : 1;
            if (!o.has("frames") || !o.get("frames").isJsonArray())
                return new Animation(List.of(), frametime);

            JsonArray arr = o.getAsJsonArray("frames");
            List<ClientAsset.Texture> frames = new ArrayList<>(arr.size());
            for (var e : arr) {
                String id = e.getAsString();
                frames.add(new ClientAsset.ResourceTexture(
                    Identifier.fromNamespaceAndPath("orphix", id)));
            }
            OrphixClient.LOG.info("Cape {}: {} frame(s), {} tick(s) each", capeId, frames.size(), frametime);
            return new Animation(List.copyOf(frames), frametime);
        } catch (Exception e) {
            // A broken description must not cost the player their cape.
            OrphixClient.LOG.warn("Could not read the animation for cape {}; showing it static", capeId, e);
            return new Animation(List.of(), 1);
        }
    }
}
