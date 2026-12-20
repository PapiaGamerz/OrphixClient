package com.papia.manager;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Data packs, per world.
 *
 * <p>A data pack is not a mod: Minecraft loads it from {@code saves/<world>/datapacks}, and a
 * broken or mismatched pack can stop a world from loading at all. So every install here does
 * three things first - it checks the pack declares the world's Minecraft version, it checks the
 * archive really is a data pack by reading {@code pack.mcmeta} out of it, and it copies the
 * world's {@code level.dat} aside as a backup before anything is written.
 */
public final class DataPackManager {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final ProfileManager profiles;
    private final ModrinthClient modrinth;
    private final ContentSearch search;

    public DataPackManager(ProfileManager profiles, ModrinthClient modrinth) {
        this.profiles = profiles;
        this.modrinth = modrinth;
        this.search = new ContentSearch(modrinth);
    }

    /** A world inside one profile's save folder. */
    public record World(String folderName, Path dir, Path dataPacks) {}

    /** An installed data pack archive. */
    public record Installed(String fileName, Path path, long size) {}

    // ── worlds ────────────────────────────────────────────────────────────

    /** The worlds of a profile, newest first, so the list matches the in-game order. */
    public List<World> worlds(String profileName) throws IOException {
        Path saves = profiles.gameDir(profileName).resolve("saves");
        List<World> out = new ArrayList<>();
        if (!Files.isDirectory(saves)) return out;

        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(saves)) {
            for (Path d : dirs) {
                if (!Files.isDirectory(d)) continue;
                if (!Files.isRegularFile(d.resolve("level.dat"))) continue;   // not a world
                out.add(new World(d.getFileName().toString(), d, d.resolve("datapacks")));
            }
        }
        out.sort(Comparator.comparing((World w) -> lastModified(w.dir())).reversed());
        return out;
    }

    public List<Installed> installed(World world) throws IOException {
        List<Installed> out = new ArrayList<>();
        if (!Files.isDirectory(world.dataPacks())) return out;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(world.dataPacks())) {
            for (Path f : files) {
                String n = f.getFileName().toString();
                if (Files.isDirectory(f) || n.toLowerCase().endsWith(".zip"))
                    out.add(new Installed(n, f, Files.isRegularFile(f) ? Files.size(f) : 0));
            }
        }
        out.sort(Comparator.comparing(Installed::fileName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    // ── searching ─────────────────────────────────────────────────────────

    public List<ContentSearch.Hit> find(String query, String mcVersion, int limit) throws Exception {
        return search.search(ContentSearch.Kind.DATAPACK, query, mcVersion, limit);
    }

    // ── installing ────────────────────────────────────────────────────────

    /**
     * Downloads a Modrinth data pack into a world.
     *
     * @param mcVersion the world's Minecraft version; an install is refused when the pack does
     *                  not publish a build for it
     * @return the file name written
     */
    public String install(String idOrSlug, World world, String mcVersion, Consumer<String> status)
            throws Exception {
        JsonObject version = search.bestVersion(idOrSlug, mcVersion, ContentSearch.Kind.DATAPACK);
        if (version == null)
            throw new IOException("That data pack has no release for Minecraft " + mcVersion
                + ", so it was not installed.");

        List<String> missing = search.requiredDependencies(version);

        note(status, "Backing up the world\u2026");
        backup(world);

        Files.createDirectories(world.dataPacks());
        JsonObject file = ModrinthClient.primaryFile(version);
        if (file == null) throw new IOException("That data pack release has no downloadable file.");

        note(status, "Downloading\u2026");
        String name = modrinth.downloadFile(file, world.dataPacks());
        if (name == null) name = file.get("filename").getAsString();   // already present

        Path written = world.dataPacks().resolve(Path.of(name).getFileName().toString());
        if (!isDataPack(written)) {
            Files.deleteIfExists(written);
            throw new IOException("The downloaded archive is not a data pack (no pack.mcmeta); "
                + "it was removed instead of installed.");
        }

        if (!missing.isEmpty())
            note(status, "Installed. This pack also requires " + missing.size()
                + " other pack(s); install those too or it may not work.");
        else
            note(status, "Installed " + written.getFileName());
        return written.getFileName().toString();
    }

    /** Imports a data pack the user already has on disk. */
    public String importArchive(Path source, World world) throws IOException {
        if (!Files.isRegularFile(source))
            throw new IOException("That file does not exist.");
        if (!source.getFileName().toString().toLowerCase().endsWith(".zip"))
            throw new IOException("A data pack has to be a .zip archive.");
        if (!isDataPack(source))
            throw new IOException("That zip is not a data pack: it has no pack.mcmeta.");

        backup(world);
        Files.createDirectories(world.dataPacks());

        String name = source.getFileName().toString();
        Path dest = world.dataPacks().resolve(name).normalize();
        if (!dest.getParent().equals(world.dataPacks().toAbsolutePath().normalize())
                && !dest.getParent().equals(world.dataPacks()))
            throw new IOException("Invalid data pack file name.");

        Files.copy(source, dest, StandardCopyOption.REPLACE_EXISTING);
        return name;
    }

    /** Removes an installed pack, refusing any path outside the world's datapacks folder. */
    public void remove(World world, Path pack) throws IOException {
        Path dir = world.dataPacks().toAbsolutePath().normalize();
        Path target = pack.toAbsolutePath().normalize();
        if (!target.startsWith(dir) || target.equals(dir))
            throw new IOException("Refusing to remove a file outside this world's datapacks folder.");

        backup(world);
        if (Files.isDirectory(target)) deleteTree(target);
        else Files.deleteIfExists(target);
    }

    /** Replaces an installed pack with the newest release for this Minecraft version. */
    public String update(String idOrSlug, World world, String mcVersion, String currentFileName,
                         Consumer<String> status) throws Exception {
        JsonObject version = search.bestVersion(idOrSlug, mcVersion, ContentSearch.Kind.DATAPACK);
        if (version == null)
            throw new IOException("No newer release of that data pack exists for Minecraft " + mcVersion + ".");
        JsonObject file = ModrinthClient.primaryFile(version);
        if (file == null) throw new IOException("That release has no downloadable file.");

        String newName = Path.of(file.get("filename").getAsString()).getFileName().toString();
        if (newName.equals(currentFileName)) {
            note(status, "Already up to date.");
            return currentFileName;
        }

        String installed = install(idOrSlug, world, mcVersion, status);
        if (currentFileName != null && !currentFileName.isBlank() && !currentFileName.equals(installed))
            Files.deleteIfExists(world.dataPacks().resolve(currentFileName));
        return installed;
    }

    // ── safety ────────────────────────────────────────────────────────────

    /**
     * Copies the world's level.dat aside before the datapacks folder is touched. The whole world
     * is not copied: a save can be gigabytes, and level.dat is what a bad pack corrupts.
     */
    public Path backup(World world) throws IOException {
        Path level = world.dir().resolve("level.dat");
        if (!Files.isRegularFile(level)) return null;

        Path dir = world.dir().resolve("orphix-backups");
        Files.createDirectories(dir);
        Path dest = dir.resolve("level.dat." + LocalDateTime.now().format(STAMP));
        Files.copy(level, dest, StandardCopyOption.REPLACE_EXISTING);
        prune(dir, 10);
        return dest;
    }

    /** True when the archive carries the pack.mcmeta that makes it a data pack. */
    static boolean isDataPack(Path zip) {
        if (Files.isDirectory(zip)) return Files.isRegularFile(zip.resolve("pack.mcmeta"));
        if (!Files.isRegularFile(zip)) return false;
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            if (zf.getEntry("pack.mcmeta") != null) return true;
            // some packs are published with one wrapping folder
            var entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String n = e.getName();
                if (n.endsWith("/pack.mcmeta") && n.indexOf('/') == n.length() - "/pack.mcmeta".length())
                    return true;
            }
            return false;
        } catch (IOException e) {
            return false;
        }
    }

    private static void prune(Path dir, int keep) throws IOException {
        List<Path> all = new ArrayList<>();
        try (DirectoryStream<Path> s = Files.newDirectoryStream(dir)) {
            for (Path p : s) if (Files.isRegularFile(p)) all.add(p);
        }
        if (all.size() <= keep) return;
        all.sort(Comparator.comparing(DataPackManager::lastModified));
        for (int i = 0; i < all.size() - keep; i++) Files.deleteIfExists(all.get(i));
    }

    private static void deleteTree(Path root) throws IOException {
        try (var walk = Files.walk(root)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }

    private static long lastModified(Path p) {
        try { return Files.getLastModifiedTime(p).toMillis(); } catch (IOException e) { return 0L; }
    }

    private static void note(Consumer<String> status, String msg) {
        if (status != null) status.accept(msg);
    }
}
