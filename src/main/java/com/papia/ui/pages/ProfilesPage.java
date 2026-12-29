package com.papia.ui.pages;

import com.papia.manager.LaunchManager;
import com.papia.manager.VersionSupport;
import com.papia.manager.ModrinthClient;
import com.papia.model.Profile;
import com.papia.ui.Anim;
import com.papia.ui.CardAnimations;
import com.papia.ui.Icons;
import com.papia.ui.MainWindow;
import com.papia.ui.Overlay;
import com.papia.util.LauncherConfig;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/**
 * Profiles: "Your Profiles" grid and the integrated Versions / Create Profile view
 * (version cards on the left, configuration panel on the right), both inside the
 * main launcher window.
 */
public class ProfilesPage extends BasePage {

    private enum PType {
        ORPHIX  ("orphix",   "ORPHIX",   "Performance Pack",
                 "ORPHIX Client with Sodium, Lithium, FerriteCore, ImmediatelyFast and EntityCulling for maximum FPS.",
                 "#7c3aed", true,  true),
        // Disabled as a choice on purpose: ORPHIX does not offer a standalone Vanilla
        // launch. The entry stays so existing vanilla profiles still resolve, and the
        // underlying Minecraft metadata, libraries and assets are untouched — Fabric
        // needs that base installation.
        VANILLA ("vanilla",  "Vanilla",  "Not offered in ORPHIX",
                 "ORPHIX launches through Fabric. The base Minecraft files stay installed "
                 + "because Fabric needs them, but plain Vanilla is not a launch option here.",
                 "#4caf50", false, false),
        FABRIC  ("fabric",   "Fabric",   "Mod loader",
                 "Fabric with ORPHIX Client, Sodium and Lithium. Add more mods from Explore.",
                 "#d4a574", true,  true),
        FORGE   ("forge",    "Forge",    "Coming soon",
                 "Forge profiles are not supported by the ORPHIX engine yet.",
                 "#5865f2", false, false),
        NEOFORGE("neoforge", "NeoForge", "Coming soon",
                 "NeoForge profiles are not supported by the ORPHIX engine yet.",
                 "#e44d26", false, false),
        MODPACK ("modpack",  "Modpacks", "Coming soon",
                 "Modpack installs are not supported by the ORPHIX engine yet.",
                 "#9b59b6", false, false);

        final String id, label, sub, desc, color;
        final boolean supported, fabric;

        PType(String id, String label, String sub, String desc, String color,
              boolean supported, boolean fabric) {
            this.id = id; this.label = label; this.sub = sub; this.desc = desc;
            this.color = color; this.supported = supported; this.fabric = fabric;
        }

        static PType of(String id) {
            for (PType t : values()) if (t.id.equals(id)) return t;
            return VANILLA;
        }
    }

    /** Fabric profiles: ORPHIX Client + the two big FPS mods. */
    private static final String[][] FABRIC_PACK = {
        {"sodium", "Sodium"}, {"lithium", "Lithium"}
    };
    /**
     * ORPHIX Performance Pack: the full low-end set.
     *
     * <p>Each entry is looked up on Modrinth for the profile's own Minecraft version and is
     * skipped when it has no release, so adding one here can never break a profile on a version
     * the mod does not support. The order matters only in that Sodium comes first: the rest are
     * chosen to complement it rather than overlap with it.
     */
    private static final String[][] ORPHIX_PACK = {
        {"sodium", "Sodium"},                       // the renderer rewrite: the biggest single win
        {"lithium", "Lithium"},                     // server-side tick and AI optimisation
        {"ferrite-core", "FerriteCore"},            // cuts memory use, which matters most on 4 GB
        {"immediatelyfast", "ImmediatelyFast"},     // batches the HUD and text draw calls
        {"entityculling", "EntityCulling"},         // skips entities the player cannot see
        {"modernfix", "ModernFix"},                 // faster start-up and lower idle memory
        {"dynamic-fps", "Dynamic FPS"},             // drops frame rate when the window is inactive
        {"c2me-fabric", "C2ME"},                    // parallel chunk loading, smoother exploring
        {"noisium", "Noisium"},                     // faster world generation
        {"moreculling", "More Culling"},            // culls hidden block faces
        {"cull-less-leaves", "Cull Less Leaves"},   // cheaper leaves without the fast-graphics look
        {"fastquit", "FastQuit"}                    // returns to the menu without a save stall
    };

    /** sky top, sky bottom, grass, dirt */
    private static final String[][] BIOMES = {
        {"#4f9be0", "#a9d8f5", "#5fa83a", "#7a5230"},
        {"#e9875a", "#f7c98b", "#6aa84f", "#80583a"},
        {"#3d7fbf", "#8cc3e8", "#eef3f6", "#6b7a86"},
        {"#d9b26a", "#f3dfa8", "#e3c77f", "#c79a52"},
        {"#f29bb8", "#fcd3e1", "#e98fb0", "#6b4a3a"},
        {"#6b7380", "#b9bfc8", "#7f8a6a", "#5b5148"},
        {"#1d1b3a", "#4a3f7a", "#3e6a4a", "#3a2d4a"},
        {"#2c5d8f", "#77aee0", "#4c9a3a", "#6e4a2b"},
        {"#7a1f1f", "#d0573a", "#8a2a2a", "#4a1a1a"},
    };

    private static final String FILTER_RELEASES = "Releases";
    private static final String FILTER_SNAPSHOTS = "Snapshots";
    private static final String FILTER_ALL = "All versions";
    private static final String MEMORY_DEFAULT = "Launcher default";

    private static final String BOLT = "M13 3L4 14h7l-1 7 9-11h-7l1-7z";
    private static final String BACK = "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z";

    private final ModrinthClient modrinth = new ModrinthClient();

    private StackPane host;
    private Region listView, createView;

    // list view
    private FlowPane grid;
    private TextField profileSearch;
    private Label countLabel;

    // create view
    private FlowPane versionGrid;
    private TextField versionSearch;
    private ComboBox<String> filterBox;
    private FlowPane categoryBar;
    private Label createTitle;
    private StackPane previewHolder;
    private GridPane typeGrid;
    private Label typeDesc, versionInfo, formError, progressText;
    private TextField nameField, jvmArgsField, javaPathField;
    private ComboBox<String> memoryBox;
    private Label memoryHint;
    private ComboBox<String> versionBox;
    private Button createBtn;
    private HBox progressRow;
    private VBox panelForm;
    private final Map<String, VBox> versionCards = new HashMap<>();

    // state
    private List<LaunchManager.VersionEntry> releases, allVersions;
    private String selectedVersion;
    private PType type = PType.ORPHIX;
    private Profile editing;
    private String lastSuggestion = "";
    private boolean creating;
    private boolean syncing;
    private int loadToken;

    public ProfilesPage(MainWindow mw) { super(mw); }

    // ══════════════════════════════════════════════════════════════════════
    //  BUILD
    // ══════════════════════════════════════════════════════════════════════

    @Override
    public Region build() {
        listView = buildListView();
        createView = buildCreateView();
        createView.setVisible(false);
        host = new StackPane(listView, createView);
        host.setStyle("-fx-background-color: #0a0a1a;");
        root = host;
        return root;
    }

    @Override
    public void onShow() {
        if (listView.isVisible()) refreshGrid(true);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  YOUR PROFILES
    // ══════════════════════════════════════════════════════════════════════

    private Region buildListView() {
        Label title = new Label("Your Profiles");
        title.setStyle("-fx-text-fill: white; -fx-font-size: 26px; -fx-font-weight: bold;");
        countLabel = new Label();
        countLabel.setStyle("-fx-text-fill: #8b8b9a; -fx-background-color: #22222a;" +
                            "-fx-background-radius: 6; -fx-padding: 3 10; -fx-font-size: 12px;");

        profileSearch = searchField("Search profiles...", 240);
        profileSearch.textProperty().addListener((o, a, b) -> refreshGrid(false));

        Button newBtn = orangeBtn("+  New Profile", 13);
        newBtn.setOnAction(e -> openCreate(null));

        HBox header = new HBox(12, title, countLabel, hSpacer(), profileSearch, newBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        grid = new FlowPane(18, 18);

        VBox content = new VBox(24, header, grid);
        content.setPadding(new Insets(28, 32, 32, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        return scroll(content);
    }

    private void refreshGrid(boolean animate) {
        grid.getChildren().clear();
        List<Profile> all = mw.pm.listProfiles();
        String q = profileSearch.getText() == null ? "" : profileSearch.getText().trim().toLowerCase();

        countLabel.setText(all.size() + (all.size() == 1 ? " profile" : " profiles"));
        profileSearch.setPromptText("Search " + all.size() + (all.size() == 1 ? " profile..." : " profiles..."));

        int i = 0;
        for (Profile p : all) {
            p.normalize();
            if (!q.isEmpty() && !p.getName().toLowerCase().contains(q)
                    && !p.getVersion().toLowerCase().contains(q)) continue;
            VBox card = profileCard(p);
            grid.getChildren().add(card);
            if (animate) CardAnimations.animateIn(card, i++);
            else CardAnimations.attachHover(card);
        }
        if (!q.isEmpty() && grid.getChildren().isEmpty()) {
            Label none = new Label("No profiles match \"" + profileSearch.getText().trim() + "\"");
            none.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 13px; -fx-padding: 20 4;");
            grid.getChildren().add(none);
            return;
        }
        VBox add = createCard();
        grid.getChildren().add(add);
        if (animate) CardAnimations.animateIn(add, i);
        else CardAnimations.attachHover(add);
    }

    private VBox profileCard(Profile p) {
        boolean selected = mw.selectedProfile != null
                && p.getName().equals(mw.selectedProfile.getName());
        PType t = PType.of(p.getProfileType());

        StackPane cover = cover(p.getVersion(), 110, 32);
        if (selected) cover.getChildren().add(checkBadge(24));

        Label name = new Label(p.getName());
        name.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: bold;");
        Label sub = new Label(profileSubtitle(p));
        sub.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");
        VBox names = new VBox(2, name, sub);
        names.setMinWidth(0);
        HBox head = new HBox(10, typeIcon(t, 30), names);
        head.setAlignment(Pos.CENTER_LEFT);

        String lp = p.isNeverPlayed() ? "Never played"
                : "Last played " + new java.text.SimpleDateFormat("dd MMM yyyy")
                        .format(new java.util.Date(p.getLastPlayed()));
        if (p.isMods()) {
            long mods = 0;
            boolean orphix = false;
            try (var files = Files.list(mw.pm.modsDir(p.getName()))) {
                for (var f : files.toList()) {
                    String n = f.getFileName().toString();
                    if (!n.endsWith(".jar")) continue;
                    mods++;
                    if (n.startsWith("orphix-client-")) orphix = true;
                }
            } catch (IOException ignored) { }
            lp = (orphix ? "ORPHIX Client ✓  ·  " : "") + mods + (mods == 1 ? " mod" : " mods") + "  ·  " + lp;
        }
        Label lpLabel = new Label(lp);
        lpLabel.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");

        Button explore = cardBtn("Explore");
        explore.setOnAction(e -> { mw.selectProfile(p); mw.switchPage("mods"); });
        Button settings = cardBtn("Settings");
        settings.setOnAction(e -> openCreate(p));
        Button more = cardBtn("");
        Pane dots = svg(Icons.MORE, 16, "#8b8b9a");
        dots.setRotate(90);
        more.setGraphic(dots);
        more.setMinWidth(38);
        more.setMaxWidth(38);
        more.setOnAction(e -> showMoreMenu(more, p));
        HBox.setHgrow(explore, Priority.ALWAYS);
        HBox.setHgrow(settings, Priority.ALWAYS);
        explore.setMaxWidth(Double.MAX_VALUE);
        settings.setMaxWidth(Double.MAX_VALUE);
        HBox actions = new HBox(8, explore, settings, more);
        // keep button clicks from also selecting the card
        actions.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);

        VBox body = new VBox(10, head, lpLabel, actions);
        body.setPadding(new Insets(14, 16, 16, 16));

        VBox card = new VBox(cover, body);
        card.setPrefWidth(270);
        card.setMaxWidth(270);
        card.setStyle(cardStyle(selected, 14));
        card.setOnMouseClicked(e -> {
            if (mw.selectedProfile == null || !mw.selectedProfile.getName().equals(p.getName())) {
                mw.selectProfile(p);
                refreshGrid(false);
            }
        });
        return card;
    }

    private VBox createCard() {
        StackPane plus = new StackPane(svg(Icons.PLUS, 24, "#8b8b9a"));
        plus.setMinSize(48, 48);
        plus.setMaxSize(48, 48);
        plus.setStyle("-fx-background-color: #12122a; -fx-background-radius: 12;");
        Label l = new Label("CREATE PROFILE");
        l.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 13px; -fx-font-weight: bold;");
        VBox card = new VBox(12, plus, l);
        card.setAlignment(Pos.CENTER);
        card.setPrefSize(270, 236);
        card.setMaxWidth(270);
        card.setStyle("-fx-background-color: #10102a; -fx-background-radius: 14;" +
                      "-fx-border-color: #2e2e36; -fx-border-radius: 14; -fx-border-width: 2;" +
                      "-fx-border-style: segments(8, 6); -fx-cursor: hand;");
        card.setOnMouseClicked(e -> openCreate(null));
        return card;
    }

    private void showMoreMenu(Node anchor, Profile p) {
        mw.overlay.menu(anchor, true,
            Overlay.Item.of(Icons.CHECK, "Select profile", () -> {
                mw.selectProfile(p);
                refreshGrid(false);
            }),
            Overlay.Item.of(Icons.GEAR, "Edit profile", () -> openCreate(p)),
            Overlay.Item.of(Icons.COPY, "Duplicate", () -> duplicate(p.getName())),
            Overlay.Item.of(Icons.FOLDER, "Open folder",
                () -> LauncherConfig.openPath(mw.pm.profileDir(p.getName()))),
            Overlay.Item.sep(),
            Overlay.Item.danger(Icons.DELETE, "Delete", () -> delete(p.getName())));
    }

    private void duplicate(String name) {
        Thread.ofVirtual().start(() -> {
            try {
                Profile copy = mw.pm.duplicateProfile(name);
                Platform.runLater(() -> {
                    refreshGrid(true);
                    mw.overlay.toast("Created \"" + copy.getName() + "\"", false);
                });
            } catch (Exception e) {
                Platform.runLater(() -> mw.overlay.toast(String.valueOf(e.getMessage()), true));
            }
        });
    }

    private void delete(String name) {
        mw.overlay.confirm("Delete profile",
            "Delete \"" + name + "\" and its worlds, mods and settings? This cannot be undone.",
            "Delete", true, () -> Thread.ofVirtual().start(() -> {
                try {
                    mw.pm.deleteProfile(name);
                    Platform.runLater(() -> {
                        if (mw.selectedProfile != null && mw.selectedProfile.getName().equals(name)) {
                            mw.selectedProfile = null;
                            mw.restoreSelection();
                            mw.selectProfile(mw.selectedProfile);
                        }
                        refreshGrid(true);
                        mw.overlay.toast("Deleted \"" + name + "\"", false);
                    });
                } catch (Exception e) {
                    Platform.runLater(() -> mw.overlay.toast(String.valueOf(e.getMessage()), true));
                }
            }));
    }

    private static String profileSubtitle(Profile p) {
        return switch (PType.of(p.getProfileType())) {
            case ORPHIX -> "ORPHIX + Fabric " + p.getVersion();
            case FABRIC -> "Fabric " + p.getVersion();
            default     -> "Vanilla " + p.getVersion();
        };
    }

    // ══════════════════════════════════════════════════════════════════════
    //  VERSIONS + CREATE PROFILE
    // ══════════════════════════════════════════════════════════════════════

    private Region buildCreateView() {
        // ── left: header, version cards, loader categories ──────────────────
        Button back = new Button("Profiles");
        back.setGraphic(svg(BACK, 16, "#8b8b9a"));
        back.setGraphicTextGap(6);
        back.setStyle("-fx-background-color: #12122a; -fx-text-fill: #c8c8d0; -fx-font-size: 12px;" +
                      "-fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 8; -fx-background-radius: 8;" +
                      "-fx-padding: 6 12; -fx-cursor: hand;");
        back.setOnAction(e -> showList());

        createTitle = new Label("Versions");
        createTitle.setStyle("-fx-text-fill: white; -fx-font-size: 26px; -fx-font-weight: bold;");

        filterBox = new ComboBox<>();
        filterBox.getItems().addAll(FILTER_RELEASES, FILTER_SNAPSHOTS, FILTER_ALL);
        filterBox.setValue(FILTER_RELEASES);
        styleCombo(filterBox);
        filterBox.setMaxWidth(Region.USE_PREF_SIZE);
        filterBox.setPrefWidth(136);
        filterBox.setMinWidth(Region.USE_PREF_SIZE);
        filterBox.setOnAction(e -> loadVersions());
        back.setMinWidth(Region.USE_PREF_SIZE);
        createTitle.setMinWidth(Region.USE_PREF_SIZE);

        versionSearch = searchField("Search versions...", 220);
        versionSearch.setMinWidth(90);
        versionSearch.textProperty().addListener((o, a, b) -> renderVersions());

        HBox header = new HBox(12, back, createTitle, filterBox, hSpacer(), versionSearch);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(24, 24, 18, 28));

        versionGrid = new FlowPane(16, 16);
        versionGrid.setPadding(new Insets(4, 24, 24, 28));
        ScrollPane gridScroll = scroll(versionGrid);
        VBox.setVgrow(gridScroll, Priority.ALWAYS);

        categoryBar = new FlowPane(8, 8);
        categoryBar.setAlignment(Pos.CENTER_LEFT);
        categoryBar.setPadding(new Insets(12, 24, 14, 28));
        categoryBar.setStyle("-fx-background-color: #0e0e1e; -fx-border-color: #232328; -fx-border-width: 1 0 0 0;");

        VBox left = new VBox(header, gridScroll, categoryBar);
        left.setMinWidth(0);
        HBox.setHgrow(left, Priority.ALWAYS);

        // ── right: configuration panel ───────────────────────────────────────
        previewHolder = new StackPane();

        typeGrid = new GridPane();
        typeGrid.setHgap(8);
        typeGrid.setVgap(8);
        ColumnConstraints cc = new ColumnConstraints();
        cc.setPercentWidth(50);
        typeGrid.getColumnConstraints().addAll(cc, cc);
        typeDesc = new Label();
        typeDesc.setWrapText(true);
        typeDesc.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");

        nameField = new TextField();
        nameField.setPromptText("Profile name");
        styleField(nameField);
        nameField.textProperty().addListener((o, a, b) -> validate());
        nameField.setOnAction(e -> doCreate());

        versionBox = new ComboBox<>();
        versionBox.setPromptText("Loading...");
        styleCombo(versionBox);
        versionBox.valueProperty().addListener((o, a, b) -> {
            if (!syncing && b != null && !b.equals(selectedVersion)) selectVersion(b);
        });
        versionInfo = new Label();
        versionInfo.setWrapText(true);
        versionInfo.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");

        formError = new Label();
        formError.setWrapText(true);
        formError.setStyle("-fx-text-fill: #ff6b6b; -fx-font-size: 12px;");

        memoryBox = new ComboBox<>();
        memoryBox.getItems().addAll(MEMORY_DEFAULT, "1G", "2G", "3G", "4G", "6G", "8G");
        memoryBox.setValue(MEMORY_DEFAULT);
        styleCombo(memoryBox);
        memoryHint = new Label();
        memoryHint.setWrapText(true);
        memoryHint.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");
        memoryBox.valueProperty().addListener((o, a, b) -> updateMemoryHint());
        jvmArgsField = new TextField();
        jvmArgsField.setPromptText("Extra JVM arguments (optional)");
        styleField(jvmArgsField);
        javaPathField = new TextField();
        javaPathField.setPromptText("Java path (optional, auto-selected per version)");
        styleField(javaPathField);
        javaPathField.textProperty().addListener((o, a, b) -> validate());

        panelForm = new VBox(16,
            previewHolder,
            new VBox(8, fieldLabel("PROFILE TYPE"), typeGrid, typeDesc),
            new VBox(8, fieldLabel("PROFILE NAME"), nameField),
            new VBox(8, fieldLabel("MINECRAFT VERSION"), versionBox, versionInfo),
            new VBox(8, fieldLabel("MEMORY"), memoryBox, memoryHint),
            new VBox(8, fieldLabel("ADVANCED"), jvmArgsField, javaPathField),
            formError);
        panelForm.setPadding(new Insets(22, 22, 12, 22));
        ScrollPane formScroll = scroll(panelForm);
        formScroll.setStyle("-fx-background: #0e0e1e; -fx-background-color: #0e0e1e;");
        VBox.setVgrow(formScroll, Priority.ALWAYS);

        ProgressIndicator spin = new ProgressIndicator();
        spin.setPrefSize(18, 18);
        spin.setMaxSize(18, 18);
        spin.setStyle("-fx-progress-color: #8b5cf6;");
        progressText = new Label();
        progressText.setStyle("-fx-text-fill: #c8c8d0; -fx-font-size: 12px;");
        progressRow = new HBox(10, spin, progressText);
        progressRow.setAlignment(Pos.CENTER_LEFT);
        show(progressRow, false);

        createBtn = orangeBtn("Create Profile", 15);
        createBtn.setGraphic(svg(BOLT, 18, "white"));
        createBtn.setGraphicTextGap(8);
        createBtn.setMaxWidth(Double.MAX_VALUE);
        createBtn.setPrefHeight(48);
        createBtn.setOnAction(e -> doCreate());

        VBox footer = new VBox(10, progressRow, createBtn);
        footer.setPadding(new Insets(12, 22, 22, 22));

        VBox panel = new VBox(formScroll, footer);
        panel.setMinWidth(340);
        panel.setPrefWidth(340);
        panel.setMaxWidth(340);
        panel.setStyle("-fx-background-color: #0e0e1e; -fx-border-color: #232328; -fx-border-width: 0 0 0 1;");

        buildTypeControls();

        HBox view = new HBox(left, panel);
        view.setStyle("-fx-background-color: #0a0a1a;");
        return view;
    }

    private void buildTypeControls() {
        typeGrid.getChildren().clear();
        categoryBar.getChildren().clear();
        PType[] all = PType.values();
        for (int i = 0; i < all.length; i++) {
            PType t = all[i];
            boolean on = t == type;

            // panel tile
            Label l = new Label(t == PType.ORPHIX ? "ORPHIX Pack" : t.label);
            l.setStyle("-fx-text-fill: " + (on ? "white" : "#d4d4dc") + "; -fx-font-size: 12px; -fx-font-weight: bold;");
            Label s = new Label(t.sub);
            s.setStyle("-fx-text-fill: " + (t.supported ? "#8b8b9a" : "#5f5f6c") + "; -fx-font-size: 10px;");
            VBox txt = new VBox(1, l, s);
            HBox tile = new HBox(8, typeIcon(t, 26), txt);
            tile.setAlignment(Pos.CENTER_LEFT);
            tile.setPadding(new Insets(8, 10, 8, 8));
            tile.setMaxWidth(Double.MAX_VALUE);
            tile.setCursor(Cursor.HAND);
            tile.setOpacity(t.supported ? 1 : 0.6);
            tile.setStyle(on
                ? "-fx-background-color: rgba(139,92,246,.12); -fx-background-radius: 10;" +
                  "-fx-border-color: #8b5cf6; -fx-border-radius: 10; -fx-border-width: 1.5;"
                : "-fx-background-color: #12122a; -fx-background-radius: 10;" +
                  "-fx-border-color: #1a1830; -fx-border-radius: 10; -fx-border-width: 1.5;");
            tile.setOnMouseClicked(e -> setType(t));
            typeGrid.add(tile, i % 2, i / 2);

            // bottom category pill
            Region dot = new Region();
            dot.setMinSize(10, 10);
            dot.setMaxSize(10, 10);
            dot.setStyle("-fx-background-color: " + (on ? "white" : t.color) + "; -fx-background-radius: 2;");
            Label pl = new Label(t.label);
            pl.setStyle("-fx-text-fill: " + (on ? "white" : "#9b9baa") + "; -fx-font-size: 12px; -fx-font-weight: bold;");
            HBox pill = new HBox(7, dot, pl);
            if (!t.supported) {
                Label soon = new Label("SOON");
                soon.setStyle("-fx-text-fill: #8b8b9a; -fx-background-color: #2a2a32; -fx-background-radius: 4;" +
                              "-fx-padding: 1 5; -fx-font-size: 9px; -fx-font-weight: bold;");
                pill.getChildren().add(soon);
            }
            pill.setAlignment(Pos.CENTER_LEFT);
            pill.setMinWidth(Region.USE_PREF_SIZE);
            pl.setMinWidth(Region.USE_PREF_SIZE);
            pill.setCursor(Cursor.HAND);
            pill.setPadding(new Insets(8, 16, 8, 14));
            pill.setStyle(on
                ? "-fx-background-color: #7c3aed; -fx-background-radius: 8;"
                : "-fx-background-color: #12122a; -fx-background-radius: 8;" +
                  "-fx-border-color: #1a1830; -fx-border-radius: 8;");
            pill.setOnMouseClicked(e -> setType(t));
            Anim.press(pill);
            categoryBar.getChildren().add(pill);
        }
        typeDesc.setText(type.desc);
    }

    // ── open / close ──────────────────────────────────────────────────────

    /** Shows the integrated create view; pass a profile to edit it instead. */
    public void openCreate(Profile p) {
        if (!creating) {
            editing = p;
            lastSuggestion = "";
            if (p != null) {
                type = PType.of(p.getProfileType());
                selectedVersion = p.getVersion();
                nameField.setText(p.getName());
                nameField.setDisable(true);
                createTitle.setText("Edit Profile");
                filterBox.setValue("snapshot".equals(p.getVersionType()) ? FILTER_ALL : FILTER_RELEASES);
                memoryBox.setValue(p.getRamMax().isBlank() ? MEMORY_DEFAULT : p.getRamMax());
                jvmArgsField.setText(p.getJvmArgs());
                javaPathField.setText(p.getJavaPath());
            } else {
                type = PType.ORPHIX;
                selectedVersion = null;
                nameField.setDisable(false);
                nameField.clear();
                createTitle.setText("Versions");
                memoryBox.setValue(MEMORY_DEFAULT);
                jvmArgsField.clear();
                javaPathField.clear();
            }
            updateMemoryHint();
            versionSearch.clear();
            formError.setText("");
            buildTypeControls();
            loadVersions();
        }
        if (!createView.isVisible()) {
            listView.setVisible(false);
            createView.setVisible(true);
            Anim.pageIn(createView);
        }
    }

    private void showList() {
        createView.setVisible(false);
        listView.setVisible(true);
        Anim.pageIn(listView);
        refreshGrid(true);
    }

    // ── versions ──────────────────────────────────────────────────────────

    private void loadVersions() {
        boolean releasesOnly = FILTER_RELEASES.equals(filterBox.getValue());
        List<LaunchManager.VersionEntry> cached = releasesOnly ? releases : allVersions;
        if (cached != null) { renderVersions(); return; }

        int token = ++loadToken;
        versionCards.clear();
        versionGrid.getChildren().setAll(statusBox("Loading versions...", false));
        Thread.ofVirtual().start(() -> {
            try {
                List<LaunchManager.VersionEntry> list = mw.lm.fetchVersions(releasesOnly);
                Platform.runLater(() -> {
                    if (releasesOnly) releases = list; else allVersions = list;
                    if (token == loadToken) renderVersions();
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (token == loadToken)
                        versionGrid.getChildren().setAll(statusBox(
                            "Could not load Minecraft versions. Check your internet connection.", true));
                });
            }
        });
    }

    private List<LaunchManager.VersionEntry> currentVersions() {
        String f = filterBox.getValue();
        if (FILTER_RELEASES.equals(f)) return releases == null ? List.of() : releases;
        if (allVersions == null) return List.of();
        if (FILTER_SNAPSHOTS.equals(f))
            return allVersions.stream().filter(v -> "snapshot".equals(v.type())).toList();
        return allVersions;
    }

    private void renderVersions() {
        List<LaunchManager.VersionEntry> list = currentVersions();
        String q = versionSearch.getText() == null ? "" : versionSearch.getText().trim().toLowerCase();

        versionGrid.getChildren().clear();
        versionCards.clear();
        int i = 0;
        for (LaunchManager.VersionEntry v : list) {
            if (!q.isEmpty() && !v.id().toLowerCase().contains(q)) continue;
            VBox card = versionCard(v);
            versionCards.put(v.id(), card);
            versionGrid.getChildren().add(card);
            if (i < 16) CardAnimations.animateIn(card, i);
            else CardAnimations.attachHover(card);
            i++;
        }
        if (versionGrid.getChildren().isEmpty())
            versionGrid.getChildren().add(statusBox(
                q.isEmpty() ? "No versions found." : "No versions match \"" + versionSearch.getText().trim() + "\"", false));

        syncing = true;
        versionBox.getItems().setAll(list.stream().map(LaunchManager.VersionEntry::id).toList());
        syncing = false;

        if (selectedVersion == null && !list.isEmpty()) selectVersion(list.get(0).id());
        else selectVersion(selectedVersion);
    }

    private VBox versionCard(LaunchManager.VersionEntry v) {
        StackPane cover = cover(v.id(), 96, v.id().length() > 8 ? 18 : 28);
        StackPane badge = checkBadge(20);
        badge.setVisible(false);
        cover.getChildren().add(badge);

        Label name = new Label("Minecraft " + v.id());
        name.setStyle("-fx-text-fill: white; -fx-font-size: 13px; -fx-font-weight: bold;");
        Label tag = new Label(versionTag(v));
        tag.setStyle("-fx-text-fill: #6b6b78; -fx-font-size: 11px;");
        VBox body = new VBox(2, name, tag);
        body.setPadding(new Insets(10, 12, 12, 12));

        VBox card = new VBox(cover, body);
        card.setPrefWidth(196);
        card.setMaxWidth(196);
        card.setStyle(cardStyle(false, 12));
        card.getProperties().put("badge", badge);
        card.setOnMouseClicked(e -> { if (!creating) selectVersion(v.id()); });
        return card;
    }

    private String versionTag(LaunchManager.VersionEntry v) {
        if ("snapshot".equals(v.type())) return "Snapshot";
        if (v.type().startsWith("old")) return "Legacy";
        // Say plainly whether ORPHIX Client runs here. A version with no bundled jar still
        // plays, but none of ORPHIX's own features load, and the card should not imply
        // otherwise just because the version is new.
        if (!VersionSupport.hasOrphixClient(v.id())) return "Vanilla only";
        if (releases != null && !releases.isEmpty() && releases.get(0).id().equals(v.id()))
            return "Latest release";
        return "ORPHIX Client";
    }

    /** The sentence shown under a version, explaining what ORPHIX can do with it. */
    private String versionNote(String id) {
        return VersionSupport.of(id).reason();
    }

    private void selectVersion(String id) {
        selectedVersion = id;
        versionCards.forEach((k, card) -> {
            boolean on = k.equals(id);
            card.setStyle(cardStyle(on, 12));
            ((Node) card.getProperties().get("badge")).setVisible(on);
        });
        syncing = true;
        versionBox.setValue(id);
        syncing = false;
        refreshPanel();
    }

    private void setType(PType t) {
        if (creating) return;
        type = t;
        buildTypeControls();
        refreshPanel();
    }

    // ── panel ─────────────────────────────────────────────────────────────

    private void refreshPanel() {
        previewHolder.getChildren().clear();
        if (selectedVersion != null) {
            StackPane prev = cover(selectedVersion, 130, selectedVersion.length() > 8 ? 26 : 42);
            Label chip = new Label(type.label + (type.fabric ? " · Fabric" : ""));
            chip.setStyle("-fx-text-fill: white; -fx-background-color: rgba(0,0,0,.45);" +
                          "-fx-background-radius: 6; -fx-padding: 3 8; -fx-font-size: 11px; -fx-font-weight: bold;");
            StackPane.setAlignment(chip, Pos.TOP_LEFT);
            StackPane.setMargin(chip, new Insets(10));
            prev.getChildren().add(chip);
            previewHolder.getChildren().add(prev);
        }

        if (editing == null) {
            String current = nameField.getText() == null ? "" : nameField.getText();
            if (current.isBlank() || current.equals(lastSuggestion)) {
                lastSuggestion = suggestName();
                nameField.setText(lastSuggestion);
            }
        }

        String kind = selectedVersion == null ? "" : isSnapshot(selectedVersion) ? "Snapshot · " : "Release · ";
        versionInfo.setText(kind + switch (type) {
            case ORPHIX  -> "Fabric + ORPHIX Client + 5 FPS mods" + orphixNote();
            case FABRIC  -> "Fabric + ORPHIX Client + Sodium, Lithium" + orphixNote();
            case VANILLA -> "No loader · official Minecraft";
            default      -> "Not available yet";
        });

        validate();
    }

    private String orphixNote() {
        return selectedVersion != null && !com.papia.manager.OrphixMod.supports(selectedVersion)
            ? " (ORPHIX Client is not available for " + selectedVersion + " yet)" : "";
    }

    private String suggestName() {
        if (selectedVersion == null) return "";
        String base = selectedVersion + " " + type.label;
        String name = base;
        int n = 2;
        while (Files.exists(mw.pm.profileJson(name))) name = base + " " + n++;
        return name;
    }

    /** Returns the first problem with the form, or null; also updates the error label and button. */
    private String validate() {
        String err = null;
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (selectedVersion == null) err = "Select a Minecraft version.";
        else if (!type.supported) err = type.desc;
        else if (type.fabric && !fabricSupported(selectedVersion))
            err = "Fabric needs Minecraft 1.14 or newer. Choose Vanilla or a newer version.";
        else if (javaPathField != null && !javaPathField.getText().isBlank()
                && !Files.isRegularFile(java.nio.file.Path.of(javaPathField.getText().trim())))
            err = "The Java path does not point to a file.";
        else if (editing == null) {
            if (name.isEmpty()) err = "Enter a profile name.";
            else if (name.length() > 40) err = "Keep the name under 40 characters.";
            else if (!name.matches("[A-Za-z0-9 _.\\-]+"))
                err = "Use letters, numbers, spaces, dots, dashes or underscores.";
            else if (Files.exists(mw.pm.profileJson(name)))
                err = "A profile with this name already exists.";
        }
        formError.setText(err == null ? "" : err);
        createBtn.setDisable(err != null || creating);
        createBtn.setText(editing != null ? "Save Changes"
            : selectedVersion == null ? "Create Profile" : "Create Profile (" + selectedVersion + ")");
        return err;
    }

    private void updateMemoryHint() {
        long total = com.papia.model.Settings.totalMemoryMb();
        String v = memoryBox.getValue();
        String effective = v == null || MEMORY_DEFAULT.equals(v) ? mw.settings.getRamMax() : v;
        long mb = effective.toUpperCase().endsWith("G")
            ? Math.round(Double.parseDouble(effective.substring(0, effective.length() - 1)) * 1024)
            : Long.parseLong(effective.replaceAll("\\D", "").isEmpty() ? "0" : effective.replaceAll("\\D", ""));
        String pc = total > 0 ? String.format(" · this PC has %.1f GB", total / 1024.0) : "";
        if (total > 0 && mb > total - 1536) {
            memoryHint.setText("Too much for this PC" + pc + ". Leave at least 1.5 GB for Windows.");
            memoryHint.setStyle("-fx-text-fill: #fbbf24; -fx-font-size: 11px;");
        } else {
            memoryHint.setText("Minecraft will use up to " + effective + pc
                + ". 2–3 GB is enough for most profiles.");
            memoryHint.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");
        }
    }

    private static boolean fabricSupported(String id) {
        var m = java.util.regex.Pattern.compile("^1\\.(\\d+)").matcher(id);
        if (m.find()) return Integer.parseInt(m.group(1)) >= 14;
        return !id.startsWith("a") && !id.startsWith("b") && !id.startsWith("rd-") && !id.startsWith("c0");
    }

    private boolean isSnapshot(String id) {
        if (allVersions != null)
            for (var v : allVersions) if (v.id().equals(id)) return "snapshot".equals(v.type());
        if (releases != null)
            for (var v : releases) if (v.id().equals(id)) return false;
        return !id.matches("\\d+\\.\\d+(\\.\\d+)?");
    }

    // ── create / save ─────────────────────────────────────────────────────

    private void doCreate() {
        if (creating || validate() != null) return;

        final PType t = type;
        final String ver = selectedVersion;
        final Profile old = editing;
        final String name = old != null ? old.getName() : nameField.getText().trim();
        final String vtype = isSnapshot(ver) ? "snapshot" : "release";
        final boolean installPack = t.fabric
            && (old == null || !t.id.equals(old.getProfileType()));
        final String ramMax = MEMORY_DEFAULT.equals(memoryBox.getValue()) ? "" : memoryBox.getValue();
        final String jvmArgs = jvmArgsField.getText() == null ? "" : jvmArgsField.getText().trim();
        final String javaPath = javaPathField.getText() == null ? "" : javaPathField.getText().trim();

        setCreating(true, old == null ? "Preparing profile..." : "Saving changes...");

        Thread.ofVirtual().start(() -> {
            List<String> missing = new ArrayList<>();
            try {
                String fabric = "";
                if (t.fabric) {
                    boolean keep = old != null && old.isMods() && ver.equals(old.getVersion())
                        && !old.getFabricLoader().isBlank();
                    if (keep) fabric = old.getFabricLoader();
                    else {
                        progress("Finding Fabric loader for " + ver + "...");
                        fabric = resolveFabricLoader(ver);
                    }
                }

                Profile p = new Profile(name, ver, vtype, t.fabric, fabric,
                    old != null ? old.getIcon() : t.color);
                p.setProfileType(t.id);
                p.setRamMax(ramMax);
                p.setJvmArgs(jvmArgs);
                p.setJavaPath(javaPath);

                if (old == null) {
                    progress("Saving profile...");
                    mw.pm.createProfile(p);
                } else {
                    p.setCreated(old.getCreated());
                    p.setLastPlayed(old.getLastPlayed());
                    mw.pm.updateProfile(p);
                }

                if (installPack) {
                    String[][] pack = t == PType.ORPHIX ? ORPHIX_PACK : FABRIC_PACK;
                    for (String[] mod : pack) {
                        progress("Installing " + mod[1] + "...");
                        try {
                            modrinth.installProject(mod[0], mw.pm.modsDir(name), ver,
                                new ArrayList<>(), s -> {});
                        } catch (Exception ex) {
                            missing.add(mod[1]);
                        }
                    }
                }
                if (t.fabric) {
                    progress("Installing ORPHIX Client...");
                    if (com.papia.manager.OrphixMod.ensure(ver, mw.pm.modsDir(name))) {
                        try {
                            modrinth.installProject("fabric-api", mw.pm.modsDir(name), ver, new ArrayList<>(), s -> {});
                        } catch (Exception ex) {
                            missing.add("Fabric API (needed by ORPHIX Client)");
                        }
                    } else {
                        missing.add("ORPHIX Client");
                    }
                }

                String staleModsFor = old != null && old.isMods() && !ver.equals(old.getVersion())
                    ? old.getVersion() : null;
                Platform.runLater(() -> finishCreate(p, old == null, missing, staleModsFor));
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    setCreating(false, null);
                    validate();
                    formError.setText(String.valueOf(ex.getMessage()));
                    mw.overlay.toast(String.valueOf(ex.getMessage()), true);
                });
            }
        });
    }

    private String resolveFabricLoader(String mcVersion) throws IOException {
        List<LaunchManager.FabricEntry> loaders = mw.lm.fetchFabricLoaders(mcVersion);
        if (loaders.isEmpty())
            throw new IOException("Fabric is not available for Minecraft " + mcVersion
                + ", or the Fabric server could not be reached.");
        for (var l : loaders) if (l.stable()) return l.version();
        return loaders.get(0).version();
    }

    private void finishCreate(Profile p, boolean isNew, List<String> missing, String staleModsFor) {
        setCreating(false, null);
        boolean wasSelected = mw.selectedProfile != null
            && mw.selectedProfile.getName().equals(p.getName());
        if (isNew || wasSelected) mw.selectProfile(p);
        editing = null;
        showList();
        mw.overlay.toast(isNew
            ? "Profile \"" + p.getName() + "\" created. Press PLAY on Home to start."
            : "Saved \"" + p.getName() + "\"", false);
        if (!missing.isEmpty())
            mw.overlay.toast("Not available for Minecraft " + p.getVersion() + " yet: "
                + String.join(", ", missing), true);
        if (staleModsFor != null)
            mw.overlay.toast("Mods in this profile were made for " + staleModsFor
                + ". Update them in Explore.", true);
    }

    private void setCreating(boolean on, String message) {
        creating = on;
        panelForm.setDisable(on);
        versionGrid.setDisable(on);
        categoryBar.setDisable(on);
        filterBox.setDisable(on);
        versionSearch.setDisable(on);
        show(progressRow, on);
        if (message != null) progressText.setText(message);
        createBtn.setDisable(on);
    }

    private void progress(String msg) {
        Platform.runLater(() -> progressText.setText(msg));
    }

    // ══════════════════════════════════════════════════════════════════════
    //  VISUAL HELPERS
    // ══════════════════════════════════════════════════════════════════════

    private static javafx.scene.image.Image heroImage;
    private static boolean heroTried;

    /** The launcher's own bundled artwork, or null when the resource is missing. */
    private static javafx.scene.image.Image heroImage() {
        if (!heroTried) {
            heroTried = true;
            try (var in = ProfilesPage.class.getResourceAsStream("/images/hero-bg.jpg")) {
                if (in != null) {
                    javafx.scene.image.Image img = new javafx.scene.image.Image(in);
                    if (!img.isError() && img.getWidth() > 0) heroImage = img;
                }
            } catch (Exception ignored) { }
        }
        return heroImage;
    }

    /**
     * Version / profile cover: the bundled ORPHIX artwork under a violet shade with
     * the real version number, falling back to a procedural blocky landscape when
     * the image resource is unavailable. No stock or third-party artwork is implied
     * to be a screenshot of the version.
     */
    private StackPane cover(String version, double h, double fontSize) {
        String[] b = BIOMES[Math.floorMod(version.hashCode(), BIOMES.length)];
        String dirtDark = hex(Color.web(b[3]).darker());

        StackPane sp = new StackPane();
        sp.setMinHeight(h);
        sp.setPrefHeight(h);
        sp.setMaxHeight(h);
        sp.setStyle("-fx-background-color: linear-gradient(to bottom, " + b[0] + ", " + b[1] + ");");

        double groundH = Math.round(h * 0.34);
        Region ground = block(Double.MAX_VALUE, groundH,
            "linear-gradient(to bottom, " + b[2] + " 0%, " + b[2] + " 24%, " + b[3] + " 24%, " + dirtDark + " 100%)");
        StackPane.setAlignment(ground, Pos.BOTTOM_CENTER);

        Region hill = block(h * 0.62, h * 0.14, b[2]);
        StackPane.setAlignment(hill, Pos.BOTTOM_LEFT);
        StackPane.setMargin(hill, new Insets(0, 0, groundH - 1, h * 0.25));
        Region hillTop = block(h * 0.28, h * 0.1, b[2]);
        StackPane.setAlignment(hillTop, Pos.BOTTOM_LEFT);
        StackPane.setMargin(hillTop, new Insets(0, 0, groundH + h * 0.14 - 2, h * 0.42));

        Region sun = block(h * 0.15, h * 0.15, "#fff6c8");
        sun.setEffect(new javafx.scene.effect.DropShadow(16, Color.web("#fff6c8", 0.8)));
        StackPane.setAlignment(sun, Pos.TOP_CENTER);
        StackPane.setMargin(sun, new Insets(h * 0.16, 0, 0, h * 0.9));

        Label num = new Label(version);
        num.setStyle("-fx-text-fill: white; -fx-font-size: " + fontSize + "px; -fx-font-weight: bold;");
        num.setEffect(new javafx.scene.effect.DropShadow(8, Color.web("#000000", 0.55)));
        StackPane.setAlignment(num, Pos.BOTTOM_LEFT);
        StackPane.setMargin(num, new Insets(0, 0, 6, 12));

        javafx.scene.image.Image hero = heroImage();
        if (hero != null) {
            javafx.scene.image.ImageView art = new javafx.scene.image.ImageView(hero);
            art.setPreserveRatio(true);
            art.setSmooth(true);
            art.setMouseTransparent(true);
            // Cover the card: height fixed, width follows the card via the clip.
            art.setFitHeight(h);
            art.fitWidthProperty().bind(sp.widthProperty());
            Region shade = new Region();
            shade.setMouseTransparent(true);
            shade.setStyle("-fx-background-color: linear-gradient(to bottom,"
                + " rgba(20,8,48,0.18), rgba(10,6,32,0.72));");
            sp.getChildren().addAll(art, shade, num);
        } else {
            sp.getChildren().addAll(sun, hill, hillTop, ground, num);
        }

        // round the top corners only
        Rectangle clip = new Rectangle();
        clip.setArcWidth(22);
        clip.setArcHeight(22);
        clip.widthProperty().bind(sp.widthProperty());
        clip.setHeight(h + 24);
        sp.setClip(clip);
        return sp;
    }

    private static Region block(double w, double h, String fill) {
        Region r = new Region();
        r.setMinSize(Region.USE_PREF_SIZE, h);
        r.setPrefSize(w == Double.MAX_VALUE ? 10 : w, h);
        r.setMaxSize(w, h);
        r.setStyle("-fx-background-color: " + fill + ";");
        r.setMouseTransparent(true);
        return r;
    }

    private StackPane typeIcon(PType t, double size) {
        StackPane sp = new StackPane();
        sp.setMinSize(size, size);
        sp.setMaxSize(size, size);
        String bg = t == PType.ORPHIX ? "linear-gradient(to bottom right, #7c3aed, #6d28d9)" : t.color;
        sp.setStyle("-fx-background-color: " + bg + "; -fx-background-radius: " + (size * 0.24) + ";");
        if (t == PType.ORPHIX) {
            sp.getChildren().add(svg(BOLT, size * 0.55, "white"));
        } else {
            Label l = new Label(t.label.substring(0, 1));
            l.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: " + (int) (size * 0.48) + "px;");
            sp.getChildren().add(l);
        }
        return sp;
    }

    private StackPane checkBadge(double size) {
        StackPane b = new StackPane(svg(Icons.CHECK, size * 0.65, "white"));
        b.setMinSize(size, size);
        b.setMaxSize(size, size);
        b.setStyle("-fx-background-color: #7c3aed; -fx-background-radius: " + size + ";");
        b.setEffect(new javafx.scene.effect.DropShadow(8, Color.web("#000000", 0.4)));
        StackPane.setAlignment(b, Pos.TOP_RIGHT);
        StackPane.setMargin(b, new Insets(10));
        return b;
    }

    private static Pane svg(String path, double size, String fill) {
        SVGPath s = new SVGPath();
        s.setContent(path);
        s.setFill(Color.web(fill));
        s.getTransforms().add(new Scale(size / 24.0, size / 24.0, 0, 0));
        Pane p = new Pane(s);
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);
        p.setMouseTransparent(true);
        return p;
    }

    private VBox statusBox(String text, boolean retry) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 13px;");
        VBox box = new VBox(12, l);
        box.setPadding(new Insets(30, 4, 30, 4));
        if (retry) {
            Button b = orangeBtn("Retry", 12);
            b.setOnAction(e -> loadVersions());
            box.getChildren().add(b);
        }
        return box;
    }

    private static String cardStyle(boolean selected, int radius) {
        return "-fx-background-color: #10102a; -fx-background-radius: " + radius + ";" +
               "-fx-border-color: " + (selected ? "#8b5cf6" : "rgba(139,92,246,0.08)") + ";" +
               "-fx-border-radius: " + radius + "; -fx-border-width: 2; -fx-cursor: hand;";
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x",
            (int) Math.round(c.getRed() * 255), (int) Math.round(c.getGreen() * 255),
            (int) Math.round(c.getBlue() * 255));
    }

    private static void show(Node n, boolean v) { n.setVisible(v); n.setManaged(v); }

    private static ScrollPane scroll(Region content) {
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setStyle("-fx-background: #0a0a1a; -fx-background-color: #0a0a1a;");
        return sp;
    }

    private Label fieldLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: #6b6b78; -fx-font-size: 11px; -fx-font-weight: bold;");
        return l;
    }

    private Button orangeBtn(String text, int fontSize) {
        Button b = new Button(text);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setFocusTraversable(false);
        b.setStyle("-fx-background-color: linear-gradient(to bottom right, #7c3aed, #6d28d9);" +
                   "-fx-text-fill: white; -fx-font-size: " + fontSize + "px; -fx-font-weight: bold;" +
                   "-fx-background-radius: 10; -fx-padding: 9 18; -fx-cursor: hand;" +
                   "-fx-effect: dropshadow(gaussian, rgba(139,92,246,0.3), 14, 0, 0, 4);");
        Anim.press(b);
        return b;
    }

    private Button cardBtn(String text) {
        Button b = new Button(text);
        b.setFocusTraversable(false);
        b.setStyle("-fx-background-color: #22222a; -fx-text-fill: #d4d4dc; -fx-font-size: 12px;" +
                   "-fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 8; -fx-background-radius: 8;" +
                   "-fx-padding: 7 10; -fx-cursor: hand;");
        return b;
    }

    private TextField searchField(String prompt, double width) {
        TextField tf = new TextField();
        tf.setPromptText(prompt);
        tf.setPrefWidth(width);
        tf.setStyle("-fx-background-color: #12122a; -fx-text-fill: #e8e8ec;" +
                    "-fx-prompt-text-fill: #5f5f6c; -fx-border-color: rgba(139,92,246,0.08);" +
                    "-fx-border-radius: 8; -fx-background-radius: 8; -fx-font-size: 12px; -fx-padding: 8 12;");
        return tf;
    }

    private void styleField(TextField tf) {
        tf.setStyle("-fx-background-color: #12122a; -fx-text-fill: #e8e8ec;" +
                    "-fx-prompt-text-fill: #5f5f6c;" +
                    "-fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 8;" +
                    "-fx-background-radius: 8; -fx-font-size: 13px; -fx-padding: 9 12;");
    }

    private void styleCombo(ComboBox<String> box) {
        box.setMaxWidth(Double.MAX_VALUE);
        box.setStyle("-fx-background-color: #12122a;" +
                     "-fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 8;" +
                     "-fx-background-radius: 8;");
        box.setCellFactory(lv -> darkCell(box, false));
        box.setButtonCell(darkCell(box, true));
    }

    private ListCell<String> darkCell(ComboBox<String> box, boolean isButton) {
        return new ListCell<>() {
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(isButton ? box.getPromptText() : null);
                    setStyle("-fx-text-fill: #6e7681; -fx-background-color: #12122a;");
                } else {
                    setText(item);
                    setStyle("-fx-text-fill: #e8e8ec; -fx-background-color: #12122a;");
                }
            }
        };
    }
}
