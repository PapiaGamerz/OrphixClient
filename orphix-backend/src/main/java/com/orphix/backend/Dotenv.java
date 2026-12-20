package com.orphix.backend;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads configuration from a {@code .env} file next to the backend.
 *
 * <p>The server is configured from the environment, which is right for a deployed host but
 * awkward to run locally: the file has to be sourced into the shell first, and forgetting that
 * looks exactly like a missing setting. So the real environment still wins, and anything it
 * does not define is filled in from {@code .env} if one is there.
 *
 * <p>The file is never logged and never shipped: it holds the Discord secret and the token key.
 */
public final class Dotenv {

    private Dotenv() {}

    /** The places a {@code .env} is looked for, nearest first. */
    private static final String[] CANDIDATES = {
        ".env", "../.env", "orphix-backend/.env"
    };

    /**
     * The real environment, with anything it does not set filled in from {@code .env}.
     * A value already present in the environment is never overwritten.
     */
    public static Map<String, String> load(Map<String, String> environment) {
        Map<String, String> out = new HashMap<>(environment);
        Path file = find();
        if (file == null) return out;

        for (Map.Entry<String, String> e : parse(file).entrySet()) {
            String existing = out.get(e.getKey());
            if (existing == null || existing.isBlank()) out.put(e.getKey(), e.getValue());
        }
        System.out.println("Loaded configuration from " + file.toAbsolutePath());
        return out;
    }

    /** The first candidate path that exists, or null. */
    static Path find() {
        String explicit = System.getProperty("orphix.env");
        if (explicit != null && !explicit.isBlank()) {
            Path p = Path.of(explicit);
            return Files.isRegularFile(p) ? p : null;
        }
        for (String c : CANDIDATES) {
            Path p = Path.of(c);
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    /**
     * Parses a {@code .env}: {@code KEY=value} a line, {@code #} comments, blank lines skipped.
     * A value may be quoted, which is how a value with spaces or a trailing {@code #} is written.
     */
    static Map<String, String> parse(Path file) {
        Map<String, String> out = new LinkedHashMap<>();
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.out.println("Could not read " + file + ": " + e.getMessage());
            return out;
        }

        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("export ")) line = line.substring(7).strip();

            int eq = line.indexOf('=');
            if (eq <= 0) continue;

            String key = line.substring(0, eq).strip();
            String value = line.substring(eq + 1).strip();

            if (value.length() >= 2
                    && ((value.startsWith("\"") && value.endsWith("\""))
                     || (value.startsWith("'") && value.endsWith("'")))) {
                value = value.substring(1, value.length() - 1);
            } else {
                // an unquoted value ends at an inline comment
                int hash = value.indexOf(" #");
                if (hash >= 0) value = value.substring(0, hash).strip();
            }

            if (!key.isEmpty()) out.put(key, value);
        }
        return out;
    }
}
