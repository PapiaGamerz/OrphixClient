package com.papia.ui;

import com.papia.model.SavedAccount;
import javafx.scene.image.*;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;

/** Skin validation, local storage and 2D rendering helpers. */
public final class SkinTools {

    private SkinTools() {}

    /** A validated skin, always normalized to 64x64. */
    public static final class Skin {
        public final Image image;
        public final boolean slim;
        public Skin(Image image, boolean slim) { this.image = image; this.slim = slim; }
    }

    // ── Storage ───────────────────────────────────────────────────────────────

    public static Path skinFile(MainWindow mw, SavedAccount a) {
        String safe = String.valueOf(a.id).replaceAll("[^A-Za-z0-9_.-]", "_");
        return mw.pm.getDataRoot().resolve("skins").resolve(safe + ".png");
    }

    public static boolean hasSaved(MainWindow mw, SavedAccount a) {
        return Files.isRegularFile(skinFile(mw, a));
    }

    public static long stamp(MainWindow mw, SavedAccount a) {
        try {
            Path f = skinFile(mw, a);
            return Files.isRegularFile(f) ? Files.getLastModifiedTime(f).toMillis() : 0;
        } catch (Exception e) { return 0; }
    }

    public static Skin loadSaved(MainWindow mw, SavedAccount a) {
        Path f = skinFile(mw, a);
        if (!Files.isRegularFile(f)) return null;
        try {
            Boolean slim = readModel(f);
            return read(f.toFile(), slim);
        } catch (Exception e) { return null; }
    }

    public static void save(MainWindow mw, SavedAccount a, File src) throws IOException {
        save(mw, a, src, read(src).slim);
    }

    /** Save a normalized 64x64 skin and the explicitly selected player model. */
    public static void save(MainWindow mw, SavedAccount a, File src, boolean slim) throws IOException {
        Skin skin = read(src, slim);
        Path dest = skinFile(mw, a);
        Files.createDirectories(dest.getParent());
        Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
        Files.write(tmp, encodeNormalized(skin));
        replace(tmp, dest);
        Path model = modelFile(dest);
        Path modelTmp = model.resolveSibling(model.getFileName() + ".part");
        Files.writeString(modelTmp, slim ? "slim" : "classic");
        replace(modelTmp, model);
    }

    /** Encode the validated, normalized skin as a standard 64x64 PNG. */
    public static byte[] encodeNormalized(File src, boolean slim) throws IOException {
        return encodeNormalized(read(src, slim));
    }

    private static byte[] encodeNormalized(Skin skin) throws IOException {
        java.awt.image.BufferedImage png = new java.awt.image.BufferedImage(
            64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        PixelReader pixels = skin.image.getPixelReader();
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++) png.setRGB(x, y, pixels.getArgb(x, y));
        try (java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            if (!javax.imageio.ImageIO.write(png, "PNG", out))
                throw new IOException("Could not encode the skin PNG.");
            return out.toByteArray();
        }
    }

    public static void reset(MainWindow mw, SavedAccount a) throws IOException {
        Path skin = skinFile(mw, a);
        Files.deleteIfExists(skin);
        Files.deleteIfExists(modelFile(skin));
    }

    private static Path modelFile(Path skin) {
        return skin.resolveSibling(skin.getFileName() + ".model");
    }

    private static Boolean readModel(Path skin) throws IOException {
        Path model = modelFile(skin);
        if (!Files.isRegularFile(model)) return null;
        try {
            String value = Files.readString(model).trim();
            if ("slim".equalsIgnoreCase(value)) return true;
            if ("classic".equalsIgnoreCase(value)) return false;
            return null;
        } catch (IOException ignored) { return null; }
    }

    private static void replace(Path from, Path to) throws IOException {
        try { Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ── Online skins ──────────────────────────────────────────────────────────

    /** Default skin for new and offline accounts (Steve, served by Mojang's texture server). */
    private static final String STEVE_URL =
        "https://textures.minecraft.net/texture/1a4af718455d4aab528e7a61f86fa25e6a369d1768dcb13f7df319a713eb810b";

    /**
     * The skin to show for an account: a skin chosen in ORPHIX first, then the skin on the
     * Microsoft account (downloaded from Mojang's public profile and cached), then Steve.
     * Does network I/O: call off the FX thread. Never returns null unless all sources fail.
     */
    public static Skin resolve(MainWindow mw, SavedAccount a) {
        if (a != null) {
            Skin custom = loadSaved(mw, a);
            if (custom != null) return custom;
            if (a.isMicrosoft() && a.uuid != null && !a.uuid.isBlank()) {
                Skin ms = mojang(mw, a.uuid);
                if (ms != null) return ms;
            }
            // An Ely.by account has its skin on Ely.by, not on Mojang's servers. Without this
            // every Ely.by player was shown Steve however their account actually looks.
            if (a.isElyBy() && a.username != null && !a.username.isBlank()) {
                Skin ely = elyBy(a.username);
                if (ely != null) return ely;
            }
        }
        return steve(mw);
    }

    /**
     * Crops the head out of a skin, hat layer included, scaled up without smoothing.
     *
     * <p>Ely.by serves skins but renders no avatars, and the Mojang-backed head renderers only
     * know Mojang nicknames, so an Ely.by-only account had nothing to show. The head is the
     * 8x8 block at (8,8) with the hat overlaid from (40,8).
     */
    public static Image headFromSkin(Image skin, int px) {
        if (skin == null || skin.isError()) return null;
        PixelReader pr = skin.getPixelReader();
        if (pr == null) return null;

        // Skins are 64 wide; a 64x32 legacy skin still has the head in the same place.
        double scale = skin.getWidth() / 64.0;
        if (scale <= 0) return null;
        int s8 = (int) Math.round(8 * scale);

        WritableImage head = new WritableImage(s8, s8);
        PixelWriter pw = head.getPixelWriter();
        int hx = (int) Math.round(8 * scale), hy = (int) Math.round(8 * scale);
        int ox = (int) Math.round(40 * scale);

        for (int y = 0; y < s8; y++) {
            for (int x = 0; x < s8; x++) {
                javafx.scene.paint.Color base = pr.getColor(hx + x, hy + y);
                // The hat layer sits on top wherever it is not transparent.
                if (ox + x < skin.getWidth()) {
                    javafx.scene.paint.Color hat = pr.getColor(ox + x, hy + y);
                    if (hat.getOpacity() > 0.1) base = hat;
                }
                pw.setColor(x, y, base);
            }
        }
        return upscale(head, Math.max(1, px / s8));
    }

    /** The head Ely.by holds for a nickname, ready for an avatar, or null. */
    public static Image elyByHead(String username, int px) {
        Skin s = elyBy(username);
        return s == null ? null : headFromSkin(s.image, px);
    }

    /** The skin Ely.by holds for a nickname, with its model, or null when there is none. */
    public static Skin elyBy(String username) {
        try {
            com.papia.manager.ElyBySkins.Textures t =
                com.papia.manager.ElyBySkins.fetch(username, false);
            if (t == null || t.skinUrl() == null) return null;
            Image img = new Image(t.skinUrl(), false);
            if (img.isError()) return null;
            // Ely.by can serve a legacy 64x32 (or HD) sheet; the viewer samples a
            // 64x64 layout, so normalize instead of handing it raw pixels whose left
            // limbs would sample outside the image.
            Image norm = normalizeExternal(img);
            return norm == null ? null : new Skin(norm, t.slim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Skin of a Microsoft account from sessionserver (public, no token); cached for offline use. */
    public static Skin mojang(MainWindow mw, String uuid) {
        String id = uuid.replace("-", "").replaceAll("[^A-Za-z0-9]", "");
        Path cache = mw.pm.getDataRoot().resolve("skins").resolve("mojang-" + id + ".png");
        try {
            com.google.gson.JsonObject o = com.papia.util.HttpUtil.fetchJson(
                "https://sessionserver.mojang.com/session/minecraft/profile/" + id).getAsJsonObject();
            for (var el : o.getAsJsonArray("properties")) {
                var prop = el.getAsJsonObject();
                if (!"textures".equals(prop.get("name").getAsString())) continue;
                String decoded = new String(java.util.Base64.getDecoder().decode(prop.get("value").getAsString()),
                    java.nio.charset.StandardCharsets.UTF_8);
                var tex = com.google.gson.JsonParser.parseString(decoded).getAsJsonObject().getAsJsonObject("textures");
                if (tex == null || !tex.has("SKIN")) return steve(mw);   // the account uses a default skin
                var skinObj = tex.getAsJsonObject("SKIN");
                String url = skinObj.get("url").getAsString().replace("http://", "https://");
                download(url, cache);
                // The profile says which model the account uses; the pixel heuristic
                // alone misreads slim skins with painted sleeves. Remember it beside
                // the cached PNG so the offline fallback keeps the right arm width.
                boolean slim = skinObj.has("metadata") && skinObj.get("metadata").isJsonObject()
                    && "slim".equals(skinObj.getAsJsonObject("metadata").has("model")
                        ? skinObj.getAsJsonObject("metadata").get("model").getAsString() : "");
                Files.writeString(cache.resolveSibling(cache.getFileName() + ".model"),
                    slim ? "slim" : "classic");
            }
        } catch (Exception ignored) {
            // offline or rate limited: fall back to the last cached copy
        }
        try {
            if (!Files.isRegularFile(cache)) return null;
            return read(cache.toFile(), readModel(cache));
        } catch (Exception e) { return null; }
    }

    public static Skin steve(MainWindow mw) {
        Path cache = mw.pm.getDataRoot().resolve("skins").resolve("default-steve.png");
        try {
            if (!Files.isRegularFile(cache)) download(STEVE_URL, cache);
            return read(cache.toFile());
        } catch (Exception e) { return null; }
    }

    private static void download(String url, Path dest) throws IOException {
        Files.createDirectories(dest.getParent());
        Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
        try (var in = java.net.URI.create(url).toURL().openStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        read(tmp.toFile());   // validates before replacing the cached copy
        Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
    }

    // ── Validation ────────────────────────────────────────────────────────────

    /** Reads and validates a skin file. Throws IOException with a readable message. */
    public static Skin read(File f) throws IOException {
        return read(f, null);
    }

    /** Read a skin, optionally overriding the PNG's heuristic Classic/Slim detection. */
    public static Skin read(File f, Boolean slimOverride) throws IOException {
        if (f == null || !f.isFile()) throw new IOException("File not found.");
        if (f.length() > 2_000_000) throw new IOException("File is too large to be a skin.");

        byte[] b = Files.readAllBytes(f.toPath());
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        if (b.length < 8) throw new IOException("This is not a PNG file.");
        for (int i = 0; i < 8; i++)
            if (b[i] != sig[i]) throw new IOException("This is not a PNG file.");

        Image img = new Image(new ByteArrayInputStream(b));
        if (img.isError()) throw new IOException("Could not read this PNG.");

        int w = (int) img.getWidth(), h = (int) img.getHeight();
        if (w != 64 || (h != 64 && h != 32))
            throw new IOException("Invalid size " + w + "x" + h
                + ". A Minecraft skin must be 64x64 (or old 64x32).");

        Image norm = normalize(img, h);
        PixelReader pr = norm.getPixelReader();

        // Head must contain visible pixels
        boolean headVisible = false;
        for (int y = 8; y < 16 && !headVisible; y++)
            for (int x = 8; x < 16; x++)
                if ((pr.getArgb(x, y) >>> 24) != 0) { headVisible = true; break; }
        if (!headVisible) throw new IOException("Invalid skin: the head area is empty.");

        // Slim (Alex) arms: the 4th arm column is fully transparent
        boolean slim = false;
        if (h == 64) {
            boolean r = true, l = true;
            for (int y = 20; y < 32; y++) {
                if ((pr.getArgb(47, y) >>> 24) != 0) r = false;
                // Left arm front is x 36..39; x 55 is the left *sleeve*, so checking
                // it made slim skins with painted sleeves read as classic.
                if ((pr.getArgb(39, y) >>> 24) != 0) l = false;
            }
            slim = r && l;
        }
        return new Skin(norm, slimOverride == null ? slim : slimOverride);
    }

    /** Converts old 64x32 skins to 64x64 (mirrors right limbs onto left limbs). */
    private static Image normalize(Image img, int h) {
        PixelReader pr = img.getPixelReader();
        WritableImage out = new WritableImage(64, 64);
        PixelWriter pw = out.getPixelWriter();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < 64; x++)
                pw.setArgb(x, y, pr.getArgb(x, y));

        if (h == 32) {
            // left leg (16,48) <- right leg (0,16)
            flip(pr, pw, 4, 16, 4, 4, 20, 48);
            flip(pr, pw, 8, 16, 4, 4, 24, 48);
            flip(pr, pw, 8, 20, 4, 12, 16, 52);
            flip(pr, pw, 4, 20, 4, 12, 20, 52);
            flip(pr, pw, 0, 20, 4, 12, 24, 52);
            flip(pr, pw, 12, 20, 4, 12, 28, 52);
            // left arm (32,48) <- right arm (40,16)
            flip(pr, pw, 44, 16, 4, 4, 36, 48);
            flip(pr, pw, 48, 16, 4, 4, 40, 48);
            flip(pr, pw, 48, 20, 4, 12, 32, 52);
            flip(pr, pw, 44, 20, 4, 12, 36, 52);
            flip(pr, pw, 40, 20, 4, 12, 40, 52);
            flip(pr, pw, 52, 20, 4, 12, 44, 52);
        }
        return out;
    }

    /**
     * Normalizes a skin image fetched from a service to 64x64, or null when it is not
     * a skin sheet at all (wrong proportions), so callers fall back gracefully instead
     * of rendering garbage. HD sheets (whole multiples of 64) are sampled down.
     */
    public static Image normalizeExternal(Image img) {
        if (img == null || img.isError() || img.getPixelReader() == null) return null;
        int w = (int) img.getWidth(), h = (int) img.getHeight();
        if (w < 64 || w % 64 != 0 || (h != w && h != w / 2)) return null;
        int k = w / 64;
        if (k == 1) return normalize(img, h);
        PixelReader pr = img.getPixelReader();
        WritableImage small = new WritableImage(64, h / k);
        PixelWriter pw = small.getPixelWriter();
        for (int y = 0; y < h / k; y++)
            for (int x = 0; x < 64; x++)
                pw.setArgb(x, y, pr.getArgb(x * k, y * k));
        return normalize(small, h / k);
    }

    private static void flip(PixelReader pr, PixelWriter pw,
                             int sx, int sy, int w, int h, int dx, int dy) {
        for (int j = 0; j < h; j++)
            for (int i = 0; i < w; i++)
                pw.setArgb(dx + (w - 1 - i), dy + j, pr.getArgb(sx + i, sy + j));
    }

    // ── Cosmetic preview placement ────────────────────────────────────────────
    // Saved per cosmetic id (the cape), so each cape keeps its own placement in the
    // wardrobe/home/looks previews. This is preview placement only: the game mod
    // renders the cape at the standard position regardless.

    private static Path cosmeticFile(MainWindow mw, String cosmeticId) {
        String safe = String.valueOf(cosmeticId).replaceAll("[^A-Za-z0-9_.-]", "_");
        return mw.pm.getDataRoot().resolve("cosmetics").resolve(safe + ".properties");
    }

    public static SkinViewer.CosmeticTransform loadCosmeticTransform(MainWindow mw, String cosmeticId) {
        SkinViewer.CosmeticTransform t = new SkinViewer.CosmeticTransform();
        if (cosmeticId == null || cosmeticId.isBlank()) return t;
        Path f = cosmeticFile(mw, cosmeticId);
        if (!Files.isRegularFile(f)) return t;
        try (var in = Files.newInputStream(f)) {
            java.util.Properties p = new java.util.Properties();
            p.load(in);
            t.x = num(p, "x"); t.y = num(p, "y"); t.z = num(p, "z");
            t.rotX = num(p, "rotX"); t.rotY = num(p, "rotY"); t.rotZ = num(p, "rotZ");
            t.scale = p.containsKey("scale") ? num(p, "scale") : 1.0;
        } catch (Exception ignored) {
            return new SkinViewer.CosmeticTransform();
        }
        return t.clamped();
    }

    public static void saveCosmeticTransform(MainWindow mw, String cosmeticId,
                                             SkinViewer.CosmeticTransform transform) throws IOException {
        if (cosmeticId == null || cosmeticId.isBlank()) return;
        Path f = cosmeticFile(mw, cosmeticId);
        SkinViewer.CosmeticTransform t = transform.clamped();
        boolean standard = t.x == 0 && t.y == 0 && t.z == 0
            && t.rotX == 0 && t.rotY == 0 && t.rotZ == 0 && t.scale == 1.0;
        if (standard) { Files.deleteIfExists(f); return; }
        Files.createDirectories(f.getParent());
        java.util.Properties p = new java.util.Properties();
        p.setProperty("x", Double.toString(t.x));
        p.setProperty("y", Double.toString(t.y));
        p.setProperty("z", Double.toString(t.z));
        p.setProperty("rotX", Double.toString(t.rotX));
        p.setProperty("rotY", Double.toString(t.rotY));
        p.setProperty("rotZ", Double.toString(t.rotZ));
        p.setProperty("scale", Double.toString(t.scale));
        Path tmp = f.resolveSibling(f.getFileName() + ".part");
        try (var out = Files.newOutputStream(tmp)) { p.store(out, "ORPHIX cosmetic preview placement"); }
        replace(tmp, f);
    }

    private static double num(java.util.Properties p, String key) {
        try { return Double.parseDouble(p.getProperty(key, "0")); }
        catch (Exception e) { return 0; }
    }

    // ── Image helpers ─────────────────────────────────────────────────────────

    /** Nearest-neighbour upscale (keeps pixels crisp). */
    public static Image upscale(Image src, int k) {
        int w = (int) src.getWidth(), h = (int) src.getHeight();
        PixelReader pr = src.getPixelReader();
        WritableImage out = new WritableImage(w * k, h * k);
        PixelWriter pw = out.getPixelWriter();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int argb = pr.getArgb(x, y);
                for (int ky = 0; ky < k; ky++)
                    for (int kx = 0; kx < k; kx++)
                        pw.setArgb(x * k + kx, y * k + ky, argb);
            }
        return out;
    }

    /** Copy with alpha forced to 255 (base layers ignore transparency in-game). */
    public static Image opaque(Image src) {
        int w = (int) src.getWidth(), h = (int) src.getHeight();
        PixelReader pr = src.getPixelReader();
        WritableImage out = new WritableImage(w, h);
        PixelWriter pw = out.getPixelWriter();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                pw.setArgb(x, y, pr.getArgb(x, y) | 0xFF000000);
        return out;
    }

    /**
     * Render one front-facing body part as a transparent pixel-art image.
     * Part names: head, body, rightArm, leftArm, rightLeg, leftLeg.
     * Used by the animated home-page skin preview so limbs can swing separately.
     */
    public static Image renderPart(Skin skin, String part, int scale) {
        if (skin == null || scale < 1) throw new IllegalArgumentException("Invalid skin or scale.");
        PixelReader src = skin.image.getPixelReader();

        int width;
        int height = 12;
        int sx, sy, overlayX, overlayY;
        boolean baseOpaque = true;

        switch (part) {
            case "head" -> {
                width = 8; height = 8;
                sx = 8; sy = 8; overlayX = 40; overlayY = 8;
            }
            case "body" -> {
                width = 8;
                sx = 20; sy = 20; overlayX = 20; overlayY = 36;
            }
            case "rightArm" -> {
                width = skin.slim ? 3 : 4;
                sx = 44; sy = 20; overlayX = 44; overlayY = 36;
            }
            case "leftArm" -> {
                width = skin.slim ? 3 : 4;
                sx = 36; sy = 52; overlayX = 52; overlayY = 52;
            }
            case "rightLeg" -> {
                width = 4;
                sx = 4; sy = 20; overlayX = 4; overlayY = 36;
            }
            case "leftLeg" -> {
                width = 4;
                sx = 20; sy = 52; overlayX = 4; overlayY = 52;
            }
            default -> throw new IllegalArgumentException("Unknown skin part: " + part);
        }

        WritableImage out = new WritableImage(width * scale, height * scale);
        PixelWriter dst = out.getPixelWriter();

        blit(src, dst, sx, sy, width, height, 0, 0, scale, baseOpaque);
        blit(src, dst, overlayX, overlayY, width, height, 0, 0, scale, false);
        return out;
    }

    // ── 2D front render (used on the home page) ───────────────────────────────

    public static Image renderFront(Skin skin, int s) {
        PixelReader src = skin.image.getPixelReader();
        WritableImage out = new WritableImage(16 * s, 32 * s);
        PixelWriter dst = out.getPixelWriter();
        int aw = skin.slim ? 3 : 4;
        int rax = skin.slim ? 1 : 0;

        // base layers
        blit(src, dst, 8, 8, 8, 8, 4, 0, s, true);       // head
        blit(src, dst, 20, 20, 8, 12, 4, 8, s, true);    // body
        blit(src, dst, 44, 20, aw, 12, rax, 8, s, true); // right arm
        blit(src, dst, 36, 52, aw, 12, 12, 8, s, true);  // left arm
        blit(src, dst, 4, 20, 4, 12, 4, 20, s, true);    // right leg
        blit(src, dst, 20, 52, 4, 12, 8, 20, s, true);   // left leg
        // overlay layers
        blit(src, dst, 40, 8, 8, 8, 4, 0, s, false);
        blit(src, dst, 20, 36, 8, 12, 4, 8, s, false);
        blit(src, dst, 44, 36, aw, 12, rax, 8, s, false);
        blit(src, dst, 52, 52, aw, 12, 12, 8, s, false);
        blit(src, dst, 4, 36, 4, 12, 4, 20, s, false);
        blit(src, dst, 4, 52, 4, 12, 8, 20, s, false);
        return out;
    }

    private static void blit(PixelReader src, PixelWriter dst,
                             int sx, int sy, int w, int h,
                             int dx, int dy, int s, boolean opaque) {
        for (int j = 0; j < h; j++)
            for (int i = 0; i < w; i++) {
                int argb = src.getArgb(sx + i, sy + j);
                if (opaque) argb |= 0xFF000000;
                else if ((argb >>> 24) == 0) continue;
                for (int ky = 0; ky < s; ky++)
                    for (int kx = 0; kx < s; kx++)
                        dst.setArgb((dx + i) * s + kx, (dy + j) * s + ky, argb);
            }
    }
}
