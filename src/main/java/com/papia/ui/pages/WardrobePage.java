package com.papia.ui.pages;

import com.papia.manager.OfficialAuth;
import com.papia.model.SavedAccount;
import com.papia.ui.*;
import com.papia.util.LauncherConfig;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

import java.io.File;

/** Wardrobe for the selected Minecraft account's actual skin and cape collection. */
public class WardrobePage extends BasePage {
    private static final String CARD = "-fx-background-color: #11112b; -fx-background-radius: 16;"
        + "-fx-border-color: rgba(151,104,255,.32); -fx-border-radius: 16;";

    private SkinViewer viewer;
    private Label accountName, skinStatus;
    private Button apply;
    private ChoiceBox<String> modelChoice;
    private SkinTools.Skin pending;
    private File pendingFile;

    public WardrobePage(MainWindow mw) { super(mw); }

    @Override public Region build() {
        Label title = pageTitle("✨ Wardrobe");
        Label subtitle = pageSub("Style your player, preview animations, and apply the selected Minecraft profile's skin.");
        VBox heading = new VBox(4, title, subtitle);

        viewer = new SkinViewer();
        StackPane preview = new StackPane(viewer);
        preview.setMinSize(260, 340);
        preview.setPrefSize(330, 430);
        preview.setMaxWidth(430);
        preview.setStyle(CARD + "-fx-background-color: radial-gradient(center 50% 45%, radius 70%, #28124b, #0b0b20);");

        VBox edit = new VBox(12);
        edit.setPadding(new Insets(20));
        edit.setStyle(CARD);
        accountName = styled("No account selected", "#ffffff", 17, true);
        Label accountHint = styled("🧑 Skin is saved to this account and profile.", "#aaa3c0", 12, false);
        Button choose = button("🎨  Choose Skin PNG", true);
        choose.setOnAction(e -> chooseSkin());
        modelChoice = new ChoiceBox<>();
        modelChoice.getItems().setAll("Auto-detect model", "Classic (Steve)", "Slim (Alex)");
        modelChoice.setValue("Auto-detect model");
        modelChoice.setMaxWidth(Double.MAX_VALUE);
        modelChoice.setStyle("-fx-background-color: #17132f; -fx-mark-color: #c7a5ff;"
            + "-fx-border-color: rgba(151,104,255,.42); -fx-border-radius: 8;"
            + "-fx-background-radius: 8; -fx-text-fill: white;");
        modelChoice.valueProperty().addListener((o, before, after) -> updatePendingModel());
        apply = button("Apply to Account", true);
        apply.setDisable(true);
        apply.setOnAction(e -> applySkin());
        Button reset = button("Reset Skin", false);
        reset.setOnAction(e -> resetSkin());
        skinStatus = styled("", "#c7b6f4", 12, false);
        skinStatus.setWrapText(true);
        Label modelNote = styled("🛠  Auto-detect the model or choose Steve/Alex manually if the arm pixels look misaligned.", "#aaa3c0", 12, false);
        modelNote.setWrapText(true);
        edit.getChildren().addAll(accountName, accountHint, Components.sep(), choose,
            styled("Player model", "#c7b6f4", 12, true), modelChoice, apply, reset, skinStatus, modelNote);

        VBox plusBanner = new VBox(8);
        plusBanner.setPadding(new Insets(14, 16, 14, 16));
        plusBanner.setStyle("-fx-background-color: linear-gradient(to right, #2b1451, #17103b);"
            + "-fx-background-radius: 14; -fx-border-color: rgba(178,126,255,.68);"
            + "-fx-border-radius: 14;");
        Label plusTitle = styled("👑  Orphix Plus", "#f1d18a", 17, true);
        Label plusText = styled("✨ Premium cosmetics are checked by your ORPHIX account.", "#d1c4f2", 12, false);
        Button plus = button("View Plans & Entitlements", true);
        plus.setOnAction(e -> mw.switchPage("looks"));
        plusBanner.getChildren().addAll(plusTitle, plusText, plus);

        TabPane tabs = new TabPane();
        tabs.getStyleClass().add("wardrobe-tabs");
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
            tab("🎨 Skins", edit),
            tab("🧥 Outfits", categoryPanel("🧥 Outfits", "No outfit catalogue is connected yet. Your Minecraft skin remains available above.")),
            tab("🎩 Hats", categoryPanel("🎩 Hats", "Wearable hats are not currently supplied by the Orphix game mod.")),
            tab("🛡 Armor", categoryPanel("🛡 Armor Cosmetics", "Armor cosmetics are not currently supplied by the Orphix game mod.")),
            tab("🪽 Capes", capePanel()),
            tab("💎 Accessories", categoryPanel("💎 Accessories", "Accessories are not currently supplied by the Orphix game mod.")),
            tab("👋 Emotes", emotePanel()));
        tabs.setMinHeight(350);
        VBox right = new VBox(12, plusBanner, tabs);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        HBox.setHgrow(right, Priority.ALWAYS);
        HBox body = new HBox(18, preview, right);
        body.setAlignment(Pos.TOP_CENTER);
        VBox content = new VBox(18, heading, body);
        content.setPadding(new Insets(22, 24, 30, 24));
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        root = scroll;
        return scroll;
    }

    private Tab tab(String title, Node content) {
        VBox wrap = new VBox(content);
        wrap.setPadding(new Insets(14));
        Tab tab = new Tab(title, wrap);
        tab.setClosable(false);
        return tab;
    }

    private VBox categoryPanel(String title, String detail) {
        VBox panel = new VBox(12, styled(title, "#ffffff", 17, true),
            styled(detail, "#aaa3c0", 13, false));
        panel.setAlignment(Pos.CENTER_LEFT);
        panel.setPadding(new Insets(18));
        panel.setStyle(CARD);
        return panel;
    }

    private VBox capePanel() {
        VBox panel = categoryPanel("ORPHIX Capes",
            "Capes and their ownership are managed by the ORPHIX account service. No fake local ownership is shown.");
        Button manage = button("Open Cape & Account Entitlements", true);
        manage.setOnAction(e -> mw.switchPage("looks"));
        panel.getChildren().add(manage);
        return panel;
    }

    private VBox emotePanel() {
        VBox panel = categoryPanel("👋 Wave · FREE",
            "Preview the shoulder-pivoted wave on your selected 3D skin. In Minecraft, Shift+1 plays the local animation; compatible multiplayer sync is not enabled.");
        Label key = styled("🎮  IN GAME  ·  SHIFT + 1", "#c7b6f4", 12, true);
        Button preview = button("▶  Play Animation", true);
        preview.setOnAction(e -> viewer.playWave());
        panel.getChildren().addAll(key, preview);
        return panel;
    }

    @Override public void onShow() { refreshSkin(); }

    private void refreshSkin() {
        SavedAccount account = mw.accounts.active();
        accountName.setText(account == null ? "No account selected" : account.username);
        pending = null;
        pendingFile = null;
        modelChoice.setValue("Auto-detect model");
        apply.setDisable(true);
        skinStatus.setText("");
        if (account == null) {
            viewer.clear();
            skinStatus.setText("Add an account to open its wardrobe.");
            return;
        }
        Thread.ofVirtual().start(() -> {
            SkinTools.Skin skin = SkinTools.resolve(mw, account);
            Platform.runLater(() -> {
                if (pending != null || mw.accounts.active() != account) return;
                if (skin != null) viewer.setSkin(skin);
                else skinStatus.setText("Skin preview is unavailable while offline.");
            });
        });
    }

    private void chooseSkin() {
        if (mw.accounts.active() == null) { mw.requestAddAccount(); return; }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose a Minecraft skin PNG");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Minecraft skin PNG", "*.png"));
        File file = chooser.showOpenDialog(mw.stage);
        if (file == null) return;
        try {
            pending = SkinTools.read(file);
            pendingFile = file;
            modelChoice.setValue("Auto-detect model");
            viewer.setSkin(pending);
            apply.setDisable(false);
            skinStatus.setText("Preview ready · " + (pending.slim ? "Slim / Alex" : "Classic / Steve"));
        } catch (Exception ex) {
            pending = null;
            pendingFile = null;
            apply.setDisable(true);
            skinStatus.setText("Could not load skin: " + ex.getMessage());
        }
    }

    private void updatePendingModel() {
        if (pending == null || pendingFile == null || modelChoice == null) return;
        try {
            String choice = modelChoice.getValue();
            pending = "Classic (Steve)".equals(choice) ? SkinTools.read(pendingFile, false)
                : "Slim (Alex)".equals(choice) ? SkinTools.read(pendingFile, true)
                : SkinTools.read(pendingFile);
            viewer.setSkin(pending);
            skinStatus.setText("Preview ready · " + (pending.slim ? "Slim / Alex" : "Classic / Steve"));
        } catch (Exception ex) {
            skinStatus.setText("Could not apply model: " + ex.getMessage());
        }
    }

    private void applySkin() {
        SavedAccount account = mw.accounts.active();
        if (account == null || pending == null || pendingFile == null) return;
        File file = pendingFile;
        boolean slim = pending.slim;
        apply.setDisable(true);
        skinStatus.setText(account.isMicrosoft() ? "Uploading skin to Microsoft…" : "Saving skin to this account…");
        Thread.ofVirtual().start(() -> {
            try {
                if (account.isMicrosoft()) {
                    SavedAccount fresh = mw.accounts.ensureFresh(account);
                    OfficialAuth.uploadSkin(fresh.accessToken, file.toPath(), slim);
                    SkinTools.reset(mw, account);
                } else {
                    SkinTools.save(mw, account, file, slim);
                }
                Platform.runLater(() -> {
                    pending = null;
                    pendingFile = null;
                    mw.notifyAccountChanged();
                    skinStatus.setText(account.isMicrosoft()
                        ? "Skin uploaded to your Microsoft profile."
                        : "Skin saved. It will load in ORPHIX Minecraft profiles on the next launch.");
                    refreshSkin();
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    apply.setDisable(false);
                    skinStatus.setText("Could not apply skin: " + ex.getMessage());
                });
            }
        });
    }

    private void resetSkin() {
        SavedAccount account = mw.accounts.active();
        if (account == null) return;
        try {
            SkinTools.reset(mw, account);
            pending = null;
            pendingFile = null;
            mw.notifyAccountChanged();
            skinStatus.setText("Custom ORPHIX skin removed.");
            refreshSkin();
        } catch (Exception ex) {
            skinStatus.setText("Could not reset skin: " + ex.getMessage());
        }
    }

    private Button button(String text, boolean primary) {
        Button button = Components.btn(text, primary ? "btn-primary" : "btn-small");
        button.setMaxWidth(Double.MAX_VALUE);
        return button;
    }

    private static Label styled(String text, String color, int size, boolean bold) {
        Label label = new Label(text);
        label.setStyle("-fx-text-fill: " + color + "; -fx-font-size: " + size + "px;"
            + (bold ? " -fx-font-weight: bold;" : ""));
        return label;
    }

}
