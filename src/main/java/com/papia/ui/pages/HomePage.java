package com.papia.ui.pages;

import com.papia.manager.LaunchManager;
import com.papia.manager.NewsService;
import com.papia.manager.PartnerRegistry;
import com.papia.model.Profile;
import com.papia.model.SavedAccount;
import com.papia.services.OrphixServices;
import com.papia.ui.*;
import com.papia.ui.SoundFX;
import com.papia.util.DiscordRPC;
import com.papia.util.LauncherConfig;
import javafx.animation.AnimationTimer;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class HomePage extends BasePage {

    private HeroArt heroArt;
    private Label heroKicker, heroUser, heroMeta;
    private Label statusDot, statusText;
    private Button launchBtn, profileDd;
    private HBox launchRow, diskWarn;
    private Label diskLabel;
    private VBox newsBox, partnersBox, friendsBox;
    private FlowPane profileFlow, newsFlow;
    private VBox partnersList;

    // ── launch progress panel ─────────────────────────────────────────────────
    private VBox launchPanel;
    private Label lpTitle, lpDetail, lpPercent, lpSpeed, lpSize, lpEta, lpFiles;
    private FancyBar lpBar;
    private TextArea logArea;
    private Button logToggle;
    private PauseTransition hidePanelTimer;

    private VBox rightColumn;
    private VBox homeAside;
    private Label asideStatus, asideProfile, asideMemory, asidePerformance;
    private Label asideDot;
    private SkinViewer homeSkinViewer;
    private long homeSkinRequest;

    private boolean running = false;

    // ── running status card ──────────────────────────────────────────────────
    private VBox runningCard;
    private Label runProfileLabel, runVersionLabel;

    // ── update panel ─────────────────────────────────────────────────────────
    private VBox updatePanel;
    private Label updateVersionLabel, updateStatusLabel;

    private record CardRef(String name, VBox card, Node badge) {}
    private final List<CardRef> cardRefs = new ArrayList<>();

    private static List<NewsService.NewsItem> newsCache = null;
    private static long newsCachedAt = 0;

    public HomePage(MainWindow mw) { super(mw); }

    // ── build ─────────────────────────────────────────────────────────────────

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("edge-to-edge");

        VBox main = new VBox(14);
        main.setFillWidth(true);
        main.setMinWidth(0);
        main.setMaxWidth(Double.MAX_VALUE);
        main.setPadding(new Insets(12, 18, 22, 18));
        Region hero = buildHero();
        VBox characterPanel = buildHomeCharacter();
        homeAside = buildHomeAside();
        HBox heroRow = new HBox(12, characterPanel, hero, homeAside);
        heroRow.setAlignment(Pos.TOP_LEFT);
        characterPanel.setMinWidth(170);
        characterPanel.setPrefWidth(205);
        characterPanel.setMaxWidth(225);
        hero.setMinWidth(0);
        HBox.setHgrow(hero, Priority.ALWAYS);
        main.getChildren().addAll(
            heroRow,
            buildRunningCard(),
            buildLaunchPanel(),
            buildSectionsStrip(),
            buildBottomRow()
        );

        scroll.setContent(main);
        root = scroll;

        mw.onProfileChanged(() -> { refreshHero(); updateCardSelection(); });
        mw.onAccountChanged(this::refreshHero);
        return scroll;
    }

    // ── hero ──────────────────────────────────────────────────────────────────

    private Label heroVersion;

    private Region buildHero() {
        StackPane hero = new StackPane();
        hero.getStyleClass().add("hero");
        hero.setMinHeight(250);
        hero.setPrefHeight(300);
        hero.setMaxHeight(350);
        Components.clipRounded(hero, 18);

        heroArt = new HeroArt(7);
        heroArt.loadBackground(mw.pm.getDataRoot());
        Region shade = new Region();
        shade.getStyleClass().add("hero-shade");
        Region shadeB = new Region();
        shadeB.getStyleClass().add("hero-shade-bottom");

        heroKicker = Components.label("", "kicker");
        heroKicker.setStyle("-fx-text-fill: #c4a7ff; -fx-font-size: 12px; -fx-font-weight: bold;");
        heroVersion = new Label("");
        heroVersion.getStyleClass().add("hero-version");
        heroVersion.setStyle("-fx-font-size: 25px; -fx-font-weight: 800; -fx-text-fill: white;");
        heroUser   = Components.label("", "hero-user");
        heroUser.setStyle("-fx-text-fill: white; -fx-font-size: 32px; -fx-font-weight: 900;"
            + "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.65), 10, 0, 0, 2);");
        heroMeta   = Components.label("", "hero-meta");
        heroMeta.setStyle("-fx-text-fill: rgba(245,240,255,0.78); -fx-font-size: 15px;");

        statusDot = new Label();
        statusDot.setMinSize(8, 8);
        statusDot.setMaxSize(8, 8);
        statusDot.setStyle("-fx-background-color: #22c55e; -fx-background-radius: 4;");
        statusText = Components.label("Ready to play", "row-desc");
        statusText.setStyle("-fx-text-fill: rgba(255,255,255,0.65); -fx-font-size: 12px;");
        HBox statusRow = new HBox(8, statusDot, statusText);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        launchBtn = Components.btn("Launch", "btn-cta-glow");
        launchBtn.setPrefSize(240, 56);
        launchBtn.setMinHeight(56);
        launchBtn.setGraphic(Components.icon(Icons.PLAY, 22, "ico-dark"));
        launchBtn.setGraphicTextGap(12);
        Anim.hoverScale(launchBtn, 1.04);
        launchBtn.setOnAction(e -> { SoundFX.launch(); onLaunchClicked(); });

        profileDd = Components.iconBtn(Icons.CHEVRON, "btn-cta-side");
        profileDd.setPrefHeight(54);
        profileDd.setMinHeight(54);
        profileDd.setGraphic(Components.icon(Icons.CHEVRON, 18, "ico-dark"));
        profileDd.setOnAction(e -> { SoundFX.click(); showProfileMenu(); });

        launchRow = new HBox(0, launchBtn, profileDd);
        launchRow.setAlignment(Pos.CENTER_LEFT);

        diskLabel = new Label();
        diskWarn = new HBox(6,
            Components.icon(Icons.WARNING, 13, "ico-dark"), diskLabel);
        diskWarn.getChildren().get(0).getStyleClass().clear();
        diskWarn.getStyleClass().add("warn-chip");
        diskWarn.setAlignment(Pos.CENTER_LEFT);
        diskWarn.setVisible(false);
        diskWarn.setManaged(false);

        VBox info = new VBox(9,
            heroKicker, heroUser, heroVersion, heroMeta,
            statusRow, new Region() {{ setMinHeight(4); }},
            launchRow, diskWarn);
        info.setAlignment(Pos.BOTTOM_LEFT);
        info.setPadding(new Insets(22, 24, 24, 24));
        info.setMaxWidth(690);
        StackPane.setAlignment(info, Pos.BOTTOM_LEFT);

        hero.getChildren().addAll(heroArt, shade, shadeB, info);
        return hero;
    }


    private VBox buildHomeAside() {
        VBox aside = new VBox(12);
        aside.setMinWidth(210);
        aside.setPrefWidth(245);
        aside.setMaxWidth(270);
        VBox statusCard = new VBox(10);
        statusCard.getStyleClass().add("card");
        statusCard.setPadding(new Insets(15));
        Label statusTitle = Components.label("Launcher Status", "row-title");
        HBox state = new HBox(8);
        asideDot = new Label();
        asideDot.setMinSize(10, 10);
        asideDot.setStyle("-fx-background-color: #22c55e; -fx-background-radius: 5;");
        asideStatus = Components.label("Ready to play", "row-title");
        state.setAlignment(Pos.CENTER_LEFT);
        state.getChildren().addAll(asideDot, asideStatus);
        statusCard.getChildren().addAll(statusTitle, state, Components.sep());

        asideProfile = Components.label("No profile selected", "row-desc");
        asideMemory = Components.label("System memory", "row-desc");
        asidePerformance = Components.label("Balanced performance", "row-desc");
        statusCard.getChildren().addAll(
            infoRow(Icons.FOLDER, "Profile", asideProfile),
            infoRow(Icons.MEMORY, "Memory", asideMemory),
            infoRow(Icons.SPEED, "Mode", asidePerformance));

        VBox accountCard = new VBox(11);
        accountCard.getStyleClass().add("card");
        accountCard.setPadding(new Insets(15));
        HBox accountHeading = new HBox(Components.label("Your Account", "row-title"),
            Components.hSpacer(), Components.icon(Icons.SHIELD, 15, "ico-accent"));
        accountHeading.setAlignment(Pos.CENTER_LEFT);
        accountCard.getChildren().add(accountHeading);
        aside.getChildren().addAll(statusCard, accountCard);
        accountCardRef = accountCard;
        refreshHomeAside();
        return aside;
    }

    private VBox accountCardRef;

    private VBox buildHomeCharacter() {
        VBox card = new VBox(9);
        card.setPadding(new Insets(12));
        card.setMinHeight(250);
        card.setPrefHeight(300);
        card.setMaxHeight(350);
        card.setStyle("-fx-background-color: linear-gradient(to bottom, #15102c, #0c0b1e);"
            + "-fx-background-radius: 16; -fx-border-color: rgba(139,92,246,.50);"
            + "-fx-border-radius: 16;");
        Label title = Components.label("Your Character", "row-title");
        title.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: bold;");
        homeSkinViewer = new SkinViewer();
        homeSkinViewer.setMinSize(130, 175);
        homeSkinViewer.setPrefSize(180, 215);
        VBox.setVgrow(homeSkinViewer, Priority.ALWAYS);
        Label note = Components.label("Drag to rotate · Scroll to zoom", "row-desc");
        note.setStyle("-fx-text-fill: #aaa3c0; -fx-font-size: 10px;");
        Button wardrobe = Components.btn("Open Wardrobe", "btn-primary", "btn-small");
        wardrobe.setMaxWidth(Double.MAX_VALUE);
        wardrobe.setOnAction(e -> mw.switchPage("wardrobe"));
        card.getChildren().addAll(title, homeSkinViewer, note, wardrobe);
        refreshHomeCharacter();
        return card;
    }

    private void refreshHomeCharacter() {
        if (homeSkinViewer == null) return;
        SavedAccount account = mw.accounts.active();
        long request = ++homeSkinRequest;
        if (account == null) {
            homeSkinViewer.clear();
            return;
        }
        String accountId = account.id;
        Thread.ofVirtual().start(() -> {
            SkinTools.Skin skin = SkinTools.resolve(mw, account);
            Platform.runLater(() -> {
                SavedAccount current = mw.accounts.active();
                if (request != homeSkinRequest || current == null || !current.id.equals(accountId)) return;
                if (skin != null) homeSkinViewer.setSkin(skin);
                else homeSkinViewer.clear();
            });
            // The home preview showed the skin but never the cape, so a claimed cape was
            // invisible here even while the Looks page showed it. Both now read the same
            // entitlement from the backend.
            refreshHomeCape(request, accountId);
        });
    }

    /**
     * Puts the account's equipped cape on the home preview.
     *
     * <p>Only a cape that is actually equipped is shown: owning one and wearing it are
     * different things, and the preview should match what the player looks like in game. A
     * failure is silent, because the preview works without it and the Looks page is where
     * anything that matters about the account is reported.
     */
    private void refreshHomeCape(long request, String accountId) {
        try {
            if (!mw.services.linked()) {
                Platform.runLater(() -> { if (request == homeSkinRequest) homeSkinViewer.setCape(null); });
                return;
            }
            OrphixServices.Me me = mw.services.me();
            String equipped = me.equipped();
            OrphixServices.Cape worn = equipped == null ? null
                : me.capes().stream()
                    .filter(c -> equipped.equals(c.id()) && c.owned())
                    .findFirst().orElse(null);

            javafx.scene.image.Image img = null;
            if (worn != null && worn.textureUrl() != null && !worn.textureUrl().isBlank()) {
                javafx.scene.image.Image loaded =
                    new javafx.scene.image.Image(worn.textureUrl(), false);
                if (!loaded.isError()) img = loaded;
            }
            final javafx.scene.image.Image cape = img;
            final SkinViewer.CosmeticTransform placement = worn == null
                ? null : SkinTools.loadCosmeticTransform(mw, worn.id());
            Platform.runLater(() -> {
                SavedAccount current = mw.accounts.active();
                if (request != homeSkinRequest || current == null || !current.id.equals(accountId)) return;
                homeSkinViewer.setCape(cape, placement);
            });
        } catch (Exception ignored) {
            // leave whatever the preview is already showing
        }
    }

    private HBox infoRow(String iconPath, String title, Label value) {
        HBox row = new HBox(8, Components.icon(iconPath, 15, "ico-accent"),
            Components.label(title, "row-desc"), Components.hSpacer(), value);
        row.setAlignment(Pos.CENTER_LEFT);
        value.setMaxWidth(100);
        value.setTextOverrun(OverrunStyle.ELLIPSIS);
        value.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 11px; -fx-font-weight: bold;");
        return row;
    }

    private void refreshHomeAside() {
        if (asideStatus == null) return;
        SavedAccount account = mw.accounts.active();
        Profile profile = mw.selectedProfile;
        asideStatus.setText(running ? "Minecraft is running"
            : mw.isLaunching ? "Starting Minecraft..."
            : account == null ? "Add an account to play"
            : profile == null ? "Choose a profile to play" : "Ready to play");
        String statusColor = running || mw.isLaunching ? "#a78bfa"
            : account == null || profile == null ? "#d29922" : "#22c55e";
        asideDot.setStyle("-fx-background-color: " + statusColor + "; -fx-background-radius: 5;");
        asideProfile.setText(profile == null ? "None" : profile.getName());
        long totalMb = com.papia.model.Settings.totalMemoryMb();
        asideMemory.setText(totalMb > 0 ? String.format("%.0f GB", totalMb / 1024.0) : "Unavailable");
        asidePerformance.setText(switch (mw.settings.getPerformanceProfile()) {
            case "low" -> "Low-End";
            case "high" -> "High Performance";
            default -> "Balanced";
        });

        if (accountCardRef != null) {
            Node avatar = account == null ? Components.avatarPlaceholder(42) : Components.avatar(account, 42);
            HBox identity = new HBox(10,
                avatar,
                new VBox(4,
                    Components.label(account == null ? "No account" : account.username, "row-title"),
                    Components.label(account == null ? "Sign in to play"
                        : account.isMicrosoft() ? "Microsoft Account"
                        : account.isElyBy() ? "Ely.by Account" : "Offline Account", "row-desc")));
            identity.setAlignment(Pos.CENTER_LEFT);
            Button manage = Components.btn(account == null ? "Add Account" : "Manage Account", "btn-primary", "btn-small");
            manage.setMaxWidth(Double.MAX_VALUE);
            manage.setOnAction(e -> {
                if (mw.accounts.active() == null) mw.requestAddAccount();
                else mw.switchPage("account");
            });
            accountCardRef.getChildren().setAll(
                new HBox(Components.label("Your Account", "row-title"), Components.hSpacer(),
                    Components.icon(Icons.SHIELD, 15, "ico-accent")), identity, manage);
        }
    }

    // ── launch progress panel ─────────────────────────────────────────────────

    private Region buildLaunchPanel() {
        launchPanel = new VBox(14);
        launchPanel.getStyleClass().add("card");
        launchPanel.setPadding(new Insets(16, 18, 16, 18));
        launchPanel.setVisible(false);
        launchPanel.setManaged(false);

        // title + current file + big percent
        lpTitle = Components.label("Preparing…", "row-title");
        lpDetail = Components.label("", "row-desc");
        lpDetail.setMaxWidth(Double.MAX_VALUE);
        lpDetail.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);
        VBox titles = new VBox(2, lpTitle, lpDetail);
        titles.setMinWidth(0);
        HBox.setHgrow(titles, Priority.ALWAYS);

        lpPercent = new Label("0%");
        lpPercent.setStyle("-fx-text-fill: #a78bfa; -fx-font-size: 24px; -fx-font-weight: bold;");

        HBox head = new HBox(12, titles, lpPercent);
        head.setAlignment(Pos.CENTER_LEFT);

        // animated bar
        lpBar = new FancyBar();

        // stats row
        lpSpeed = statValue();
        lpSize  = statValue();
        lpEta   = statValue();
        lpFiles = statValue();
        HBox stats = new HBox(28,
            statBlock("SPEED", lpSpeed),
            statBlock("DOWNLOADED", lpSize),
            statBlock("TIME LEFT", lpEta),
            statBlock("FILES", lpFiles));
        stats.setAlignment(Pos.CENTER_LEFT);

        // optional log
        logArea = new TextArea();
        logArea.setEditable(false);
        logArea.setPrefHeight(90);
        logArea.setMaxWidth(Double.MAX_VALUE);
        logArea.setStyle("-fx-font-family: Consolas, monospace; -fx-font-size: 10px;");
        logArea.setVisible(false);
        logArea.setManaged(false);

        logToggle = Components.btn("Show log", "btn-link");
        logToggle.setOnAction(e -> {
            boolean show = !logArea.isVisible();
            logArea.setVisible(show);
            logArea.setManaged(show);
            logToggle.setText(show ? "Hide log" : "Show log");
        });
        HBox logRow = new HBox(Components.hSpacer(), logToggle);

        launchPanel.getChildren().addAll(head, lpBar, stats, logRow, logArea);
        resetPanelValues();
        return launchPanel;
    }

    private static Label statValue() {
        Label l = new Label("—");
        l.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 13px; -fx-font-weight: bold;");
        return l;
    }

    private static VBox statBlock(String caption, Label value) {
        Label c = new Label(caption);
        c.setStyle("-fx-text-fill: #7c7c9a; -fx-font-size: 10px; -fx-font-weight: bold;");
        VBox b = new VBox(2, c, value);
        b.setMinWidth(0);
        return b;
    }

    private void resetPanelValues() {
        lpTitle.setText("Preparing…");
        lpTitle.setStyle("");
        lpDetail.setText("");
        lpPercent.setText("0%");
        lpSpeed.setText("—");
        lpSize.setText("—");
        lpEta.setText("—");
        lpFiles.setText("—");
        lpBar.reset();
    }

    private void showLaunchPanel() {
        if (hidePanelTimer != null) hidePanelTimer.stop();
        resetPanelValues();
        logArea.clear();
        launchPanel.setOpacity(0);
        launchPanel.setManaged(true);
        launchPanel.setVisible(true);
        lpBar.start();
        Anim.fadeTo(launchPanel, 1, 220);
    }

    private void hideLaunchPanel(double afterSeconds) {
        if (hidePanelTimer != null) hidePanelTimer.stop();
        hidePanelTimer = new PauseTransition(Duration.seconds(afterSeconds));
        hidePanelTimer.setOnFinished(e -> {
            Anim.fadeTo(launchPanel, 0, 250);
            PauseTransition end = new PauseTransition(Duration.millis(270));
            end.setOnFinished(ev -> {
                launchPanel.setVisible(false);
                launchPanel.setManaged(false);
                lpBar.stop();
            });
            end.play();
        });
        hidePanelTimer.play();
    }

    /** Live download statistics from LaunchManager (called on the FX thread). */
    private void onStats(LaunchManager.DownloadStats s) {
        lpTitle.setText(switch (s.phase()) {
            case "Game files" -> "Downloading game files";
            case "Libraries"  -> "Downloading libraries";
            case "Assets"     -> "Downloading assets";
            case "Fabric"     -> "Installing Fabric";
            default           -> "Preparing files…";
        });
        lpDetail.setText(s.detail() == null ? "" : s.detail());

        if (s.totalBytes() > 0) {
            double frac = Math.min(1.0, (double) s.doneBytes() / s.totalBytes());
            lpBar.setProgress(frac);
            lpPercent.setText(Math.round(frac * 100) + "%");
            lpSpeed.setText(fmtSpeed(s.bytesPerSec()));
            lpSize.setText(fmtMb(s.doneBytes()) + " / " + fmtMb(s.totalBytes()));
            long left = s.totalBytes() - s.doneBytes();
            lpEta.setText(s.bytesPerSec() > 2048 && left > 0
                ? fmtEta(left / s.bytesPerSec()) : (left <= 0 ? "0:00" : "—"));
            lpFiles.setText(s.filesDone() + " / " + s.filesTotal());
        } else {
            lpBar.setIndeterminate();
            lpPercent.setText("…");
            lpSpeed.setText("—");
            lpSize.setText("—");
            lpEta.setText("—");
            lpFiles.setText("—");
        }
    }

    private static String fmtSpeed(double bytesPerSec) {
        if (bytesPerSec < 1024) return "0 KB/s";
        if (bytesPerSec < 1024 * 1024)
            return String.format("%.0f KB/s", bytesPerSec / 1024.0);
        return String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0));
    }

    private static String fmtMb(long bytes) {
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static String fmtEta(double seconds) {
        long s = Math.max(0, Math.round(seconds));
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec)
                     : String.format("%d:%02d", m, sec);
    }

    /**
     * Animated progress bar: smooth easing towards the target value, a moving
     * shine on the filled part, and a sliding block while the size is unknown.
     */
    private final class FancyBar extends StackPane {
        private static final double H = 10;
        private final StackPane fill = new StackPane();
        private final Region shine = new Region();
        private double target = 0, shown = 0;
        private boolean indeterminate = true;
        private final long t0 = System.nanoTime();
        private final AnimationTimer timer = new AnimationTimer() {
            @Override public void handle(long now) { tick(now); }
        };

        FancyBar() {
            setMinHeight(H);
            setPrefHeight(H);
            setMaxHeight(H);
            setAlignment(Pos.CENTER_LEFT);
            setStyle("-fx-background-color: rgba(255,255,255,.08); -fx-background-radius: 6;");

            Rectangle trackClip = new Rectangle();
            trackClip.setArcWidth(H);
            trackClip.setArcHeight(H);
            trackClip.widthProperty().bind(widthProperty());
            trackClip.heightProperty().bind(heightProperty());
            setClip(trackClip);

            fill.setStyle("-fx-background-color: linear-gradient(to right, #7c3aed, #6d28d9);"
                        + "-fx-background-radius: 6;");
            fill.setAlignment(Pos.CENTER_LEFT);
            fill.setMinHeight(H);
            fill.setPrefHeight(H);
            fill.setMaxHeight(H);
            Rectangle fillClip = new Rectangle();
            fillClip.setArcWidth(H);
            fillClip.setArcHeight(H);
            fillClip.widthProperty().bind(fill.widthProperty());
            fillClip.heightProperty().bind(fill.heightProperty());
            fill.setClip(fillClip);

            shine.setMinWidth(70);
            shine.setPrefWidth(70);
            shine.setMaxWidth(70);
            shine.setStyle("-fx-background-color: linear-gradient(to right, "
                         + "rgba(255,255,255,0), rgba(255,255,255,.45), rgba(255,255,255,0));");
            shine.setMouseTransparent(true);
            fill.getChildren().add(shine);
            StackPane.setAlignment(shine, Pos.CENTER_LEFT);

            getChildren().add(fill);
            setFillWidth(0);
        }

        void start() { timer.start(); }
        void stop()  { timer.stop(); }

        void reset() {
            target = 0;
            shown = 0;
            indeterminate = true;
        }

        void setIndeterminate() { indeterminate = true; }

        void setProgress(double frac) {
            indeterminate = false;
            target = Math.max(0, Math.min(1, frac));
        }

        private void setFillWidth(double w) {
            fill.setMinWidth(w);
            fill.setPrefWidth(w);
            fill.setMaxWidth(w);
            fill.setVisible(w > 0.5);
        }

        private void tick(long now) {
            double w = getWidth();
            if (w <= 0) return;
            boolean animate = mw.settings.isAnimations();
            double t = (now - t0) / 1e9;

            if (indeterminate) {
                double fw = w * 0.30;
                setFillWidth(fw);
                double travel = w - fw;
                double ph = animate ? (Math.sin(t * 2.2 - Math.PI / 2) + 1) / 2 : 0;
                fill.setTranslateX(travel * ph);
                shine.setVisible(false);
                return;
            }

            if (animate) {
                shown += (target - shown) * 0.12;
                if (Math.abs(target - shown) < 0.0005) shown = target;
            } else {
                shown = target;
            }
            double fw = shown > 0 ? Math.max(shown * w, 8) : 0;
            setFillWidth(fw);
            fill.setTranslateX(0);

            boolean showShine = animate && fw > 24;
            shine.setVisible(showShine);
            if (showShine) {
                double cycle = (t % 1.6) / 1.6;
                shine.setTranslateX(-70 + cycle * (fw + 70));
            }
        }
    }

    // ── quick stats strip ───────────────────────────────────────────────────

    private HBox quickStatsRow;

    private Region buildQuickStats() {
        quickStatsRow = new HBox(10);
        quickStatsRow.setAlignment(Pos.CENTER_LEFT);
        return quickStatsRow;
    }

    private void refreshQuickStats() {
        if (quickStatsRow == null) return;
        quickStatsRow.getChildren().clear();

        int profileCount = mw.pm.listProfiles().size();
        int accountCount = mw.accounts.all().size();

        long ramMb = com.papia.model.Settings.totalMemoryMb();
        String ramText = ramMb > 0 ? String.format("%.0f GB", ramMb / 1024.0) : "—";

        String perfProfile = mw.settings.getPerformanceProfile();
        String perfLabel = switch (perfProfile) {
            case "low" -> "Low-End";
            case "high" -> "High Performance";
            default -> "Balanced";
        };

        quickStatsRow.getChildren().addAll(
            quickStatTile(String.valueOf(profileCount), "PROFILES", Icons.FOLDER),
            quickStatTile(String.valueOf(accountCount), "ACCOUNTS", Icons.PERSON),
            quickStatTile(ramText, "SYSTEM RAM", Icons.MEMORY),
            quickStatTile(perfLabel, "PERF MODE", Icons.SPEED)
        );

        VBox svcTile = quickStatTile(mw.services.linked() ? "Connected" : "Not linked", "ORPHIX", Icons.SHIELD);
        quickStatsRow.getChildren().add(svcTile);
    }

    private VBox quickStatTile(String value, String label, String iconPath) {
        Label v = new Label(value);
        v.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 18px; -fx-font-weight: 900;");
        HBox valueRow = new HBox(8, Components.icon(iconPath, 16, "ico-accent"), v);
        valueRow.setAlignment(Pos.CENTER_LEFT);
        Label l = new Label(label);
        l.setStyle("-fx-text-fill: #7c7c9a; -fx-font-size: 10px; -fx-font-weight: bold;");
        VBox tile = new VBox(4, valueRow, l);
        tile.getStyleClass().add("stat-tile");
        tile.setMinWidth(100);
        HBox.setHgrow(tile, Priority.ALWAYS);
        return tile;
    }

    // ── running status card ─────────────────────────────────────────────────

    private Region buildRunningCard() {
        runningCard = new VBox(10);
        runningCard.getStyleClass().add("card");
        runningCard.setPadding(new Insets(16, 18, 16, 18));
        runningCard.setVisible(false);
        runningCard.setManaged(false);

        Label statusBadge = new Label("RUNNING");
        statusBadge.setStyle("-fx-background-color: #7c3aed; -fx-text-fill: white; -fx-font-size: 13px;"
            + "-fx-font-weight: bold; -fx-background-radius: 6; -fx-padding: 4 12;");

        runProfileLabel = Components.label("", "row-title");
        runVersionLabel = Components.label("", "row-desc");

        Button bringToFront = Components.btn("Bring to Front", "btn-small");
        bringToFront.setGraphic(Components.icon(Icons.WINDOW, 14, "ico"));
        bringToFront.setOnAction(e -> bringGameToFront());

        Button stopGame = Components.btn("Stop Game", "btn-danger", "btn-small");
        stopGame.setGraphic(Components.icon(Icons.CLOSE, 14, "ico-danger"));
        stopGame.setOnAction(e -> stopRunningGame());

        HBox top = new HBox(12, statusBadge, Components.hSpacer(), bringToFront, stopGame);
        top.setAlignment(Pos.CENTER_LEFT);

        Label note = Components.label("Minecraft is running independently of the launcher.", "row-desc");
        note.setWrapText(true);

        runningCard.getChildren().addAll(top, runProfileLabel, runVersionLabel, note);
        return runningCard;
    }

    private void showRunningCard() {
        Profile p = mw.selectedProfile;
        if (p != null) {
            runProfileLabel.setText(p.getName());
            runVersionLabel.setText("Minecraft " + p.getVersion() + "  •  " + p.typeLabel());
        }
        runningCard.setVisible(true);
        runningCard.setManaged(true);
        Anim.fadeTo(runningCard, 1, 220);
    }

    private void hideRunningCard() {
        runningCard.setVisible(false);
        runningCard.setManaged(false);
    }

    private void bringGameToFront() {
        if (mw.gameProcess == null || !mw.gameProcess.isAlive()) return;
        try {
            com.papia.util.Os.bringProcessToFront(mw.gameProcess.pid());
        } catch (Exception ignored) {}
    }

    private void stopRunningGame() {
        if (mw.gameProcess == null || !mw.gameProcess.isAlive()) return;
        mw.gameProcess.destroyForcibly();
        mw.overlay.toast("Minecraft stopped.", false);
    }

    // ── update panel ─────────────────────────────────────────────────────────

    private Region buildUpdatePanel() {
        updatePanel = new VBox(8);
        updatePanel.getStyleClass().add("card");
        updatePanel.setPadding(new Insets(14, 18, 14, 18));

        updateVersionLabel = Components.label(
            "ORPHIX Launcher v" + LauncherConfig.VERSION, "row-title");
        updateStatusLabel = Components.label("Up to date", "row-desc");

        Button checkBtn = Components.btn("Check for Updates", "btn-link");
        checkBtn.setGraphic(Components.icon(Icons.REFRESH, 13, "ico-muted"));
        checkBtn.setOnAction(e -> {
            updateStatusLabel.setText("Checking...");
            mw.checkForUpdates(true);
        });

        HBox row = new HBox(12, Components.icon(Icons.VERIFIED, 18, "ico-accent"),
            new VBox(2, updateVersionLabel, updateStatusLabel),
            Components.hSpacer(), checkBtn);
        row.setAlignment(Pos.CENTER_LEFT);

        updatePanel.getChildren().add(row);
        return updatePanel;
    }

    private void refreshUpdateStatus() {
        if (updateVersionLabel == null) return;
        updateVersionLabel.setText("ORPHIX Launcher v" + LauncherConfig.VERSION);
        updateStatusLabel.setText("Up to date");
    }

    // ── launcher sections strip ──────────────────────────────────────────────

    private Region buildSectionsStrip() {
        FlowPane strip = new FlowPane(10, 10);
        strip.setAlignment(Pos.TOP_LEFT);
        strip.setPrefWrapLength(900);

        strip.getChildren().addAll(
            sectionChip("Mods", "Enhance your game", Icons.EXTENSION, "mods", "#176bd1", "#102b64"),
            sectionChip("Settings", "Configure the launcher", Icons.GEAR, "settings", "#7c3aed", "#35106e"),
            sectionChip("Profiles", "Manage game instances", Icons.FOLDER, "profiles", "#208de1", "#0c2e70"),
            sectionChip("Wardrobe", "Customize your skin", Icons.WARDROBE, "wardrobe", "#7c3aed", "#35106e"),
            sectionChip("Shaders", "Graphics packs", Icons.SHADER, "shaders", "#d89216", "#4c2812"),
            sectionChip("Cosmetics", "Show your style", Icons.EMOJI, "looks", "#c02bba", "#4e155c"),
            sectionChip("Servers", "Join multiplayer", Icons.SERVER, "servers", "#08b981", "#0b3a43"),
            sectionChip("Local Server", "Host a world", Icons.DNS, "localserver", "#208de1", "#0c2e70"));

        Button viewAll = Components.btn("View All  →", "btn-link");
        viewAll.setOnAction(e -> mw.switchPage("explore"));
        VBox box = new VBox(10);
        box.getChildren().addAll(
            new HBox(Components.label("⚡  Quick Access", "section-head"), Components.hSpacer(), viewAll), strip);
        return box;
    }

    private Node sectionChip(String label, String description, String iconPath, String pageId,
                             String accent, String shade) {
        Button tile = Components.btn("");
        tile.getStyleClass().add("card-hover");
        tile.setAlignment(Pos.CENTER);
        tile.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tile.setPadding(new Insets(12, 8, 12, 8));
        tile.setPrefSize(148, 122);
        tile.setMinSize(126, 118);
        tile.setMaxWidth(Double.MAX_VALUE);
        tile.setStyle("-fx-background-color: linear-gradient(to bottom right, " + shade + ", #11112d);"
            + "-fx-background-radius: 14; -fx-border-color: " + accent
            + "99; -fx-border-radius: 14; -fx-border-width: 1;");
        Label title = Components.label(label, "row-title");
        title.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: bold;");
        Label sub = Components.label(description, "row-desc");
        sub.setWrapText(true);
        sub.setStyle("-fx-text-fill: rgba(244,241,255,0.82); -fx-font-size: 11px;"
            + "-fx-text-alignment: center;");
        sub.setMaxWidth(130);
        VBox content = new VBox(8, Components.icon(iconPath, 30, "ico-accent"), title, sub);
        content.setAlignment(Pos.CENTER);
        tile.setGraphic(content);
        tile.setOnAction(e -> { SoundFX.click(); mw.switchPage(pageId); });
        Anim.hoverLift(tile);
        return tile;
    }

    // ── skin menu ─────────────────────────────────────────────────────────────

    private void showSkinMenu() {
        SavedAccount a = mw.accounts.active();
        if (a == null) { mw.requestAddAccount(); return; }

        List<Overlay.Item> items = new ArrayList<>();
        items.add(Overlay.Item.of(Icons.PERSON, "Change Skin", () -> mw.switchPage("looks")));
        if (SkinTools.hasSaved(mw, a)) {
            items.add(Overlay.Item.of(Icons.FOLDER, "Reset Skin", () -> {
                try {
                    SkinTools.reset(mw, a);
                    refreshHero();
                } catch (Exception ex) {
                    mw.overlay.toast("Could not reset skin: " + ex.getMessage(), true);
                }
            }));
        }
        mw.overlay.menu(launchBtn, true, items.toArray(new Overlay.Item[0]));
    }

    private void showProfileMenu() {
        List<Profile> list = mw.pm.listProfiles();
        List<Overlay.Item> items = new ArrayList<>();
        int n = 0;
        for (Profile p : list) {
            if (n++ >= 8) break;
            boolean sel = mw.selectedProfile != null
                && mw.selectedProfile.getName().equals(p.getName());
            items.add(Overlay.Item.of(sel ? Icons.CHECK : Icons.FOLDER,
                p.getName() + "  ·  " + p.getVersion()
                    + "  ·  " + p.typeLabel(),
                () -> mw.selectProfile(p)));
        }
        if (!items.isEmpty()) items.add(Overlay.Item.sep());
        items.add(Overlay.Item.of(Icons.FOLDER, "Manage profiles",
            () -> mw.switchPage("profiles")));
        items.add(Overlay.Item.of(Icons.PLUS, "New profile",
            mw::requestNewProfile));
        mw.overlay.menu(profileDd, true, items.toArray(new Overlay.Item[0]));
    }

    private void refreshHero() {
        if (heroUser == null) return;
        SavedAccount a = mw.accounts.active();
        Profile p = mw.selectedProfile;

        heroKicker.setText(a == null ? "ORPHIX CLIENT" : "WELCOME BACK");
        if (p != null) {
            heroVersion.setText("Minecraft " + p.getVersion() + "  ·  " + p.typeLabel());
        } else {
            heroVersion.setText("Choose your next world");
        }
        heroUser.setText(a == null ? "Ready to play?" : a.username + " \uD83D\uDC4B");

        heroMeta.setText(p == null ? "No profile selected"
            : "ORPHIX Client  ·  " + (p.isMods() ? "Modded" : p.typeLabel())
              + "  ·  " + p.getName());

        heroMeta.setText(a == null ? "Sign in to continue your adventure"
            : "Ready to explore new worlds?");
        if (running) {
            statusDot.setStyle("-fx-background-color: #a78bfa; -fx-background-radius: 4;");
            statusText.setText("Minecraft is running");
        } else if (a == null) {
            statusDot.setStyle("-fx-background-color: #8b8b9a; -fx-background-radius: 4;");
            statusText.setText("No account linked");
        } else if (p == null) {
            statusDot.setStyle("-fx-background-color: #d29922; -fx-background-radius: 4;");
            statusText.setText("Select a profile to play");
        } else {
            statusDot.setStyle("-fx-background-color: #22c55e; -fx-background-radius: 4;");
            statusText.setText("Ready to play");
        }

        updateLaunchButton();
        refreshHomeAside();
        refreshHomeCharacter();
    }

    private void updateLaunchButton() {
        SavedAccount a = mw.accounts.active();
        Profile p = mw.selectedProfile;
        if (mw.isLaunching) {
            launchBtn.setText(running ? "RUNNING" : "LAUNCHING…");
            launchBtn.setDisable(true);
            profileDd.setDisable(true);
            if (running && runningCard != null) {
                launchRow.setVisible(false);
                launchRow.setManaged(false);
                showRunningCard();
            }
        } else {
            profileDd.setDisable(false);
            launchBtn.setDisable(false);
            launchBtn.setText(a == null ? "ADD AN ACCOUNT"
                : p == null ? "CREATE A PROFILE" : "PLAY NOW");
            launchRow.setVisible(true);
            launchRow.setManaged(true);
            if (runningCard != null) hideRunningCard();
        }
    }

    private void onLaunchClicked() {
        if (mw.isLaunching) return;
        if (mw.accounts.active() == null) { mw.requestAddAccount(); return; }
        if (mw.selectedProfile == null)   { mw.requestNewProfile();  return; }
        launchGame();
    }

    private void checkDisk() {
        Thread.ofVirtual().start(() -> {
            try {
                long free = Files.getFileStore(
                    mw.pm.getDataRoot()).getUsableSpace();
                boolean low = free < LauncherConfig.LOW_DISK_BYTES;
                Platform.runLater(() -> {
                    diskWarn.setVisible(low);
                    diskWarn.setManaged(low);
                    diskLabel.setText(String.format(
                        "Low disk — %.1f GB free", free / 1_073_741_824.0));
                });
            } catch (Exception ignored) {}
        });
    }

    // ── profile cards ─────────────────────────────────────────────────────────

    private Region buildProfilesSection() {
        VBox box = new VBox(10);
        Button all = Components.btn("View all", "btn-link");
        all.setOnAction(e -> mw.switchPage("profiles"));
        box.getChildren().add(
            new HBox(Components.label("Your Profiles", "section-head"),
                Components.hSpacer(), all));
        profileFlow = new FlowPane(12, 12);
        box.getChildren().add(profileFlow);
        return box;
    }

    private void refreshProfileCards() {
        if (profileFlow == null) return;
        profileFlow.getChildren().clear();
        cardRefs.clear();
        List<Profile> profiles = mw.pm.listProfiles();
        int n = 0;
        for (Profile p : profiles) {
            if (n++ >= 6) break;
            profileFlow.getChildren().add(profileCard(p));
        }
        profileFlow.getChildren().add(addProfileCard());
    }

    private Node profileCard(Profile p) {
        boolean sel = mw.selectedProfile != null
            && mw.selectedProfile.getName().equals(p.getName());

        VBox card = new VBox(10);
        card.getStyleClass().addAll("card", "card-hover");
        if (sel) card.getStyleClass().add("card-selected");
        card.setPrefWidth(190);
        card.setPadding(new Insets(14));
        card.setStyle("-fx-cursor: hand;");

        Label icon = new Label(p.getName().isEmpty() ? "?" : p.getName().substring(0, 1).toUpperCase());
        String tint = p.getIcon() != null && p.getIcon().matches("#[0-9a-fA-F]{6}") ? p.getIcon() : "#7c3aed";
        icon.setMinSize(38, 38);
        icon.setAlignment(Pos.CENTER);
        icon.setStyle("-fx-background-color: " + tint + "; -fx-background-radius: 10; -fx-text-fill: white;"
            + "-fx-font-size: 17px; -fx-font-weight: bold;");
        StackPane badge = new StackPane(
            Components.icon(Icons.CHECK, 13, "ico-dark"));
        badge.getStyleClass().addAll("sel-dot", "on");
        badge.setVisible(sel);
        HBox top = new HBox(icon, Components.hSpacer(), badge);
        top.setAlignment(Pos.TOP_LEFT);

        Label name = Components.label(p.getName(), "row-title");
        name.setMaxWidth(160);
        HBox meta = new HBox(6,
            Components.label("MC " + p.getVersion(), "row-desc"),
            Components.label(p.typeLabel(),
                "badge", p.isMods() ? "badge-purple" : "badge-accent"));
        meta.setAlignment(Pos.CENTER_LEFT);

        Button play = Components.btn("Play", "btn-primary", "btn-small");
        play.setGraphic(Components.icon(Icons.PLAY, 13, "ico-dark"));
        play.setMaxWidth(Double.MAX_VALUE);
        play.setOnAction(e -> { mw.selectProfile(p); onLaunchClicked(); });

        card.getChildren().addAll(top, name, meta, play);
        card.setOnMouseClicked(e -> mw.selectProfile(p));
        Anim.hoverLift(card);
        cardRefs.add(new CardRef(p.getName(), card, badge));
        return card;
    }

    private Node addProfileCard() {
        VBox card = new VBox(8);
        card.getStyleClass().add("card-add");
        card.setAlignment(Pos.CENTER);
        card.setPrefSize(190, 155);
        card.getChildren().addAll(
            Components.icon(Icons.PLUS, 24, "ico-muted"),
            Components.label("Add a Profile", "row-title"));
        card.setOnMouseClicked(e -> mw.requestNewProfile());
        Anim.hoverLift(card);
        return card;
    }

    private void updateCardSelection() {
        String sel = mw.selectedProfile == null
            ? "" : mw.selectedProfile.getName();
        for (CardRef r : cardRefs) {
            boolean on  = r.name().equals(sel);
            boolean was = r.card().getStyleClass().contains("card-selected");
            r.card().getStyleClass().remove("card-selected");
            if (on) r.card().getStyleClass().add("card-selected");
            r.badge().setVisible(on);
            if (on && !was) Anim.pulse(r.card());
        }
    }

    // ── news + friends ────────────────────────────────────────────────────────

    private Region buildBottomRow() {
        newsBox = new VBox(12);
        HBox.setHgrow(newsBox, Priority.ALWAYS);
        newsBox.setMinWidth(0);
        Button allNews = Components.btn("View all", "btn-link");
        allNews.setOnAction(e -> LauncherConfig.openUrl(LauncherConfig.NEWS_PAGE_URL));
        newsFlow = new FlowPane();
        newsRow = new HBox(14);
        Label head = Components.label("Latest Announcements", "section-head");
        newsBox.getChildren().addAll(new HBox(head, Components.hSpacer(), allNews), newsRow);

        friendsBox = new VBox(12);
        friendsBox.setPrefWidth(250);
        friendsBox.setMinWidth(220);
        friendsBox.setMaxWidth(260);
        Button allFriends = Components.btn("Open", "btn-link");
        allFriends.setOnAction(e -> mw.switchPage("chat"));
        friendsList = new VBox(8);
        friendsBox.getChildren().addAll(
            new HBox(Components.label("Friends", "section-head"), Components.hSpacer(), allFriends),
            friendsList);

        HBox row = new HBox(18, newsBox, friendsBox);
        row.setAlignment(Pos.TOP_LEFT);
        row.widthProperty().addListener((obs, o, w) -> {
            boolean show = w.doubleValue() >= 760;
            friendsBox.setVisible(show);
            friendsBox.setManaged(show);
        });
        return row;
    }

    private HBox newsRow;
    private VBox friendsList;

    private void loadFriendsPreview() {
        if (friendsList == null) return;
        var s = mw.services;
        if (!s.friendsReady()) {
            Button connect = Components.btn("Open Friends", "btn-primary", "btn-small");
            connect.setOnAction(e -> mw.switchPage("chat"));
            VBox card = new VBox(8, Components.label("Play with friends", "row-title"),
                wrapMuted(s.configured() ? "Sign in with Ely.by to add friends by Ely.by username and see who is online. No Discord needed."
                                         : "Friends appear here once ORPHIX online services are set up."), connect);
            card.getStyleClass().add("card");
            card.setPadding(new Insets(14));
            friendsList.getChildren().setAll(card);
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                var f = s.friends();
                Platform.runLater(() -> {
                    friendsList.getChildren().clear();
                    var online = f.friends().stream().filter(x -> x.online()).limit(5).toList();
                    if (online.isEmpty()) {
                        VBox card = new VBox(6, Components.label(f.friends().size() + " friends", "row-title"),
                            wrapMuted("Nobody is online right now."));
                        card.getStyleClass().add("card");
                        card.setPadding(new Insets(14));
                        friendsList.getChildren().add(card);
                    }
                    for (var fr : online) {
                        Label dot = new Label();
                        dot.setMinSize(8, 8);
                        dot.setStyle("-fx-background-color: #22c55e; -fx-background-radius: 4;");
                        HBox r = new HBox(10, dot, new VBox(1, Components.label(fr.name(), "row-title"),
                            Components.label(fr.activity() == null ? "Online" : fr.activity(), "row-desc")));
                        r.setAlignment(Pos.CENTER_LEFT);
                        r.getStyleClass().add("card");
                        r.setPadding(new Insets(10, 12, 10, 12));
                        friendsList.getChildren().add(r);
                    }
                });
            } catch (Exception ignored) { }
        });
    }

    private Label wrapMuted(String t) {
        Label l = Components.label(t, "row-desc");
        l.setWrapText(true);
        return l;
    }

    private void loadNews() {
        long age = System.currentTimeMillis() - newsCachedAt;
        if (newsCache != null && age < 30 * 60_000L) {
            renderNews(newsCache);
            return;
        }
        newsRow.getChildren().clear();
        for (int i = 0; i < 3; i++) newsRow.getChildren().add(newsSkeleton());
        Thread.ofVirtual().start(() -> {
            try {
                List<NewsService.NewsItem> items = NewsService.fetch(3);
                newsCache    = items;
                newsCachedAt = System.currentTimeMillis();
                Platform.runLater(() -> renderNews(items));
            } catch (Exception e) {
                Platform.runLater(() -> newsRow.getChildren().setAll(
                    Components.emptyState(Icons.WARNING, "Couldn't load announcements",
                        "Check your internet connection.", null, null)));
            }
        });
    }

    private void renderNews(List<NewsService.NewsItem> items) {
        newsRow.getChildren().clear();
        if (items.isEmpty()) {
            newsRow.getChildren().add(Components.emptyState(Icons.WARNING, "No announcements", "", null, null));
            return;
        }
        int i = 0;
        for (NewsService.NewsItem n : items) {
            Node c = newsCard(n);
            newsRow.getChildren().add(c);
            CardAnimations.animateIn(c, i++);
        }
    }

    private static final String NEWS_CARD = "-fx-background-color: #10102a; -fx-background-radius: 14;" +
        "-fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 14; -fx-cursor: hand;";
    private static final String NEWS_CARD_HOVER = "-fx-background-color: #12122e; -fx-background-radius: 14;" +
        "-fx-border-color: rgba(139,92,246,0.4); -fx-border-radius: 14; -fx-cursor: hand;";

    private Region newsSkeleton() {
        Region r = new Region();
        r.setPrefHeight(200);
        r.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(r, Priority.ALWAYS);
        r.setStyle("-fx-background-color: #10102a; -fx-background-radius: 14;");
        return r;
    }

    private Node newsCard(NewsService.NewsItem n) {
        double imgH = 118;
        StackPane img = new StackPane();
        img.setMinHeight(imgH);
        img.setPrefHeight(imgH);
        img.setMaxHeight(imgH);
        img.setStyle("-fx-background-color: linear-gradient(to bottom right, #1a1040, #10102a);");
        if (!n.imageUrl().isBlank()) {
            ImageView iv = new ImageView(new Image(n.imageUrl(), 480, 0, true, true, true));
            iv.setPreserveRatio(true);
            iv.fitWidthProperty().bind(img.widthProperty());
            StackPane.setAlignment(iv, Pos.CENTER);
            img.getChildren().add(iv);
        }
        Region shade = new Region();
        shade.setStyle("-fx-background-color: linear-gradient(to bottom, transparent 45%, rgba(16,16,42,0.95));");
        shade.setMouseTransparent(true);
        boolean snap = "snapshot".equals(n.type());
        Label badge = new Label(snap ? "SNAPSHOT" : n.type().isBlank() ? "NEWS" : n.type().toUpperCase());
        badge.setStyle("-fx-background-color: " + (snap ? "rgba(251,191,36,.9)" : "#7c3aed") + "; -fx-text-fill: "
            + (snap ? "#1a1200" : "white") + "; -fx-font-size: 10px; -fx-font-weight: bold;"
            + "-fx-background-radius: 6; -fx-padding: 3 8;");
        StackPane.setAlignment(badge, Pos.TOP_LEFT);
        StackPane.setMargin(badge, new Insets(10));
        img.getChildren().addAll(shade, badge);
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(28);
        clip.setArcHeight(28);
        clip.widthProperty().bind(img.widthProperty());
        clip.setHeight(imgH + 20);
        img.setClip(clip);

        Label title = new Label(n.title());
        title.setWrapText(true);
        title.setMaxHeight(38);
        title.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 13px; -fx-font-weight: bold;");
        Label date = new Label(n.date() + (n.version().isBlank() ? "" : "  ·  Java Edition " + n.version()));
        date.setStyle("-fx-text-fill: #7c7c9a; -fx-font-size: 11px;");
        VBox text = new VBox(6, title, date);
        text.setPadding(new Insets(10, 12, 12, 12));

        VBox card = new VBox(img, text);
        card.setPrefWidth(220);
        card.setMinWidth(150);
        card.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setStyle(NEWS_CARD);
        card.setOnMouseEntered(e -> card.setStyle(NEWS_CARD_HOVER));
        card.setOnMouseExited(e -> card.setStyle(NEWS_CARD));
        card.setOnMouseClicked(e -> LauncherConfig.openUrl(n.link()));
        return card;
    }

    // ── right column ──────────────────────────────────────────────────────────

    private Region buildDiscordCard() {
        VBox card = new VBox(10);
        card.getStyleClass().addAll("card", "card-hover");
        card.setPadding(new Insets(16));
        boolean ok = !LauncherConfig.DISCORD_URL.isBlank();
        Button join = Components.btn("JOIN", "btn-primary", "btn-small");
        join.setDisable(!ok);
        join.setOnAction(e -> LauncherConfig.openUrl(LauncherConfig.DISCORD_URL));
        Label desc = Components.label(
            ok ? "Chat with players and get updates."
               : "Invite link not configured yet.",
            "row-desc");
        desc.setWrapText(true);
        HBox head = new HBox(10,
            Components.icon(Icons.CHAT, 20, "ico-accent"),
            Components.label("Join our Discord", "row-title"));
        head.setAlignment(Pos.CENTER_LEFT);
        card.getChildren().addAll(head, desc, join);
        Anim.hoverLift(card);
        return card;
    }

    private Region buildStoreCard() {
        VBox card = new VBox(10);
        card.getStyleClass().addAll("card", "card-hover");
        card.setPadding(new Insets(16));
        Button open = Components.btn("Visit Store", "btn-small");
        open.setOnAction(e -> mw.switchPage("store"));
        HBox head = new HBox(10,
            Components.icon(Icons.CART, 20, "ico-accent"),
            Components.label("ORPHIX Store", "row-title"));
        head.setAlignment(Pos.CENTER_LEFT);
        card.getChildren().addAll(head,
            Components.label("Browse the store.", "row-desc"), open);
        Anim.hoverLift(card);
        return card;
    }

    private Region buildPartnersSection() {
        partnersBox = new VBox(12);
        Button all = Components.btn("View All", "btn-link");
        all.setOnAction(e -> mw.switchPage("partners"));
        partnersList = new VBox(10);
        partnersBox.getChildren().addAll(
            new HBox(Components.label("Partner Servers", "section-head"),
                Components.hSpacer(), all),
            partnersList);
        return partnersBox;
    }

    private void loadPartners() {
        partnersList.getChildren().clear();
        List<PartnerRegistry.PartnerServer> list = PartnerRegistry.list();
        if (list.isEmpty()) {
            Label none = Components.label(
                "No partner servers configured yet.", "row-desc");
            none.setWrapText(true);
            partnersList.getChildren().add(none);
            return;
        }
        for (int i = 0; i < Math.min(3, list.size()); i++)
            partnersList.getChildren().add(
                PartnersPage.card(mw, list.get(i)));
    }

    // ── full-width community / extras strip ───────────────────────────────────

    private Region buildCommunityStrip() {
        FlowPane strip = new FlowPane(14, 14);
        strip.setAlignment(Pos.TOP_LEFT);
        strip.setPrefWrapLength(900);

        Node discord = buildDiscordCard();
        Node store = buildStoreCard();
        Node partners = buildPartnersSection();

        for (Node node : List.of(discord, store, partners)) {
            if (node instanceof Region region) {
                region.setPrefWidth(280);
                region.setMinWidth(220);
                region.setMaxWidth(380);
            }
        }

        // Supporting destinations stay available below the main hero instead
        // of occupying a narrow right-hand rail.
        strip.getChildren().addAll(discord, store, partners);
        return strip;
    }

    // ── lifecycle ─────────────────────────────────────────────────────────────

    @Override
    public void onShow() {
        mw.restoreSelection();
        refreshHero();
        refreshProfileCards();
        refreshQuickStats();
        refreshUpdateStatus();
        heroArt.setVisible(mw.settings.isHeroArt());
        setSection(newsBox,     mw.settings.isShowNews());
        setSection(friendsBox,  mw.settings.isShowFriends());
        setSection(partnersBox, mw.settings.isShowPartners());
        checkDisk();
        if (mw.settings.isShowNews())     loadNews();
        loadFriendsPreview();
        if (mw.settings.isShowPartners() && partnersList != null) loadPartners();
    }

    private static void setSection(Node n, boolean show) {
        if (n == null) return;
        n.setVisible(show);
        n.setManaged(show);
    }

    // ── launch ────────────────────────────────────────────────────────────────

    private void launchGame() { launchGame(null); }

    /** Starts the selected profile; joinServer ("host[:port]") is optional. */
    public void launchGame(String joinServer) {
        Profile profile = mw.selectedProfile;
        SavedAccount acct = mw.accounts.active();
        if (profile == null || acct == null || mw.isLaunching) return;

        mw.isLaunching = true;
        running = false;
        updateLaunchButton();
        showLaunchPanel();
        DiscordRPC.setLaunching(profile);

        Thread.ofVirtual().start(() -> {
            try {
                if (acct.isMicrosoft()) {
                    Platform.runLater(() -> appendLog("Checking Microsoft session..."));
                    try { mw.accounts.ensureFresh(acct); }
                    catch (Exception ex) {
                        Platform.runLater(() -> mw.overlay.toast(
                            "Could not refresh the Microsoft session (" + ex.getMessage()
                                + "). Sign in again in Accounts for online play.", true));
                    }
                }
                if (profile.isMods()) {
                    writeCosmetics(profile, acct);
                    writeSkinForGame(profile, acct);
                }
                Process proc = mw.lm.launch(profile, mw.settings,
                    (st, msg, pct) -> Platform.runLater(() -> {
                        appendLog(msg);
                        if ("running".equals(st)) {
                            running = true;
                            updateLaunchButton();
                            showRunningState();
                            DiscordRPC.setPlaying(profile);
                            mw.stage.setIconified(true);
                        } else if ("launch".equals(st)) {
                            lpTitle.setText("Starting Minecraft…");
                            lpDetail.setText("");
                        }
                    }),
                    stats -> Platform.runLater(() -> onStats(stats)), joinServer);
                mw.gameProcess = proc;

                // Minecraft writes thousands of lines while it starts. One Platform.runLater
                // per line floods the JavaFX event queue faster than it can drain, and the
                // whole launcher - its close button included - stops responding. So lines are
                // collected here and handed over in batches: one hop to the UI thread at a
                // time, however fast the game is talking.
                Thread reader = new Thread(() -> {
                    try (var br = new java.io.BufferedReader(
                            new java.io.InputStreamReader(
                                proc.getInputStream()))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            pendingLog.add(line);
                            scheduleLogFlush();
                        }
                    } catch (Exception ignored) {
                    } finally {
                        scheduleLogFlush();   // whatever is left when the game closes
                    }
                });
                reader.setDaemon(true);
                reader.start();

                int code = proc.waitFor();
                Platform.runLater(() -> {
                    finishLaunch();
                    appendLog("Game closed (exit code " + code + ").");
                    if (code != 0)
                        mw.overlay.toast(
                            "Game exited with code " + code, true);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    showFailedState(e.getMessage());
                    finishLaunch();
                    mw.overlay.toast(
                        "Launch failed: " + e.getMessage(), true);
                });
            }
        });
    }

    /**
     * Tells ORPHIX Client (in game) which cape you have equipped and where the ORPHIX
     * backend is. Best effort: the game starts normally when this fails.
     */
    private void writeCosmetics(Profile profile, SavedAccount acct) {
        try {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            o.addProperty("api", mw.services.baseUrl());
            // The id written here has to be the one the game is started with, or the mod
            // compares it against mc.player.getUUID(), finds no match and shows no cape. Any
            // signed-in account - Microsoft or Ely.by - launches with its real UUID; only a
            // genuinely offline name gets the derived one. Ely.by accounts were falling into
            // the offline branch, which is why a claimed cape never appeared in game.
            String uuid = acct.isAuthenticated() && acct.uuid != null && !acct.uuid.isBlank()
                ? acct.uuid
                : java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + acct.username)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            o.addProperty("uuid", uuid.replace("-", ""));
            String cape = null;
            if (mw.services.linked()) {
                // Register the id the game is about to use before reading the cape back, so
                // the backend can answer the mod's lookup for this player and for anyone
                // else who meets them.
                try { mw.services.setMinecraftIdentity(uuid, acct.username); }
                catch (Exception ignored) { }
                try { cape = mw.services.me().equipped(); } catch (Exception ignored) { }
            }
            o.addProperty("cape", cape);
            // Friends/chat identity for the in-game mod: the Ely.by-derived
            // ORPHIX session when playing as Ely.by (no Discord needed), else
            // the Discord session. Shared via this same cosmetics.json.
            String session = "";
            try { session = mw.services.friendsTokenForGame(); }
            catch (Exception ignored) {
                session = mw.services.linked() ? mw.settings.getOrphixSession() : "";
            }
            if (session != null && !session.isBlank()) o.addProperty("token", session);
            o.addProperty("username", acct.username);
            o.addProperty("provider", acct.authType);
            o.addProperty("showOnline", mw.settings.isShowOnlineStatus());
            // Voice: the mod reads these from cosmetics.json at startup.
            // Without them the launcher Voice page settings never reached
            // the game and voice had no TURN worker to connect through.
            o.addProperty("voiceEnabled", mw.settings.isVoiceEnabled());
            o.addProperty("pushToTalk", mw.settings.isPushToTalk());
            o.addProperty("voiceInputVolume", mw.settings.getVoiceInputVolume());
            o.addProperty("voiceOutputVolume", mw.settings.getVoiceOutputVolume());
            if (!mw.settings.getVoiceWorkerUrl().isBlank())
                o.addProperty("voiceWorkerUrl", mw.settings.getVoiceWorkerUrl().trim());
            if (!mw.settings.getVoiceWorkerKey().isBlank())
                o.addProperty("voiceWorkerKey", mw.settings.getVoiceWorkerKey().trim());
            java.nio.file.Path f = mw.pm.gameDir(profile.getName()).resolve("config").resolve("orphix").resolve("cosmetics.json");
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Files.writeString(f, o.toString());
        } catch (Exception e) {
            System.err.println("[HomePage] cosmetics.json: " + e.getMessage());
        }
    }

    private void writeSkinForGame(Profile profile, SavedAccount acct) {
        try {
            java.nio.file.Path skinSrc = SkinTools.skinFile(mw, acct);
            java.nio.file.Path configDir = mw.pm.gameDir(profile.getName())
                .resolve("config").resolve("orphix");
            java.nio.file.Files.createDirectories(configDir);
            java.nio.file.Path dest = configDir.resolve("local-skin.png");
            java.nio.file.Path meta = configDir.resolve("local-skin.json");
            if (!java.nio.file.Files.isRegularFile(skinSrc)) {
                // Remove an older profile copy after the user resets their skin or
                // switches back to the account's server-hosted Minecraft skin.
                java.nio.file.Files.deleteIfExists(dest);
                java.nio.file.Files.deleteIfExists(meta);
                return;
            }
            SkinTools.Skin skin = SkinTools.loadSaved(mw, acct);
            if (skin == null) return;
            java.awt.image.BufferedImage normalized = new java.awt.image.BufferedImage(
                64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var pixels = skin.image.getPixelReader();
            for (int y = 0; y < 64; y++)
                for (int x = 0; x < 64; x++)
                    normalized.setRGB(x, y, pixels.getArgb(x, y));
            javax.imageio.ImageIO.write(normalized, "PNG", dest.toFile());
            String json = "{\"slim\":" + (skin != null && skin.slim) + "}";
            java.nio.file.Files.writeString(meta, json);
        } catch (Exception e) {
            System.err.println("[HomePage] local-skin: " + e.getMessage());
        }
    }

    /** Download finished and the game process has started. */
    private void showRunningState() {
        lpBar.setProgress(1.0);
        lpPercent.setText("100%");
        lpTitle.setText("Minecraft is starting…");
        lpDetail.setText("Have fun!");
        lpEta.setText("0:00");
        hideLaunchPanel(2.5);
        showRunningCard();
    }

    private void showFailedState(String message) {
        lpTitle.setText("Launch failed");
        lpTitle.setStyle("-fx-text-fill: #ef4444;");
        lpDetail.setText(message == null ? "" : message);
        lpPercent.setText("!");
        lpBar.setIndeterminate();
        hideLaunchPanel(6);
    }

    private void finishLaunch() {
        mw.isLaunching   = false;
        mw.gameProcess   = null;
        running          = false;
        updateLaunchButton();
        // if the launch failed early the panel is still showing its error:
        // hideLaunchPanel() was already scheduled by showFailedState()/showRunningState()
        if (mw.stage.isIconified()) mw.stage.setIconified(false);
        DiscordRPC.setSelectedProfile(mw.selectedProfile);
    }

    /** Lines read from the game, waiting to be shown. Written by the reader thread. */
    private final java.util.concurrent.ConcurrentLinkedQueue<String> pendingLog =
        new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** True while a flush is already on its way to the UI thread, so only one is queued. */
    private final java.util.concurrent.atomic.AtomicBoolean logFlushQueued =
        new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * Asks the UI thread to show whatever has arrived, unless it has already been asked.
     * Safe to call from the reader thread for every single line: all but the first call
     * between flushes cost nothing.
     */
    private void scheduleLogFlush() {
        if (!logFlushQueued.compareAndSet(false, true)) return;
        Platform.runLater(() -> {
            logFlushQueued.set(false);
            flushLog();
        });
    }

    /** Drains the queue into the views in one go. Runs on the UI thread. */
    private void flushLog() {
        if (pendingLog.isEmpty()) return;
        StringBuilder batch = new StringBuilder();
        ConsolePage console = (ConsolePage) mw.pages.get("console");
        String line;
        int drained = 0;
        // A cap keeps one very chatty moment from holding the UI thread: the rest arrives
        // on the next flush instead.
        while (drained < 2000 && (line = pendingLog.poll()) != null) {
            batch.append(line).append('\n');
            if (console != null) console.appendLine(line);
            drained++;
        }
        if (logArea != null && batch.length() > 0) {
            logArea.appendText(batch.toString());
            trimLog();
        }
        // More arrived while this ran, or the cap was hit: come back for it.
        if (!pendingLog.isEmpty()) scheduleLogFlush();
    }

    /** Keeps the in-page log bounded; an unbounded TextArea slows the UI down on its own. */
    private void trimLog() {
        if (logArea == null) return;
        String text = logArea.getText();
        final int max = 120_000;
        if (text.length() <= max) return;
        int cut = text.indexOf('\n', text.length() - max);
        logArea.setText(cut < 0 ? text.substring(text.length() - max) : text.substring(cut + 1));
        logArea.positionCaret(logArea.getLength());
    }

    private void appendLog(String line) {
        pendingLog.add(line);
        if (Platform.isFxApplicationThread()) flushLog();
        else scheduleLogFlush();
    }
}
