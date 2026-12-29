package com.papia.ui.pages;

import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/**
 * ORPHIX Voice Chat settings page in the launcher: microphone selection,
 * volume controls, push-to-talk configuration.
 */
public class VoicePage extends BasePage {

    public VoicePage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        VBox page = new VBox(20);
        page.setPadding(new Insets(32, 40, 32, 40));
        page.setStyle("-fx-background-color: " + BG + ";");

        page.getChildren().addAll(pageTitle("Voice Chat"), pageSub("Talk with other ORPHIX players in-game"));

        // status card
        VBox status = card();
        Label statusLabel = new Label("Voice chat connects automatically when you join a world or server.");
        statusLabel.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 13px;");
        Label infoLabel = new Label("Press M in-game to mute/unmute. Everyone in voice shares one room. "
            + "Voice connects through your Cloudflare TURN worker below; without it, voice cannot "
            + "reach players on other networks.");
        infoLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");
        status.getChildren().addAll(statusLabel, infoLabel);

        // settings card
        VBox settings = card();
        Label settingsTitle = sectionTitle("Settings");

        CheckBox enabled = new CheckBox("Enable Voice Chat");
        enabled.setSelected(mw.settings.isVoiceEnabled());
        enabled.setStyle("-fx-text-fill: " + TEXT + ";");
        enabled.selectedProperty().addListener((o, was, is) -> {
            mw.settings.setVoiceEnabled(is);
            save();
        });

        CheckBox ptt = new CheckBox("Push to Talk (hold B key)");
        ptt.setSelected(mw.settings.isPushToTalk());
        ptt.setStyle("-fx-text-fill: " + TEXT + ";");
        ptt.selectedProperty().addListener((o, was, is) -> {
            mw.settings.setPushToTalk(is);
            save();
        });

        // Input volume
        HBox inputRow = volumeRow("Input Volume", mw.settings.getVoiceInputVolume(), v -> {
            mw.settings.setVoiceInputVolume((int) v);
            save();
        });

        // Output volume
        HBox outputRow = volumeRow("Output Volume", mw.settings.getVoiceOutputVolume(), v -> {
            mw.settings.setVoiceOutputVolume((int) v);
            save();
        });

        settings.getChildren().addAll(settingsTitle, enabled, ptt, inputRow, outputRow);

        // connection card: Cloudflare TURN worker (see cloudflare-turn-worker/README.md)
        VBox connection = card();
        Label connectionTitle = sectionTitle("Connection (Cloudflare TURN)");
        Label connectionInfo = new Label("Deploy cloudflare-turn-worker with Wrangler, then paste its URL here. "
            + "The key is only needed if you set VOICE_SHARED_SECRET on the worker. "
            + "These are passed to the game at launch.");
        connectionInfo.setWrapText(true);
        connectionInfo.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");

        TextField workerUrl = new TextField(mw.settings.getVoiceWorkerUrl());
        workerUrl.setPromptText("https://orphix-voice.<your-subdomain>.workers.dev");
        workerUrl.textProperty().addListener((o, was, is) -> {
            mw.settings.setVoiceWorkerUrl(is.trim());
            save();
        });
        PasswordField workerKey = new PasswordField();
        workerKey.setText(mw.settings.getVoiceWorkerKey());
        workerKey.setPromptText("Voice worker key (optional)");
        workerKey.textProperty().addListener((o, was, is) -> {
            mw.settings.setVoiceWorkerKey(is.trim());
            save();
        });
        connection.getChildren().addAll(connectionTitle, connectionInfo,
            fieldLabel("Voice worker URL"), workerUrl,
            fieldLabel("Voice worker key"), workerKey);

        // keybinds card
        VBox keys = card();
        keys.getChildren().addAll(
            sectionTitle("Keybinds"),
            keyLabel("M", "Toggle mute"),
            keyLabel("B", "Push to talk (when enabled)"),
            keyLabel("Right Shift", "Open ORPHIX Settings → Voice tab")
        );

        page.getChildren().addAll(status, settings, connection, keys);

        ScrollPane sp = new ScrollPane(page);
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background: " + BG + "; -fx-background-color: " + BG + ";");
        root = sp;
        return sp;
    }

    private Label fieldLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 12px;");
        return l;
    }

    private void save() {
        try { mw.pm.saveSettings(mw.settings); } catch (Exception ignored) {}
    }

    private HBox volumeRow(String label, double initial, java.util.function.DoubleConsumer onChange) {
        HBox row = new HBox(12);
        row.setAlignment(Pos.CENTER_LEFT);
        Label l = new Label(label);
        l.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 13px; -fx-min-width: 110px;");
        Slider s = new Slider(0, 100, initial);
        s.setPrefWidth(200);
        s.setStyle("-fx-control-inner-background: #26262e;");
        Label val = new Label((int) initial + "%");
        val.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px; -fx-min-width: 40px;");
        s.valueProperty().addListener((o, was, is) -> {
            val.setText(is.intValue() + "%");
            onChange.accept(is.doubleValue());
        });
        HBox.setHgrow(s, Priority.ALWAYS);
        row.getChildren().addAll(l, s, val);
        return row;
    }

    private HBox keyLabel(String key, String desc) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        Label k = new Label(key);
        k.setStyle("-fx-background-color: #26262e; -fx-background-radius: 4; -fx-padding: 2 8;" +
                   "-fx-text-fill: " + CYAN + "; -fx-font-size: 12px; -fx-font-family: 'Consolas';");
        Label d = new Label(desc);
        d.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");
        row.getChildren().addAll(k, d);
        return row;
    }
}
