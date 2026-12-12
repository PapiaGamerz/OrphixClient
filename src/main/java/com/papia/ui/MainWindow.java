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
import javafx.animation.PauseTransition;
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
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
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

    /**
     * Logo image path inside src/main/resources.
     * Jodi tomar image "src/main/resources/images/orphix_32.png" e thake,
     * tahole "/images/orphix_32.png" hobe.
     */
    public static final String LOGO_PATH = "/images/orphix_32.png";

    public static Image logoImage;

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

    private final Map<String, BasePage>  pages        = new LinkedHashMap<>();
    /** Built page roots (filled lazily, see ensureBuilt). */
    private final Map<String, Region>    panes        = new LinkedHashMap<>();
    private final Map<String, NavItem>   navItems     = new LinkedHashMap<>();
    private final List<Runnable>         profileListeners = new ArrayList<>();
    private final List<Runnable>         accountListeners = new ArrayList<>();

    private static final Map<String, String> TITLES = Map.ofEntries(
        Map.entry("home", "PLAY"),         Map.entry("profiles", "PROFILES"),
        Map.entry("explore", "EXPLORE"),   Map.entry("chat", "CHAT"),
        Map.entry("looks", "LOOKS"),       Map.entry("servers", "SERVERS"),
        Map.entry("mods", "MODS"),         Map.entry("store", "STORE"),
        Map.entry("settings", "SETTINGS"), Map.entry("account", "ACCOUNTS"),
        Map.entry("partners", "PARTNERS"), Map.entry("console", "CONSOLE"));

    private StackPane pageHost;
    private Label     headerTitle, mcName, mcType;
    private Label     loadingLabel;
    private StackPane mcAvatarHolder;
    private String    currentPage = "";

    // first-run account setup
    private VBox      appRoot;     // header + sidebar + pages
    private StackPane welcome;     // non-null only while the setup screen is showing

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

    // ── logo image loader ─────────────────────────────────────────────────────

    /** Loads orphix_32.png once. Returns null if the file is not found. */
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

    // ── show ──────────────────────────────────────────────────────────────────

    public void show(Stage stage) {
        this.stage = stage;
        stage.initStyle(StageStyle.UNDECORATED);

        // taskbar / window icon
        Image icon = loadLogoImage();
        if (icon != null) stage.getIcons().add(icon);

        StackPane host = new StackPane();
        host.getStyleClass().add("app-root");

        // top bar across the full width, 96px icon sidebar + pages below
        VBox app = new VBox();
        appRoot = app;
        HBox header = buildHeader();
        VBox sidebar = buildSidebar();

        pageHost = new StackPane();
        pageHost.setMinSize(0, 0);
        HBox.setHgrow(pageHost, Priority.ALWAYS);

        // shown only until the first page is ready (slow PCs)
        loadingLabel = Components.label("Loading...", "muted");
        pageHost.getChildren().add(loadingLabel);

        HBox body = new HBox(sidebar, pageHost);
        VBox.setVgrow(body, Priority.ALWAYS);
        app.getChildren().addAll(header, body);
        host.getChildren().add(app);

        // ── first run: no account yet -> account setup screen on top of everything.
        // (Added BEFORE the Overlay so modals like the Microsoft sign-in appear above it.)
        if (accounts.active() == null) {
            welcome = buildWelcome();
            app.setVisible(false);
            host.getChildren().add(welcome);
            onAccountChanged(this::finishWelcomeIfDone);
        }

        overlay = new Overlay(host);

        // ── register pages (cheap: only the objects, NOT build()) ─────────
        pages.put("home",     new HomePage(this));
        pages.put("profiles", new ProfilesPage(this));
        pages.put("explore",  new ModsPage(this, true));
        pages.put("chat",     new ChatPage(this));
        pages.put("looks",    new LooksPage(this));
        pages.put("servers",  new ServersPage(this));
        pages.put("mods",     new ModsPage(this, false));
        pages.put("store",    new StorePage(this));
        pages.put("settings", new SettingsPage(this));
        pages.put("account",  new AccountPage(this));
        pages.put("partners", new PartnersPage(this));
        pages.put("console",  new ConsolePage(this));

        // ── fit window to screen ──────────────────────────────────────────
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        double sw = screen.getWidth();
        double sh = screen.getHeight();

        // 85% of screen, capped at 1280x760, floor at 860x560
        double w = Math.min(1280, Math.max(860,  sw * 0.85));
        double h = Math.min(760,  Math.max(560,  sh * 0.85));

        Scene scene = new Scene(host, w, h);
        scene.setFill(Color.web("#111114"));
        Theme.install(scene, pm.getDataRoot());
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) overlay.closeTopmost();
        });

        stage.setScene(scene);
        stage.setTitle("ORPHIX");

        // min size: never go below what the sidebar+content needs
        stage.setMinWidth(760);
        stage.setMinHeight(520);

        // center on screen
        stage.setX(screen.getMinX() + (sw - w) / 2.0);
        stage.setY(screen.getMinY() + (sh - h) / 2.0);

        // Alt+F4 / system close -> same behaviour as the X button
        stage.setOnCloseRequest(e -> {
            e.consume();
            requestClose();
        });

        WindowChrome.enableResize(stage, scene, 6);

        restoreSelection();
        refreshHeader();

        // 1) Window appears IMMEDIATELY
        stage.show();

        // 2) Next pulse: build the home page (hidden behind the welcome screen on first run)
        Platform.runLater(() -> {
            switchPage("home");
            // 3) Then build the remaining pages one by one while the UI is idle
            buildRemainingPagesGradually();
        });

        // Discord RPC starts AFTER the window is visible and settled, so it never
        // competes with startup work (important on slow laptops).
        PauseTransition discordDelay = new PauseTransition(Duration.seconds(4));
        discordDelay.setOnFinished(ev -> {
            DiscordRPC.init();
            DiscordRPC.setSelectedProfile(selectedProfile);
        });
        discordDelay.play();

        // Look for a launcher update once the UI has settled
        PauseTransition updateDelay = new PauseTransition(Duration.seconds(6));
        updateDelay.setOnFinished(ev -> checkForUpdates(false));
        updateDelay.play();
    }

    // ── launcher updates (GitHub Releases) ────────────────────────────────────

    private volatile boolean updating;

    /** Checks GitHub for a newer launcher and tells the user the result. */
    public void checkForUpdates(boolean manual) {
        if (updating) return;
        overlay.toast("Checking for updates...", false);
        Thread.ofVirtual().start(() -> {
            try {
                com.papia.manager.Updater.Release r = com.papia.manager.Updater.check();
                Platform.runLater(() -> {
                    if (r == null) {
                        overlay.toast("ORPHIX is up to date (v" + com.papia.util.LauncherConfig.VERSION + ")", false);
                        return;
                    }
                    showUpdateDialog(r);
                });
            } catch (Exception e) {
                Platform.runLater(() -> overlay.toast(manual
                    ? "Could not check for updates: " + e.getMessage()
                    : "Could not check for updates (offline?)", true));
            }
        });
    }

    private void showUpdateDialog(com.papia.manager.Updater.Release r) {
        VBox box = new VBox(12);
        box.setPadding(new Insets(24));
        box.setPrefWidth(460);
        Label title = Components.label("Update available", "modal-title");
        Label ver = Components.label("ORPHIX Launcher " + r.version() + "  ·  you have "
            + com.papia.util.LauncherConfig.VERSION, "muted");
        String notes = r.notes() == null || r.notes().isBlank() ? "Bug fixes and improvements." : r.notes().trim();
        Label notesLabel = new Label(notes.length() > 1500 ? notes.substring(0, 1500) + "..." : notes);
        notesLabel.setWrapText(true);
        notesLabel.setStyle("-fx-text-fill: #c8c8d0; -fx-font-size: 12px;");
        ScrollPane sp = new ScrollPane(notesLabel);
        sp.setFitToWidth(true);
        sp.setPrefHeight(150);
        sp.setStyle("-fx-background: #16161c; -fx-background-color: #16161c;");
        Label note = Components.label("Your profiles, worlds, accounts, skins, mods and settings are kept.", "muted");
        note.setWrapText(true);
        boolean canInstall = com.papia.manager.Updater.canSelfUpdate() && r.zipUrl() != null;
        Button later = Components.btn("Later");
        later.setOnAction(e -> overlay.closeModal());
        Button go = Components.btn(canInstall ? "Update now" : "Open download page", "btn-primary");
        go.setOnAction(e -> {
            if (!canInstall) { overlay.closeModal(); com.papia.util.LauncherConfig.openUrl(r.pageUrl()); return; }
            if (gameProcess != null && gameProcess.isAlive()) { overlay.toast("Close Minecraft first, then update.", true); return; }
            installUpdate(r, box);
        });
        HBox row = new HBox(10, Components.hSpacer(), later, go);
        box.getChildren().addAll(title, ver, sp, note, row);
        overlay.showModal(box, true);
    }

    private void installUpdate(com.papia.manager.Updater.Release r, VBox box) {
        updating = true;
        ProgressBar bar = new ProgressBar(0);
        bar.setMaxWidth(Double.MAX_VALUE);
        Label status = Components.label("Downloading ORPHIX Launcher " + r.version() + "...", "muted");
        box.getChildren().setAll(Components.label("Updating ORPHIX", "modal-title"), status, bar);
        overlay.showModal(box, false);
        Thread.ofVirtual().start(() -> {
            try {
                com.papia.manager.Updater.downloadAndStage(r, pm.getDataRoot().resolve("updates"), msg -> Platform.runLater(() -> {
                    status.setText(msg);
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)%").matcher(msg);
                    if (m.find()) bar.setProgress(Integer.parseInt(m.group(1)) / 100.0);
                    else if (msg.startsWith("Installing")) bar.setProgress(-1);
                }));
                Platform.runLater(() -> {
                    status.setText("Restarting ORPHIX...");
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

    /** Full-screen "choose your account" screen: Microsoft or Offline (local). */
    private StackPane buildWelcome() {
        StackPane layer = new StackPane();
        layer.setStyle("-fx-background-color: #111114;");

        // window controls (the window is undecorated, so the setup screen needs its own)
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

        // heading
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

        // option 1: Microsoft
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

        // option 2: Offline (local)
        TextField name = new TextField();
        name.setPromptText("Username (3–16 characters)");
        Button cont = Components.btn("Continue", "btn-primary");
        HBox field = new HBox(8, name, cont);
        HBox.setHgrow(name, Priority.ALWAYS);
        Label err = Components.label("", "row-desc");
        err.setStyle("-fx-text-fill: #ff6b6b;");

        Runnable doAdd = () -> {
            String n = name.getText() == null ? "" : name.getText().trim();
            if (!n.matches("[A-Za-z0-9_]{3,16}")) {
                err.setText("Use 3–16 letters, numbers or underscores.");
                return;
            }
            accounts.upsert(SavedAccount.offline(n), true);
            notifyAccountChanged();            // -> finishWelcomeIfDone()
            overlay.toast("Welcome, " + n + "!", false);
        };
        cont.setOnAction(e -> doAdd.run());
        name.setOnAction(e -> doAdd.run());

        VBox off = new VBox(10,
            Components.label("Offline account", "row-title"),
            Components.label("Singleplayer only • custom username", "row-desc"),
            field, err);
        off.getStyleClass().add("option-row");
        off.setStyle("-fx-cursor: default;");
        off.setMaxWidth(Double.MAX_VALUE);

        VBox content = new VBox(14, head, ms, off);
        content.setAlignment(Pos.CENTER);
        content.setMaxWidth(500);
        content.setMaxHeight(Region.USE_PREF_SIZE);
        content.setPadding(new Insets(24));

        layer.getChildren().addAll(content, bar);
        return layer;
    }

    /** Called after every account change: once an account exists, leave the setup screen. */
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

        // refresh the home page (shows "CREATE A PROFILE" until a profile exists)
        switchPage("home");
    }

    // ── close / tray ──────────────────────────────────────────────────────────

    /**
     * X button / Alt+F4:
     *  - Minecraft is running  -> hide launcher to the system tray (game keeps running)
     *  - Minecraft not running -> quit the launcher normally
     */
    private void requestClose() {
        boolean gameRunning = gameProcess != null && gameProcess.isAlive();
        if (gameRunning) {
            TrayManager.setMinecraftProcess(gameProcess);
            TrayManager.hideToTray(stage);
        } else {
            TrayManager.quitAll();   // also clears Discord presence
        }
    }

    // ── lazy page building ────────────────────────────────────────────────────

    /** Builds a page the first time it is needed. Safe to call many times. */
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

    /** Builds the not-yet-built pages one at a time, with a small gap between them. */
    private void buildRemainingPagesGradually() {
        List<String> queue = new ArrayList<>(pages.keySet());
        queue.removeIf(panes::containsKey);
        if (queue.isEmpty()) return;

        // first step waits a bit so the first frame is painted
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

    /** Builds a page; on failure returns an error panel instead of throwing. */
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
        title.setStyle("-fx-text-fill: #ff6b6b; -fx-font-size: 18px; -fx-font-weight: bold;");
        Label msg = new Label(String.valueOf(t));
        msg.setWrapText(true);
        msg.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        VBox box = new VBox(10, title, msg);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(40));
        box.setStyle("-fx-background-color: #111114;");
        return box;
    }

    // ── sidebar ───────────────────────────────────────────────────────────────

    private VBox buildSidebar() {
        VBox sb = new VBox(4);
        sb.setAlignment(Pos.TOP_CENTER);
        sb.setPadding(new Insets(12, 8, 12, 8));
        sb.setMinWidth(96);
        sb.setPrefWidth(96);
        sb.setMaxWidth(96);
        sb.setStyle("-fx-background-color: #141418; -fx-border-color: #232328; -fx-border-width: 0 1 0 0;");

        VBox top = new VBox(4,
            navItem("home",     "PLAY",     Icons.PLAY,      false),
            navItem("profiles", "PROFILES", Icons.FOLDER,    false),
            navItem("explore",  "EXPLORE",  Icons.SEARCH,    false),
            navItem("chat",     "CHAT",     Icons.CHAT,      false),
            navItem("looks",    "LOOKS",    Icons.PERSON,    false),
            navItem("servers",  "SERVERS",  Icons.SERVER,    false),
            navItem("mods",     "MODS",     Icons.EXTENSION, false));
        top.setAlignment(Pos.TOP_CENTER);
        ScrollPane navScroll = new ScrollPane(top);
        navScroll.setFitToWidth(true);
        navScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        navScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        navScroll.setStyle("-fx-background: transparent; -fx-background-color: transparent; -fx-padding: 0;");
        VBox.setVgrow(navScroll, Priority.ALWAYS);

        Label ver = new Label("v" + LauncherConfig.VERSION);
        ver.setStyle("-fx-text-fill: #4a4a58; -fx-font-size: 10px;");
        sb.getChildren().addAll(navScroll,
            navItem("store",    "STORE",    Icons.CART, false),
            navItem("settings", "SETTINGS", Icons.GEAR, false),
            ver);
        return sb;
    }

    /** ORPHIX bolt mark used in the top bar. */
    private StackPane boltMark(double s) {
        Image img = loadLogoImage();
        if (img != null) return logoBlock(s);
        StackPane b = new StackPane(svgIcon("M13 3L4 14h7l-1 7 9-11h-7l1-7z", s * 0.56, "white"));
        b.setMinSize(s, s);
        b.setMaxSize(s, s);
        b.setStyle("-fx-background-color: linear-gradient(to bottom right, #f97316, #ea580c); -fx-background-radius: " + (s / 4) + ";");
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

    /** Pick sidebar width based on primary screen width. */
    private static double computeSidebarWidth() { return 96; }

    /**
     * Logo: orphix_32.png dekhabe. Image na pele purono grass block fallback hishebe thakbe.
     */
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
        glow.setStroke(Color.web("#f97316", 0.65));
        glow.setStrokeWidth(1.5);
        glow.setArcWidth(5); glow.setArcHeight(5);
        block.getChildren().addAll(dirt, grass, glow);
        return block;
    }

    private Region navItem(String id, String text, String iconPath, boolean small) {
        NavItem item = new NavItem(id, text, iconPath);
        navItems.put(id, item);
        return item.node;
    }

    /** Icon-above-label sidebar button; the active page gets a filled orange pill. */
    private final class NavItem {
        final VBox node = new VBox(4);
        final javafx.scene.shape.SVGPath icon = new javafx.scene.shape.SVGPath();
        final Label label;
        boolean active, hover;

        NavItem(String id, String text, String iconPath) {
            icon.setContent(iconPath);
            icon.getTransforms().add(new javafx.scene.transform.Scale(22 / 24.0, 22 / 24.0, 0, 0));
            Pane ic = new Pane(icon);
            ic.setMinSize(22, 22);
            ic.setMaxSize(22, 22);
            ic.setMouseTransparent(true);
            label = new Label(text);
            label.setMouseTransparent(true);
            node.getChildren().addAll(ic, label);
            node.setAlignment(Pos.CENTER);
            node.setMinSize(80, 58);
            node.setPrefSize(80, 58);
            node.setMaxSize(80, 58);
            node.setCursor(Cursor.HAND);
            node.setOnMouseEntered(e -> { hover = true; paint(); });
            node.setOnMouseExited(e -> { hover = false; paint(); });
            node.setOnMouseClicked(e -> switchPage(id));
            Anim.press(node);
            paint();
        }

        void setActive(boolean a) {
            active = a;
            paint();
            if (a) Anim.popIn(node);
        }

        private void paint() {
            String bg = active ? "linear-gradient(to bottom right, #f97316, #ea580c)"
                       : hover ? "#1e1e26" : "transparent";
            node.setStyle("-fx-background-color: " + bg + "; -fx-background-radius: 12;"
                + (active ? "-fx-effect: dropshadow(gaussian, rgba(249,115,22,0.35), 14, 0, 0, 3);" : ""));
            String fg = active ? "white" : hover ? "#e8e8ec" : "#9b9baa";
            icon.setStyle("-fx-fill: " + fg + ";");
            label.setStyle("-fx-text-fill: " + fg + "; -fx-font-size: 10px; -fx-font-weight: "
                + (active ? "bold" : "600") + ";");
        }
    }

    // ── header ────────────────────────────────────────────────────────────────

    private HBox buildHeader() {
        HBox header = new HBox(14);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(0, 0, 0, 16));
        header.setMinHeight(56);
        header.setPrefHeight(56);
        header.setStyle("-fx-background-color: #141418; -fx-border-color: #232328; -fx-border-width: 0 0 1 0;");

        // brand (click: launcher menu)
        Label brand = new Label("ORPHIX");
        brand.setStyle("-fx-text-fill: white; -fx-font-size: 21px; -fx-font-weight: 900;");
        HBox logo = new HBox(10, boltMark(32), brand);
        logo.setAlignment(Pos.CENTER_LEFT);
        logo.setMinWidth(Region.USE_PREF_SIZE);
        logo.setCursor(Cursor.HAND);
        logo.setOnMouseClicked(e -> overlay.menu(logo, false,
            Overlay.Item.of(Icons.GEAR,     "Settings", () -> switchPage("settings")),
            Overlay.Item.of(Icons.GROUP,    "Accounts", () -> switchPage("account")),
            Overlay.Item.of(Icons.CART,     "Partners", () -> switchPage("partners")),
            Overlay.Item.of(Icons.TERMINAL, "Console",  () -> switchPage("console")),
            Overlay.Item.sep(),
            Overlay.Item.of(Icons.FOLDER,   "Open launcher folder",
                () -> LauncherConfig.openPath(pm.getDataRoot()))));

        // global search -> Explore
        TextField search = new TextField();
        search.setPromptText("Search mods, e.g. Sodium, Iris, Mod Menu…");
        search.setPrefWidth(420);
        search.setMaxWidth(480);
        search.setMinWidth(160);
        search.setStyle("-fx-background-color: #1a1a20; -fx-text-fill: #e8e8ec; -fx-prompt-text-fill: #5f5f6c;" +
                        "-fx-border-color: #2a2a30; -fx-border-radius: 9; -fx-background-radius: 9;" +
                        "-fx-font-size: 13px; -fx-padding: 8 12 8 34;");
        StackPane searchBox = new StackPane(search, svgIcon(Icons.SEARCH, 16, "#6b6b78"));
        StackPane.setAlignment(searchBox.getChildren().get(1), Pos.CENTER_LEFT);
        StackPane.setMargin(searchBox.getChildren().get(1), new Insets(0, 0, 0, 11));
        HBox.setHgrow(searchBox, Priority.SOMETIMES);
        search.setOnAction(e -> {
            String q = search.getText() == null ? "" : search.getText().trim();
            if (q.isEmpty()) return;
            switchPage("explore");
            ((ModsPage) pages.get("explore")).search(q);
            search.clear();
        });

        headerTitle = Components.label("PLAY", "header-title", "drag-ok");
        headerTitle.setVisible(false);
        headerTitle.setManaged(false);

        // Minecraft account chip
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

        // window controls
        Button min   = Components.iconBtn(Icons.MINIMIZE, "win-btn");
        Button max   = Components.iconBtn(Icons.MAXIMIZE, "win-btn");
        Button close = Components.iconBtn(Icons.CLOSE,    "win-btn", "win-close");
        min.setOnAction(e -> stage.setIconified(true));
        max.setOnAction(e -> stage.setMaximized(!stage.isMaximized()));
        // Minecraft running -> hide to tray, otherwise quit (+ Discord shutdown)
        close.setOnAction(e -> requestClose());
        HBox win = new HBox(min, max, close);
        HBox.setMargin(win, new Insets(0, 0, 0, 6));

        Region spacer = Components.hSpacer();
        spacer.getStyleClass().add("drag-ok");
        header.getChildren().addAll(logo, searchBox, headerTitle, spacer, mcChip, win);
        WindowChrome.makeDraggable(header, stage);
        return header;
    }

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
        BasePage page = pages.get(id);
        if (page == null) return;

        // build on demand if the background builder hasn't reached it yet
        Region r = ensureBuilt(id);
        if (r == null) return;

        // first page is ready -> remove the "Loading..." text
        if (loadingLabel != null) {
            pageHost.getChildren().remove(loadingLabel);
            loadingLabel = null;
        }

        // hide every other page and reset any half-finished animation state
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

        // nav + title first, so the UI is correct even if onShow() throws
        navItems.forEach((k, v) -> v.setActive(k.equals(id)));
        headerTitle.setText(TITLES.getOrDefault(id, id.toUpperCase()));
        currentPage = id;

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

    /** Opens Home and starts the selected profile, optionally joining a server. */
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

        // Discord: don't overwrite "Playing Minecraft" while the game is running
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
                ? (a.isSessionValid() ? "Microsoft" : "Microsoft · expired")
                : "Offline");
    }
}