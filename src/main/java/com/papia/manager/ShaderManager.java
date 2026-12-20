package com.papia.manager;

import com.google.gson.JsonObject;
import com.papia.model.Profile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/**
 * Profile-scoped Iris shader pack storage, activation and downloading. Packs remain ZIP files.
 *
 * <p>Downloads come from Modrinth, which needs no API key, and are filtered to the profile's own
 * Minecraft version. A downloaded archive is opened and checked for the {@code shaders} folder
 * that Iris loads before it is kept, so a zip that is not a shader pack is deleted rather than
 * left in the folder where it would show up as a broken entry in Iris.
 */
public final class ShaderManager {
    private final ProfileManager profiles;
    private ModrinthClient modrinth;
    private ContentSearch search;

    public ShaderManager(ProfileManager profiles) { this.profiles = profiles; }

    /** Gives this manager the ability to search and download; without it only local packs work. */
    public ShaderManager withDownloads(ModrinthClient client) {
        this.modrinth = client;
        this.search = new ContentSearch(client);
        return this;
    }

    public boolean canDownload() { return search != null; }

    public Path shaderpacks(Profile profile) throws IOException {
        Path dir = profiles.gameDir(profile.getName()).resolve("shaderpacks");
        Files.createDirectories(dir);
        return dir;
    }

    public List<Path> list(Profile profile) throws IOException {
        Path dir = shaderpacks(profile);
        try (var paths = Files.list(dir)) {
            return paths.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                .sorted(Comparator.comparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                .toList();
        }
    }

    public Path importZip(Profile profile, Path source) throws IOException {
        if (source == null || !Files.isRegularFile(source) || !source.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
            throw new IOException("Choose a shader pack ZIP file.");
        boolean hasShaders = false;
        try (ZipFile zip = new ZipFile(source.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName().replace('\\', '/');
                if (name.equals("shaders/") || name.startsWith("shaders/")) { hasShaders = true; break; }
                if (name.endsWith("/shaders/") || name.contains("/shaders/")) { hasShaders = true; break; }
            }
        } catch (IOException e) { throw new IOException("The selected file is not a readable shader ZIP.", e); }
        if (!hasShaders) throw new IOException("This ZIP does not contain a shader pack shaders/ directory.");
        Path destination = shaderpacks(profile).resolve(source.getFileName().toString()).normalize();
        if (!destination.getParent().equals(shaderpacks(profile))) throw new IOException("Invalid shader pack filename.");
        Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING);
        return destination;
    }

    public String active(Profile profile) throws IOException {
        Path options = profiles.gameDir(profile.getName()).resolve("options.txt");
        if (!Files.exists(options)) return "";
        for (String line : Files.readAllLines(options, StandardCharsets.UTF_8))
            if (line.startsWith("shaderPack:")) return line.substring("shaderPack:".length()).trim();
        return "";
    }

    public void select(Profile profile, String pack) throws IOException {
        Path game = profiles.gameDir(profile.getName());
        Files.createDirectories(game);
        Path options = game.resolve("options.txt");
        List<String> lines = Files.exists(options)
            ? new ArrayList<>(Files.readAllLines(options, StandardCharsets.UTF_8)) : new ArrayList<>();
        boolean found = false;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith("shaderPack:")) {
                lines.set(i, "shaderPack:" + (pack == null ? "" : pack)); found = true;
            }
        }
        if (!found) lines.add("shaderPack:" + (pack == null ? "" : pack));
        Files.write(options, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    public void remove(Profile profile, Path pack) throws IOException {
        Path dir = shaderpacks(profile).toAbsolutePath().normalize();
        Path file = pack.toAbsolutePath().normalize();
        if (!dir.equals(file.getParent()) || !file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
            throw new IOException("Refusing to remove a file outside this profile's shaderpacks folder.");
        if (file.getFileName().toString().equalsIgnoreCase(active(profile))) select(profile, "");
        Files.deleteIfExists(file);
    }

    // ── downloading ─────────────────────────────────────────

    /** Searches Modrinth for shader packs that publish a build for this Minecraft version. */
    public List<ContentSearch.Hit> find(String query, String mcVersion, int limit) throws Exception {
        if (search == null) throw new IOException("Shader downloading is not available.");
        return search.search(ContentSearch.Kind.SHADER, query, mcVersion, limit);
    }

    /**
     * Downloads a shader pack into the profile's shaderpacks folder.
     *
     * @param onProgress receives short status lines; may be null
     * @return the file name written
     */
    public String install(String idOrSlug, Profile profile, java.util.function.Consumer<String> onProgress)
            throws Exception {
        if (search == null || modrinth == null)
            throw new IOException("Shader downloading is not available.");

        String mc = profile.getVersion();
        JsonObject version = search.bestVersion(idOrSlug, mc, ContentSearch.Kind.SHADER);
        if (version == null)
            throw new IOException("That shader pack has no release for Minecraft " + mc
                + ", so it was not installed.");

        JsonObject file = ModrinthClient.primaryFile(version);
        if (file == null) throw new IOException("That shader release has no downloadable file.");

        if (onProgress != null) onProgress.accept("Downloading\u2026");
        Path dir = shaderpacks(profile);
        String name = modrinth.downloadFile(file, dir);
        if (name == null) name = file.get("filename").getAsString();

        Path written = dir.resolve(Path.of(name).getFileName().toString());
        if (!isShaderPack(written)) {
            Files.deleteIfExists(written);
            throw new IOException("The downloaded archive is not a shader pack; it was removed.");
        }

        if (onProgress != null) onProgress.accept("Installed " + written.getFileName());
        return written.getFileName().toString();
    }

    /** Downloads the newest build and drops the old file once the new one is verified. */
    public String update(String idOrSlug, Profile profile, String currentFileName,
                         java.util.function.Consumer<String> onProgress) throws Exception {
        String installed = install(idOrSlug, profile, onProgress);
        if (currentFileName != null && !currentFileName.isBlank()
                && !currentFileName.equalsIgnoreCase(installed)) {
            boolean wasActive = currentFileName.equalsIgnoreCase(active(profile));
            Files.deleteIfExists(shaderpacks(profile).resolve(currentFileName));
            if (wasActive) select(profile, installed);
        }
        return installed;
    }

    /**
     * True when the zip really is a shader pack: Iris loads a pack by its {@code shaders}
     * folder, so an archive without one is not one, whatever it is named.
     */
    static boolean isShaderPack(Path zip) {
        if (!Files.isRegularFile(zip)) return false;
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                String n = entries.nextElement().getName().replace('\\', '/');
                if (n.equals("shaders/") || n.startsWith("shaders/")) return true;
                int slash = n.indexOf('/');
                if (slash > 0 && n.startsWith("shaders/", slash + 1)) return true;
            }
            return false;
        } catch (IOException e) {
            return false;
        }
    }
}
