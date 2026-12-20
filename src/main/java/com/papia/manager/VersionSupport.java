package com.papia.manager;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The one place that decides whether ORPHIX can run a Minecraft version.
 *
 * <p>Both the profile editor and the mod browser ask this, so they cannot disagree. It is
 * deliberately not a hand-written table of versions: the answer comes from what is actually
 * shipped. {@link OrphixMod} knows which Minecraft versions the bundled client jar was built
 * for, and that is the real limit - a version with no jar cannot run ORPHIX Client, however
 * new it is.
 *
 * <p>A new Mojang release therefore arrives as {@link Level#VANILLA_ONLY} rather than as
 * supported. It can be played, but ORPHIX's own features are not claimed for it until a jar
 * for that version is built and bundled.
 */
public final class VersionSupport {

    /** How well ORPHIX supports a Minecraft version. */
    public enum Level {
        /** ORPHIX Client runs: a bundled jar exists for this version. */
        FULL,
        /** Minecraft runs, but ORPHIX Client has no build for it, so its features are absent. */
        VANILLA_ONLY,
        /** Below the supported range, a snapshot, or a pre-release: not offered at all. */
        UNSUPPORTED
    }

    /** The answer, with a sentence that can be shown to the player. */
    public record Status(Level level, String reason) {
        public boolean playable() { return level != Level.UNSUPPORTED; }
        public boolean orphixClient() { return level == Level.FULL; }
    }

    /** The oldest Minecraft ORPHIX offers at all. */
    public static final int MIN_MAJOR = 1, MIN_MINOR = 20;

    private VersionSupport() {}

    /** Decides what ORPHIX can do with a Minecraft version. */
    public static Status of(String mcVersion) {
        if (mcVersion == null || mcVersion.isBlank())
            return new Status(Level.UNSUPPORTED, "No Minecraft version selected.");

        if (!isStableRelease(mcVersion))
            return new Status(Level.UNSUPPORTED,
                "Snapshots, pre-releases and release candidates are not supported.");

        if (!isAtLeastMinimum(mcVersion))
            return new Status(Level.UNSUPPORTED,
                "ORPHIX supports Minecraft " + MIN_MAJOR + "." + MIN_MINOR + " and newer.");

        // The bundled jar is the real test: without one, ORPHIX Client cannot load.
        if (OrphixMod.supports(mcVersion))
            return new Status(Level.FULL, "ORPHIX Client " + OrphixMod.version() + " runs on this version.");

        return new Status(Level.VANILLA_ONLY,
            "Minecraft " + mcVersion + " runs, but ORPHIX Client has no build for it yet, so "
            + "ORPHIX features (HUD, capes, Fullbright, voice) are unavailable.");
    }

    /** Convenience for the common question. */
    public static boolean playable(String mcVersion) { return of(mcVersion).playable(); }

    /** True when ORPHIX Client itself can run on this version. */
    public static boolean hasOrphixClient(String mcVersion) { return of(mcVersion).orphixClient(); }

    /**
     * True for a plain stable release id.
     *
     * <p>Snapshots look like {@code 25w14a}, pre-releases and candidates carry a suffix, and
     * April Fools' builds carry names. A numeric check alone would let "1.21.2-pre1" pass as
     * the release it is not yet.
     */
    public static boolean isStableRelease(String id) {
        if (id == null || id.isBlank()) return false;
        if (id.contains("-") || id.contains(" ") || id.contains("w")) return false;
        for (String part : id.split("\\.")) {
            if (part.isEmpty()) return false;
            for (int i = 0; i < part.length(); i++)
                if (!Character.isDigit(part.charAt(i))) return false;
        }
        return true;
    }

    /**
     * True when the version is 1.20 or newer.
     *
     * <p>Mojang changed the numbering after 1.21: the releases after it are 26.1, 26.2 and so
     * on, so anything whose first number is not 1 is newer than everything in the 1.x line.
     */
    public static boolean isAtLeastMinimum(String id) {
        String[] parts = id.split("\\.");
        int major;
        try {
            major = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return false;
        }
        if (major != MIN_MAJOR) return major > MIN_MAJOR;
        if (parts.length < 2) return false;
        try {
            return Integer.parseInt(parts[1]) >= MIN_MINOR;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** The Minecraft versions ORPHIX Client itself has a build for, newest first. */
    public static Map<String, String> orphixClientVersions() {
        Map<String, String> out = new LinkedHashMap<>();
        for (String v : OrphixMod.supportedVersions()) out.put(v, OrphixMod.jarFor(v));
        return out;
    }
}
