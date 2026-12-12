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

            // Discord RPC is started later from MainWindow (after the UI is visible)
            SplashScreen splash = new SplashScreen(primaryStage);
            splash.show();
        }

        private void uninstall() {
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
            DiscordRPC.shutdown();   // clear presence on exit
        }
    }
}