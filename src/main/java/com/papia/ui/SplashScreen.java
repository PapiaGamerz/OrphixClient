package com.papia.ui;

import com.papia.manager.ProfileManager;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

public class SplashScreen {

    private final Stage stage;
    private Label statusLabel;
    private ProgressBar progressBar;

    public SplashScreen(Stage stage) {
        this.stage = stage;
    }

    public void show() {
        stage.initStyle(StageStyle.TRANSPARENT);
        AppIcon.apply(stage);

        VBox root = new VBox(20);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(30));
        root.setStyle("-fx-background-color: #111114; -fx-background-radius: 14;");

        // ── Logo ────────────────────────────────────────────────────────────
        Image logoImg = AppIcon.load("/images/orphix_logo.png", 760);
        ImageView logo = new ImageView(logoImg);
        logo.setFitWidth(380);
        logo.setPreserveRatio(true);
        logo.setSmooth(true);

        // ── Status label ───────────────────────────────────────────────────
        statusLabel = new Label("Initializing...");
        statusLabel.setFont(Font.font("Segoe UI", 13));
        statusLabel.setStyle("-fx-text-fill: #8b8b9a;");

        // ── Progress bar ───────────────────────────────────────────────────
        progressBar = new ProgressBar(0);
        progressBar.setPrefWidth(320);
        progressBar.setPrefHeight(4);
        progressBar.setStyle(
            "-fx-accent: #f97316;" +
            "-fx-background-color: #16161c;" +
            "-fx-background-radius: 2;" +
            "-fx-border-radius: 2;"
        );

        root.getChildren().addAll(logo, statusLabel, progressBar);

        Scene scene = new Scene(root, 480, 300);
        scene.setFill(Color.TRANSPARENT);
        stage.setScene(scene);
        stage.centerOnScreen();
        stage.show();

        // ── Background init ────────────────────────────────────────────────
        Thread.ofVirtual().start(() -> {
            try {
                // Each Minecraft version gets the Java it needs when it is launched
                // (LaunchManager.pickJava), so startup does not check or download Java.
                ProfileManager pm = new ProfileManager();
                String javaPath = null;

                Platform.runLater(() -> {
                    stage.close();
                    MainWindow mw = new MainWindow(pm, javaPath);
                    Stage mainStage = new Stage();
                    AppIcon.apply(mainStage);
                    mw.show(mainStage);
                });

            } catch (Exception e) {
                Platform.runLater(() ->
                    statusLabel.setText("Error: " + e.getMessage()));
            }
        });
    }
}