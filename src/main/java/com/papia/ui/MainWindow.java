package com.papia.ui;

import com.papia.manager.AccountManager;
import com.papia.manager.LaunchManager;
import com.papia.manager.ProfileManager;
import com.papia.model.Profile;
import com.papia.model.SavedAccount;
import com.papia.model.Settings;
import com.papia.tray.TrayManager;
import com.papia.ui.pages.*;
import com.papia.util.DiscordRPC;
import com.papia.util.LauncherConfig;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.TextAlignment;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainWindow {

    public static final String LOGO_PATH = "/images/orphix_32.png";

    public static Image logoImage;
    private static Image brandLogoImage;

    public final ProfileManager pm;
    public final LaunchManager lm;
    public final AccountManager accounts;
    public final com.papia.services.OrphixServices services;
    public String javaPath;
    public Profile selectedProfile = null;
    public Settings settings;
    public Process gameProcess = null;
    public boolean isLaunching = false;

    public Stage stage;
    public Overlay overlay;

    public final Map<String, BasePage>  pages        = new LinkedHashMap<>();
    private final Map<String, Region>    panes        = new LinkedHashMap<>();
    private final Map<String, NavItem>   navItems     = new LinkedHashMap<>();
    private final List<Runnable>         profileListeners = new ArrayList<>();
    private final List<Runnable>         accountListeners = new ArrayList<>();

    private static final Map<String, String> TITLES = Map.ofEntries(
        Map.entry("home", "Home"),         Map.entry("profiles", "Profiles"),
        Map.entry("explore", "Explore"),   Map.entry("chat", "Chat"),
        Map.entry("looks", "Looks"),       Map.entry("servers", "Servers"),
        Map.entry("mods", "Mods"),         Map.entry("wardrobe", "Wardrobe"),
        Map.entry("voice", "Voice"),
        Map.entry("store", "Store"),
        Map.entry("settings", "Settings"), Map.entry("account", "Accounts"),
        Map.entry("partners", "Partners"), Map.entry("console", "Console"),
        Map.entry("shaders", "Shaders"), Map.entry("localserver", "Local Server"));

    private StackPane pageHost;
    private Label     headerTitle, mcName, mcType;
    private Label     loadingLabel;
    private StackPane mcAvatarHolder;
    private String    currentPage = "";
    /** Pages visited before the current one, most recent last (back navigation). */
    private final java.util.Deque<String> pageHistory = new java.util.ArrayDeque<>();
    private Button    backBtn;

    private VBox      appRoot;
    private StackPane welcome;

    public MainWindow(ProfileManager pm, String javaPath) {
        this.pm       = pm;
        this.lm       = new LaunchManager(pm);
        this.javaPath = javaPath;
        IconLoader.setCacheDir(pm.getDataRoot().resolve("cache").resolve("icons"));
        this.settings = pm.loadSettings();
        this.accounts = new AccountManager(settings, pm);
        this.services = new com.papia.services.OrphixServices(settings, pm);
        Anim.enabled  = settings.isAnimations();
    }

    private static Image loadLogoImage() {
        if (logoImage != null) return logoImage;
        try (InputStream in = MainWindow.class.getResourceAsStream(LOGO_PATH)) {
            if (in != null) {
                logoImage = new Image(in);
            } else {
                System.err.println("[MainWindow] Logo not found: " + LOGO_PATH);
            }
        } catch (Exception ex) {
            System.err.println("[MainWindow] Failed to load logo: " + ex.getMessage());
        }
        return logoImage;
    }

    private static Image loadBrandLogoImage() {
        if (brandLogoImage != null) return brandLogoImage;
        try (InputStream in = MainWindow.class.getResourceAsStream("/images/orphix_logo.png")) {
            if (in != null) brandLogoImage = new Image(in);
        } catch (Exception ex) {
            System.err.println("[MainWindow] Failed to load ORPHIX brand logo: " + ex.getMessage());
        }
        return brandLogoImage != null ? brandLogoImage : loadLogoImage();
    }

    // ── show ──────────────────────────────────────────────────────────────────

    public void show(Stage stage) {
        this.stage = stage;
        stage.initStyle(StageStyle.UNDECORATED);

        Image icon = loadLogoImage();
        if (icon != null) stage.getIcons().add(icon);

        StackPane host = new StackPane();
        host.getStyleClass().add("app-root");

        // Sidebar navigation, compact top bar and the selected launcher page.
        VBox app = new VBox();
        appRoot = app;
        HBox header = buildHeader();
        VBox navBar = buildSidebar();

        pageHost = new StackPane();
        pageHost.setMinSize(0, 0);
        VBox.setVgrow(pageHost, Priority.ALWAYS);

        loadingLabel = Components.label("Loading...", "muted");
        pageHost.getChildren().add(loadingLabel);

        VBox content = new VBox(header, pageHost);
        HBox.setHgrow(content, Priority.ALWAYS);
        VBox.setVgrow(content, Priority.ALWAYS);
        HBox workspace = new HBox(navBar, content);
        workspace.setMinSize(0, 0);
        VBox.setVgrow(workspace, Priority.ALWAYS);
        app.getChildren().add(workspace);
        host.getChildren().add(app);

        if (accounts.active() == null) {
            welcome = buildWelcome();
            app.setVisible(false);
            host.getChildren().add(welcome);
            onAccountChanged(this::finishWelcomeIfDone);
        }

        overlay = new Overlay(host);

        // register pages
        pages.put("home",     new HomePage(this));
        pages.put("profiles", new ProfilesPage(this));
        pages.put("explore",  new ModsPage(this, true));
        pages.put("chat",     new ChatPage(this));
        pages.put("looks",    new LooksPage(this));
        pages.put("servers",  new ServersPage(this));
        pages.put("mods",     new ModsPage(this, false));
        pages.put("wardrobe", new WardrobePage(this));
        pages.put("voice",    new VoicePage(this));
        pages.put("store",    new StorePage(this));
        pages.put("settings", new SettingsPage(this));
        pages.put("account",  new AccountPage(this));
        pages.put("partners", new PartnersPage(this));
        pages.put("console",  new ConsolePage(this));
        pages.put("shaders",     new ShadersPage(this));
        pages.put("localserver", new LocalServerPage(this));

        // window size
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        double sw = screen.getWidth();
        double sh = screen.getHeight();
        double w = Math.min(1280, Math.max(960, sw * 0.82));
        double h = Math.min(780,  Math.max(580, sh * 0.82));

        Scene scene = new Scene(host, w, h);
        scene.setFill(Color.web("#0a0a1a"));
        Theme.install(scene, pm.getDataRoot());
        if (settings.isLightweight())
            scene.getRoot().getStyleClass().add("lightweight");
        SoundFX.init();
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                // Escape closes the topmost overlay first; with nothing open it
                // goes back one page. It never closes the launcher.
                if (!overlay.closeTopmost()) goBack();
                e.consume();
            } else if (e.getCode() == KeyCode.LEFT && e.isAltDown()) {
                goBack();
                e.consume();
            }
        });
        // Mouse back button, same as the header Back button / Escape.
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.BACK) {
                goBack();
                e.consume();
            }
        });

        stage.setScene(scene);
        stage.setTitle("ORPHIX");
        stage.setMinWidth(860);
        stage.setMinHeight(560);

        stage.setX(screen.getMinX() + (sw - w) / 2.0);
        stage.setY(screen.getMinY() + (sh - h) / 2.0);

        stage.setOnCloseRequest(e -> {
            e.consume();
            requestClose();
        });

        WindowChrome.enableResize(stage, scene, 6);

        restoreSelection();
        refreshHeader();

        stage.show();

        Platform.runLater(() -> {
            switchPage("home");
            buildRemainingPagesGradually();
        });

        PauseTransition discordDelay = new PauseTransition(Duration.seconds(4));
        discordDelay.setOnFinished(ev -> {
            DiscordRPC.init();
            DiscordRPC.setSelectedProfile(selectedProfile);
        });
        discordDelay.play();
    }

    // ── launcher updates ──────────────────────────────────────────────────────

    private volatile boolean updating;

    public void checkForUpdates(boolean manual) {
        if (updating) return;
        overlay.toast("Checking for updates...", false);
        Thread.ofVirtual().start(() -> {
            try {
                com.papia.manager.Updater.Release r = com.papia.manager.Updater.check();
                Platform.runLater(() -> {
                    if (r == null) {
                        overlay.toast("ORPHIX is up to date (v" + LauncherConfig.VERSION + ")", false);
                    } else if (!com.papia.manager.Updater.canSelfUpdate() || !r.hasPlatformAsset()) {
                        overlay.toast("ORPHIX " + r.version() + " is available on GitHub.", false);
                    } else if (gameProcess != null && gameProcess.isAlive()) {
                        overlay.toast("ORPHIX " + r.version() + " is available: it installs the next time ORPHIX starts.", false);
                    } else {
                        VBox box = new VBox(12);
                        box.setPadding(new Insets(24));
                        box.setPrefWidth(420);
                        installUpdate(r, box);
                    }
                });
            } catch (Exception e) {
                Platform.runLater(() -> overlay.toast("Could not check for updates: " + e.getMessage(), true));
            }
        });
    }

    private void installUpdate(com.papia.manager.Updater.Release r, VBox box) {
        updating = true;
        ProgressBar bar = new ProgressBar(0);
        bar.setMaxWidth(Double.MAX_VALUE);
        Label status = Components.label("Downloading ORPHIX Launcher " + r.version() + "...", "muted");
        box.getChildren().setAll(Components.label("Updating ORPHIX", "modal-title"), status, bar);
        overlay.showModal(box, false);
        java.util.function.Consumer<String> progressCb = msg -> Platform.runLater(() -> {
            status.setText(msg);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)%").matcher(msg);
            if (m.find()) bar.setProgress(Integer.parseInt(m.group(1)) / 100.0);
            else if (msg.startsWith("Installing")) bar.setProgress(-1);
        });
        Thread.ofVirtual().start(() -> {
            try {
                java.nio.file.Path updatesDir = pm.getDataRoot().resolve("updates");
                if (r.zipUrl() != null || r.dmgUrl() != null) {
                    com.papia.manager.Updater.downloadAndStage(r, updatesDir, progressCb);
                } else {
                    com.papia.manager.Updater.downloadAndStageExe(r, updatesDir, progressCb);
                }
                Platform.runLater(() -> {
                    status.setText(com.papia.util.Os.isMac()
                        ? "Drag ORPHIX Launcher into Applications to finish updating."
                        : "Restarting ORPHIX...");
                    DiscordRPC.shutdown();
                    Platform.exit();
                    System.exit(0);
                });
            } catch (Exception e) {
                updating = false;
                Platform.runLater(() -> {
                    overlay.closeModal();
                    overlay.toast("Update failed: " + e.getMessage() + " Nothing was changed.", true);
                });
            }
        });
    }

    // ── first-run account setup ───────────────────────────────────────────────

    private StackPane buildWelcome() {
        StackPane layer = new StackPane();
        layer.setStyle("-fx-background-color: #0a0a1a;");

        Button min   = Components.iconBtn(Icons.MINIMIZE, "win-btn");
        Button close = Components.iconBtn(Icons.CLOSE,    "win-btn", "win-close");
        min.setOnAction(e -> stage.setIconified(true));
        close.setOnAction(e -> requestClose());
        Region dragSpacer = Components.hSpacer();
        dragSpacer.getStyleClass().add("drag-ok");
        HBox bar = new HBox(dragSpacer, min, close);
        bar.setAlignment(Pos.CENTER_RIGHT);
        bar.setMinHeight(52);
        bar.setPrefHeight(52);
        bar.setMaxHeight(52);
        WindowChrome.makeDraggable(bar, stage);
        StackPane.setAlignment(bar, Pos.TOP_CENTER);

        Label title = Components.label("Welcome to ORPHIX", "modal-title");
        title.setAlignment(Pos.CENTER);
        Label sub = Components.label(
            "Choose how you want to sign in. You can add more accounts later.", "muted");
        sub.setWrapText(true);
        sub.setTextAlignment(TextAlignment.CENTER);
        sub.setAlignment(Pos.CENTER);
        VBox head = new VBox(6, logoBlock(64), title, sub);
        head.setAlignment(Pos.CENTER);
        head.setPadding(new Insets(0, 0, 8, 0));

        HBox ms = new HBox(14,
            Components.icon(Icons.PERSON, 26, "ico-accent"),
            new VBox(2,
                Components.label("Microsoft account", "row-title"),
                Components.label(
                    "Official Minecraft sign-in • online play, multiplayer and skins",
                    "row-desc")));
        ms.getStyleClass().add("option-row");
        ms.setAlignment(Pos.CENTER_LEFT);
        ms.setMaxWidth(Double.MAX_VALUE);
        ms.setOnMouseClicked(e ->
            ((AccountPage) pages.get("account")).startMicrosoft("Sign in with Microsoft"));

        // Offline accounts are gone on purpose: typing a name was enough to start the game,
        // which is not an account at all. An Ely.by account is free to create and gives a real
        // verified session, so it takes that place.
        HBox ely = new HBox(14,
            Components.icon(Icons.PERSON, 26, "ico-accent"),
            new VBox(2,
                Components.label("Ely.by account", "row-title"),
                Components.label(
                    "Free to create \u2022 online play, Ely.by skins and capes",
                    "row-desc")));
        ely.getStyleClass().add("option-row");
        ely.setAlignment(Pos.CENTER_LEFT);
        ely.setMaxWidth(Double.MAX_VALUE);
        ely.setOnMouseClicked(e -> ((AccountPage) pages.get("account")).startElyBy());

        VBox off = new VBox(6,
            Components.label("No account yet?", "row-title"),
            Components.label("Creating one is part of signing in with Ely.by: the page that "
                + "opens has a Register link, and ORPHIX picks the account up as soon as you "
                + "allow it.", "row-desc"));
        off.getStyleClass().add("option-row");
        off.setStyle("-fx-cursor: default;");
        off.setMaxWidth(Double.MAX_VALUE);

        VBox content = new VBox(14, head, ms, ely, off);
        content.setAlignment(Pos.CENTER);
        content.setMaxWidth(500);
        content.setMaxHeight(Region.USE_PREF_SIZE);
        content.setPadding(new Insets(24));

        layer.getChildren().addAll(content, bar);
        return layer;
    }

    private void finishWelcomeIfDone() {
        if (welcome == null || accounts.active() == null) return;
        final StackPane w = welcome;
        welcome = null;

        appRoot.setOpacity(0);
        appRoot.setVisible(true);
        Anim.fadeTo(appRoot, 1, 250);
        Anim.fadeTo(w, 0, 250);

        PauseTransition end = new PauseTransition(Duration.millis(270));
        end.setOnFinished(e -> {
            if (w.getParent() instanceof Pane p) p.getChildren().remove(w);
        });
        end.play();

        switchPage("home");
    }

    // ── close / tray ──────────────────────────────────────────────────────────

    private void requestClose() {
        boolean gameRunning = gameProcess != null && gameProcess.isAlive();
        if (gameRunning) {
            VBox box = new VBox(14);
            box.setPadding(new Insets(24));
            box.setPrefWidth(420);

            Label title = Components.label("Minecraft is still running!", "modal-title");
            Label msg = Components.label(
                "Would you like to close Minecraft and exit OrphixClient?", "row-desc");
            msg.setWrapText(true);

            Button keepPlaying = Components.btn("Keep Playing", "btn-primary");
            keepPlaying.setMaxWidth(Double.MAX_VALUE);
            keepPlaying.setGraphic(Components.icon(Icons.PLAY, 15, "ico-dark"));
            keepPlaying.setOnAction(e -> {
                overlay.closeModal();
                TrayManager.setMinecraftProcess(gameProcess);
                TrayManager.hideToTray(stage);
            });

            Button closeAll = Components.btn("Close Game & Exit", "btn-danger");
            closeAll.setMaxWidth(Double.MAX_VALUE);
            closeAll.setGraphic(Components.icon(Icons.CLOSE, 15, "ico-danger"));
            closeAll.setOnAction(e -> {
                overlay.closeModal();
                if (gameProcess != null && gameProcess.isAlive()) {
                    try { gameProcess.descendants().forEach(ProcessHandle::destroyForcibly); } catch (Exception ignored) {}
                    gameProcess.destroyForcibly();
                }
                TrayManager.quitAll();
            });

            Button cancelBtn = Components.btn("Cancel");
            cancelBtn.setMaxWidth(Double.MAX_VALUE);
            cancelBtn.setOnAction(e -> overlay.closeModal());

            Label hint = Components.label(
                "\"Keep Playing\" hides the launcher to the system tray while Minecraft continues running.", "row-desc");
            hint.setWrapText(true);

            box.getChildren().addAll(title, msg, keepPlaying, closeAll, cancelBtn, hint);
            overlay.showModal(box, true);
        } else {
            TrayManager.quitAll();
        }
    }

    // ── lazy page building ────────────────────────────────────────────────────

    private Region ensureBuilt(String id) {
        Region pane = panes.get(id);
        if (pane != null) return pane;

        BasePage page = pages.get(id);
        if (page == null) return null;

        pane = safeBuild(id, page);
        pane.setVisible(false);
        pane.managedProperty().bind(pane.visibleProperty());
        panes.put(id, pane);
        pageHost.getChildren().add(pane);
        return pane;
    }

    private void buildRemainingPagesGradually() {
        List<String> queue = new ArrayList<>(pages.keySet());
        queue.removeIf(panes::containsKey);
        if (queue.isEmpty()) return;

        PauseTransition step = new PauseTransition(Duration.millis(400));
        step.setOnFinished(ev -> {
            while (!queue.isEmpty() && panes.containsKey(queue.get(0))) queue.remove(0);
            if (queue.isEmpty()) return;
            ensureBuilt(queue.remove(0));
            step.setDuration(Duration.millis(120));
            step.playFromStart();
        });
        step.play();
    }

    private Region safeBuild(String id, BasePage page) {
        try {
            Region r = page.build();
            if (r == null) throw new IllegalStateException("build() returned null");
            return r;
        } catch (Throwable t) {
            System.err.println("[MainWindow] Page '" + id + "' failed to build:");
            t.printStackTrace();
            return errorPanel(id, t);
        }
    }

    private Region errorPanel(String id, Throwable t) {
        Label title = new Label("Page \"" + id + "\" failed to load");
        title.setStyle("-fx-text-fill: #ef4444; -fx-font-size: 18px; -fx-font-weight: bold;");
        Label msg = new Label(String.valueOf(t));
        msg.setWrapText(true);
        msg.setStyle("-fx-text-fill: #7c7c9a; -fx-font-size: 12px;");
        VBox box = new VBox(10, title, msg);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(40));
        box.setStyle("-fx-background-color: #0a0a1a;");
        return box;
    }

    // ── nav bar (horizontal, top) ─────────────────────────────────────────────

    private VBox buildSidebar() {
        VBox sidebar = new VBox(10);
        sidebar.setPadding(new Insets(16, 11, 12, 11));
        sidebar.setMinWidth(168);
        sidebar.setPrefWidth(188);
        sidebar.setMaxWidth(200);
        sidebar.setStyle("-fx-background-color: linear-gradient(to bottom, #0b0b20, #080817);"
            + "-fx-border-color: rgba(139,92,246,0.16); -fx-border-width: 0 1 0 0;");

        ImageView mark = new ImageView(loadBrandLogoImage());
        mark.setFitWidth(154);
        mark.setFitHeight(58);
        mark.setPreserveRatio(true);
        Label brandSub = new Label("MINECRAFT LAUNCHER");
        brandSub.setStyle("-fx-text-fill: #b6a8d4; -fx-font-size: 9px; -fx-font-weight: bold;");
        VBox brandRow = new VBox(5, mark, brandSub);
        brandRow.setAlignment(Pos.CENTER);
        brandRow.setPadding(new Insets(4, 2, 15, 2));
        brandRow.setCursor(Cursor.HAND);
        brandRow.setOnMouseClicked(e -> showBrandMenu(brandRow));

        VBox links = new VBox(4,
            navItem("home", "Home", Icons.PLAY),
            navItem("profiles", "Profiles", Icons.LAYERS),
            navItem("explore", "Explore", Icons.SEARCH),
            navItem("servers", "Servers", Icons.SERVER),
            navItem("localserver", "Local Server", Icons.DNS),
            navItem("mods", "Mods", Icons.EXTENSION),
            navItem("shaders", "Shaders", Icons.SHADER),
            navItem("wardrobe", "Wardrobe", Icons.WARDROBE),
            navItem("looks", "Looks", Icons.PERSON),
            navItem("chat", "Friends & Chat", Icons.CHAT),
            navItem("voice", "Voice", Icons.MIC),
            navItem("store", "Store", Icons.CART),
            navItem("settings", "Settings", Icons.GEAR));
        ScrollPane scroll = new ScrollPane(links);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setMinHeight(0);
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;"
            + "-fx-padding: 0; -fx-border-color: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        HBox communityHead = new HBox(8, Components.icon(Icons.CHAT, 18, "ico-accent"),
            Components.label("Join our Discord", "row-title"));
        communityHead.setAlignment(Pos.CENTER_LEFT);
        VBox community = new VBox(5, communityHead,
            Components.label("News, updates and support", "row-desc"));
        community.setPadding(new Insets(12));
        community.setStyle("-fx-background-color: rgba(91,45,171,0.20);"
            + "-fx-background-radius: 12; -fx-border-color: rgba(139,92,246,0.34);"
            + "-fx-border-radius: 12; -fx-cursor: hand;");
        community.setOnMouseClicked(e -> {
            if (!LauncherConfig.DISCORD_URL.isBlank()) LauncherConfig.openUrl(LauncherConfig.DISCORD_URL);
        });
        sidebar.getChildren().addAll(brandRow, scroll, community);
        return sidebar;
    }

    private HBox buildNavBar() {
        HBox nav = new HBox(2);
        nav.setAlignment(Pos.CENTER_LEFT);
        nav.setPadding(new Insets(0, 12, 0, 12));
        nav.setMinHeight(44);
        nav.setPrefHeight(44);
        nav.setMaxHeight(44);
        nav.setStyle("-fx-background-color: linear-gradient(to right, #0c0c1e, #0a0a18);"
            + "-fx-border-color: rgba(139,92,246,0.06); -fx-border-width: 0 0 1 0;");

        HBox mainItems = new HBox(3,
            navItem("home",     "HOME",     Icons.PLAY),
            navItem("profiles", "PROFILES", Icons.FOLDER),
            navItem("explore",  "EXPLORE",  Icons.SEARCH),
            navItem("chat",     "CHAT",     Icons.CHAT),
            navItem("looks",    "LOOKS",    Icons.PERSON),
            navItem("servers",  "SERVERS",  Icons.SERVER),
            navItem("mods",     "MODS",     Icons.EXTENSION),
            navItem("wardrobe", "WARDROBE", Icons.WARDROBE),
            navItem("voice",    "VOICE",    Icons.MIC),
            navItem("shaders", "SHADERS",  Icons.SHADER),
            navItem("localserver", "SERVERS", Icons.DNS));
        mainItems.setAlignment(Pos.CENTER_LEFT);

        ScrollPane navScroll = new ScrollPane(mainItems);
        navScroll.setFitToHeight(true);
        navScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        navScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        navScroll.setStyle("-fx-background: transparent; -fx-background-color: transparent; -fx-padding: 0;");
        HBox.setHgrow(navScroll, Priority.ALWAYS);

        HBox rightItems = new HBox(3,
            navItem("store",    "STORE",    Icons.CART),
            navItem("settings", "SETTINGS", Icons.GEAR));
        rightItems.setAlignment(Pos.CENTER_RIGHT);

        nav.getChildren().addAll(navScroll, rightItems);
        return nav;
    }

    private StackPane boltMark(double s) {
        Image img = loadLogoImage();
        if (img != null) return logoBlock(s);
        StackPane b = new StackPane(svgIcon("M13 3L4 14h7l-1 7 9-11h-7l1-7z", s * 0.56, "white"));
        b.setMinSize(s, s);
        b.setMaxSize(s, s);
        b.setStyle("-fx-background-color: linear-gradient(to bottom right, #8b5cf6, #6d28d9);"
            + "-fx-background-radius: " + (s / 4) + ";");
        return b;
    }

    private static Pane svgIcon(String path, double size, String fill) {
        javafx.scene.shape.SVGPath p = new javafx.scene.shape.SVGPath();
        p.setContent(path);
        p.setStyle("-fx-fill: " + fill + ";");
        p.getTransforms().add(new javafx.scene.transform.Scale(size / 24.0, size / 24.0, 0, 0));
        Pane pane = new Pane(p);
        pane.setMinSize(size, size);
        pane.setPrefSize(size, size);
        pane.setMaxSize(size, size);
        pane.setMouseTransparent(true);
        return pane;
    }

    private StackPane logoBlock(double s) {
        StackPane block = new StackPane();
        block.setMinSize(s, s);
        block.setMaxSize(s, s);

        Image img = loadLogoImage();
        if (img != null) {
            ImageView iv = new ImageView(img);
            iv.setFitWidth(s);
            iv.setFitHeight(s);
            iv.setPreserveRatio(true);
            iv.setSmooth(true);
            block.getChildren().add(iv);
            return block;
        }

        Rectangle dirt  = new Rectangle(s, s, Color.web("#7a5230"));
        dirt.setArcWidth(5); dirt.setArcHeight(5);
        Rectangle grass = new Rectangle(s, s * 0.34, Color.web("#5da93a"));
        grass.setArcWidth(5); grass.setArcHeight(5);
        StackPane.setAlignment(grass, Pos.TOP_CENTER);
        Rectangle glow  = new Rectangle(s, s);
        glow.setFill(Color.TRANSPARENT);
        glow.setStroke(Color.web("#8b5cf6", 0.65));
        glow.setStrokeWidth(1.5);
        glow.setArcWidth(5); glow.setArcHeight(5);
        block.getChildren().addAll(dirt, grass, glow);
        return block;
    }

    // ── nav items (horizontal tabs with glow) ─────────────────────────────────

    private Region navItem(String id, String text, String iconPath) {
        NavItem item = new NavItem(id, text, iconPath);
        navItems.put(id, item);
        return item.node;
    }

    private final class NavItem {
        final HBox node = new HBox(6);
        final javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        final Label label;
        boolean active, hover;
        private final DropShadow glowEffect = new DropShadow();

        NavItem(String id, String text, String iconPath) {
            icon.setContent(iconPath);
            icon.getTransforms().add(new javafx.scene.transform.Scale(16 / 24.0, 16 / 24.0, 0, 0));
            Pane ic = new Pane(icon);
            ic.setMinSize(16, 16);
            ic.setMaxSize(16, 16);
            ic.setMouseTransparent(true);
            label = new Label(text);
            label.setMouseTransparent(true);
            node.getChildren().addAll(ic, label);
            node.setAlignment(Pos.CENTER_LEFT);
            node.setMaxWidth(Double.MAX_VALUE);
            node.setMinHeight(38);
            node.setPrefHeight(38);
            node.setPadding(new Insets(8, 10, 8, 10));
            node.setCursor(Cursor.HAND);

            glowEffect.setColor(Color.web("#8b5cf6", 0.0));
            glowEffect.setRadius(0);
            glowEffect.setSpread(0);

            node.setOnMouseEntered(e -> { hover = true; paint(); });
            node.setOnMouseExited(e -> { hover = false; paint(); });
            node.setOnMouseClicked(e -> { SoundFX.click(); switchPage(id); });
            Anim.press(node);
            paint();
        }

        void setActive(boolean a) {
            boolean wasActive = active;
            active = a;
            paint();
            if (a && !wasActive) {
                Anim.popIn(node);
                animateGlow(true);
            } else if (!a && wasActive) {
                animateGlow(false);
            }
        }

        private void animateGlow(boolean on) {
            if (!Anim.enabled) {
                glowEffect.setRadius(on ? 14 : 0);
                glowEffect.setColor(Color.web("#8b5cf6", on ? 0.55 : 0.0));
                node.setEffect(on ? glowEffect : null);
                return;
            }
            node.setEffect(glowEffect);
            Timeline tl = new Timeline(new KeyFrame(Duration.millis(300),
                new KeyValue(glowEffect.radiusProperty(), on ? 14 : 0),
                new KeyValue(glowEffect.colorProperty(),
                    Color.web("#8b5cf6", on ? 0.55 : 0.0))));
            tl.setOnFinished(e -> { if (!on) node.setEffect(null); });
            tl.play();
        }

        private void paint() {
            if (active) {
                node.setStyle("-fx-background-color: linear-gradient(to right, #702be4, #4213a3);"
                    + "-fx-background-radius: 10; -fx-border-color: rgba(195,160,255,0.45);"
                    + "-fx-border-radius: 10;");
                icon.setStyle("-fx-fill: white;");
                label.setStyle("-fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold;");
            } else if (hover) {
                node.setStyle("-fx-background-color: rgba(139,92,246,0.12);"
                    + "-fx-background-radius: 10;");
                icon.setStyle("-fx-fill: #eaeaf4;");
                label.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 11px; -fx-font-weight: 600;");
            } else {
                node.setStyle("-fx-background-color: transparent; -fx-background-radius: 10;");
                icon.setStyle("-fx-fill: #6a6a88;");
                label.setStyle("-fx-text-fill: #6a6a88; -fx-font-size: 11px; -fx-font-weight: 600;");
            }
        }
    }

    // ── header ────────────────────────────────────────────────────────────────

    private HBox buildHeader() {
        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(0, 0, 0, 16));
        header.setMinHeight(56);
        header.setPrefHeight(56);
        header.setStyle("-fx-background-color: linear-gradient(to right, #0c0c1e, #0a0a18);"
            + "-fx-border-color: rgba(139,92,246,0.06); -fx-border-width: 0 0 1 0;");

        // brand
        Label brand = new Label("ORPHIX");
        brand.setStyle("-fx-text-fill: white; -fx-font-size: 21px; -fx-font-weight: 900;");
        // subtle glow on brand
        DropShadow brandGlow = new DropShadow(12, Color.web("#8b5cf6", 0.35));
        brand.setEffect(brandGlow);

        HBox logo = new HBox(10, boltMark(32), brand);
        logo.setAlignment(Pos.CENTER_LEFT);
        logo.setMinWidth(Region.USE_PREF_SIZE);
        logo.setCursor(Cursor.HAND);
        logo.setOnMouseClicked(e -> showBrandMenu(logo));

        // Back: shown only when there is a previous page to return to.
        backBtn = Components.btn("\u2039 Back", "btn-small");
        backBtn.setOnAction(e -> goBack());
        backBtn.setVisible(false);
        backBtn.setManaged(false);

        // search
        TextField search = new TextField();
        search.setPromptText("Search games, mods, or servers...");
        search.setPrefWidth(320);
        search.setMaxWidth(400);
        search.setMinWidth(140);
        HBox searchBox = new HBox(8);
        searchBox.getStyleClass().add("search-box");
        searchBox.getChildren().addAll(
            Components.icon(Icons.SEARCH, 15, "ico-muted"), search);
        searchBox.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(searchBox, Priority.SOMETIMES);
        search.setOnAction(e -> {
            String q = search.getText() == null ? "" : search.getText().trim();
            if (q.isEmpty()) return;
            switchPage("explore");
            ((ModsPage) pages.get("explore")).search(q);
            search.clear();
        });

        headerTitle = Components.label("Home", "header-title");
        headerTitle.setVisible(false);
        headerTitle.setManaged(false);

        // account chip
        mcAvatarHolder = new StackPane();
        mcName = Components.label("", "chip-title");
        mcType = Components.label("", "chip-sub");
        HBox mcChip = new HBox(8, mcAvatarHolder,
            new VBox(0, mcName, mcType),
            Components.icon(Icons.CHEVRON, 14, "ico-muted"));
        mcChip.getStyleClass().add("chip");
        mcChip.setAlignment(Pos.CENTER_LEFT);
        mcChip.setOnMouseClicked(e -> showAccountMenu(mcChip));
        Anim.press(mcChip);

        // window controls — ALWAYS visible
        Button min   = Components.iconBtn(Icons.MINIMIZE, "win-btn");
        Button max   = Components.iconBtn(Icons.MAXIMIZE, "win-btn");
        Button close = Components.iconBtn(Icons.CLOSE,    "win-btn", "win-close");
        min.setOnAction(e -> stage.setIconified(true));
        max.setOnAction(e -> stage.setMaximized(!stage.isMaximized()));
        close.setOnAction(e -> requestClose());
        HBox win = new HBox(4, min, max, close);
        win.setAlignment(Pos.CENTER);
        win.setPadding(new Insets(0, 6, 0, 6));

        Region spacer = Components.hSpacer();
        spacer.getStyleClass().add("drag-ok");
        Button discord = Components.btn("Discord", "btn-small");
        discord.setGraphic(Components.icon(Icons.CHAT, 15, "ico-accent"));
        discord.setOnAction(e -> {
            if (!LauncherConfig.DISCORD_URL.isBlank()) LauncherConfig.openUrl(LauncherConfig.DISCORD_URL);
        });
        header.getChildren().addAll(logo, backBtn, searchBox, headerTitle, spacer, discord, mcChip, win);
        WindowChrome.makeDraggable(header, stage);
        return header;
    }

    private void showBrandMenu(javafx.scene.Node anchor) {
        overlay.menu(anchor, false,
            Overlay.Item.of(Icons.GEAR,     "Settings", () -> switchPage("settings")),
            Overlay.Item.of(Icons.GROUP,    "Accounts", () -> switchPage("account")),
            Overlay.Item.of(Icons.CART,     "Partners", () -> switchPage("partners")),
            Overlay.Item.of(Icons.TERMINAL, "Console",  () -> switchPage("console")),
            Overlay.Item.sep(),
            Overlay.Item.of(Icons.FOLDER,   "Open launcher folder",
                () -> LauncherConfig.openPath(pm.getDataRoot())));
    }

    // ── account menu ──────────────────────────────────────────────────────────

    private void showAccountMenu(Region anchor) {
        VBox box = new VBox(2);
        box.setMinWidth(260);
        box.getChildren().add(
            Components.label("MINECRAFT ACCOUNTS", "dd-header"));

        SavedAccount       active = accounts.active();
        List<SavedAccount> all    = accounts.all();

        if (all.isEmpty()) {
            Label none = Components.label("No accounts yet", "muted");
            none.setPadding(new Insets(6, 12, 10, 12));
            box.getChildren().add(none);
        }
        for (SavedAccount a : all) {
            HBox row = new HBox(10);
            row.getStyleClass().add("dd-item");
            row.setAlignment(Pos.CENTER_LEFT);
            VBox info = new VBox(0,
                Components.label(a.username, "chip-title"),
                Components.label(a.isMicrosoft() ? "Microsoft" : "Offline",
                    "chip-sub"));
            row.getChildren().addAll(
                Components.avatar(a, 28), info, Components.hSpacer());
            if (active != null && active.id.equals(a.id))
                row.getChildren().add(
                    Components.icon(Icons.CHECK, 15, "ico-accent"));
            row.setOnMouseClicked(e -> {
                overlay.closePopup();
                if (active == null || !active.id.equals(a.id))
                    selectAccount(a);
            });
            box.getChildren().add(row);
        }
        box.getChildren().addAll(
            Components.sep(),
            overlay.menuRow(Icons.PLUS,   "Add account",
                false, this::requestAddAccount),
            overlay.menuRow(Icons.PERSON, "Manage accounts",
                false, () -> switchPage("account")));
        overlay.showPopup(anchor, box, true);
    }

    // ── navigation ────────────────────────────────────────────────────────────

    public void switchPage(String id) {
        switchPage(id, true);
    }

    /**
     * Goes back to the previous page, if any. Navigation never touches the
     * selected profile, so going back keeps the profile the user picked.
     * Returns false when there is nowhere to go back to (the launcher stays
     * open on the current page).
     */
    public boolean goBack() {
        while (!pageHistory.isEmpty()) {
            String previous = pageHistory.removeLast();
            if (!previous.equals(currentPage) && pages.containsKey(previous)) {
                switchPage(previous, false);
                return true;
            }
        }
        updateBackButton();
        return false;
    }

    private void updateBackButton() {
        if (backBtn == null) return;
        boolean canGoBack = pageHistory.stream().anyMatch(id -> !id.equals(currentPage));
        backBtn.setVisible(canGoBack);
        backBtn.setManaged(canGoBack);
    }

    private void switchPage(String id, boolean recordHistory) {
        BasePage page = pages.get(id);
        if (page == null) return;

        Region r = ensureBuilt(id);
        if (r == null) return;

        if (loadingLabel != null) {
            pageHost.getChildren().remove(loadingLabel);
            loadingLabel = null;
        }

        for (Map.Entry<String, Region> e : panes.entrySet()) {
            if (e.getKey().equals(id)) continue;
            Region other = e.getValue();
            other.setVisible(false);
            other.setOpacity(1);
            other.setTranslateX(0);
            other.setTranslateY(0);
        }

        boolean changed = !id.equals(currentPage);

        r.setOpacity(1);
        r.setTranslateX(0);
        r.setTranslateY(0);
        r.setVisible(true);
        r.toFront();

        navItems.forEach((k, v) -> v.setActive(k.equals(id)));
        headerTitle.setText(TITLES.getOrDefault(id, id.toUpperCase()));
        if (recordHistory && changed && !currentPage.isEmpty()
                && !currentPage.equals(id)) {
            pageHistory.addLast(currentPage);
            while (pageHistory.size() > 50) pageHistory.removeFirst();
        }
        currentPage = id;
        updateBackButton();

        try {
            page.onShow();
        } catch (Throwable t) {
            System.err.println("[MainWindow] Page '" + id + "' onShow() failed:");
            t.printStackTrace();
            if (overlay != null)
                overlay.toast("Could not load " + id + ": " + t.getMessage(), true);
        }

        if (changed) Anim.pageIn(r);
    }

    // ── account + profile state ───────────────────────────────────────────────

    public void onProfileChanged(Runnable r) { profileListeners.add(r); }
    public void onAccountChanged(Runnable r) { accountListeners.add(r); }

    public void notifyAccountChanged() {
        refreshHeader();
        for (Runnable r : new ArrayList<>(accountListeners)) r.run();
    }

    public void updateAccountUI() { notifyAccountChanged(); }

    public void selectAccount(SavedAccount a) {
        accounts.select(a.id);
        notifyAccountChanged();
        overlay.toast("Switched to " + a.username, false);
    }

    public void requestAddAccount() {
        switchPage("account");
        ((AccountPage) pages.get("account")).openAddModal();
    }

    public void requestNewProfile() {
        switchPage("profiles");
        ((ProfilesPage) pages.get("profiles")).openCreate(null);
    }

    public void requestLaunch(String joinServer) {
        if (accounts.active() == null) { requestAddAccount(); return; }
        if (selectedProfile == null)   { requestNewProfile(); return; }
        if (isLaunching) { overlay.toast("Minecraft is already starting.", true); return; }
        switchPage("home");
        ((HomePage) pages.get("home")).launchGame(joinServer);
    }

    public void selectProfile(Profile p) {
        selectedProfile = p;
        settings.setLastProfile(p == null ? "" : p.getName());
        try { pm.saveSettings(settings); } catch (Exception ignored) {}
        for (Runnable r : profileListeners) r.run();

        boolean gameRunning = gameProcess != null && gameProcess.isAlive();
        if (!gameRunning && !isLaunching) DiscordRPC.setSelectedProfile(p);
    }

    public void restoreSelection() {
        Profile p = null;
        if (selectedProfile != null)
            p = pm.readProfile(selectedProfile.getName());
        if (p == null && !settings.getLastProfile().isBlank())
            p = pm.readProfile(settings.getLastProfile());
        if (p == null) {
            List<Profile> all = pm.listProfiles();
            if (!all.isEmpty()) p = all.get(0);
        }
        selectedProfile = p;
    }

    private void refreshHeader() {
        if (mcName == null) return;
        SavedAccount a = accounts.active();
        mcAvatarHolder.getChildren().setAll(
            a == null
                ? Components.avatarPlaceholder(30)
                : Components.avatar(a, 30));
        mcName.setText(a == null ? "No account" : a.username);
        mcType.setText(a == null ? "Add an account"
            : a.isMicrosoft()
                ? (a.isSessionValid() ? "Orphix Member" : "Session expired")
                : "Offline");
    }
}
