package com.papia.ui;

import com.papia.services.OrphixServices;
import com.papia.util.LauncherConfig;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.concurrent.atomic.AtomicBoolean;

/** Browser-based Discord sign-in: opens Discord OAuth, then waits for the backend to finish. */
public final class DiscordConnect {

    private DiscordConnect() {}

    public static void start(MainWindow mw, Runnable onLinked) {
        OrphixServices s = mw.services;
        if (!s.configured()) {
            mw.overlay.toast("ORPHIX online services are not set up for this launcher.", true);
            return;
        }
        AtomicBoolean cancelled = new AtomicBoolean(false);

        Label title = Components.label("Connect Discord", "modal-title");
        Label msg = Components.label("Finish signing in to Discord in your browser. "
            + "ORPHIX only receives your Discord ID, username, avatar and ORPHIX server membership.", "muted");
        msg.setWrapText(true);
        ProgressIndicator spin = new ProgressIndicator();
        spin.setPrefSize(20, 20);
        spin.setStyle("-fx-progress-color: #8b5cf6;");
        Label wait = Components.label("Opening browser...", "muted");
        Button cancel = Components.btn("Cancel");
        cancel.setOnAction(e -> { cancelled.set(true); mw.overlay.closeModal(); });
        VBox box = new VBox(14, title, msg, new HBox(10, spin, wait), new HBox(Components.hSpacer(), cancel));
        box.setPadding(new Insets(24));
        box.setPrefWidth(420);
        mw.overlay.showModal(box, false);

        Thread.ofVirtual().start(() -> {
            try {
                OrphixServices.LinkStart link = s.startLink();
                LauncherConfig.openUrl(link.url());
                Platform.runLater(() -> wait.setText("Waiting for Discord sign-in..."));
                long end = System.currentTimeMillis() + 10 * 60_000;
                while (!cancelled.get() && System.currentTimeMillis() < end) {
                    if (s.pollLink(link.linkId())) {
                        Platform.runLater(() -> {
                            mw.overlay.closeModal();
                            mw.overlay.toast("Discord connected", false);
                            onLinked.run();
                        });
                        return;
                    }
                    Thread.sleep(2000);
                }
                if (!cancelled.get())
                    Platform.runLater(() -> {
                        mw.overlay.closeModal();
                        mw.overlay.toast("Discord sign-in timed out. Try again.", true);
                    });
            } catch (Exception e) {
                if (cancelled.get()) return;
                Platform.runLater(() -> {
                    mw.overlay.closeModal();
                    mw.overlay.toast(e.getMessage(), true);
                });
            }
        });
    }
}
