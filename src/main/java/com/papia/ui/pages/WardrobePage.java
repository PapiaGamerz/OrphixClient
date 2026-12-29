package com.papia.ui.pages;

import com.papia.manager.OfficialAuth;
import com.papia.model.SavedAccount;
import com.papia.services.OrphixServices;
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
import javafx.scene.control.TextField;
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

    // Equipped-cape placement editor (Capes tab). The transform is saved per cape id
    // and applied to every preview; in game the mod uses the standard position.
    private String capeId;
    private SkinViewer.CosmeticTransform capeTransform = new SkinViewer.CosmeticTransform();
    private Label capeStatus;
    private VBox capeEditor;
    private Button capeSave, capeResetPlacement;
    private final TextField[] capeFields = new TextField[7];
    private int capeToken;
    private static final String[] CAPE_LABELS =
        {"Move X", "Move Y", "Move Z", "Rotate X°", "Rotate Y°", "Rotate Z°", "Scale"};
    private static final double[] CAPE_STEPS = {0.25, 0.25, 0.25, 1, 1, 1, 0.05};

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
        Label dragHint = styled("Drag to rotate · Scroll to zoom", "#8f84b8", 11, false);
        dragHint.setMouseTransparent(true);
        StackPane.setAlignment(dragHint, Pos.BOTTOM_CENTER);
        StackPane.setMargin(dragHint, new Insets(0, 0, 12, 0));
        Button resetView = button("Reset view", false);
        resetView.setMaxWidth(Region.USE_PREF_SIZE);
        resetView.setOnAction(e -> viewer.resetView());
        StackPane.setAlignment(resetView, Pos.TOP_RIGHT);
        StackPane.setMargin(resetView, new Insets(12, 12, 0, 0));
        preview.getChildren().addAll(dragHint, resetView);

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
        Label plusText = styled("✨ Capes and Nova Skin are checked by your ORPHIX account — nothing is unlocked locally.", "#d1c4f2", 12, false);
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
            "Capes and their ownership are managed by the ORPHIX account service. No fake local ownership is shown. "
            + "When a cape is equipped it appears on the model; drag the model to rotate it.");
        capeStatus = styled("Checking your equipped cape…", "#c7b6f4", 12, false);
        capeStatus.setWrapText(true);

        capeEditor = new VBox(6);
        capeEditor.getChildren().add(styled("Cape placement (preview)", "#ffffff", 13, true));
        for (int i = 0; i < CAPE_LABELS.length; i++) capeEditor.getChildren().add(capeRow(i));
        Label note = styled("Placement is saved per cape and used by the launcher previews. "
            + "In game the cape keeps the standard position.", "#aaa3c0", 11, false);
        note.setWrapText(true);
        capeEditor.getChildren().add(note);

        capeResetPlacement = button("Reset placement", false);
        capeResetPlacement.setOnAction(e -> {
            capeTransform = new SkinViewer.CosmeticTransform();
            syncCapeFields();
            viewer.applyCapeTransform(capeTransform);
            capeStatus.setText("Placement reset — press Save placement to keep it.");
        });
        capeSave = button("Save placement", true);
        capeSave.setOnAction(e -> saveCapePlacement());
        HBox actions = new HBox(8, capeResetPlacement, capeSave);
        HBox.setHgrow(capeResetPlacement, Priority.ALWAYS);
        HBox.setHgrow(capeSave, Priority.ALWAYS);

        Button manage = button("Open Cape & Account Entitlements", true);
        manage.setOnAction(e -> mw.switchPage("looks"));
        panel.getChildren().addAll(capeStatus, capeEditor, actions, manage);
        setCapeEditorEnabled(false);
        return panel;
    }

    private HBox capeRow(int index) {
        Label label = styled(CAPE_LABELS[index], "#c7b6f4", 12, false);
        label.setMinWidth(86);
        Button minus = button("−", false);
        minus.setMaxWidth(38);
        minus.setOnAction(e -> nudgeCape(index, -CAPE_STEPS[index]));
        TextField field = new TextField("0");
        field.setPrefWidth(76);
        field.setStyle("-fx-background-color: #17132f; -fx-text-fill: white;"
            + "-fx-border-color: rgba(151,104,255,.42); -fx-border-radius: 8;"
            + "-fx-background-radius: 8; -fx-alignment: center;");
        field.setOnAction(e -> commitCapeField(index));
        field.focusedProperty().addListener((o, was, now) -> { if (!now) commitCapeField(index); });
        capeFields[index] = field;
        Button plus = button("+", false);
        plus.setMaxWidth(38);
        plus.setOnAction(e -> nudgeCape(index, CAPE_STEPS[index]));
        HBox row = new HBox(8, label, minus, field, plus);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private double capeValue(int i) {
        return switch (i) {
            case 0 -> capeTransform.x; case 1 -> capeTransform.y; case 2 -> capeTransform.z;
            case 3 -> capeTransform.rotX; case 4 -> capeTransform.rotY; case 5 -> capeTransform.rotZ;
            default -> capeTransform.scale;
        };
    }

    private void setCapeValue(int i, double v) {
        switch (i) {
            case 0 -> capeTransform.x = v; case 1 -> capeTransform.y = v; case 2 -> capeTransform.z = v;
            case 3 -> capeTransform.rotX = v; case 4 -> capeTransform.rotY = v; case 5 -> capeTransform.rotZ = v;
            default -> capeTransform.scale = v;
        }
        capeTransform = capeTransform.clamped();
    }

    private void nudgeCape(int i, double delta) {
        setCapeValue(i, Math.round((capeValue(i) + delta) * 100.0) / 100.0);
        syncCapeFields();
        viewer.applyCapeTransform(capeTransform);
    }

    private void commitCapeField(int i) {
        try {
            setCapeValue(i, Double.parseDouble(capeFields[i].getText().trim()));
            viewer.applyCapeTransform(capeTransform);
        } catch (Exception ignored) {
            // fall through: sync restores the last good value
        }
        syncCapeFields();
    }

    private void syncCapeFields() {
        for (int i = 0; i < capeFields.length; i++)
            if (capeFields[i] != null)
                capeFields[i].setText(String.valueOf(Math.round(capeValue(i) * 100.0) / 100.0));
    }

    private void setCapeEditorEnabled(boolean on) {
        if (capeEditor != null) capeEditor.setDisable(!on);
        if (capeSave != null) capeSave.setDisable(!on);
        if (capeResetPlacement != null) capeResetPlacement.setDisable(!on);
    }

    private void saveCapePlacement() {
        if (capeId == null) return;
        try {
            SkinTools.saveCosmeticTransform(mw, capeId, capeTransform);
            capeStatus.setText("Placement saved for this cape.");
        } catch (Exception ex) {
            capeStatus.setText("Could not save placement: " + ex.getMessage());
        }
    }

    /** Puts the account's equipped cape (only an equipped one) on the wardrobe model. */
    private void refreshCape() {
        int token = ++capeToken;
        Thread.ofVirtual().start(() -> {
            String id = null;
            javafx.scene.image.Image img = null;
            String status;
            try {
                if (!mw.services.linked()) {
                    status = "Connect Discord on the Looks page to claim and equip the ORPHIX cape.";
                } else {
                    OrphixServices.Me me = mw.services.me();
                    String equipped = me.equipped();
                    OrphixServices.Cape worn = equipped == null ? null
                        : me.capes().stream()
                            .filter(c -> equipped.equals(c.id()) && c.owned())
                            .findFirst().orElse(null);
                    if (worn == null) {
                        status = "No cape equipped. Claim or equip one on the Looks page.";
                    } else if (worn.textureUrl() == null || worn.textureUrl().isBlank()) {
                        status = "Your equipped cape has no texture to preview yet.";
                    } else {
                        javafx.scene.image.Image loaded =
                            new javafx.scene.image.Image(worn.textureUrl(), false);
                        if (loaded.isError()) {
                            status = "Cape texture could not be loaded.";
                        } else {
                            id = worn.id();
                            img = loaded;
                            status = "Equipped cape: " + worn.name()
                                + ". Adjust its preview placement below.";
                        }
                    }
                }
            } catch (Exception ex) {
                status = "Cape check failed: " + ex.getMessage();
            }
            final String capeIdFinal = id;
            final javafx.scene.image.Image capeImg = img;
            final String statusFinal = status;
            Platform.runLater(() -> {
                if (token != capeToken || viewer == null) return;
                capeId = capeIdFinal;
                capeTransform = capeId == null
                    ? new SkinViewer.CosmeticTransform()
                    : SkinTools.loadCosmeticTransform(mw, capeId);
                viewer.setCape(capeImg, capeTransform);
                if (capeStatus != null) capeStatus.setText(statusFinal);
                syncCapeFields();
                setCapeEditorEnabled(capeId != null);
            });
        });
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

    @Override public void onShow() { refreshSkin(); refreshCape(); }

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
        boolean noCustomSkin = !account.isMicrosoft() && !account.isElyBy()
            && !SkinTools.hasSaved(mw, account);
        Thread.ofVirtual().start(() -> {
            SkinTools.Skin skin = SkinTools.resolve(mw, account);
            Platform.runLater(() -> {
                if (pending != null || mw.accounts.active() != account) return;
                if (skin != null) {
                    viewer.setSkin(skin);
                    // resolve() falls back to the game's default Steve when an offline
                    // account has no skin of its own; say so instead of presenting
                    // Steve as this player's skin.
                    if (noCustomSkin) skinStatus.setText(
                        "Default Steve preview — no custom skin saved for this account yet.");
                } else skinStatus.setText("Skin preview is unavailable while offline.");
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
