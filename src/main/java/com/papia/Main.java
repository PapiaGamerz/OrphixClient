package com.papia;

import com.papia.ui.SplashScreen;
import com.papia.util.DiscordRPC;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;

/**
 * Plain launcher class (does NOT extend Application).
 * This lets the shaded jar start with "java -jar" without the
 * "JavaFX runtime components are missing" error, and still works with javafx:run.
 */
public class Main {

    public static void main(String[] args) {
        // A browser sign-in comes back as an orphix:// link, and Windows answers that by
        // starting this program again. If a launcher is already running, hand the link to it
        // and stop here rather than opening a second window on top of the first.
        String link = com.papia.util.DeepLink.findIn(args);
        if (link != null && com.papia.util.DeepLink.forwardToRunningInstance(link)) return;

        Application.launch(App.class, args);
    }

    /** The real JavaFX application. */
    public static class App extends Application {

        @Override
        public void start(Stage primaryStage) {
            // Window hide holeo (tray te gele) app jeno bondho na hoy
            Platform.setImplicitExit(false);

            // Close button / Alt+F4 / tray: MainWindow handle kore (MainWindow.requestClose)

            // Uninstall (Windows Settings -> Apps -> ORPHIX Client -> Uninstall)
            if (getParameters().getRaw().contains("--uninstall")) {
                uninstall();
                return;
            }
            // Opened from a download / unzipped folder: run the Setup wizard instead
            if (com.papia.install.SelfInstaller.needsInstall()) {
                new com.papia.install.InstallWizard(primaryStage).show();
                return;
            }

            // Make sure Windows knows how to send an orphix:// link here, and start listening
            // for links a second instance forwards. Both are best effort: a failure costs the
            // browser hand-off, not the launcher.
            com.papia.util.DeepLink.registerProtocol();
            String startupLink = com.papia.util.DeepLink.findIn(
                getParameters().getRaw().toArray(new String[0]));
            if (startupLink != null) com.papia.util.DeepLink.setPendingLink(startupLink);
            com.papia.util.DeepLink.startListener(com.papia.util.DeepLink::deliver);

            // Discord RPC is started later from MainWindow (after the UI is visible)
            SplashScreen splash = new SplashScreen(primaryStage);
            splash.show();
        }

        private void uninstall() {
            if (!com.papia.util.Os.isWindows()) {
                // macOS/Linux: there is no uninstaller; the app bundle is the install.
                new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.INFORMATION,
                    "To uninstall ORPHIX on this computer, drag ORPHIX Launcher from "
                    + "Applications to the Trash. Game data stays in "
                    + "~/Library/Application Support/OrphixClient unless you delete it too.")
                    .showAndWait();
                Platform.exit();
                System.exit(0);
                return;
            }
            javafx.scene.control.CheckBox data = new javafx.scene.control.CheckBox(
                "Also delete my ORPHIX game data (profiles, worlds, accounts)");
            javafx.scene.control.Alert a = new javafx.scene.control.Alert(
                javafx.scene.control.Alert.AlertType.CONFIRMATION,
                "", javafx.scene.control.ButtonType.OK, javafx.scene.control.ButtonType.CANCEL);
            a.setTitle("Uninstall ORPHIX Client");
            a.setHeaderText("Remove ORPHIX Client from this PC?");
            a.getDialogPane().setContent(new javafx.scene.layout.VBox(10,
                new javafx.scene.control.Label("Worlds and profiles are kept unless you tick the box."), data));
            var r = a.showAndWait();
            if (r.isPresent() && r.get() == javafx.scene.control.ButtonType.OK) {
                try {
                    com.papia.install.SelfInstaller.uninstall(data.isSelected(),
                        new com.papia.manager.ProfileManager().getDataRoot());
                } catch (Exception e) {
                    new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR,
                        "Uninstall failed: " + e.getMessage()).showAndWait();
                }
            }
            Platform.exit();
            System.exit(0);
        }

        @Override
        public void stop() {
            com.papia.util.DeepLink.stopListener();
            DiscordRPC.shutdown();   // clear presence on exit
        }
    }
}