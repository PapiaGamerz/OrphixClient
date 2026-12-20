package com.papia.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * The {@code orphix://} protocol, used to hand a browser sign-in back to the launcher.
 *
 * <p>Windows answers a protocol link by starting the application again with the URL as an
 * argument, which would leave the user with a second launcher. So the first instance listens
 * on loopback and writes the port it chose next to its other data; a second instance started
 * by a link finds that file, passes the URL along and exits at once.
 *
 * <p>The listener is bound to 127.0.0.1 only, so nothing off this machine can reach it, and it
 * accepts one short line and closes - it is a hand-off, not a service.
 */
public final class DeepLink {

    public static final String SCHEME = "orphix";

    /** Where the running instance records the port it is listening on. */
    private static Path portFile() {
        return Path.of(System.getProperty("user.home"), ".orphix-client", "deeplink.port");
    }

    private static volatile ServerSocket server;
    /** A link that arrived before the UI was ready to act on it. */
    private static volatile String pendingLink;

    /** Holds a link until a page is listening for it. */
    public static void setPendingLink(String url) { pendingLink = url; }

    /** Whoever is currently waiting for a link, or null. */
    private static volatile Consumer<String> linkHandler;

    /**
     * Sets the one place a received link is delivered to, or clears it with null.
     *
     * <p>A screen that starts a browser sign-in claims this while its dialog is open and lets
     * it go when the dialog closes, so a link can never be acted on by a screen that is gone.
     */
    public static void setLinkHandler(Consumer<String> handler) {
        linkHandler = handler;
        String held = takePendingLink();
        if (held != null && handler != null) handler.accept(held);
    }

    /** Delivers a link to whoever is waiting, or holds it until someone is. */
    public static void deliver(String url) {
        Consumer<String> h = linkHandler;
        if (h != null) h.accept(url);
        else pendingLink = url;
    }

    /** Takes the held link, if any, clearing it so it is acted on once. */
    public static synchronized String takePendingLink() {
        String p = pendingLink;
        pendingLink = null;
        return p;
    }

    private DeepLink() {}

    // ── receiving ─────────────────────────────────────────────────────────

    /**
     * Starts listening for links handed over by a second instance.
     *
     * @param onLink called with each URL received, off the UI thread
     */
    public static synchronized void startListener(Consumer<String> onLink) {
        if (server != null) return;
        try {
            ServerSocket s = new ServerSocket(0, 4, InetAddress.getLoopbackAddress());
            server = s;
            Files.createDirectories(portFile().getParent());
            Files.writeString(portFile(), String.valueOf(s.getLocalPort()), StandardCharsets.UTF_8);

            Thread t = new Thread(() -> {
                while (!s.isClosed()) {
                    try (Socket client = s.accept();
                         BufferedReader in = new BufferedReader(
                             new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))) {
                        String line = in.readLine();
                        if (line != null && line.startsWith(SCHEME + "://")) onLink.accept(line.trim());
                    } catch (IOException e) {
                        if (s.isClosed()) return;
                    }
                }
            }, "orphix-deeplink");
            // Never keep the launcher alive on its own account.
            t.setDaemon(true);
            t.start();
        } catch (IOException e) {
            // Without the listener a link opens a second window instead of reaching this one.
            // That is a degraded experience, not a reason to refuse to start.
            System.out.println("[ORPHIX] Deep link listener unavailable: " + e.getMessage());
        }
    }

    /** Stops listening and removes the port file, so a stale port is never dialled. */
    public static synchronized void stopListener() {
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        server = null;
        try { Files.deleteIfExists(portFile()); } catch (IOException ignored) { }
    }

    // ── forwarding ────────────────────────────────────────────────────────

    /**
     * Hands a URL to an instance that is already running.
     *
     * @return true when it was delivered, so this process should exit instead of opening a
     *         second launcher; false when nothing was listening
     */
    public static boolean forwardToRunningInstance(String url) {
        Path f = portFile();
        if (!Files.isRegularFile(f)) return false;
        int port;
        try {
            port = Integer.parseInt(Files.readString(f, StandardCharsets.UTF_8).trim());
        } catch (Exception e) {
            return false;
        }
        if (port <= 0 || port > 65535) return false;

        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), port)) {
            s.setSoTimeout(3000);
            OutputStream out = s.getOutputStream();
            out.write((url + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            return true;
        } catch (IOException e) {
            // The file is stale: the instance that wrote it is gone.
            try { Files.deleteIfExists(f); } catch (IOException ignored) { }
            return false;
        }
    }

    /** The orphix:// URL among the launch arguments, or null. */
    public static String findIn(String[] args) {
        if (args == null) return null;
        for (String a : args)
            if (a != null && a.startsWith(SCHEME + "://")) return a.trim();
        return null;
    }

    /** The query value for {@code key} in an orphix:// URL, or null. */
    public static String param(String url, String key) {
        int q = url.indexOf('?');
        if (q < 0) return null;
        for (String pair : url.substring(q + 1).split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            if (!pair.substring(0, eq).equals(key)) continue;
            return java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
        }
        return null;
    }

    /** The path of an orphix:// URL, e.g. "auth/ely". */
    public static String action(String url) {
        String rest = url.substring((SCHEME + "://").length());
        int q = rest.indexOf('?');
        return (q < 0 ? rest : rest.substring(0, q)).replaceAll("/+$", "");
    }

    // ── registration ──────────────────────────────────────────────────────

    /**
     * Registers the protocol for the current user, so Windows knows to open ORPHIX for an
     * {@code orphix://} link.
     *
     * <p>Written under HKCU, which needs no administrator rights, and rewritten only when the
     * stored command does not match this installation - so moving the launcher repairs it and
     * an existing registration is otherwise reused rather than duplicated.
     */
    public static void registerProtocol() {
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return;

        String command = launchCommand();
        if (command == null) return;

        try {
            String existing = regQuery("HKCU\\Software\\Classes\\" + SCHEME + "\\shell\\open\\command");
            if (command.equals(existing)) return;   // already correct, reuse it

            // Written as a .reg file and imported, rather than four "reg add" calls: the
            // command value contains quotes and %1, which reg.exe mangles when they come
            // through a process argument.
            Path reg = Files.createTempFile("orphix-protocol", ".reg");
            String body = "Windows Registry Editor Version 5.00\r\n\r\n"
                + "[HKEY_CURRENT_USER\\Software\\Classes\\" + SCHEME + "]\r\n"
                + "@=\"URL:ORPHIX Protocol\"\r\n"
                + "\"URL Protocol\"=\"\"\r\n\r\n"
                + "[HKEY_CURRENT_USER\\Software\\Classes\\" + SCHEME + "\\shell\\open\\command]\r\n"
                + "@=\"" + regEscape(command) + "\"\r\n";
            // Windows expects a .reg file in UTF-16LE with a BOM.
            Files.write(reg, ("\ufeff" + body).getBytes(java.nio.charset.StandardCharsets.UTF_16LE));

            int code = run("reg", "import", reg.toAbsolutePath().toString());
            try { Files.deleteIfExists(reg); } catch (IOException ignored) { }

            // Report what actually happened, not what was attempted.
            String now = regQuery("HKCU\\Software\\Classes\\" + SCHEME + "\\shell\\open\\command");
            if (command.equals(now)) {
                System.out.println("[ORPHIX] Registered the " + SCHEME + ":// protocol.");
            } else {
                System.out.println("[ORPHIX] Could not register the " + SCHEME
                    + ":// protocol (reg import exited " + code + "). Browser sign-in will open "
                    + "a second launcher window instead of returning to this one.");
            }
        } catch (Exception e) {
            System.out.println("[ORPHIX] Could not register the " + SCHEME
                + ":// protocol: " + e.getMessage());
        }
    }

    /** Escapes a value for the right-hand side of a .reg line. */
    private static String regEscape(String v) {
        return v.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** The command Windows should run for a link, or null when it cannot be worked out. */
    private static String launchCommand() {
        Path exe = com.papia.manager.Updater.appExe();
        if (exe != null) return "\"" + exe.toAbsolutePath() + "\" \"%1\"";

        // Running from a jar during development: start the same jar with the same java.
        try {
            Path jar = Path.of(DeepLink.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI());
            if (!jar.toString().toLowerCase().endsWith(".jar")) return null;
            Path java = Path.of(System.getProperty("java.home"), "bin", "javaw.exe");
            return "\"" + java + "\" -jar \"" + jar.toAbsolutePath() + "\" \"%1\"";
        } catch (Exception e) {
            return null;
        }
    }

    /** The default value of a registry key, or null. */
    private static String regQuery(String key) {
        try {
            Process p = new ProcessBuilder("reg", "query", key, "/ve")
                .redirectErrorStream(true).start();
            String out;
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                out = r.lines().reduce("", (a, b) -> a + "\n" + b);
            }
            if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0) return null;
            int i = out.indexOf("REG_SZ");
            return i < 0 ? null : out.substring(i + "REG_SZ".length()).trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** Runs a command and returns its exit code, or -1 when it did not finish. */
    private static int run(String... cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        return p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS) ? p.exitValue() : -1;
    }
}
