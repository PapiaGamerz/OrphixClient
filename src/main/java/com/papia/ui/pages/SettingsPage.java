package com.papia.ui.pages;

import com.papia.model.Settings;
import com.papia.ui.*;
import com.papia.util.DiscordRPC;
import com.papia.util.LauncherConfig;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.util.Duration;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;

public class SettingsPage extends BasePage {

    private ComboBox<String> ramMax, ramMin, resolution;
    private TextField jvmArgs, javaPath, servicesUrl;
    private Components.Toggle keepOpen, animations, heroArt,
                               showNews, showPartners, showFriends,
                               discordRpc;
    private Label saved, gameDirLabel;
    private boolean loading = false;

    public SettingsPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        VBox content = new VBox(18);
        content.setPadding(new Insets(6, 28, 28, 28));
        content.setMaxWidth(900);

        saved = Components.label("✓ Saved", "badge", "badge-ok");
        saved.setOpacity(0);
        HBox header = new HBox(12,
            new VBox(2,
                pageTitle("Settings"),
                pageSub("Changes are saved automatically")),
            Components.hSpacer(), saved);
        header.setAlignment(Pos.CENTER_LEFT);

        // ── Controls ──────────────────────────────────────────────────────
        showNews     = toggle(); showPartners = toggle();
        showFriends  = toggle(); animations   = toggle();
        heroArt      = toggle(); keepOpen     = toggle();
        discordRpc   = toggle();

        resolution = new ComboBox<>();
        resolution.setEditable(true);
        resolution.getItems().addAll(
            "Default","1280x720","1366x768","1600x900","1920x1080");
        resolution.setPrefWidth(190);
        resolution.setOnAction(e -> commit());

        ramMax = new ComboBox<>();
        ramMax.getItems().addAll(
            "1G","2G","3G","4G","6G","8G","12G","16G","24G","32G");
        ramMin = new ComboBox<>();
        ramMin.getItems().addAll("512M","1G","2G","4G");
        for (ComboBox<String> c : java.util.List.of(ramMax, ramMin)) {
            c.setPrefWidth(190);
            c.setOnAction(e -> commit());
        }

        jvmArgs  = field("-XX:+UseG1GC");
        servicesUrl = field("https://api.your-orphix-domain.com");
        servicesUrl.setPrefWidth(300);
        javaPath = field("Auto (bundled runtime)");

        Button browse = Components.btn("Browse", "btn-small");
        browse.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("Select Java executable");
            File f = fc.showOpenDialog(mw.stage);
            if (f != null) { javaPath.setText(f.getAbsolutePath()); commit(); }
        });
        Button auto = Components.btn("Auto", "btn-small");
        auto.setOnAction(e -> { javaPath.setText(""); commit(); });
        HBox javaRow = new HBox(8, javaPath, browse, auto);
        javaPath.setPrefWidth(300);

        // ── Game Directory row ────────────────────────────────────────────
        gameDirLabel = Components.label(
            mw.pm.getDataRoot().toString(), "row-desc");
        gameDirLabel.setWrapText(true);

        Button changeDir = Components.btn("Change", "btn-small");
        changeDir.setOnAction(e -> changeGameDirectory());
        Button openDir = Components.btn("Open folder", "btn-small");
        openDir.setOnAction(e ->
            LauncherConfig.openPath(mw.pm.getDataRoot()));

        HBox gameDirRow = new HBox(8, changeDir, openDir);
        gameDirRow.setAlignment(Pos.CENTER_LEFT);

        // ── Full directory section rows ───────────────────────────────────
        Node profilesDirRow = dirRow(
            "Profiles",
            mw.pm.getProfilesDir().toString(),
            mw.pm.getProfilesDir());

        long sys = systemRamMb();
        String sysText = sys > 0
            ? "System RAM: " + (sys / 1024) + " GB"
            : "Memory given to Minecraft";

        content.getChildren().addAll(header,
            section("General",
                row("Latest news",
                    "Show Minecraft news on the home page", showNews),
                row("Partner servers",
                    "Show partner servers on the home page", showPartners),
                row("Friends panel",
                    "Show the friends panel on the home page", showFriends)),

            section("Appearance & Theme",
                row("Theme",
                    "ORPHIX Dark is the only theme right now",
                    Components.label("Dark", "badge", "badge-accent")),
                row("Animations",
                    "Page transitions, hover effects and dropdown motion",
                    animations),
                row("Hero artwork",
                    "Draw the Minecraft landscape behind the launch area",
                    heroArt)),

            section("Discord",
                row("Rich Presence",
                    "Show what you're doing in Discord — profile name, " +
                    "version, and play time",
                    discordRpc)),

            section("ORPHIX services",
                row("Backend address",
                    "Enables Connect Discord, the free ORPHIX cape and friends (see orphix-backend)",
                    servicesUrl)),

            section("Minecraft",
                row("Resolution",
                    "Game window size at launch (e.g. 1280x720)",
                    resolution)),

            section("Java Configuration",
                row("Java runtime",
                    "Runtime in use: " + shorten(mw.javaPath, 46),
                    javaRow),
                row("Extra JVM arguments",
                    "Additional flags (optional)", jvmArgs)),

            section("Memory / RAM",
                row("Maximum RAM", sysText, ramMax),
                row("Minimum RAM", "Initial JVM heap size", ramMin)),

            section("Directories",
                rowMultiControl(
                    "Game Data Directory",
                    gameDirLabel,
                    gameDirRow),
                profilesDirRow,
                dirRow("Launcher config",
                    LauncherConfig.CONFIG_DIR.toString(),
                    LauncherConfig.CONFIG_DIR)),

            section("Launcher Behavior",
                row("Keep launcher open",
                    "If off, the launcher minimizes while game runs",
                    keepOpen)),

            section("About ORPHIX Launcher",
                row("Version", "ORPHIX Launcher",
                    Components.label(
                        "v" + LauncherConfig.VERSION, "badge","badge-accent")),
                row("Updates", "New versions come from github.com/" + LauncherConfig.UPDATE_REPO
                        + " and install automatically", updatesButton()),
                row("Runtime",
                    "Java " + System.getProperty("java.version") +
                    "  •  JavaFX " +
                    System.getProperty("javafx.runtime.version","?"),
                    new Region()),
                row("Operating system",
                    System.getProperty("os.name") + " " +
                    System.getProperty("os.version"),
                    new Region()))
        );

        // Wire toggles
        for (Components.Toggle t : java.util.List.of(
                showNews, showPartners, showFriends,
                animations, heroArt, keepOpen, discordRpc))
            t.selectedProperty().addListener((o, a, b) -> commit());

        for (TextField tf : java.util.List.of(jvmArgs, javaPath, servicesUrl)) {
            tf.setOnAction(e -> commit());
            tf.focusedProperty().addListener(
                (o, a, focused) -> { if (!focused) commit(); });
        }

        scroll.setContent(content);
        root = scroll;
        return scroll;
    }

    // ── Game directory change ─────────────────────────────────────────────────

    private void changeGameDirectory() {
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("Choose Game Data Directory");
        dc.setInitialDirectory(mw.pm.getDataRoot().toFile());
        File chosen = dc.showDialog(mw.stage);
        if (chosen == null) return;

        mw.overlay.confirm("Change game data directory",
            "Use " + chosen.getAbsolutePath() + " from now on? Existing files are not moved.",
            "Change", false, () -> {
                try {
                    mw.settings.setGameDataDir(chosen.getAbsolutePath());
                    mw.pm.saveSettings(mw.settings);
                    mw.pm.setDataRoot(chosen.toPath());
                    gameDirLabel.setText(chosen.getAbsolutePath());
                    flashSaved();
                    mw.overlay.toast("Game directory changed. Restart recommended.", false);
                } catch (Exception e) {
                    mw.overlay.toast("Could not change directory: " + e.getMessage(), true);
                }
            });
    }

    // ── onShow ────────────────────────────────────────────────────────────────

    @Override
    public void onShow() {
        loading = true;
        Settings s = mw.settings;
        setCombo(ramMax, s.getRamMax(), "4G");
        setCombo(ramMin, s.getRamMin(), "1G");
        jvmArgs.setText(s.getJvmArgs()  == null ? "" : s.getJvmArgs());
        javaPath.setText(s.getJavaPath() == null ? "" : s.getJavaPath());
        servicesUrl.setText(s.getServicesUrl());
        String res = s.getResolution();
        resolution.setValue(
            res == null || res.isBlank() ? "Default" : res);
        keepOpen.setSelected(s.isKeepOpen());
        animations.setSelected(s.isAnimations());
        heroArt.setSelected(s.isHeroArt());
        showNews.setSelected(s.isShowNews());
        showPartners.setSelected(s.isShowPartners());
        showFriends.setSelected(s.isShowFriends());
        discordRpc.setSelected(s.isDiscordRpc());
        gameDirLabel.setText(mw.pm.getDataRoot().toString());
        loading = false;
    }

    // ── commit ────────────────────────────────────────────────────────────────

    private void commit() {
        if (loading) return;
        Settings s = mw.settings;
        String max = ramMax.getValue(), min = ramMin.getValue();
        if (max != null && min != null && toMb(min) > toMb(max)) {
            mw.overlay.toast(
                "Minimum RAM can't be larger than maximum RAM.", true);
            return;
        }
        String res = resolution.getValue() == null
            ? "Default" : resolution.getValue().trim();
        if (!res.equalsIgnoreCase("Default")
                && !res.matches("\\d{3,5}x\\d{3,5}")) {
            mw.overlay.toast(
                "Resolution must look like 1280x720.", true);
            return;
        }
        if (max != null) s.setRamMax(max);
        if (min != null) s.setRamMin(min);
        s.setJvmArgs(jvmArgs.getText().trim());
        s.setJavaPath(javaPath.getText().trim());
        String api = servicesUrl.getText().trim();
        if (!api.isEmpty() && !api.matches("https?://[^\\s]+")) {
            mw.overlay.toast("The services address must start with https://", true);
            return;
        }
        s.setServicesUrl(api);
        s.setResolution(res.equalsIgnoreCase("Default") ? "" : res);
        s.setKeepOpen(keepOpen.isSelected());
        s.setAnimations(animations.isSelected());
        s.setHeroArt(heroArt.isSelected());
        s.setShowNews(showNews.isSelected());
        s.setShowPartners(showPartners.isSelected());
        s.setShowFriends(showFriends.isSelected());
        s.setDiscordRpc(discordRpc.isSelected());
        Anim.enabled = s.isAnimations();

        // Apply Discord RPC toggle immediately
        if (discordRpc.isSelected()) {
            DiscordRPC.init();
            DiscordRPC.setIdle();
        } else {
            DiscordRPC.shutdown();
        }

        try {
            mw.pm.saveSettings(s);
            flashSaved();
        } catch (Exception e) {
            mw.overlay.toast(
                "Could not save settings: " + e.getMessage(), true);
        }
    }

    private void flashSaved() {
        Anim.fadeTo(saved, 1, 150);
        PauseTransition p = new PauseTransition(Duration.millis(1300));
        p.setOnFinished(e -> Anim.fadeTo(saved, 0, 300));
        p.play();
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private Components.Toggle toggle() {
        return new Components.Toggle(false);
    }

    private TextField field(String prompt) {
        TextField tf = new TextField();
        tf.setPromptText(prompt);
        tf.setPrefWidth(260);
        return tf;
    }

    private Node dirRow(String title, String path, Path p) {
        Button open = Components.btn("Open folder", "btn-small");
        open.setOnAction(e -> LauncherConfig.openPath(p));
        Label pathLabel = Components.label(path, "row-desc");
        pathLabel.setWrapText(true);
        return rowMultiControl(title, pathLabel, open);
    }

    /** Row with a label description + a custom control node below it */
    private HBox rowMultiControl(String title, Node desc, Node control) {
        HBox row = new HBox(16);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(14, 20, 14, 20));
        VBox text = new VBox(4,
            Components.label(title, "row-title"), desc);
        HBox.setHgrow(text, Priority.ALWAYS);
        text.setMinWidth(0);
        row.getChildren().addAll(text, control);
        return row;
    }

    private static void setCombo(ComboBox<String> c, String v, String def) {
        String val = v == null || v.isBlank() ? def : v;
        if (!c.getItems().contains(val)) c.getItems().add(val);
        c.setValue(val);
    }

    private Node updatesButton() {
        javafx.scene.control.Button b = Components.btn("Check for updates", "btn-small");
        b.setOnAction(e -> mw.checkForUpdates(true));
        return b;
    }

    private VBox section(String title, Node... rows) {
        VBox sec = new VBox();
        sec.getStyleClass().add("card");
        Label head = Components.label(title, "row-title");
        head.setPadding(new Insets(16, 20, 12, 20));
        sec.getChildren().add(head);
        for (Node r : rows) {
            sec.getChildren().add(Components.sep());
            sec.getChildren().add(r);
        }
        return sec;
    }

    private HBox row(String title, String desc, Node control) {
        HBox row = new HBox(16);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(14, 20, 14, 20));
        Label d = Components.label(desc, "row-desc");
        d.setWrapText(true);
        VBox text = new VBox(3,
            Components.label(title, "row-title"), d);
        HBox.setHgrow(text, Priority.ALWAYS);
        text.setMinWidth(0);
        row.getChildren().addAll(text, control);
        return row;
    }

    private static String shorten(String s, int max) {
        if (s == null || s.isBlank()) return "bundled runtime";
        return s.length() <= max ? s : "…" + s.substring(s.length() - max + 1);
    }

    private static int toMb(String v) {
        try {
            String t = v.trim().toUpperCase();
            if (t.endsWith("G"))
                return Integer.parseInt(t.substring(0, t.length()-1)) * 1024;
            if (t.endsWith("M"))
                return Integer.parseInt(t.substring(0, t.length()-1));
        } catch (Exception ignored) {}
        return 0;
    }

    private static long systemRamMb() {
        try {
            Object os = ManagementFactory.getOperatingSystemMXBean();
            Class<?> c = Class.forName(
                "com.sun.management.OperatingSystemMXBean");
            if (c.isInstance(os)) {
                long bytes = (Long) c.getMethod(
                    "getTotalMemorySize").invoke(os);
                return bytes / (1024 * 1024);
            }
        } catch (Throwable ignored) {}
        return -1;
    }
}