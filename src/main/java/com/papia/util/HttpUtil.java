package com.papia.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.*;
import java.util.function.Consumer;

public class HttpUtil {

    private static final String UA = "ORPHIX/" + LauncherConfig.VERSION;

    /** Fetch a URL and return parsed JSON root element. Follows redirects. */
    /** Raw bytes of a URL, for responses that are not a JSON object (e.g. a JSON array). */
    public static byte[] fetchBytes(String urlStr) throws IOException {
        HttpURLConnection conn = open(urlStr);
        try (InputStream in = conn.getInputStream()) {
            return in.readAllBytes();
        } finally {
            conn.disconnect();
        }
    }

    public static JsonElement fetchJson(String urlStr) throws IOException {
        HttpURLConnection conn = open(urlStr);
        try (InputStream in = conn.getInputStream();
             InputStreamReader reader = new InputStreamReader(in)) {
            return JsonParser.parseReader(reader);
        } finally {
            conn.disconnect();
        }
    }

    /**
     * Download a URL to a file, reporting progress via onProgress (0.0 – 1.0).
     * Follows up to 8 redirects.
     */
    public static void download(String urlStr, Path dest, Consumer<Double> onProgress) throws IOException {
        HttpURLConnection conn = open(urlStr);
        long total = conn.getContentLengthLong();
        Files.createDirectories(dest.getParent());
        // write to a temp file first: an interrupted download must never look complete
        Path part = dest.resolveSibling(dest.getFileName() + ".part");
        try (InputStream in = conn.getInputStream();
             OutputStream out = Files.newOutputStream(part)) {
            byte[] buf = new byte[8192];
            long received = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                received += n;
                if (total > 0 && onProgress != null) {
                    onProgress.accept((double) received / total);
                }
            }
            if (total > 0 && received != total)
                throw new IOException("Incomplete download from " + urlStr);
        } catch (IOException e) {
            Files.deleteIfExists(part);
            throw e;
        } finally {
            conn.disconnect();
        }
        Files.move(part, dest, StandardCopyOption.REPLACE_EXISTING);
    }
    // Add these to HttpUtil.java

public record HttpResponse(int status, String body) {}

public static HttpResponse postJson(String url, String json) throws Exception {
    var client = java.net.http.HttpClient.newHttpClient();
    var request = java.net.http.HttpRequest.newBuilder()
        .uri(java.net.URI.create(url))
        .header("Content-Type", "application/json")
        .header("Accept", "application/json")
        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(json))
        .build();
    var response = client.send(request,
        java.net.http.HttpResponse.BodyHandlers.ofString());
    return new HttpResponse(response.statusCode(), response.body());
}

public static HttpResponse getWithAuth(String url, String token) throws Exception {
    var client = java.net.http.HttpClient.newHttpClient();
    var request = java.net.http.HttpRequest.newBuilder()
        .uri(java.net.URI.create(url))
        .header("Authorization", "Bearer " + token)
        .GET()
        .build();
    var response = client.send(request,
        java.net.http.HttpResponse.BodyHandlers.ofString());
    return new HttpResponse(response.statusCode(), response.body());
}

    // ── Internal: open connection following redirects ─────────────────────────
    private static HttpURLConnection open(String urlStr) throws IOException {
        for (int redirects = 0; redirects < 8; redirects++) {
            URL url = new URL(urlStr);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestProperty("User-Agent", UA);
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(60_000);
            conn.setInstanceFollowRedirects(false);

            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_OK) return conn;

            String location = conn.getHeaderField("Location");
            if ((code == 301 || code == 302 || code == 303
                    || code == 307 || code == 308) && location != null) {
                conn.disconnect();
                // Resolve relative redirects
                urlStr = new URL(new URL(urlStr), location).toString();
                continue;
            }
            conn.disconnect();
            throw new IOException("HTTP " + code + " from " + urlStr);
        }
        throw new IOException("Too many redirects: " + urlStr);
    }
}
