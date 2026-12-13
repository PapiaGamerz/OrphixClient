package com.papia.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.papia.model.Profile;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Discord Rich Presence using Discord's local IPC (named pipe / unix socket).
 * Pure Java: no native library and no extra Maven dependency needed,
 * so it works with javafx:run, IDEs and the shaded jar.
 *
 * Requires the Discord DESKTOP app to be running on the same PC.
 */
public final class DiscordRPC {

    private static final String CLIENT_ID = "1568877806929059931";

    private static final int OP_HANDSHAKE = 0;
    private static final int OP_FRAME     = 1;
    private static final int OP_CLOSE     = 2;
    private static final int OP_PING      = 3;
    private static final int OP_PONG      = 4;

    private static final long MIN_INTERVAL_MS   = 4_000;   // Discord allows ~5 updates / 20s
    private static final long RECONNECT_DELAY_MS = 15_000; // retry if Discord isn't running
    private static final long READ_TIMEOUT_MS   = 3_000;

    private record Activity(String details, String state, long since) {}
    private record Frame(int op, String body) {}

    private static volatile boolean initialized  = false;
    private static volatile boolean started      = false;
    private static volatile boolean shuttingDown = false;
    private static volatile long    startTime    = System.currentTimeMillis() / 1000L;
    private static volatile long    lastSend     = 0;

    private static final AtomicReference<Activity> pending        = new AtomicReference<>();
    private static final AtomicBoolean             flushScheduled = new AtomicBoolean(false);

    // Only touched from the EXEC thread
    private static InputStream  in;
    private static OutputStream out;
    private static Closeable    connection;

    // One thread does all IPC logic so the UI never blocks
    private static final ScheduledExecutorService EXEC =
        Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "discord-rpc");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);   // never compete with the UI
            return t;
        });

    // Helper threads for blocking reads / closes (so EXEC can never hang)
    private static final ExecutorService IO = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "discord-rpc-io");
        t.setDaemon(true);
        return t;
    });

    private DiscordRPC() {}

    // ── Public API (unchanged) ───────────────────────────────────────────────

    public static void init() {
        if (started) return;
        started   = true;
        startTime = System.currentTimeMillis() / 1000L;
        setIdle();
    }

    public static void setIdle() {
        update("In the launcher", "Browsing profiles", startTime);
    }

    public static void setLaunching(Profile p) {
        if (p == null) return;
        update("Launching Minecraft",
               "On Minecraft " + p.getVersion(),
               System.currentTimeMillis() / 1000L);
    }

    public static void setPlaying(Profile p) {
        if (p == null) return;
        update("Playing Minecraft",
               "On Minecraft " + p.getVersion(),
               System.currentTimeMillis() / 1000L);
    }

    public static void setGameClosed() { setIdle(); }

    public static void setSelectedProfile(Profile p) {
        if (p == null) { setIdle(); return; }
        update("Selecting profile",
               "On Minecraft " + p.getVersion(),
               startTime);
    }

    /** Safe to call more than once (TrayManager.quitAll and Application.stop both call it). */
    public static void shutdown() {
        if (shuttingDown) return;
        shuttingDown = true;
        pending.set(null);
        try {
            Future<?> f = EXEC.submit(() -> {
                if (initialized) {
                    try { sendActivity(null, null, 0); } catch (Exception ignored) {}
                }
                closeQuietly();
            });
            f.get(1, TimeUnit.SECONDS);
        } catch (Exception ignored) {}
        EXEC.shutdownNow();
        IO.shutdownNow();
    }

    public static boolean isInitialized() { return initialized; }

    // ── Scheduling ───────────────────────────────────────────────────────────

    private static void update(String details, String state, long since) {
        if (!started || shuttingDown) return;   // ignore calls before init()
        pending.set(new Activity(details, state, since)); // newest wins
        long wait = Math.max(0, MIN_INTERVAL_MS - (System.currentTimeMillis() - lastSend));
        scheduleFlush(wait);
    }

    private static void scheduleFlush(long delayMs) {
        if (!flushScheduled.compareAndSet(false, true)) return;
        try {
            EXEC.schedule(DiscordRPC::flush, delayMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            flushScheduled.set(false);   // executor already shut down
        }
    }

    private static void flush() {
        flushScheduled.set(false);
        if (shuttingDown) return;

        Activity a = pending.getAndSet(null);
        if (a == null) return;

        if (!ensureConnected()) {
            pending.compareAndSet(null, a);      // keep it for the retry
            scheduleFlush(RECONNECT_DELAY_MS);   // Discord may be started later
            return;
        }

        try {
            sendActivity(a.details(), a.state(), a.since());
            lastSend = System.currentTimeMillis();
        } catch (Exception e) {
            System.out.println("[Discord RPC] Update failed: " + e.getMessage());
            closeQuietly();                      // reconnect on next try
            pending.compareAndSet(null, a);
            scheduleFlush(2_000);
            return;
        }

        // A newer update arrived while we were sending
        if (pending.get() != null) {
            scheduleFlush(MIN_INTERVAL_MS);
        }
    }

    // ── Connection ───────────────────────────────────────────────────────────

    private static boolean ensureConnected() {
        if (initialized) return true;
        for (int i = 0; i < 10; i++) {
            try {
                open(i);
                writeFrame(OP_HANDSHAKE,
                    "{\"v\":1,\"client_id\":\"" + CLIENT_ID + "\"}");
                Frame reply = readReply();
                if (reply.body().contains("READY")) {
                    initialized = true;
                    System.out.println("[Discord RPC] Connected (ipc-" + i + ")");
                    return true;
                }
                closeQuietly();
            } catch (Exception e) {
                closeQuietly();
            }
        }
        return false;
    }

    private static void open(int index) throws IOException {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        if (windows) {
            final RandomAccessFile raf =
                new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + index, "rw");
            connection = raf;
            in = new InputStream() {
                @Override public int read() throws IOException { return raf.read(); }
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    return raf.read(b, off, len);
                }
            };
            out = new OutputStream() {
                @Override public void write(int b) throws IOException { raf.write(b); }
                @Override public void write(byte[] b, int off, int len) throws IOException {
                    raf.write(b, off, len);
                }
            };
        } else {
            String base = firstNonNull(System.getenv("XDG_RUNTIME_DIR"),
                                       System.getenv("TMPDIR"),
                                       System.getenv("TMP"),
                                       System.getenv("TEMP"),
                                       "/tmp");
            // Normal, Snap and Flatpak Discord locations
            String[] dirs = { base, base + "/snap.discord", base + "/app/com.discordapp.Discord" };
            File sock = null;
            for (String d : dirs) {
                File f = new File(d, "discord-ipc-" + index);
                if (f.exists()) { sock = f; break; }
            }
            if (sock == null) throw new IOException("no socket");

            SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX);
            ch.connect(UnixDomainSocketAddress.of(sock.toPath()));
            connection = ch;
            in  = Channels.newInputStream(ch);
            out = Channels.newOutputStream(ch);
        }
    }

    // ── Protocol ─────────────────────────────────────────────────────────────

    private static void sendActivity(String details, String state, long since) throws IOException {
        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());

        if (details != null) {
            JsonObject activity = new JsonObject();
            activity.addProperty("details", details);
            activity.addProperty("state", state);

            JsonObject timestamps = new JsonObject();
            timestamps.addProperty("start", since);
            activity.add("timestamps", timestamps);

            JsonObject assets = new JsonObject();
            assets.addProperty("large_image", "logo");   // must exist in Dev Portal > Rich Presence > Art Assets
            assets.addProperty("large_text", "OrphixClient");
            activity.add("assets", assets);

            JsonArray buttons = new JsonArray();
            JsonObject websiteBtn = new JsonObject();
            websiteBtn.addProperty("label", "Website");
            websiteBtn.addProperty("url", "https://orphix.bond");
            buttons.add(websiteBtn);
            JsonObject discordBtn = new JsonObject();
            discordBtn.addProperty("label", "Discord Server");
            discordBtn.addProperty("url", LauncherConfig.DISCORD_URL);
            buttons.add(discordBtn);
            activity.add("buttons", buttons);

            args.add("activity", activity);
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("cmd", "SET_ACTIVITY");
        payload.add("args", args);
        payload.addProperty("nonce", UUID.randomUUID().toString());

        writeFrame(OP_FRAME, payload.toString());

        // Discord replies to every command; read it so the pipe stays clean
        Frame reply = readReply();
        if (reply.body().contains("\"evt\":\"ERROR\"")) {
            System.out.println("[Discord RPC] Discord rejected update: " + reply.body());
        }
    }

    private static void writeFrame(int opcode, String json) throws IOException {
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(8 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(opcode).putInt(data.length).put(data);
        out.write(buf.array());
        out.flush();
    }

    /** Reads the next real reply, answering PINGs and failing on CLOSE. */
    private static Frame readReply() throws IOException {
        while (true) {
            Frame f = readFrame();
            if (f.op() == OP_PING) {
                writeFrame(OP_PONG, f.body());
            } else if (f.op() == OP_CLOSE) {
                throw new IOException("Discord closed the connection: " + f.body());
            } else {
                return f;
            }
        }
    }

    /** Blocking read with a timeout, so a silent Discord can never freeze the RPC thread. */
    private static Frame readFrame() throws IOException {
        final InputStream is = in;
        if (is == null) throw new IOException("not connected");

        Future<Frame> fut = IO.submit(() -> {
            DataInputStream din = new DataInputStream(is);
            byte[] header = new byte[8];
            din.readFully(header);
            ByteBuffer hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            int op  = hb.getInt();
            int len = hb.getInt();
            if (len < 0 || len > 1_000_000) throw new IOException("bad frame");
            byte[] body = new byte[len];
            din.readFully(body);
            return new Frame(op, new String(body, StandardCharsets.UTF_8));
        });

        try {
            return fut.get(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            fut.cancel(true);
            throw new IOException("Discord did not reply in time");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof IOException io) throw io;
            throw new IOException(c);
        }
    }

    private static void closeQuietly() {
        initialized = false;
        final Closeable c = connection;
        connection = null;
        in  = null;
        out = null;
        if (c != null) {
            // Close on a helper thread: closing a pipe with a pending read can block on Windows
            try {
                IO.execute(() -> { try { c.close(); } catch (Exception ignored) {} });
            } catch (RejectedExecutionException e) {
                try { c.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static String firstNonNull(String... vals) {
        for (String v : vals) if (v != null && !v.isBlank()) return v;
        return "/tmp";
    }
}