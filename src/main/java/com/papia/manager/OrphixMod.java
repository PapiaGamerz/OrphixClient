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
                if (n.regionMatches(true, 0, "orphix-client-", 0, "orphix-client-".length()) && !n.equals(jar) && !n.equals(jar + ".disabled"))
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
