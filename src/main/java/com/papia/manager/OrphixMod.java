package com.papia.manager;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/**
 * The ORPHIX Client Fabric mod ships inside the launcher (resources/orphix-mod/).
 * index.json maps a Minecraft version to the jar built for it, so the mod is only
 * installed where it is known to work.
 */
public final class OrphixMod {

    private static final String DIR = "/orphix-mod/";
    private static JsonObject index;

    private OrphixMod() {}

    private static synchronized JsonObject index() {
        if (index != null) return index;
        try (InputStream in = OrphixMod.class.getResourceAsStream(DIR + "index.json")) {
            index = in == null ? new JsonObject()
                : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            index = new JsonObject();
        }
        return index;
    }

    /** Bundled jar file name for this Minecraft version, or null when ORPHIX Client does not support it. */
    public static String jarFor(String mcVersion) {
        if (mcVersion == null) return null;
        JsonObject jars = index().has("jars") ? index().getAsJsonObject("jars") : new JsonObject();
        if (jars.has(mcVersion)) return jars.get(mcVersion).getAsString();
        // "also" lists extra Minecraft versions a jar is built to run on (e.g. 26.1 -> the 26.1.2 build)
        JsonObject also = index().has("also") ? index().getAsJsonObject("also") : new JsonObject();
        if (also.has(mcVersion)) {
            String key = also.get(mcVersion).getAsString();
            if (jars.has(key)) return jars.get(key).getAsString();
        }
        return null;
    }

    public static boolean supports(String mcVersion) { return jarFor(mcVersion) != null; }

    /** Every Minecraft version a bundled ORPHIX Client jar exists for, newest first. */
    public static java.util.List<String> supportedVersions() {
        JsonObject jars = index().has("jars") ? index().getAsJsonObject("jars") : new JsonObject();
        java.util.List<String> out = new java.util.ArrayList<>(jars.keySet());
        // Newest first, comparing each dotted number rather than the string, so 1.21.11 sorts
        // above 1.21.2 and the 26.x line above all of 1.x.
        out.sort((a, b) -> compareVersions(b, a));
        return out;
    }

    /** Orders two plain release ids. Negative when a is older. */
    static int compareVersions(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length ? parse(x[i]) : 0;
            int yi = i < y.length ? parse(y[i]) : 0;
            if (xi != yi) return Integer.compare(xi, yi);
        }
        return 0;
    }

    private static int parse(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    public static String version() {
        return index().has("version") ? index().get("version").getAsString() : "?";
    }

    /**
     * Puts the bundled ORPHIX Client jar into the mods folder and removes older copies.
     * Returns true when the right jar is installed afterwards.
     */
    public static boolean ensure(String mcVersion, Path modsDir) throws IOException {
        String jar = jarFor(mcVersion);
        if (jar == null) return false;
        Files.createDirectories(modsDir);
        try (Stream<Path> files = Files.list(modsDir)) {
            for (Path f : files.toList()) {
                String n = f.getFileName().toString();
                if (n.startsWith("orphix-client-") && !n.equals(jar) && !n.equals(jar + ".disabled"))
                    Files.deleteIfExists(f);
            }
        }
        Path dest = modsDir.resolve(jar);
        Path disabled = modsDir.resolve(jar + ".disabled");
        byte[] bundled;
        try (InputStream in = OrphixMod.class.getResourceAsStream(DIR + jar)) {
            if (in == null) return false;
            bundled = in.readAllBytes();
        }
        // same file name but different content (a fixed build): replace it; a disabled copy stays disabled
        Path target = Files.exists(disabled) && !Files.exists(dest) ? disabled : dest;
        if (Files.exists(target) && java.util.Arrays.equals(Files.readAllBytes(target), bundled)) return true;
        Path tmp = modsDir.resolve(jar + ".part");
        Files.write(tmp, bundled);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        return true;
    }
}
