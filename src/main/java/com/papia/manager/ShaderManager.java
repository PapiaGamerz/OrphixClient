package com.papia.manager;

import com.papia.model.Profile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Profile-scoped Iris shader pack storage and activation. Packs remain ZIP files. */
public final class ShaderManager {
    private final ProfileManager profiles;

    public ShaderManager(ProfileManager profiles) { this.profiles = profiles; }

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
}
