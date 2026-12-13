package com.papia.install;

import com.papia.ui.AppIcon;
import com.papia.util.LauncherConfig;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * ORPHIX Client Setup: Terms -> install folder -> installing -> finish.
 * Shown when ORPHIX Launcher.exe is opened from a downloaded / unzipped folder.
 */
public final class InstallWizard {

    private static final String BG = "#0a0a1a", SURFACE = "#0e0e1e", BORDER = "#1a1830",
        TEXT = "#eaeaf4", MUTED = "#7c7c9a", ORANGE = "#8b5cf6";

    private final Stage stage;
    private final Path source;
    private final BorderPane root = new BorderPane();
    private final Label stepLabel = new Label();
    private final HBox buttons = new HBox(10);
    private Path target;
    private boolean desktop = true;

    public InstallWizard(Stage stage) {
        this.stage = stage;
        this.source = SelfInstaller.appDir();
        this.target = SelfInstaller.defaultTarget();
    }

    public void show() {
        stage.setTitle(SelfInstaller.APP_NAME + " Setup");
        AppIcon.apply(stage);
        root.setStyle("-fx-background-color: " + BG + ";");

        ImageView logo = new ImageView(AppIcon.load("/images/orphix_logo.png", 420));
        logo.setFitWidth(210);
        logo.setPreserveRatio(true);
        stepLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");
        HBox header = new HBox(16, logo, new Region(), stepLabel);
        HBox.setHgrow(header.getChildren().get(1), Priority.ALWAYS);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(18, 24, 10, 24));
        root.setTop(header);

        buttons.setAlignment(Pos.CENTER_RIGHT);
        buttons.setPadding(new Insets(12, 24, 18, 24));
        root.setBottom(buttons);

        stage.setScene(new Scene(root, 640, 470));
        stage.setResizable(false);
        // the app keeps running after its last window closes (tray support), so end Setup explicitly
        stage.setOnCloseRequest(e -> exit());
        stage.centerOnScreen();
        stage.show();
        termsPage();
    }

    // ── pages ─────────────────────────────────────────────────────────────

    private void termsPage() {
        stepLabel.setText("Step 1 of 3  ·  Terms of use");
        TextArea terms = new TextArea(readTerms());
        terms.setEditable(false);
        terms.setWrapText(true);
        terms.setStyle("-fx-control-inner-background: " + SURFACE + "; -fx-text-fill: " + TEXT
            + "; -fx-font-size: 12px; -fx-background-color: " + BORDER + ";");
        VBox.setVgrow(terms, Priority.ALWAYS);
        CheckBox accept = check("I accept the ORPHIX Client terms of use", false);
        Button next = primary("Next");
        next.setDisable(true);
        accept.selectedProperty().addListener((o, a, b) -> next.setDisable(!b));
        next.setOnAction(e -> folderPage());
        Button cancel = secondary("Cancel");
        cancel.setOnAction(e -> exit());
        setContent(page("Welcome to ORPHIX Client",
            "Please read and accept the terms to continue.", terms, accept), cancel, next);
    }

    private void folderPage() {
        stepLabel.setText("Step 2 of 3  ·  Install location");
        TextField path = new TextField(target.toString());
        path.setStyle("-fx-background-color: " + SURFACE + "; -fx-text-fill: " + TEXT
            + "; -fx-border-color: " + BORDER + "; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 8;");
        HBox.setHgrow(path, Priority.ALWAYS);
        Button browse = secondary("Browse...");
        browse.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle("Choose where to install ORPHIX Client");
            Path cur = Path.of(path.getText().trim());
            Path start = cur.getParent() != null && cur.getParent().toFile().isDirectory() ? cur.getParent() : null;
            if (start != null) dc.setInitialDirectory(start.toFile());
            var f = dc.showDialog(stage);
            if (f != null) path.setText(f.toPath().resolve(SelfInstaller.APP_NAME).toString());
        });
        HBox row = new HBox(8, path, browse);
        row.setAlignment(Pos.CENTER_LEFT);
        CheckBox desk = check("Create a desktop shortcut", desktop);
        Label info = muted("ORPHIX Client installs for your Windows user (no admin needed). "
            + "It includes its own Java, so nothing else has to be installed.");
        info.setWrapText(true);
        Label error = new Label();
        error.setWrapText(true);
        error.setStyle("-fx-text-fill: #ff6b6b; -fx-font-size: 12px;");

        Button back = secondary("Back");
        back.setOnAction(e -> termsPage());
        Button install = primary("Install");
        install.setOnAction(e -> {
            Path t;
            try { t = Path.of(path.getText().trim()); } catch (Exception ex) { error.setText("That is not a valid folder."); return; }
            String err = SelfInstaller.validateTarget(source, t);
            if (err != null) { error.setText(err); return; }
            target = t;
            desktop = desk.isSelected();
            installingPage();
        });
        setContent(page("Choose the install folder", "ORPHIX Client will be installed in this folder.",
            row, desk, info, error), back, install);
    }

    private void installingPage() {
        stepLabel.setText("Step 3 of 3  ·  Installing");
        ProgressBar bar = new ProgressBar(0);
        bar.setMaxWidth(Double.MAX_VALUE);
        bar.setStyle("-fx-accent: " + ORANGE + ";");
        Label status = muted("Copying ORPHIX Client, its Java runtime and packages...");
        setContent(page("Installing ORPHIX Client", "This takes about a minute.", bar, status));
        Thread.ofVirtual().start(() -> {
            try {
                SelfInstaller.install(source, target, desktop, p -> Platform.runLater(() -> {
                    bar.setProgress(p);
                    if (p >= 0.93) status.setText("Adding shortcuts and registering ORPHIX Client in Windows...");
                }));
                Platform.runLater(this::finishPage);
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    Button back = secondary("Back");
                    back.setOnAction(e -> folderPage());
                    Button close = primary("Close");
                    close.setOnAction(e -> exit());
                    Label err = new Label("Installation failed: " + ex.getMessage());
                    err.setWrapText(true);
                    err.setStyle("-fx-text-fill: #ff6b6b;");
                    setContent(page("Installation failed", "Nothing was started.", err), back, close);
                });
            }
        });
    }

    private void finishPage() {
        stepLabel.setText("Done");
        CheckBox run = check("Run ORPHIX Client", true);
        CheckBox dash = check("Open the ORPHIX dashboard (" + SelfInstaller.DASHBOARD + ")", false);
        Label where = muted("Installed in " + target + ". Find it any time in the Start menu by searching \"ORPHIX\".");
        where.setWrapText(true);
        Button finish = primary("Finish");
        finish.setOnAction(e -> {
            try {
                if (run.isSelected())
                    new ProcessBuilder(target.resolve(SelfInstaller.EXE_NAME).toString())
                        .directory(target.toFile()).start();
            } catch (Exception ignored) { }
            if (dash.isSelected()) LauncherConfig.openUrl(SelfInstaller.DASHBOARD);
            // give openUrl a moment before the JVM exits
            new Thread(() -> {
                try { Thread.sleep(dash.isSelected() ? 1500 : 0); } catch (InterruptedException ignored) { }
                Platform.exit();
                System.exit(0);
            }).start();
        });
        setContent(page("ORPHIX Client is installed", "Setup finished successfully.", where, run, dash), finish);
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private void setContent(Node content, Button... btns) {
        root.setCenter(content);
        buttons.getChildren().setAll(btns);
    }

    private VBox page(String title, String subtitle, Node... body) {
        Label t = new Label(title);
        t.setStyle("-fx-text-fill: white; -fx-font-size: 20px; -fx-font-weight: bold;");
        Label s = muted(subtitle);
        VBox v = new VBox(12);
        v.getChildren().addAll(t, s);
        v.getChildren().addAll(body);
        v.setPadding(new Insets(6, 24, 6, 24));
        return v;
    }

    private static Label muted(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");
        return l;
    }

    private static CheckBox check(String text, boolean selected) {
        CheckBox c = new CheckBox(text);
        c.setSelected(selected);
        c.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 13px;");
        return c;
    }

    private static Button primary(String text) {
        Button b = new Button(text);
        b.setDefaultButton(true);
        b.setStyle("-fx-background-color: " + ORANGE + "; -fx-text-fill: white; -fx-font-weight: bold; "
            + "-fx-background-radius: 6; -fx-padding: 8 22; -fx-cursor: hand;");
        return b;
    }

    private static Button secondary(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color: " + SURFACE + "; -fx-text-fill: " + TEXT + "; -fx-border-color: " + BORDER
            + "; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 8 18; -fx-cursor: hand;");
        return b;
    }

    private static String readTerms() {
        try (InputStream in = InstallWizard.class.getResourceAsStream("/installer/TERMS.txt")) {
            return in == null ? "Terms of use: see " + SelfInstaller.DASHBOARD
                : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "Terms of use: see " + SelfInstaller.DASHBOARD;
        }
    }

    private void exit() {
        Platform.exit();
        System.exit(0);
    }
}
