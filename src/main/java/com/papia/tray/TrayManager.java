package com.papia.tray;

import com.papia.util.DiscordRPC;
import javafx.application.Platform;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.InputStream;

/**
 * System tray support:
 *  - Minecraft cholar shomoy launcher close korle tray (show hidden icons) e chole jay
 *  - Tray theke "Quit" korle launcher + Minecraft dutoi bondho hoy
 */
public final class TrayManager {

    /** Icon file gulo ei order e khuje dekhe. */
    private static final String[] ICON_PATHS = {
        "/images/orphix_64.png",
        "/icons/orphix_64.png",
        "/images/orphix_32.png",
        "/icons/orphix_32.png"
    };

    private static TrayIcon trayIcon;
    private static Process  minecraftProcess;
    private static Stage    mainStage;

    private TrayManager() {}

    /** Minecraft launch korar pore call hoy (HomePage + MainWindow). */
    public static synchronized void setMinecraftProcess(Process process) {
        if (process == null || process == minecraftProcess) return;   // same process: handler dubar na
        minecraftProcess = process;

        // Minecraft nijei bondho hole launcher abar dekhao / tray remove koro
        process.onExit().thenRun(() -> Platform.runLater(() -> {
            if (mainStage != null && !mainStage.isShowing()) {
                mainStage.show();
            }
            removeTray();
        }));
    }

    public static boolean isMinecraftRunning() {
        Process p = minecraftProcess;
        return p != null && p.isAlive();
    }

    /**
     * Optional: close button handler (MainWindow ekhon nijei eta kore,
     * kintu ager code e call thakle jate compile error na hoy).
     */
    public static void attachCloseHandler(Stage stage) {
        mainStage = stage;
        stage.setOnCloseRequest(e -> {
            if (isMinecraftRunning()) {
                e.consume();
                hideToTray(stage);
            } else {
                quitAll();
            }
        });
    }

    /** Launcher window hide kore tray te pathao. */
    public static void hideToTray(Stage stage) {
        mainStage = stage;

        if (!SystemTray.isSupported()) {
            Platform.runLater(() -> stage.setIconified(true));   // tray support na thakle minimize
            return;
        }

        if (trayIcon == null) {
            try {
                PopupMenu menu = new PopupMenu();
                MenuItem open = new MenuItem("Open Orphix Client");
                MenuItem quit = new MenuItem("Quit (Close Minecraft)");
                open.addActionListener(e -> Platform.runLater(TrayManager::restoreWindow));
                quit.addActionListener(e -> quitAll());
                menu.add(open);
                menu.addSeparator();
                menu.add(quit);

                trayIcon = new TrayIcon(loadIcon(), "Orphix Client", menu);
                trayIcon.setImageAutoSize(true);
                // double click
                trayIcon.addActionListener(e -> Platform.runLater(TrayManager::restoreWindow));

                SystemTray.getSystemTray().add(trayIcon);
            } catch (Exception ex) {
                ex.printStackTrace();
                trayIcon = null;
                Platform.runLater(() -> stage.setIconified(true));
                return;
            }
        }
        Platform.runLater(stage::hide);
    }

    private static void restoreWindow() {
        if (mainStage != null) {
            mainStage.show();
            mainStage.setIconified(false);
            mainStage.toFront();
        }
        removeTray();
    }

    private static synchronized void removeTray() {
        if (trayIcon != null) {
            try { SystemTray.getSystemTray().remove(trayIcon); } catch (Exception ignored) {}
            trayIcon = null;
        }
    }

    /** Launcher + Minecraft dutoi bondho. */
    public static void quitAll() {
        Process p = minecraftProcess;
        if (p != null && p.isAlive()) {
            try {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
            } catch (Exception ignored) {}
            p.destroyForcibly();
        }
        // A last resort. Everything below is meant to be quick, but tray removal, the Discord
        // RPC socket and JavaFX teardown all talk to the outside world, and the user has
        // already said they want the launcher gone. If any of it stalls, the process ends
        // anyway rather than leaving a window that will not close.
        Thread failsafe = new Thread(() -> {
            try { Thread.sleep(4000); } catch (InterruptedException ignored) { return; }
            Runtime.getRuntime().halt(0);
        }, "orphix-exit-failsafe");
        failsafe.setDaemon(true);
        failsafe.start();

        try { removeTray(); } catch (Throwable ignored) {}
        try { DiscordRPC.shutdown(); } catch (Throwable ignored) {}
        try { Platform.exit(); } catch (Throwable ignored) {}
        System.exit(0);
    }

    // ── icon loading ──────────────────────────────────────────────────────────

    private static BufferedImage loadIcon() {
        for (String path : ICON_PATHS) {
            try (InputStream is = TrayManager.class.getResourceAsStream(path)) {
                if (is != null) {
                    BufferedImage img = ImageIO.read(is);
                    if (img != null) return img;
                }
            } catch (Exception ignored) {}
        }
        System.err.println("[TrayManager] Tray icon not found, using a plain placeholder.");
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(0x00, 0xE5, 0xFF));
        g.fillRoundRect(2, 2, 28, 28, 8, 8);
        g.dispose();
        return img;
    }
}