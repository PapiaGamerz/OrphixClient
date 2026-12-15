package com.papia.ui.pages;

import com.papia.manager.ModrinthClient;
import com.papia.manager.ShaderManager;
import com.papia.model.Profile;
import com.papia.ui.MainWindow;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import java.nio.file.*;
import java.util.*;

/** Real, per-profile shader pack management. Shader compilation occurs in Minecraft/Iris. */
public class ShadersPage extends BasePage {
    private final ShaderManager manager;
    private VBox content, packList;
    private Label diagnostic;
    private Button applyButton;
    private ComboBox<String> selected;

    public ShadersPage(MainWindow mw) { super(mw); manager = new ShaderManager(mw.pm); }

    @Override public Region build() {
        content = new VBox(16);
        content.setPadding(new Insets(28, 32, 28, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        Label title = pageTitle("Shader Manager");
        Label subtitle = pageSub("Manage ZIP shader packs for the selected Minecraft profile");
        HBox header = new HBox(12, new VBox(2, title, subtitle), hSpacer());
        header.setAlignment(Pos.CENTER_LEFT);

        diagnostic = new Label();
        diagnostic.setWrapText(true);
        diagnostic.setStyle("-fx-text-fill: #c6c6d7; -fx-font-size: 12px; -fx-padding: 12; -fx-background-color: #111126; -fx-background-radius: 8;");
        selected = new ComboBox<>(); selected.setMaxWidth(Double.MAX_VALUE);
        selected.setStyle("-fx-background-color: #111126;");
        Button importButton = primaryBtn("Import Shader ZIP"); importButton.setOnAction(e -> importPack());
        Button apply = primaryBtn("Apply Changes"); applyButton = apply; apply.setOnAction(e -> applySelection());
        Button folder = ghostBtn("Open Shader Folder"); folder.setOnAction(e -> openFolder());
        Button settings = ghostBtn("Shader Settings Guide"); settings.setOnAction(e -> showSettingsGuide());
        Button iris = ghostBtn("Install Iris"); iris.setOnAction(e -> installIris(iris));
        HBox actions = new HBox(8, importButton, apply, folder, settings, iris);
        actions.setAlignment(Pos.CENTER_LEFT);
        packList = new VBox(8);
        content.getChildren().addAll(header, diagnostic, new Label("Selected shader pack"), selected, actions,
            new Label("Installed shader packs"), packList);
        ScrollPane scroll = new ScrollPane(content); scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background: #0a0a1a; -fx-background-color: #0a0a1a;");
        root = scroll; refresh(); return root;
    }

    @Override public void onShow() { refresh(); }

    private Profile profile() { return mw.selectedProfile == null ? null : mw.pm.readProfile(mw.selectedProfile.getName()); }

    private void refresh() {
        if (selected == null) return;
        Profile p = profile();
        packList.getChildren().clear(); selected.getItems().clear();
        selected.getItems().add("(Disabled)");
        if (p == null) {
            diagnostic.setText("Select a Minecraft profile before managing shader packs.");
            selected.setValue("(Disabled)"); disableActions(true); showEmpty("No profile selected."); return;
        }
        boolean fabric = p.isMods() && p.getFabricLoader() != null && !p.getFabricLoader().isBlank();
        boolean iris = hasMod("iris");
        boolean sodium = hasMod("sodium");
        diagnostic.setText("Profile: " + p.getName() + " · Minecraft " + p.getVersion() + "\n" +
            (fabric ? "Fabric profile detected." : "Compatibility issue: this profile is not a Fabric profile.") + " " +
            (iris ? "Iris is installed." : "Iris is not installed.") + " " +
            (sodium ? "Sodium is installed." : "Sodium is not installed; Iris may install its required compatible dependency."));
        disableActions(!fabric);
        try {
            String active = manager.active(p);
            List<Path> packs = manager.list(p);
            for (Path pack : packs) {
                String filename = pack.getFileName().toString();
                selected.getItems().add(filename);
                HBox row = new HBox(10);
                row.setAlignment(Pos.CENTER_LEFT); row.setPadding(new Insets(10));
                row.setStyle("-fx-background-color: #111126; -fx-background-radius: 8;");
                Label label = new Label(filename + (filename.equalsIgnoreCase(active) ? "  ·  Selected" : ""));
                label.setStyle("-fx-text-fill: #e8e8f0;"); HBox.setHgrow(label, Priority.ALWAYS);
                Button remove = dangerBtn("Remove");
                remove.setOnAction(e -> removePack(pack));
                row.getChildren().addAll(label, remove); packList.getChildren().add(row);
            }
            selected.setValue(packs.stream().map(x -> x.getFileName().toString())
                .filter(x -> x.equalsIgnoreCase(active)).findFirst().orElse("(Disabled)"));
            if (packs.isEmpty()) showEmpty("No shader ZIP packs are installed for this profile.");
        } catch (Exception e) {
            diagnostic.setText(diagnostic.getText() + "\nShader discovery failed: " + message(e));
            showEmpty("Could not read the profile's shaderpacks folder. See the diagnostic above.");
        }
    }

    private boolean hasMod(String name) {
        Profile p = profile(); if (p == null) return false;
        try (var files = Files.list(mw.pm.modsDir(p.getName()))) {
            return files.anyMatch(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).contains(name));
        } catch (Exception ignored) { return false; }
    }
    private void disableActions(boolean disabled) { selected.setDisable(disabled); applyButton.setDisable(disabled); }
    private void showEmpty(String text) {
        Label empty = new Label(text); empty.setWrapText(true); empty.setStyle("-fx-text-fill: #85859c; -fx-padding: 10;"); packList.getChildren().add(empty);
    }
    private void importPack() {
        Profile p = profile(); if (p == null) { refresh(); return; }
        FileChooser chooser = new FileChooser(); chooser.setTitle("Import Shader Pack ZIP");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Shader ZIP", "*.zip"));
        var file = chooser.showOpenDialog(root.getScene() == null ? null : root.getScene().getWindow());
        if (file == null) return;
        try { manager.importZip(p, file.toPath()); refresh(); mw.overlay.toast("Shader pack imported.", false); }
        catch (Exception e) { mw.overlay.toast("Import failed: " + message(e), true); }
    }
    private void applySelection() {
        Profile p = profile(); if (p == null || selected.getValue() == null) return;
        try {
            String choice = selected.getValue();
            if (!choice.equals("(Disabled)")) {
                if (!Path.of(choice).getFileName().toString().equals(choice))
                    throw new IllegalArgumentException("Invalid shader pack selection.");
                Path wanted = manager.shaderpacks(p).resolve(choice).normalize();
                if (!wanted.getParent().equals(manager.shaderpacks(p).toAbsolutePath().normalize()))
                    throw new IllegalArgumentException("Invalid shader pack selection.");
                if (!Files.isRegularFile(wanted)) throw new IllegalArgumentException("Selected pack is no longer installed.");
                if (!hasMod("iris")) throw new IllegalStateException("Iris is required to activate shader packs. Install Iris first.");
                manager.select(p, choice);
            } else manager.select(p, "");
            mw.overlay.toast("Shader choice saved. Launch Minecraft to apply it.", false); refresh();
        } catch (Exception e) { mw.overlay.toast("Could not apply shader: " + message(e), true); }
    }
    private void removePack(Path pack) {
        Profile p = profile(); if (p == null) return;
        mw.overlay.confirm("Remove shader pack", "Remove " + pack.getFileName() + " from this profile?", "Remove", true, () -> {
            try { manager.remove(p, pack); refresh(); } catch (Exception e) { mw.overlay.toast("Remove failed: " + message(e), true); }
        });
    }
    private void openFolder() {
        Profile p = profile(); if (p == null) { refresh(); return; }
        try { com.papia.util.LauncherConfig.openPath(manager.shaderpacks(p)); }
        catch (Exception e) { mw.overlay.toast("Could not open shader folder: " + message(e), true); }
    }
    private void showSettingsGuide() {
        mw.overlay.toast("In Minecraft, open Options → Video Settings → Shader Packs. Pack-specific controls are provided by Iris.", false);
    }
    private void installIris(Button button) {
        Profile p = profile(); if (p == null) { refresh(); return; }
        if (!p.isMods() || p.getFabricLoader() == null || p.getFabricLoader().isBlank()) {
            mw.overlay.toast("Iris requires a Fabric profile.", true); return;
        }
        button.setDisable(true); diagnostic.setText("Installing the Modrinth Iris build compatible with Minecraft " + p.getVersion() + "...");
        Thread.ofVirtual().start(() -> {
            try {
                List<String> installed = new ArrayList<>();
                new ModrinthClient().installProject("iris", mw.pm.modsDir(p.getName()), p.getVersion(), installed, s -> Platform.runLater(() -> diagnostic.setText("Iris setup: " + s)));
                Platform.runLater(() -> { button.setDisable(false); refresh(); mw.overlay.toast("Iris installation finished. Review the profile mods before launching.", false); });
            } catch (Exception e) {
                Platform.runLater(() -> { button.setDisable(false); diagnostic.setText("Iris installation failed: " + message(e)); });
            }
        });
    }
    private static String message(Throwable e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
}
