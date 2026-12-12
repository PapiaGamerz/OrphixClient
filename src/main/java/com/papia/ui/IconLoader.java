package com.papia.ui;

import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;

import javax.imageio.ImageIO;
import javax.imageio.spi.IIORegistry;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Loads remote images (mod icons, gallery pictures) off the FX thread.
 *
 * Modrinth serves most icons as WebP, which JavaFX cannot decode, so images are fetched as
 * bytes and decoded with ImageIO (TwelveMonkeys WebP reader) when JavaFX cannot. Downloads
 * are cached on disk and in memory, retried on temporary failures, and each URL is only
 * downloaded once even when many cards ask for it at the same time.
 */
public final class IconLoader {

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "orphix-icons");
        t.setDaemon(true);
        return t;
    });
    /** Small in-memory cache of decoded images (key = url + size). */
    private static final Map<String, Image> MEMORY = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Image> e) { return size() > 400; }
    };
    private static final Map<String, CompletableFuture<byte[]>> IN_FLIGHT = new ConcurrentHashMap<>();
    private static volatile Path cacheDir;

    static {
        try {   // the shaded jar may lose the ImageIO service file: register the WebP reader directly
            IIORegistry.getDefaultInstance().registerServiceProvider(
                new com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi());
        } catch (Throwable ignored) { }
    }

    private IconLoader() {}

    public static void setCacheDir(Path dir) { cacheDir = dir; }

    /**
     * Loads url scaled to fit size x size (0 = original size) and calls onReady on the FX
     * thread. onReady is not called when the image is missing or broken, so the caller's
     * placeholder simply stays.
     */
    public static void load(String url, double size, Consumer<Image> onReady) {
        if (url == null || url.isBlank() || !url.startsWith("https://") && !url.startsWith("http://")) return;
        String key = url + "@" + (int) size;
        Image cached;
        synchronized (MEMORY) { cached = MEMORY.get(key); }
        if (cached != null) { onReady.accept(cached); return; }
        POOL.execute(() -> {
            try {
                byte[] bytes = bytes(url);
                Image img = decode(bytes, size);
                if (img == null) return;
                synchronized (MEMORY) { MEMORY.put(key, img); }
                Platform.runLater(() -> onReady.accept(img));
            } catch (Exception ignored) {
                // network down or not an image: keep the placeholder
            }
        });
    }

    private static byte[] bytes(String url) throws Exception {
        Path f = cacheFile(url);
        if (f != null && Files.isRegularFile(f) && Files.size(f) > 0) return Files.readAllBytes(f);
        CompletableFuture<byte[]> mine = new CompletableFuture<>();
        CompletableFuture<byte[]> running = IN_FLIGHT.putIfAbsent(url, mine);
        if (running != null) return running.get();
        try {
            byte[] b = download(url);
            if (f != null) {
                Files.createDirectories(f.getParent());
                Path part = f.resolveSibling(f.getFileName() + ".part");
                Files.write(part, b);
                Files.move(part, f, StandardCopyOption.REPLACE_EXISTING);
            }
            mine.complete(b);
            return b;
        } catch (Exception e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            IN_FLIGHT.remove(url);
        }
    }

    private static byte[] download(String url) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create(url))
                        .header("User-Agent", "ORPHIX-Launcher").timeout(Duration.ofSeconds(15)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() == 200 && r.body().length > 0) return r.body();
                if (r.statusCode() == 404 || r.statusCode() == 410) throw new IllegalStateException("missing");
                last = new IllegalStateException("HTTP " + r.statusCode());
            } catch (IllegalStateException missing) {
                throw missing;
            } catch (Exception e) {
                last = e;
            }
            Thread.sleep(400L * (attempt + 1));   // temporary failure: retry
        }
        throw last;
    }

    /** JavaFX first (PNG/JPEG/GIF/BMP), ImageIO for everything else (WebP). */
    static Image decode(byte[] bytes, double size) {
        Image fx = new Image(new ByteArrayInputStream(bytes), size * 2, size * 2, true, true);
        if (!fx.isError() && fx.getWidth() > 0) return fx;
        try {
            BufferedImage bi = ImageIO.read(new ByteArrayInputStream(bytes));
            if (bi == null) return null;
            if (size > 0) bi = scale(bi, (int) Math.round(size * 2));
            WritableImage wi = new WritableImage(bi.getWidth(), bi.getHeight());
            PixelWriter pw = wi.getPixelWriter();
            int[] row = new int[bi.getWidth()];
            for (int y = 0; y < bi.getHeight(); y++) {
                bi.getRGB(0, y, bi.getWidth(), 1, row, 0, bi.getWidth());
                pw.setPixels(0, y, bi.getWidth(), 1, javafx.scene.image.PixelFormat.getIntArgbInstance(), row, 0, bi.getWidth());
            }
            return wi;
        } catch (Exception e) {
            return null;
        }
    }

    private static BufferedImage scale(BufferedImage src, int max) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= max && h <= max) return src;
        double s = (double) max / Math.max(w, h);
        int nw = Math.max(1, (int) (w * s)), nh = Math.max(1, (int) (h * s));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private static Path cacheFile(String url) {
        Path dir = cacheDir;
        if (dir == null) return null;
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return dir.resolve(HexFormat.of().formatHex(h, 0, 16));
        } catch (Exception e) {
            return null;
        }
    }
}
