package com.papia.ui.pages;

import com.google.gson.*;
import com.papia.manager.ModrinthClient;
import com.papia.model.Profile;
import com.papia.ui.MainWindow;
import com.papia.util.LauncherConfig;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.util.Duration;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class ModsPage extends BasePage {

    private static final String API = ModrinthClient.API;
    private static final int    PAGE = 20;

    private static final String CARD =
        "-fx-background-color: #16161c; -fx-background-radius: 12;" +
        "-fx-border-color: rgba(255,255,255,.07); -fx-border-radius: 12;";
    private static final String CARD_HOVER =
        "-fx-background-color: #1a1a20; -fx-background-radius: 12;" +
        "-fx-border-color: rgba(249,115,22,.38); -fx-border-radius: 12;";

    private static final String[][] CATS = {
        {"All", ""}, {"Optimization", "optimization"}, {"Utility", "utility"},
        {"Adventure", "adventure"}, {"Technology", "technology"}, {"Magic", "magic"},
        {"Decoration", "decoration"}, {"Library", "library"}, {"World gen", "worldgen"},
        {"Equipment", "equipment"}, {"Mobs", "mobs"}, {"Game mechanics", "game-mechanics"}
    };
    private static final String[] SORT_LABELS =
        {"Relevance", "Downloads", "Followers", "Newest", "Recently updated"};
    private static final String[] SORTS =
        {"relevance", "downloads", "follows", "newest", "updated"};

    private final ModrinthClient modrinth = new ModrinthClient();

    private record ModInfo(Path path, String id, String name, String version, String authors,
                           String description, long kb, byte[] icon, boolean enabled, String sha1,
                           Set<String> provides, Set<String> depends, Set<String> breaks) {}

    /** Dependency ids that are always present (not separate mod files). */
    private static final Set<String> BUILTIN_IDS = Set.of("minecraft", "java", "fabricloader", "fabric-loader");

    private final boolean explore;
    /** installed file name -> newer Modrinth version (after "Check for updates") */
    private final Map<String, JsonObject> updates = new HashMap<>();

    // state
    private Profile current;
    private String category = null;
    private int offset = 0;
    private int searchToken = 0, loadToken = 0, drawerToken = 0;
    private List<ModInfo> installedAll = new ArrayList<>();
    private final List<Animation> skeletonAnims = new ArrayList<>();
    private final PauseTransition debounce = new PauseTransition(Duration.millis(450));

    // ui
    private StackPane pageRoot;
    private VBox content, pickerSection, workspace, browsePane, installedPane, resultsBox, modsList;
    private HBox profileBar;
    private Button addBtn, tabBrowse, tabInstalled, moreBtn;
    private TextField searchField, installedFilter;
    private ComboBox<String> sortBox;
    private FlowPane chipsRow;
    private Label searchStatus;

    // drawer
    private StackPane drawerLayer;
    private Region scrim;
    private VBox drawer, drawerBody;

    /** explore = open on Modrinth browsing (EXPLORE); otherwise on installed mods (MODS). */
    public ModsPage(MainWindow mw, boolean explore) {
        super(mw);
        this.explore = explore;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  BUILD
    // ══════════════════════════════════════════════════════════════════════

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background: #111114; -fx-background-color: #111114;");

        content = new VBox(18);
        content.setPadding(new Insets(28, 32, 32, 32));
        content.setStyle("-fx-background-color: #111114;");

        // header
        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        VBox titleBox = new VBox(2,
            pageTitle(explore ? "Explore" : "Mods"),
            pageSub(explore ? "Discover and install Fabric mods from Modrinth"
                            : "Manage, update and check the mods in your Fabric profiles"));
        addBtn = primaryBtn("+ Add .jar");
        addBtn.setOnAction(e -> addMods());
        show(addBtn, false);
        header.getChildren().addAll(titleBox, hSpacer(), addBtn);

        pickerSection = new VBox(14);
        profileBar = new HBox(14);
        show(profileBar, false);
        workspace = new VBox(16);
        show(workspace, false);
        buildWorkspace();

        content.getChildren().addAll(header, pickerSection, profileBar, workspace);
        scroll.setContent(content);

        buildDrawer();
        pageRoot = new StackPane(scroll, drawerLayer);
        root = pageRoot;

        debounce.setOnFinished(e -> { if (current != null) runSearch(true); });
        return pageRoot;
    }

    private void buildWorkspace() {
        // ── tab switcher ──────────────────────────────────────────────────
        tabBrowse = new Button("Browse Modrinth");
        tabInstalled = new Button("Installed (0)");
        tabBrowse.setOnAction(e -> setTab(true));
        tabInstalled.setOnAction(e -> setTab(false));
        HBox tabs = new HBox(6, tabBrowse, tabInstalled);
        tabs.setPadding(new Insets(5));
        tabs.setMaxWidth(Region.USE_PREF_SIZE);
        tabs.setStyle("-fx-background-color: #16161c; -fx-background-radius: 11;" +
                      "-fx-border-color: rgba(255,255,255,.07); -fx-border-radius: 11;");

        // ── browse pane ───────────────────────────────────────────────────
        searchField = new TextField();
        searchField.setPromptText("Search mods (Sodium, Lithium, Iris...)");
        searchField.setStyle(
            "-fx-background-color: #1a1a20; -fx-text-fill: #e8e8ec;" +
            "-fx-prompt-text-fill: #6e7681;" +
            "-fx-border-color: rgba(255,255,255,.14); -fx-border-radius: 9;" +
            "-fx-background-radius: 9; -fx-font-size: 13px; -fx-padding: 11 14;");
        HBox.setHgrow(searchField, Priority.ALWAYS);
        searchField.textProperty().addListener((o, a, b) -> debounce.playFromStart());
        searchField.setOnAction(e -> { debounce.stop(); runSearch(true); });

        sortBox = new ComboBox<>();
        sortBox.getItems().addAll(SORT_LABELS);
        sortBox.getSelectionModel().select(0);
        styleCombo(sortBox);
        sortBox.setPrefWidth(170);
        sortBox.setOnAction(e -> { if (current != null) runSearch(true); });

        Button searchBtn = primaryBtn("Search");
        searchBtn.setOnAction(e -> { debounce.stop(); runSearch(true); });
        HBox searchRow = new HBox(10, searchField, sortBox, searchBtn);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        chipsRow = new FlowPane(8, 8);
        buildChips();

        searchStatus = new Label("");
        searchStatus.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");

        resultsBox = new VBox(10);

        moreBtn = new Button("Load more");
        moreBtn.setStyle(outlineStyle());
        moreBtn.setMaxWidth(220);
        moreBtn.setOnAction(e -> runSearch(false));
        show(moreBtn, false);
        HBox moreRow = new HBox(moreBtn);
        moreRow.setAlignment(Pos.CENTER);

        browsePane = new VBox(14, searchRow, chipsRow, searchStatus, resultsBox, moreRow);

        // ── installed pane ────────────────────────────────────────────────
        installedFilter = new TextField();
        installedFilter.setPromptText("Filter installed mods...");
        installedFilter.setStyle(searchField.getStyle());
        installedFilter.textProperty().addListener((o, a, b) -> renderInstalled());
        modsList = new VBox(10);
        installedPane = new VBox(14, installedFilter, modsList);

        browsePane.managedProperty().bind(browsePane.visibleProperty());
        installedPane.managedProperty().bind(installedPane.visibleProperty());

        workspace.getChildren().addAll(tabs, browsePane, installedPane);
        setTab(explore);
    }

    private void setTab(boolean browse) {
        boolean wasBrowse = browsePane.isVisible();
        browsePane.setVisible(browse);
        installedPane.setVisible(!browse);
        tabBrowse.setStyle(tabStyle(browse));
        tabInstalled.setStyle(tabStyle(!browse));
        if (browse != wasBrowse) fadeIn(browse ? browsePane : installedPane, 0);
    }

    private void buildChips() {
        chipsRow.getChildren().clear();
        for (String[] c : CATS) {
            boolean on = (category == null && c[1].isEmpty()) || c[1].equals(category);
            Button b = new Button(c[0]);
            b.setStyle(chipStyle(on));
            b.setOnAction(e -> {
                category = c[1].isEmpty() ? null : c[1];
                buildChips();
                if (current != null) runSearch(true);
            });
            chipsRow.getChildren().add(b);
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  PROFILE PICKER
    // ══════════════════════════════════════════════════════════════════════

    @Override
    public void onShow() {
        List<Profile> all = profiles();
        if (current != null) {
            Profile fresh = null;
            for (Profile p : all) if (p.getName().equals(current.getName())) fresh = p;
            if (fresh == null || !fresh.isMods()) {
                showPicker();
            } else if (!String.valueOf(fresh.getVersion())
                    .equals(String.valueOf(current.getVersion()))) {
                selectProfile(fresh);
            } else {
                current = fresh;
                loadInstalled();
            }
        } else if (mw.selectedProfile != null && mw.selectedProfile.isMods()) {
            Profile sel = null;
            for (Profile p : all) if (p.getName().equals(mw.selectedProfile.getName())) sel = p;
            if (sel != null) selectProfile(sel); else showPicker();
        } else {
            showPicker();
        }
    }

    private List<Profile> profiles() {
        List<Profile> l = mw.pm.listProfiles();
        return l == null ? new ArrayList<>() : l;
    }

    private void showPicker() {
        current = null;
        searchToken++; loadToken++;
        closeDrawerNow();
        show(profileBar, false);
        show(workspace, false);
        show(addBtn, false);

        pickerSection.getChildren().clear();

        Label step = new Label("STEP 1");
        step.setStyle("-fx-text-fill: #f97316; -fx-font-size: 11px; -fx-font-weight: bold;");
        Label h = new Label("Choose a profile");
        h.setStyle("-fx-text-fill: white; -fx-font-size: 20px; -fx-font-weight: bold;");
        Label s = new Label("Mods are installed per profile, so pick the Fabric profile you want to add mods to.");
        s.setWrapText(true);
        s.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 13px;");
        pickerSection.getChildren().addAll(step, h, s);

        List<Profile> fabric = new ArrayList<>();
        for (Profile p : profiles()) if (p.isMods()) fabric.add(p);

        if (fabric.isEmpty()) {
            Button create = primaryBtn("Create a Fabric profile");
            create.setOnAction(e -> mw.requestNewProfile());
            pickerSection.getChildren().add(emptyCard("No Fabric profiles yet",
                "Create an ORPHIX or Fabric profile to install mods.", create));
        } else {
            FlowPane grid = new FlowPane(14, 14);
            int i = 0;
            for (Profile p : fabric) {
                Node c = profilePickCard(p);
                grid.getChildren().add(c);
                fadeIn(c, i++ * 50);
            }
            pickerSection.getChildren().add(grid);
        }
        show(pickerSection, true);
        fadeIn(pickerSection, 0);
    }

    private Node profilePickCard(Profile p) {
        VBox card = new VBox(10);
        card.setPrefWidth(240);
        card.setPadding(new Insets(16));

        Label name = new Label(p.getName());
        name.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 14px;");
        Label ver = new Label("Minecraft " + p.getVersion());
        ver.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        HBox badges = new HBox(6,
            badge("Fabric", "#b96eff", "rgba(185,110,255,.15)"));
        if (p.getFabricLoader() != null)
            badges.getChildren().add(badge("Loader " + p.getFabricLoader(), "#3fb950", "rgba(63,185,80,.12)"));

        HBox top = new HBox(10, avatar(p, 40), new VBox(2, name, ver));
        top.setAlignment(Pos.CENTER_LEFT);

        Button pick = new Button("Select profile");
        pick.setMaxWidth(Double.MAX_VALUE);
        pick.setStyle(
            "-fx-background-color: rgba(249,115,22,.12); -fx-text-fill: #f97316;" +
            "-fx-font-weight: bold; -fx-font-size: 12px; -fx-background-radius: 8;" +
            "-fx-cursor: hand; -fx-padding: 8 12;");
        pick.setOnAction(e -> selectProfile(p));

        card.getChildren().addAll(top, badges, pick);
        hoverCard(card);
        card.setOnMouseClicked(e -> selectProfile(p));
        return card;
    }

    private void selectProfile(Profile p) {
        current = p;
        show(pickerSection, false);
        buildProfileBar();
        show(profileBar, true);
        show(workspace, true);
        show(addBtn, true);
        category = null;
        updates.clear();
        buildChips();
        setTab(explore);
        fadeIn(profileBar, 0);
        fadeIn(workspace, 80);
        runSearch(true);
        loadInstalled();
    }

    private void buildProfileBar() {
        profileBar.getChildren().clear();
        profileBar.setAlignment(Pos.CENTER_LEFT);
        profileBar.setPadding(new Insets(14, 18, 14, 18));
        profileBar.setStyle(CARD);

        Label name = new Label(current.getName());
        name.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 15px;");
        Label meta = new Label("Minecraft " + current.getVersion() + "  •  Fabric"
            + (current.getFabricLoader() != null ? " " + current.getFabricLoader() : ""));
        meta.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");

        Button change = new Button("Change profile");
        change.setStyle(outlineStyle());
        change.setOnAction(e -> showPicker());

        profileBar.getChildren().addAll(avatar(current, 40), new VBox(2, name, meta), hSpacer(), change);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  SEARCH
    // ══════════════════════════════════════════════════════════════════════

    /** Runs a Modrinth search (used by the top-bar search box). */
    public void search(String query) {
        if (searchField == null) return;
        searchField.setText(query);
        if (current != null) { setTab(true); debounce.stop(); runSearch(true); }
    }

    private void runSearch(boolean reset) {
        final Profile p = current;
        if (p == null) return;
        final int token = ++searchToken;

        if (reset) {
            offset = 0;
            showSkeleton();
            show(moreBtn, false);
            searchStatus.setText("Searching Modrinth...");
        } else {
            moreBtn.setDisable(true);
            moreBtn.setText("Loading...");
        }

        final String q = searchField.getText() == null ? "" : searchField.getText().trim();
        final String mc = p.getVersion();
        final int off = offset;
        final String sort = SORTS[Math.max(0, sortBox.getSelectionModel().getSelectedIndex())];
        final String cat = category;

        Thread.ofVirtual().start(() -> {
            try {
                List<String> groups = new ArrayList<>();
                groups.add("[\"project_type:mod\"]");
                groups.add("[\"categories:fabric\"]");
                if (mc != null) groups.add("[\"versions:" + mc + "\"]");
                if (cat != null) groups.add("[\"categories:" + cat + "\"]");
                String facets = "[" + String.join(",", groups) + "]";

                String url = API + "/search?query=" + enc(q)
                    + "&facets=" + enc(facets)
                    + "&index=" + sort
                    + "&limit=" + PAGE + "&offset=" + off;

                JsonObject json = modrinth.fetchJson(url).getAsJsonObject();
                JsonArray hits = json.getAsJsonArray("hits");
                int total = json.has("total_hits") ? json.get("total_hits").getAsInt() : hits.size();

                Platform.runLater(() -> {
                    if (token != searchToken) return;
                    stopSkeleton();
                    if (reset) resultsBox.getChildren().clear();

                    if (hits.isEmpty() && reset) {
                        resultsBox.getChildren().add(emptyCard("No mods found",
                            "Nothing for Minecraft " + mc + " with these filters. Try another search or category.", null));
                        searchStatus.setText("0 results");
                        show(moreBtn, false);
                        return;
                    }

                    int i = 0;
                    for (JsonElement el : hits) {
                        Node c = buildResultCard(el.getAsJsonObject());
                        resultsBox.getChildren().add(c);
                        fadeIn(c, Math.min(i++, 10) * 35);
                    }
                    offset = off + hits.size();
                    searchStatus.setText("Showing " + offset + " of " + fmt(total) + " mods for Minecraft " + mc);
                    show(moreBtn, offset < total);
                    moreBtn.setDisable(false);
                    moreBtn.setText("Load more");
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (token != searchToken) return;
                    stopSkeleton();
                    if (reset) resultsBox.getChildren().clear();
                    Button retry = primaryBtn("Retry");
                    retry.setOnAction(ev -> runSearch(reset));
                    if (reset) resultsBox.getChildren().add(emptyCard("Search failed",
                        String.valueOf(e.getMessage()), retry));
                    searchStatus.setText("Search failed");
                    moreBtn.setDisable(false);
                    moreBtn.setText("Load more");
                });
            }
        });
    }

    private Node buildResultCard(JsonObject hit) {
        String title  = str(hit, "title", "Unknown");
        String desc   = str(hit, "description", "");
        String author = str(hit, "author", "Unknown");
        String slug   = str(hit, "slug", null);
        long dl       = lng(hit, "downloads");
        long follows  = lng(hit, "follows");
        String updated = date(str(hit, "date_modified", ""));

        HBox card = new HBox(14);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(14, 16, 14, 16));

        StackPane icon = iconPane(56, title.substring(0, 1).toUpperCase());
        String iconUrl = str(hit, "icon_url", null);
        if (iconUrl != null && !iconUrl.isBlank()) {
            loadIcon(icon, iconUrl, 56);
        }

        Label titleL = new Label(title);
        titleL.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 14px;");
        Label by = new Label("by " + author);
        by.setStyle("-fx-text-fill: #6e7681; -fx-font-size: 11px;");
        HBox titleRow = new HBox(8, titleL, by);
        titleRow.setAlignment(Pos.BASELINE_LEFT);

        Label descL = new Label(desc);
        descL.setWrapText(true);
        descL.setMaxHeight(34);
        descL.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");

        HBox meta = new HBox(12);
        meta.setAlignment(Pos.CENTER_LEFT);
        meta.getChildren().addAll(
            metaLabel("⬇ " + fmt(dl)),
            metaLabel("♥ " + fmt(follows)));
        if (!updated.isEmpty()) meta.getChildren().add(metaLabel("Updated " + updated));
        if (hit.has("categories") && hit.get("categories").isJsonArray()) {
            int n = 0;
            for (JsonElement c : hit.getAsJsonArray("categories")) {
                String cn = c.getAsString();
                if (cn.equals("fabric") || cn.equals("quilt") || cn.equals("forge")
                        || cn.equals("neoforge") || cn.equals("liteloader")) continue;
                if (n++ >= 2) break;
                meta.getChildren().add(badge(cn, "#c09eff", "rgba(185,110,255,.12)"));
            }
        }

        VBox info = new VBox(4, titleRow, descL, meta);
        HBox.setHgrow(info, Priority.ALWAYS);
        info.setMinWidth(0);

        Button install = new Button("Install");
        install.setMinWidth(Region.USE_PREF_SIZE);
        install.setStyle(installStyle(false, false));
        install.setDisable(slug == null);
        install.setOnMouseClicked(e -> e.consume());
        install.setOnAction(e -> startInstall(slug, install, false));

        card.getChildren().addAll(icon, info, install);
        hoverCard(card);
        card.setOnMouseClicked(e -> openDrawer(hit));
        return card;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  INSTALL (with required dependencies)
    // ══════════════════════════════════════════════════════════════════════

    private void startInstall(String slug, Button btn, boolean big) {
        final Profile p = current;
        if (p == null || slug == null) return;
        final String profileName = p.getName();
        final String mc = p.getVersion();

        btn.setDisable(true);
        btn.setText("Installing...");

        Thread.ofVirtual().start(() -> {
            List<String> installed = new ArrayList<>();
            try {
                modrinth.installProject(slug, mw.pm.modsDir(profileName), mc, installed,
                    msg -> Platform.runLater(() -> btn.setText(msg)));

                Platform.runLater(() -> {
                    btn.setText("Installed ✓");
                    btn.setStyle(installStyle(true, big));
                    btn.setDisable(true);
                    if (current != null && current.getName().equals(profileName)) loadInstalled();
                    String msg = installed.isEmpty() ? "Already installed"
                        : installed.size() == 1 ? "Installed " + installed.get(0)
                        : "Installed " + installed.size() + " files (including dependencies)";
                    mw.overlay.toast(msg, false);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    btn.setText("Install");
                    mw.overlay.toast("Install failed: " + ex.getMessage(), true);
                });
            }
        });
    }

    // ══════════════════════════════════════════════════════════════════════
    //  DETAIL DRAWER
    // ══════════════════════════════════════════════════════════════════════

    private void buildDrawer() {
        scrim = new Region();
        scrim.setStyle("-fx-background-color: rgba(0,0,0,.55);");
        scrim.setOnMouseClicked(e -> closeDrawer());

        drawerBody = new VBox(14);
        drawerBody.setPadding(new Insets(4, 22, 26, 22));
        ScrollPane sp = new ScrollPane(drawerBody);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        VBox.setVgrow(sp, Priority.ALWAYS);

        Label hl = new Label("Mod details");
        hl.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px; -fx-font-weight: bold;");
        Button close = new Button("✕");
        close.setStyle("-fx-background-color: #1a1a20; -fx-text-fill: #e8e8ec;" +
                       "-fx-background-radius: 8; -fx-cursor: hand; -fx-padding: 5 10;");
        close.setOnAction(e -> closeDrawer());
        HBox top = new HBox(hl, hSpacer(), close);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(16, 22, 10, 22));

        drawer = new VBox(top, sp);
        drawer.setPrefWidth(440);
        drawer.setMinWidth(340);
        drawer.setMaxWidth(440);
        drawer.setStyle("-fx-background-color: #0f141b;" +
                        "-fx-border-color: rgba(255,255,255,.08); -fx-border-width: 0 0 0 1;");
        StackPane.setAlignment(drawer, Pos.CENTER_RIGHT);

        drawerLayer = new StackPane(scrim, drawer);
        show(drawerLayer, false);
    }

    private void openDrawer(JsonObject hit) {
        final Profile p = current;
        if (p == null) return;
        final int token = ++drawerToken;
        final String mc = p.getVersion();

        String title  = str(hit, "title", "Unknown");
        String desc   = str(hit, "description", "");
        String author = str(hit, "author", "Unknown");
        String slug   = str(hit, "slug", null);

        drawerBody.getChildren().clear();

        StackPane icon = iconPane(72, title.substring(0, 1).toUpperCase());
        String iconUrl = str(hit, "icon_url", null);
        if (iconUrl != null && !iconUrl.isBlank()) {
            loadIcon(icon, iconUrl, 72);
        }
        Label t = new Label(title);
        t.setWrapText(true);
        t.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 20px;");
        Label a = new Label("by " + author);
        a.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        HBox head = new HBox(14, icon, new VBox(4, t, a));
        head.setAlignment(Pos.CENTER_LEFT);

        Label d = new Label(desc);
        d.setWrapText(true);
        d.setStyle("-fx-text-fill: #c9d1d9; -fx-font-size: 13px; -fx-line-spacing: 2;");

        HBox stats = new HBox(10,
            statBox("Downloads", fmt(lng(hit, "downloads"))),
            statBox("Followers", fmt(lng(hit, "follows"))),
            statBox("Updated", date(str(hit, "date_modified", "")).isEmpty()
                ? "—" : date(str(hit, "date_modified", ""))));

        VBox extra = new VBox(12);
        Label loading = new Label("Loading details...");
        loading.setStyle("-fx-text-fill: #6e7681; -fx-font-size: 12px;");
        extra.getChildren().add(loading);

        Button install = new Button("Install to " + p.getName());
        install.setMaxWidth(Double.MAX_VALUE);
        install.setStyle(installStyle(false, true));
        install.setDisable(true);
        install.setOnAction(e -> startInstall(slug, install, true));

        drawerBody.getChildren().addAll(head, d, stats, extra, install);

        // slide in
        show(drawerLayer, true);
        scrim.setOpacity(0);
        FadeTransition sf = new FadeTransition(Duration.millis(200), scrim);
        sf.setToValue(1);
        drawer.setTranslateX(drawer.getPrefWidth());
        TranslateTransition slide = new TranslateTransition(Duration.millis(260), drawer);
        slide.setToX(0);
        slide.setInterpolator(Interpolator.EASE_OUT);
        new ParallelTransition(sf, slide).play();

        if (slug == null) { extra.getChildren().setAll(muted("No details available.")); return; }

        Thread.ofVirtual().start(() -> {
            try {
                JsonObject proj = modrinth.fetchJson(API + "/project/" + enc(slug)).getAsJsonObject();
                JsonArray vers = modrinth.fetchVersions(slug, mc);
                Platform.runLater(() -> {
                    if (token != drawerToken) return;
                    fillDrawer(extra, install, proj, vers, mc);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (token != drawerToken) return;
                    extra.getChildren().setAll(muted("Could not load more details: " + e.getMessage()));
                    install.setDisable(false);
                });
            }
        });
    }

    private void fillDrawer(VBox extra, Button install, JsonObject proj, JsonArray vers, String mc) {
        extra.getChildren().clear();

        // gallery
        if (proj.has("gallery") && proj.get("gallery").isJsonArray()
                && !proj.getAsJsonArray("gallery").isEmpty()) {
            String gUrl = null;
            for (JsonElement ge : proj.getAsJsonArray("gallery")) {
                JsonObject g = ge.getAsJsonObject();
                if (gUrl == null) gUrl = str(g, "url", null);
                if (g.has("featured") && g.get("featured").getAsBoolean()) {
                    gUrl = str(g, "url", gUrl);
                    break;
                }
            }
            if (gUrl != null) {
                try {
                    ImageView iv = new ImageView();
                    iv.setFitHeight(0);
                    com.papia.ui.IconLoader.load(gUrl, 400, iv::setImage);
                    iv.setFitWidth(394);
                    iv.setPreserveRatio(true);
                    iv.setSmooth(true);
                    StackPane box = new StackPane(iv);
                    box.setStyle("-fx-background-color: #16161c; -fx-background-radius: 12;");
                    Rectangle clip = new Rectangle();
                    clip.widthProperty().bind(box.widthProperty());
                    clip.heightProperty().bind(box.heightProperty());
                    clip.setArcWidth(24); clip.setArcHeight(24);
                    box.setClip(clip);
                    extra.getChildren().add(box);
                    fadeIn(box, 0);
                } catch (Exception ignored) {}
            }
        }

        // chips
        FlowPane chips = new FlowPane(6, 6);
        if (proj.has("categories") && proj.get("categories").isJsonArray()) {
            int n = 0;
            for (JsonElement c : proj.getAsJsonArray("categories")) {
                if (n++ >= 6) break;
                chips.getChildren().add(badge(c.getAsString(), "#c09eff", "rgba(185,110,255,.14)"));
            }
        }
        String client = str(proj, "client_side", null), server = str(proj, "server_side", null);
        if (client != null) chips.getChildren().add(badge("Client: " + client, "#f97316", "rgba(249,115,22,.12)"));
        if (server != null) chips.getChildren().add(badge("Server: " + server, "#d29922", "rgba(210,153,34,.12)"));
        if (!chips.getChildren().isEmpty()) extra.getChildren().add(chips);

        // compatibility
        VBox compat = new VBox(4);
        compat.setPadding(new Insets(12, 14, 12, 14));
        if (vers.isEmpty()) {
            Label l = new Label("✕  No Fabric build for Minecraft " + mc);
            l.setStyle("-fx-text-fill: #ff6b6b; -fx-font-weight: bold; -fx-font-size: 13px;");
            compat.getChildren().add(l);
            compat.setStyle("-fx-background-color: rgba(255,107,107,.08); -fx-background-radius: 10;" +
                            "-fx-border-color: rgba(255,107,107,.25); -fx-border-radius: 10;");
            install.setText("Not available");
            install.setDisable(true);
        } else {
            JsonObject v = vers.get(0).getAsJsonObject();
            Label l = new Label("✓  Compatible with Minecraft " + mc);
            l.setStyle("-fx-text-fill: #3fb950; -fx-font-weight: bold; -fx-font-size: 13px;");
            String vn = str(v, "version_number", str(v, "name", "?"));
            String type = str(v, "version_type", "release");
            long kb = 0;
            if (v.has("files") && v.get("files").isJsonArray() && !v.getAsJsonArray("files").isEmpty())
                kb = lng(v.getAsJsonArray("files").get(0).getAsJsonObject(), "size") / 1024;
            int req = 0;
            if (v.has("dependencies") && v.get("dependencies").isJsonArray())
                for (JsonElement de : v.getAsJsonArray("dependencies"))
                    if ("required".equals(str(de.getAsJsonObject(), "dependency_type", ""))) req++;
            Label info = new Label("Latest: " + vn + "  •  " + type + "  •  "
                + date(str(v, "date_published", "")) + "  •  " + kb + " KB");
            info.setWrapText(true);
            info.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
            compat.getChildren().addAll(l, info);
            if (req > 0) {
                Label dep = new Label(req + " required dependenc" + (req == 1 ? "y" : "ies")
                    + " will be installed automatically");
                dep.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
                compat.getChildren().add(dep);
            }
            compat.setStyle("-fx-background-color: rgba(63,185,80,.08); -fx-background-radius: 10;" +
                            "-fx-border-color: rgba(63,185,80,.25); -fx-border-radius: 10;");
            install.setDisable(false);
        }
        extra.getChildren().add(compat);

        // links
        FlowPane links = new FlowPane(8, 8);
        String slug = str(proj, "slug", null);
        if (slug != null) links.getChildren().add(linkBtn("Modrinth", "https://modrinth.com/mod/" + slug));
        addLink(links, "Source", str(proj, "source_url", null));
        addLink(links, "Issues", str(proj, "issues_url", null));
        addLink(links, "Wiki", str(proj, "wiki_url", null));
        addLink(links, "Discord", str(proj, "discord_url", null));
        if (!links.getChildren().isEmpty()) extra.getChildren().add(links);

        for (int i = 0; i < extra.getChildren().size(); i++)
            fadeIn(extra.getChildren().get(i), i * 50);
    }

    private void addLink(FlowPane fp, String label, String url) {
        if (url != null && !url.isBlank()) fp.getChildren().add(linkBtn(label, url));
    }

    private Button linkBtn(String label, String url) {
        Button b = new Button(label + " ↗");
        b.setStyle(outlineStyle());
        b.setOnAction(e -> LauncherConfig.openUrl(url));
        return b;
    }

    private void closeDrawer() {
        drawerToken++;
        FadeTransition sf = new FadeTransition(Duration.millis(160), scrim);
        sf.setToValue(0);
        TranslateTransition slide = new TranslateTransition(Duration.millis(200), drawer);
        slide.setToX(drawer.getPrefWidth());
        slide.setInterpolator(Interpolator.EASE_IN);
        ParallelTransition pt = new ParallelTransition(sf, slide);
        pt.setOnFinished(e -> show(drawerLayer, false));
        pt.play();
    }

    private void closeDrawerNow() {
        drawerToken++;
        if (drawerLayer != null) show(drawerLayer, false);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  INSTALLED MODS
    // ══════════════════════════════════════════════════════════════════════

    private void loadInstalled() {
        final Profile p = current;
        if (p == null) return;
        final int token = ++loadToken;
        final String name = p.getName();

        Thread.ofVirtual().start(() -> {
            try {
                List<Path> mods = mw.pm.listMods(name);
                List<ModInfo> infos = new ArrayList<>();
                for (Path m : mods) infos.add(readModInfo(m));
                Platform.runLater(() -> {
                    if (token != loadToken) return;
                    installedAll = infos;
                    tabInstalled.setText("Installed (" + infos.size() + ")");
                    renderInstalled();
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (token != loadToken) return;
                    modsList.getChildren().setAll(
                        emptyCard("Could not read mods", String.valueOf(e.getMessage()), null));
                });
            }
        });
    }

    private void renderInstalled() {
        modsList.getChildren().clear();
        String f = installedFilter.getText() == null ? "" : installedFilter.getText().trim().toLowerCase();

        if (installedAll.isEmpty()) {
            Button browse = primaryBtn("Browse Modrinth");
            browse.setOnAction(e -> setTab(true));
            modsList.getChildren().add(emptyCard("No mods installed yet",
                "Browse Modrinth or add a .jar file to get started.", browse));
            return;
        }

        modsList.getChildren().add(installedToolbar());
        modsList.getChildren().add(compatibilityReport());

        int i = 0;
        int shown = 0;
        for (ModInfo mi : installedAll) {
            String fn = mi.path().getFileName().toString();
            if (!f.isEmpty() && !mi.name().toLowerCase().contains(f) && !fn.toLowerCase().contains(f)) continue;
            Node row = buildModRow(mi);
            modsList.getChildren().add(row);
            fadeIn(row, Math.min(i++, 10) * 30);
            shown++;
        }
        if (shown == 0)
            modsList.getChildren().add(emptyCard("No matches", "No installed mod matches “" + f + "”.", null));
    }

    private Node installedToolbar() {
        long enabled = installedAll.stream().filter(ModInfo::enabled).count();
        Label count = new Label(enabled + " enabled · " + (installedAll.size() - enabled) + " disabled"
            + (updates.isEmpty() ? "" : " · " + updates.size() + " update" + (updates.size() == 1 ? "" : "s")));
        count.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        Button check = new Button("Check for updates");
        check.setStyle(outlineStyle());
        check.setOnAction(e -> checkUpdates(check));
        HBox bar = new HBox(10, count, hSpacer(), check);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    /** Missing dependencies, declared incompatibilities and duplicate mods among enabled jars. */
    private Node compatibilityReport() {
        List<ModInfo> on = installedAll.stream().filter(ModInfo::enabled).toList();
        Set<String> provided = new HashSet<>(BUILTIN_IDS);
        Map<String, List<ModInfo>> byId = new HashMap<>();
        for (ModInfo m : on) {
            provided.addAll(m.provides());
            if (m.id() != null) {
                provided.add(m.id());
                byId.computeIfAbsent(m.id(), k -> new ArrayList<>()).add(m);
            }
        }

        List<String> problems = new ArrayList<>();
        for (ModInfo m : on) {
            for (String dep : m.depends())
                if (!provided.contains(dep)) problems.add(m.name() + " needs “" + dep + "”, which is not installed.");
            for (String b : m.breaks())
                if (byId.containsKey(b))
                    problems.add(m.name() + " is incompatible with " + byId.get(b).get(0).name() + ". Disable one of them.");
        }
        byId.forEach((id, list) -> {
            if (list.size() > 1)
                problems.add(list.size() + " copies of " + list.get(0).name() + " are enabled. Keep only one.");
        });

        boolean ok = problems.isEmpty();
        Label title = new Label(ok ? "✓  No problems found" : "⚠  " + problems.size()
            + (problems.size() == 1 ? " problem found" : " problems found"));
        title.setStyle("-fx-text-fill: " + (ok ? "#4ade80" : "#fbbf24") + "; -fx-font-size: 13px; -fx-font-weight: bold;");
        Label sub = new Label("Compatibility check for Minecraft " + current.getVersion()
            + " · dependencies, conflicts and duplicates");
        sub.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");
        VBox box = new VBox(6, title, sub);
        for (String p : problems) {
            Label l = new Label("•  " + p);
            l.setWrapText(true);
            l.setStyle("-fx-text-fill: #e8e8ec; -fx-font-size: 12px;");
            box.getChildren().add(l);
        }
        box.setPadding(new Insets(14, 16, 14, 16));
        box.setStyle(ok
            ? "-fx-background-color: rgba(34,197,94,.06); -fx-background-radius: 12;" +
              "-fx-border-color: rgba(34,197,94,.25); -fx-border-radius: 12;"
            : "-fx-background-color: rgba(251,191,36,.07); -fx-background-radius: 12;" +
              "-fx-border-color: rgba(251,191,36,.35); -fx-border-radius: 12;");
        return box;
    }

    private Node buildModRow(ModInfo mi) {
        String fileName = mi.path().getFileName().toString();

        HBox row = new HBox(14);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(12, 16, 12, 16));
        row.setOpacity(mi.enabled() ? 1 : 0.55);

        StackPane icon = iconPane(44, mi.name().substring(0, 1).toUpperCase());
        if (mi.icon() != null) {
            try { attachIcon(icon, new Image(new ByteArrayInputStream(mi.icon()), 88, 88, true, true), 44); }
            catch (Exception ignored) {}
        }

        Label nameL = new Label(mi.name() + (mi.enabled() ? "" : "  (disabled)"));
        nameL.setStyle("-fx-text-fill: #e8e8ec; -fx-font-weight: bold; -fx-font-size: 13px;");
        String sub = (mi.authors() != null ? "by " + mi.authors() + "  •  " : "")
                   + (mi.version() != null ? "v" + mi.version() + "  •  " : "")
                   + mi.kb() + " KB";
        Label subL = new Label(sub);
        subL.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");
        VBox info = new VBox(3, nameL, subL);
        if (mi.description() != null && !mi.description().isBlank()) {
            Label desc = new Label(mi.description());
            desc.setStyle("-fx-text-fill: #9b9baa; -fx-font-size: 11px;");
            desc.setMaxWidth(560);
            info.getChildren().add(desc);
        }
        HBox.setHgrow(info, Priority.ALWAYS);
        info.setMinWidth(0);

        row.getChildren().addAll(icon, info);

        JsonObject upd = updates.get(fileName);
        if (upd != null && mi.enabled()) {
            Button u = new Button("Update to " + str(upd, "version_number", "latest"));
            u.setStyle(installStyle(false, false));
            u.setOnAction(e -> applyUpdate(mi, upd, u));
            row.getChildren().add(u);
        }

        Button toggle = new Button(mi.enabled() ? "Disable" : "Enable");
        toggle.setStyle(outlineStyle());
        toggle.setOnAction(e -> setEnabled(mi, !mi.enabled()));

        Button rem = dangerBtn("Remove");
        rem.setOnAction(e -> confirmRemove(mi));

        row.getChildren().addAll(toggle, rem);
        hoverCard(row);
        return row;
    }

    private void setEnabled(ModInfo mi, boolean enabled) {
        if (current == null) return;
        final String profileName = current.getName();
        Thread.ofVirtual().start(() -> {
            try {
                mw.pm.setModEnabled(profileName, mi.path().getFileName().toString(), enabled);
                Platform.runLater(this::loadInstalled);
            } catch (Exception ex) {
                Platform.runLater(() -> mw.overlay.toast("Could not change " + mi.name()
                    + " (is the game running?): " + ex.getMessage(), true));
            }
        });
    }

    private void confirmRemove(ModInfo mi) {
        if (current == null) return;
        List<String> dependents = new ArrayList<>();
        Set<String> ids = new HashSet<>(mi.provides());
        if (mi.id() != null) ids.add(mi.id());
        for (ModInfo other : installedAll) {
            if (other == mi || !other.enabled()) continue;
            for (String d : other.depends()) if (ids.contains(d)) { dependents.add(other.name()); break; }
        }
        String msg = "Remove " + mi.name() + " from " + current.getName() + "? The file is deleted.";
        if (!dependents.isEmpty())
            msg += "\n\n" + String.join(", ", dependents) + (dependents.size() == 1 ? " depends" : " depend")
                + " on it and will stop working.";
        final String profileName = current.getName();
        final String fileName = mi.path().getFileName().toString();
        mw.overlay.confirm("Remove mod", msg, "Remove", true, () -> Thread.ofVirtual().start(() -> {
            try {
                mw.pm.removeMod(profileName, fileName);
                Platform.runLater(() -> {
                    loadInstalled();
                    mw.overlay.toast("Removed " + mi.name(), false);
                });
            } catch (Exception ex) {
                Platform.runLater(() ->
                    mw.overlay.toast("Could not remove: " + ex.getMessage(), true));
            }
        }));
    }

    private void checkUpdates(Button btn) {
        if (current == null) return;
        final String mc = current.getVersion();
        final List<ModInfo> mods = new ArrayList<>(installedAll);
        btn.setDisable(true);
        btn.setText("Checking...");
        Thread.ofVirtual().start(() -> {
            try {
                List<String> hashes = mods.stream().map(ModInfo::sha1).filter(Objects::nonNull).toList();
                JsonObject res = hashes.isEmpty() ? new JsonObject() : modrinth.checkUpdates(hashes, mc);
                Map<String, JsonObject> found = new HashMap<>();
                for (ModInfo m : mods) {
                    if (m.sha1() == null || !res.has(m.sha1())) continue;
                    JsonObject ver = res.getAsJsonObject(m.sha1());
                    JsonObject file = ModrinthClient.primaryFile(ver);
                    String newSha = file != null && file.has("hashes")
                        ? str(file.getAsJsonObject("hashes"), "sha1", null) : null;
                    if (newSha != null && !newSha.equalsIgnoreCase(m.sha1()))
                        found.put(m.path().getFileName().toString(), ver);
                }
                Platform.runLater(() -> {
                    updates.clear();
                    updates.putAll(found);
                    renderInstalled();
                    mw.overlay.toast(found.isEmpty() ? "All mods are up to date"
                        : found.size() + " update" + (found.size() == 1 ? "" : "s") + " available", false);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    btn.setText("Check for updates");
                    mw.overlay.toast("Update check failed: " + ex.getMessage(), true);
                });
            }
        });
    }

    /** Downloads the new version first; the old file is deleted only after that succeeded. */
    private void applyUpdate(ModInfo mi, JsonObject version, Button btn) {
        if (current == null) return;
        final String profileName = current.getName();
        final Path dir = mw.pm.modsDir(profileName);
        btn.setDisable(true);
        btn.setText("Updating...");
        Thread.ofVirtual().start(() -> {
            try {
                JsonObject file = ModrinthClient.primaryFile(version);
                String newName = modrinth.downloadFile(file, dir);
                if (newName != null && !newName.equals(mi.path().getFileName().toString()))
                    Files.deleteIfExists(mi.path());
                Platform.runLater(() -> {
                    updates.remove(mi.path().getFileName().toString());
                    loadInstalled();
                    mw.overlay.toast("Updated " + mi.name(), false);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    btn.setText("Update");
                    mw.overlay.toast("Update failed: " + ex.getMessage(), true);
                });
            }
        });
    }

    /** Reads id, name, version, authors, dependencies and icon from fabric.mod.json inside the jar. */
    private ModInfo readModInfo(Path path) {
        String id = null, name = null, version = null, authors = null, description = null, sha1 = null;
        byte[] icon = null;
        long kb = 0;
        Set<String> provides = new HashSet<>(), depends = new HashSet<>(), breaks = new HashSet<>();
        boolean enabled = !path.getFileName().toString().endsWith(".disabled");
        try {
            kb = Files.size(path) / 1024;
            sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(path)));
        } catch (Exception ignored) {}

        try (ZipFile zf = new ZipFile(path.toFile())) {
            ZipEntry entry = zf.getEntry("fabric.mod.json");
            if (entry != null) {
                JsonObject o;
                try (Reader r = new InputStreamReader(zf.getInputStream(entry), StandardCharsets.UTF_8)) {
                    o = JsonParser.parseReader(r).getAsJsonObject();
                }
                id = str(o, "id", null);
                name = str(o, "name", null);
                if (name == null) name = id;
                version = str(o, "version", null);
                description = str(o, "description", null);
                authors = authorsOf(o);
                keysOf(o, "depends", depends);
                keysOf(o, "breaks", breaks);
                if (o.has("provides") && o.get("provides").isJsonArray())
                    o.getAsJsonArray("provides").forEach(e -> provides.add(e.getAsString()));

                // jar-in-jar modules (e.g. Fabric API) count as installed
                if (o.has("jars") && o.get("jars").isJsonArray()) {
                    for (JsonElement je : o.getAsJsonArray("jars")) {
                        String inner = str(je.getAsJsonObject(), "file", null);
                        ZipEntry ie = inner == null ? null : zf.getEntry(inner);
                        if (ie != null) nestedIds(zf.getInputStream(ie), provides);
                    }
                }

                String iconPath = null;
                if (o.has("icon")) {
                    JsonElement ie = o.get("icon");
                    if (ie.isJsonPrimitive()) iconPath = ie.getAsString();
                    else if (ie.isJsonObject()) {
                        for (var en : ie.getAsJsonObject().entrySet())
                            iconPath = en.getValue().getAsString(); // last = usually largest
                    }
                }
                if (iconPath != null) {
                    ZipEntry ze = zf.getEntry(iconPath.startsWith("/") ? iconPath.substring(1) : iconPath);
                    if (ze != null && ze.getSize() < 512_000) {
                        try (InputStream in = zf.getInputStream(ze)) { icon = in.readAllBytes(); }
                    }
                }
            }
        } catch (Exception ignored) {}

        if (name == null || name.isBlank()) name = path.getFileName().toString();
        return new ModInfo(path, id, name, version, authors, description, kb, icon, enabled, sha1,
            provides, depends, breaks);
    }

    private static void nestedIds(InputStream jar, Set<String> into) {
        try (var zin = new java.util.zip.ZipInputStream(jar)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (!e.getName().equals("fabric.mod.json")) continue;
                JsonObject o = JsonParser.parseReader(new InputStreamReader(zin, StandardCharsets.UTF_8)).getAsJsonObject();
                String id = str(o, "id", null);
                if (id != null) into.add(id);
                if (o.has("provides") && o.get("provides").isJsonArray())
                    o.getAsJsonArray("provides").forEach(p -> into.add(p.getAsString()));
                return;
            }
        } catch (Exception ignored) {}
    }

    private static void keysOf(JsonObject o, String key, Set<String> into) {
        if (o.has(key) && o.get(key).isJsonObject()) into.addAll(o.getAsJsonObject(key).keySet());
    }

    private static String authorsOf(JsonObject o) {
        if (!o.has("authors") || !o.get("authors").isJsonArray()) return null;
        List<String> names = new ArrayList<>();
        for (JsonElement a : o.getAsJsonArray("authors")) {
            if (a.isJsonPrimitive()) names.add(a.getAsString());
            else if (a.isJsonObject() && a.getAsJsonObject().has("name"))
                names.add(a.getAsJsonObject().get("name").getAsString());
            if (names.size() == 2) break;
        }
        return names.isEmpty() ? null : String.join(", ", names);
    }

    private void addMods() {
        final Profile p = current;
        if (p == null) return;
        FileChooser fc = new FileChooser();
        fc.setTitle("Select mod .jar files");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Minecraft Mods", "*.jar"));
        List<File> files = fc.showOpenMultipleDialog(pageRoot.getScene().getWindow());
        if (files == null || files.isEmpty()) return;

        Thread.ofVirtual().start(() -> {
            List<String> failed = new ArrayList<>();
            for (File f : files) {
                try { mw.pm.addMod(p.getName(), f.toPath()); }
                catch (Exception ex) { failed.add(f.getName()); }
            }
            Platform.runLater(() -> {
                loadInstalled();
                if (failed.isEmpty()) mw.overlay.toast("Added " + files.size() + " mod(s)", false);
                else mw.overlay.toast("Could not add: " + String.join(", ", failed), true);
                setTab(false);
            });
        });
    }

    // ══════════════════════════════════════════════════════════════════════
    //  SKELETON / ANIMATION HELPERS
    // ══════════════════════════════════════════════════════════════════════

    private void showSkeleton() {
        stopSkeleton();
        resultsBox.getChildren().clear();
        for (int i = 0; i < 6; i++) {
            HBox row = new HBox(14);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(14, 16, 14, 16));
            row.setStyle(CARD);

            Region ic = block(56, 56, 10);
            VBox lines = new VBox(9, block(180, 13, 6), block(360, 10, 5), block(240, 10, 5));
            row.getChildren().addAll(ic, lines);
            resultsBox.getChildren().add(row);

            FadeTransition ft = new FadeTransition(Duration.millis(750), row);
            ft.setFromValue(0.45);
            ft.setToValue(1);
            ft.setAutoReverse(true);
            ft.setCycleCount(Animation.INDEFINITE);
            ft.setDelay(Duration.millis(i * 90));
            ft.play();
            skeletonAnims.add(ft);
        }
    }

    private void stopSkeleton() {
        for (Animation a : skeletonAnims) a.stop();
        skeletonAnims.clear();
    }

    private Region block(double w, double h, double r) {
        Region b = new Region();
        b.setMinSize(w, h); b.setPrefSize(w, h); b.setMaxSize(w, h);
        b.setStyle("-fx-background-color: #232b38; -fx-background-radius: " + r + ";");
        return b;
    }

    private void fadeIn(Node n, int delayMs) {
        n.setOpacity(0);
        n.setTranslateY(10);
        FadeTransition f = new FadeTransition(Duration.millis(260), n);
        f.setFromValue(0); f.setToValue(1);
        f.setDelay(Duration.millis(delayMs));
        TranslateTransition t = new TranslateTransition(Duration.millis(260), n);
        t.setToY(0);
        t.setInterpolator(Interpolator.EASE_OUT);
        t.setDelay(Duration.millis(delayMs));
        new ParallelTransition(f, t).play();
    }

    private void slideY(Node n, double y) {
        TranslateTransition t = new TranslateTransition(Duration.millis(120), n);
        t.setToY(y);
        t.play();
    }

    private void hoverCard(Region r) {
        r.setStyle(CARD);
        r.setStyle(CARD);
        r.setOnMouseEntered(e -> { r.setStyle(CARD_HOVER); slideY(r, -2); });
        r.setOnMouseExited(e -> { r.setStyle(CARD); slideY(r, 0); });
        r.setCursor(javafx.scene.Cursor.HAND);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  SMALL UI HELPERS
    // ══════════════════════════════════════════════════════════════════════

    private void show(Node n, boolean v) { n.setVisible(v); n.setManaged(v); }

    private StackPane iconPane(double s, String letter) {
        StackPane p = new StackPane();
        p.setMinSize(s, s); p.setPrefSize(s, s); p.setMaxSize(s, s);
        p.setStyle("-fx-background-color: #1a1a20; -fx-background-radius: 10;");
        Label l = new Label(letter);
        l.setStyle("-fx-text-fill: #8b8b9a; -fx-font-weight: bold; -fx-font-size: " + (int) (s * 0.4) + "px;");
        p.getChildren().add(l);
        Rectangle clip = new Rectangle(s, s);
        clip.setArcWidth(12); clip.setArcHeight(12);
        p.setClip(clip);
        return p;
    }

    /** Remote icon (Modrinth URLs are often WebP): the letter placeholder stays until it loads. */
    private void loadIcon(StackPane pane, String url, double s) {
        com.papia.ui.IconLoader.load(url, s, img -> {
            ImageView iv = new ImageView(img);
            iv.setFitWidth(s); iv.setFitHeight(s);
            iv.setPreserveRatio(true); iv.setSmooth(true);
            pane.getChildren().setAll(iv);
        });
    }

    private void attachIcon(StackPane pane, Image img, double s) {
        ImageView iv = new ImageView(img);
        iv.setFitWidth(s); iv.setFitHeight(s);
        iv.setPreserveRatio(true); iv.setSmooth(true);
        pane.getChildren().add(iv);
        Runnable check = () -> {
            if (!img.isError() && img.getProgress() >= 1 && pane.getChildren().size() > 1)
                pane.getChildren().remove(0);
        };
        if (img.getProgress() >= 1) check.run();
        else img.progressProperty().addListener((o, a, b) -> check.run());
    }

    private StackPane avatar(Profile p, double size) {
        Color c;
        try { c = Color.web(p.getIcon()); } catch (Exception e) { c = Color.web("#4ade80"); }
        Circle circle = new Circle(size / 2, c);
        String initial = (p.getName() == null || p.getName().isBlank())
            ? "?" : p.getName().substring(0, 1).toUpperCase();
        Label letter = new Label(initial);
        letter.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: "
            + (int) (size * 0.45) + "px;");
        return new StackPane(circle, letter);
    }

    private Label badge(String text, String color, String bg) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: " + color + "; -fx-background-color: " + bg + ";" +
                   "-fx-background-radius: 5; -fx-padding: 2 8 2 8;" +
                   "-fx-font-size: 10px; -fx-font-weight: bold;");
        return l;
    }

    private Label metaLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");
        return l;
    }

    private Label muted(String text) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        return l;
    }

    private VBox statBox(String label, String value) {
        Label v = new Label(value);
        v.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 15px;");
        Label l = new Label(label);
        l.setStyle("-fx-text-fill: #6e7681; -fx-font-size: 11px;");
        VBox b = new VBox(2, v, l);
        b.setPadding(new Insets(10, 14, 10, 14));
        b.setStyle("-fx-background-color: #16161c; -fx-background-radius: 10;");
        HBox.setHgrow(b, Priority.ALWAYS);
        b.setMaxWidth(Double.MAX_VALUE);
        return b;
    }

    private VBox emptyCard(String title, String sub, Button action) {
        Label t = new Label(title);
        t.setStyle("-fx-text-fill: #e8e8ec; -fx-font-weight: bold; -fx-font-size: 15px;");
        Label s = new Label(sub);
        s.setWrapText(true);
        s.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        VBox box = new VBox(10, t, s);
        if (action != null) box.getChildren().add(action);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(40, 24, 40, 24));
        box.setStyle(CARD);
        fadeIn(box, 0);
        return box;
    }

    private void styleCombo(ComboBox<String> box) {
        box.setStyle("-fx-background-color: #1a1a20; -fx-border-color: rgba(255,255,255,.14);" +
                     "-fx-border-radius: 9; -fx-background-radius: 9;");
        box.setCellFactory(lv -> darkCell());
        box.setButtonCell(darkCell());
    }

    private ListCell<String> darkCell() {
        return new ListCell<>() {
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                setStyle("-fx-text-fill: #e8e8ec; -fx-background-color: #1a1a20;");
            }
        };
    }

    private String tabStyle(boolean active) {
        return "-fx-background-color: " + (active ? "rgba(249,115,22,.13)" : "transparent") + ";" +
               "-fx-text-fill: " + (active ? "#f97316" : "#8b8b9a") + ";" +
               "-fx-font-weight: bold; -fx-font-size: 13px; -fx-background-radius: 8;" +
               "-fx-cursor: hand; -fx-padding: 8 18;";
    }

    private String chipStyle(boolean on) {
        return "-fx-background-color: " + (on ? "rgba(249,115,22,.16)" : "#16161c") + ";" +
               "-fx-text-fill: " + (on ? "#f97316" : "#8b8b9a") + ";" +
               "-fx-border-color: " + (on ? "rgba(249,115,22,.4)" : "rgba(255,255,255,.08)") + ";" +
               "-fx-border-radius: 14; -fx-background-radius: 14;" +
               "-fx-font-size: 11px; -fx-font-weight: bold; -fx-cursor: hand; -fx-padding: 5 12;";
    }

    private String outlineStyle() {
        return "-fx-background-color: transparent; -fx-text-fill: #e8e8ec; -fx-font-size: 12px;" +
               "-fx-border-color: rgba(255,255,255,.22); -fx-border-radius: 8;" +
               "-fx-background-radius: 8; -fx-cursor: hand; -fx-padding: 7 16;";
    }

    private String installStyle(boolean done, boolean big) {
        return "-fx-background-color: rgba(63,185,80," + (done ? ".25" : ".15") + ");" +
               "-fx-text-fill: #3fb950;" +
               "-fx-border-color: rgba(63,185,80," + (done ? ".45" : ".32") + ");" +
               "-fx-border-radius: 8; -fx-background-radius: 8;" +
               "-fx-cursor: hand; -fx-font-weight: bold;" +
               "-fx-font-size: " + (big ? "14px" : "12px") + ";" +
               "-fx-padding: " + (big ? "12 18" : "8 18") + ";";
    }

    // ── value helpers ────────────────────────────────────────────────────────

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static String str(JsonObject o, String key, String def) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return def;
        try { return o.get(key).getAsString(); } catch (Exception e) { return def; }
    }

    private static long lng(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return 0;
        try { return o.get(key).getAsLong(); } catch (Exception e) { return 0; }
    }

    private static String date(String iso) {
        return iso != null && iso.length() >= 10 ? iso.substring(0, 10) : "";
    }

    private static String fmt(long n) {
        if (n >= 1_000_000) return String.format("%.1fM", n / 1_000_000.0);
        if (n >= 1_000)     return String.format("%.1fK", n / 1_000.0);
        return String.valueOf(n);
    }
}