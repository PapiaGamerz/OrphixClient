package com.orphix.client.module;

import com.orphix.client.OrphixConfig;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

/**
 * FPS Boost presets: only Minecraft's own video settings are changed (no hardware
 * tweaks). Actual gains depend on the PC; Sodium/Lithium do most of the work.
 *
 * <p>Every preset switches VSync off and lifts the frame cap. Leaving VSync on pins the
 * game to the monitor's refresh rate — on a 60 Hz screen that is a hard 60 FPS no matter
 * what the rest of the preset does, which made the boost look like it did nothing.
 */
public final class FpsPresets {

    public static final String[] NAMES = {"Ultra Low", "Low", "Balanced", "High"};

    private FpsPresets() {}

    public static void apply(Minecraft mc, String name) {
        Options o = mc.options;
        switch (name) {
            case "Ultra Low" -> set(o, 4, 5, 0.5, ParticleStatus.MINIMAL, GraphicsPreset.FAST, CloudStatus.OFF, false, 0, 0);
            case "Low"       -> set(o, 6, 6, 0.75, ParticleStatus.DECREASED, GraphicsPreset.FAST, CloudStatus.OFF, false, 1, 2);
            case "Balanced"  -> set(o, 10, 8, 1.0, ParticleStatus.DECREASED, GraphicsPreset.FANCY, CloudStatus.FAST, true, 2, 4);
            case "High"      -> set(o, 16, 12, 1.25, ParticleStatus.ALL, GraphicsPreset.FANCY, CloudStatus.FANCY, true, 3, 4);
            default -> { return; }
        }
        o.save();
        OrphixConfig.get().preset = name;
        OrphixConfig.get().save();
    }

    /** Vanilla treats the top of the frame-limit slider as "unlimited". */
    private static final int UNLIMITED_FPS = 260;

    private static void set(Options o, int render, int sim, double entity, ParticleStatus particles,
                            GraphicsPreset graphics, CloudStatus clouds, boolean ao, int biomeBlend, int mipmaps) {
        // without this the frame rate stays welded to the monitor's refresh rate
        o.enableVsync().set(false);
        o.framerateLimit().set(UNLIMITED_FPS);
        o.graphicsPreset().set(graphics);
        o.renderDistance().set(render);
        o.simulationDistance().set(sim);
        o.entityDistanceScaling().set(entity);
        o.particles().set(particles);
        o.cloudStatus().set(clouds);
        o.ambientOcclusion().set(ao);
        o.biomeBlendRadius().set(biomeBlend);
        o.mipmapLevels().set(mipmaps);
    }

    /** Suggestion from the memory Java may use and the CPU thread count. */
    public static String recommended() {
        long maxMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        int cpus = Runtime.getRuntime().availableProcessors();
        if (maxMb < 1600 || cpus <= 2) return "Ultra Low";
        if (maxMb < 2600 || cpus <= 4) return "Low";
        if (maxMb >= 4000 && cpus >= 8) return "High";
        return "Balanced";
    }
}
