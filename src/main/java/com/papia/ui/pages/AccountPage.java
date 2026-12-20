package com.papia.ui.pages;

import com.papia.manager.AuthlibInjector;
import com.papia.manager.ElyByOAuth;
import com.papia.util.DeepLink;
import com.papia.manager.ElyByAuth;
import com.papia.manager.OfficialAuth;
import com.papia.model.SavedAccount;
import com.papia.ui.*;
import com.papia.util.LauncherConfig;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.Node;

import java.lang.reflect.Field;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AccountPage extends BasePage {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy");
    private static final String[] SORTS = {"Date Added", "Username", "Account Type"};

    private FlowPane grid;
    private TextField search;
    private Label sortLabel;
    private int sortMode = 0;
    private OfficialAuth.Handle authHandle;
    private final Map<String, Node> cardById = new HashMap<>();

    public AccountPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        VBox content = new VBox(22);
        content.setPadding(new Insets(6, 28, 28, 28));

        search = new TextField();
        search.setPromptText("Search accounts");
        search.setPrefWidth(200);
        HBox searchBox = new HBox(6, Components.icon(Icons.SEARCH, 16, "ico-muted"), search);
        searchBox.getStyleClass().add("search-box");
        search.textProperty().addListener((o, a, b) -> refresh());

        sortLabel = new Label(SORTS[0]);
        Button sortBtn = Components.btn("");
        sortBtn.setGraphic(new HBox(8, Components.icon(Icons.SORT, 16, "ico-muted"), sortLabel,
            Components.icon(Icons.CHEVRON, 16, "ico-muted")));
        ((HBox) sortBtn.getGraphic()).setAlignment(Pos.CENTER_LEFT);
        sortBtn.setOnAction(e -> mw.overlay.menu(sortBtn, true,
            Overlay.Item.of(Icons.SORT, SORTS[0], () -> setSort(0)),
            Overlay.Item.of(Icons.SORT, SORTS[1], () -> setSort(1)),
            Overlay.Item.of(Icons.SORT, SORTS[2], () -> setSort(2))));

        HBox header = new HBox(12,
            new VBox(2, pageTitle("Your Accounts"), pageSub("Manage the Minecraft accounts you play with")),
            Components.hSpacer(), searchBox, sortBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        grid = new FlowPane(18, 18);
        content.getChildren().addAll(header, grid);
        scroll.setContent(content);
        root = scroll;
        return scroll;
    }

    private void setSort(int m) {
        sortMode = m;
        sortLabel.setText(SORTS[m]);
        refresh();
    }

    @Override
    public void onShow() { refresh(); }

    // ── grid ──────────────────────────────────────────────────────────────────

    private void refresh() {
        if (grid == null) return;
        grid.getChildren().clear();
        cardById.clear();
        String q = search.getText() == null ? "" : search.getText().trim().toLowerCase();
        SavedAccount active = mw.accounts.active();
        String activeId = active == null ? "" : active.id;

        Comparator<SavedAccount> cmp = switch (sortMode) {
            case 1 -> Comparator.comparing(a -> a.username.toLowerCase());
            case 2 -> Comparator.<SavedAccount, String>comparing(a -> a.authType)
                .thenComparing(a -> a.username.toLowerCase());
            default -> Comparator.comparingLong((SavedAccount a) -> a.addedAt).reversed();
        };
        List<SavedAccount> list = mw.accounts.all().stream()
            .filter(a -> q.isEmpty() || a.username.toLowerCase().contains(q))
            .sorted(cmp).toList();

        for (SavedAccount a : list) {
            Node c = card(a, a.id.equals(activeId));
            cardById.put(a.id, c);
            grid.getChildren().add(c);
        }
        if (list.isEmpty() && !q.isEmpty())
            grid.getChildren().add(Components.label("No accounts match “" + q + "”.", "muted"));
        grid.getChildren().add(addCard());
    }

    private Node card(SavedAccount a, boolean active) {
        StackPane card = new StackPane();
        card.getStyleClass().addAll("card", "card-hover", "acct-card");
        if (active) card.getStyleClass().add("card-selected");
        card.setPrefSize(300, 190);
        card.setMinSize(300, 190);
        card.setMaxSize(300, 190);
        card.setStyle("-fx-cursor: hand;");
        Components.clipRounded(card, 16);

        Region shade = new Region();
        shade.getStyleClass().add("acct-shade");

        ImageView body = new ImageView();
        body.setFitHeight(175);
        body.setPreserveRatio(true);
        body.setSmooth(false);
        body.setMouseTransparent(true);
        StackPane.setAlignment(body, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(body, new Insets(0, 26, 0, 0));
        Components.loadInto(body, Components.bodyUrls(a.uuid, a.isMicrosoft(), 300), null);

        // top row
        StackPane dot = new StackPane(Components.icon(Icons.CHECK, 14, "ico-dark"));
        dot.getStyleClass().add("sel-dot");
        if (active) dot.getStyleClass().add("on");
        dot.getChildren().get(0).setVisible(active);
        Button skins = Components.btn("Skins", "btn-small");
        skins.setOnAction(e -> {
            if (a.isMicrosoft()) LauncherConfig.openUrl(LauncherConfig.SKIN_EDIT_URL);
            else mw.overlay.toast("Skins are only available for Microsoft accounts.", true);
        });
        Button more = Components.iconBtn(Icons.MORE, "btn-small");
        more.setOnAction(e -> showMenu(more, a, active));

        // The card was selectable only by clicking it, which nothing on screen said. This is
        // the same action, spelled out: the chosen account is the one the game launches with.
        Button use = Components.btn(active ? "Playing as this" : "Play with this", "btn-small");
        use.setDisable(active);
        use.setOnAction(e -> chooseAccount(a));

        HBox top = new HBox(8, dot, Components.hSpacer(), use, skins, more);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(12));
        StackPane.setAlignment(top, Pos.TOP_CENTER);

        // bottom info
        String kind = a.isMicrosoft() ? "Microsoft" : a.isElyBy() ? "Ely.by" : "Offline";
        String kindStyle = a.isMicrosoft() ? "badge-ms" : a.isElyBy() ? "badge-ms" : "badge-off";
        HBox badges = new HBox(6, Components.label(kind, "badge", kindStyle));
        // Both signed-in kinds can go stale, and both say so; an offline account never does.
        if (a.isAuthenticated() && !a.isSessionValid())
            badges.getChildren().add(Components.label("Session expired", "badge", "badge-warn"));
        String date = DATE.format(Instant.ofEpochMilli(a.addedAt).atZone(ZoneId.systemDefault()));
        VBox text = new VBox(4, Components.label(a.username, "acct-name"), badges,
            Components.label("Added " + date, "acct-date"));
        HBox bottom = new HBox(12, Components.avatar(a, 52), text);
        bottom.setAlignment(Pos.CENTER_LEFT);
        bottom.setPadding(new Insets(14));
        bottom.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(bottom, Pos.BOTTOM_LEFT);

        card.getChildren().addAll(new HeroArt(a.username.hashCode()), shade, body, top, bottom);
        card.setOnMouseClicked(e -> { if (!active) chooseAccount(a); });
        Anim.hoverLift(card);
        return card;
    }

    private Node addCard() {
        VBox c = new VBox(8);
        c.getStyleClass().add("card-add");
        c.setAlignment(Pos.CENTER);
        c.setPrefSize(300, 190);
        c.setMinSize(300, 190);
        c.getChildren().addAll(Components.icon(Icons.PLUS, 30, "ico-muted"),
            Components.label("Add Account", "row-title"),
            Components.label("Microsoft or offline", "row-desc"));
        c.setOnMouseClicked(e -> openAddModal());
        Anim.hoverLift(c);
        return c;
    }

    private void chooseAccount(SavedAccount a) {
        mw.accounts.select(a.id);
        mw.notifyAccountChanged();
        refresh();
        Node n = cardById.get(a.id);
        if (n != null) Anim.pulse(n);
        mw.overlay.toast("Minecraft will now launch as " + a.username, false);
    }

    private void showMenu(Node anchor, SavedAccount a, boolean active) {
        java.util.ArrayList<Overlay.Item> items = new java.util.ArrayList<>();
        if (!active) items.add(Overlay.Item.of(Icons.CHECK, "Select account", () -> chooseAccount(a)));
        if (a.isMicrosoft()) items.add(Overlay.Item.of(Icons.REFRESH, "Refresh account", () -> startMicrosoft("Refresh session")));
        if (!items.isEmpty()) items.add(Overlay.Item.sep());
        items.add(Overlay.Item.danger(Icons.DELETE, "Remove account", () ->
            mw.overlay.confirm("Remove account?",
                "Remove " + a.username + " from OrphixClient? Your Minecraft account itself isn't affected.",
                "Remove", true, () -> {
                    mw.accounts.remove(a.id);
                    mw.notifyAccountChanged();
                    refresh();
                    mw.overlay.toast("Removed " + a.username, false);
                })));
        mw.overlay.menu(anchor, true, items.toArray(new Overlay.Item[0]));
    }

    // ── add account ───────────────────────────────────────────────────────────

    public void openAddModal() {
        VBox box = new VBox(14);
        box.setPadding(new Insets(26));
        box.setPrefWidth(450);

        Label sub = Components.label("Choose how you want to sign in.", "muted");

        HBox ms = new HBox(14, Components.icon(Icons.PERSON, 26, "ico-accent"),
            new VBox(2, Components.label("Microsoft account", "row-title"),
                Components.label("Official Minecraft sign-in • online play, multiplayer and skins", "row-desc")));
        ms.getStyleClass().add("option-row");
        ms.setAlignment(Pos.CENTER_LEFT);
        ms.setOnMouseClicked(e -> startMicrosoft("Sign in with Microsoft"));

        HBox ely = new HBox(14, Components.icon(Icons.PERSON, 26, "ico-accent"),
            new VBox(2, Components.label("Ely.by account", "row-title"),
                Components.label("Ely.by sign-in \u2022 online play, Ely.by skins and capes", "row-desc")));
        ely.getStyleClass().add("option-row");
        ely.setAlignment(Pos.CENTER_LEFT);
        ely.setOnMouseClicked(e -> startElyBy());

        // The offline option is gone: a typed name was never an account, and an Ely.by
        // account is free, so nothing is lost by requiring a real sign-in.
        VBox off = new VBox(6,
            Components.label("No account yet?", "row-title"),
            Components.label("Creating one is part of signing in with Ely.by: the page that "
                + "opens has a Register link, and ORPHIX picks the account up as soon as you "
                + "allow it.", "row-desc"));
        off.getStyleClass().add("option-row");
        off.setStyle("-fx-cursor: default;");

        Button close = Components.btn("Close");
        close.setOnAction(e -> mw.overlay.closeModal());
        box.getChildren().addAll(Components.label("Add an account", "modal-title"), sub, ms, ely, off,
            new HBox(Components.hSpacer(), close));
        mw.overlay.showModal(box, true);
    }

    // ── Ely.by sign-in (Yggdrasil, authserver.ely.by) ───────────────

    /**
     * Signs in to Ely.by. The password lives in the field and in the one request that exchanges
     * it for a token pair; it is never saved, and a username on its own is refused rather than
     * being turned into an offline account that merely looks signed in.
     */
    public void startElyBy() {
        String base = mw.services.baseUrl();
        if (base == null || base.isBlank()) {
            mw.overlay.toast("Set the ORPHIX services address in Settings first.", true);
            return;
        }

        ElyByOAuth.Pending pending = ElyByOAuth.begin(base);

        VBox box = new VBox(12);
        box.setPadding(new Insets(26));
        box.setPrefWidth(430);

        Label busy = Components.label("Opening ely.by in your browser\u2026", "muted");
        busy.setWrapText(true);
        Label err = Components.label("", "row-desc");
        err.setStyle("-fx-text-fill: #ff6b6b;");
        err.setWrapText(true);

        java.util.concurrent.atomic.AtomicBoolean cancelled =
            new java.util.concurrent.atomic.AtomicBoolean();

        Button again = Components.btn("Open the page again", "btn-small");
        again.setOnAction(e -> LauncherConfig.openUrl(pending.url()));

        Button cancel = Components.btn("Cancel");
        cancel.setOnAction(e -> { cancelled.set(true); mw.overlay.closeModal(); });

        box.getChildren().addAll(
            Components.label("Sign in with Ely.by", "modal-title"),
            Components.label("Your browser is opening the official ely.by sign-in page. "
                + "Sign in or create an account there, then allow ORPHIX access. "
                + "You are never asked for your Ely.by password here.", "muted"),
            busy, err, again,
            new HBox(10, Components.hSpacer(), cancel));
        mw.overlay.showModal(box, true);

        LauncherConfig.openUrl(pending.url());

        // Polled rather than handed back through the browser, so the player is never asked to
        // open anything: the moment they allow access on ely.by, this picks the account up.
        Thread worker = new Thread(() -> {
            long end = System.currentTimeMillis() + 10 * 60_000;
            Platform.runLater(() -> busy.setText("Waiting for the ely.by sign-in\u2026"));
            try {
                while (!cancelled.get() && System.currentTimeMillis() < end) {
                    ElyByOAuth.Redeemed r = ElyByOAuth.poll(base, pending.session());
                    if (r != null) {
                        if (cancelled.get()) return;
                        SavedAccount acc = r.account();
                        Platform.runLater(() -> {
                            mw.accounts.upsert(acc, true);
                            mw.overlay.closeModal();
                            mw.notifyAccountChanged();
                            refresh();
                            mw.overlay.toast("Signed in to Ely.by as " + acc.username, false);
                        });
                        // Wanted before the first launch, not during it.
                        try { AuthlibInjector.ensure(); } catch (Exception ignored) { }
                        return;
                    }
                    Thread.sleep(2000);
                }
                if (!cancelled.get()) Platform.runLater(() -> {
                    busy.setText("");
                    err.setText("The ely.by sign-in timed out. Press Cancel and try again.");
                });
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception ex) {
                if (cancelled.get()) return;
                String m = ex.getMessage() == null ? "Ely.by sign-in failed." : ex.getMessage();
                Platform.runLater(() -> { err.setText(m); busy.setText(""); });
            }
        }, "orphix-elyby-poll");
        // Never keep the launcher alive on account of a sign-in.
        worker.setDaemon(true);
        worker.start();
    }

    // ── Microsoft sign-in (official Minecraft login.live.com flow) ────────────

    public void startMicrosoft(String title) {
        if (authHandle != null) authHandle.cancel();

        VBox box = new VBox(14);
        box.setPadding(new Insets(26));
        box.setPrefWidth(450);
        box.setAlignment(Pos.CENTER_LEFT);

        Label status = Components.label("Opening the Microsoft sign-in window…", "muted");
        status.setWrapText(true);
        ProgressIndicator spin = new ProgressIndicator();
        spin.setPrefSize(26, 26);
        spin.setMaxSize(26, 26);

        Label hint = Components.label(
            "Sign in with the Microsoft account that owns Minecraft: Java Edition.", "row-desc");
        hint.setWrapText(true);

        // Fallback: sign in with the normal browser and paste the final address
        Button browser = Components.btn("Use my browser instead", "btn-small");

        Label pasteHelp = Components.label(
            "After signing in, the browser shows a blank page. Copy that page's full "
            + "address (it contains code=…) and paste it below.", "row-desc");
        pasteHelp.setWrapText(true);
        TextField paste = new TextField();
        paste.setPromptText("Paste the address here");
        Button go = Components.btn("Continue", "btn-primary", "btn-small");
        HBox pasteRow = new HBox(8, paste, go);
        HBox.setHgrow(paste, Priority.ALWAYS);
        for (Node n : new Node[]{pasteHelp, pasteRow}) {
            n.setVisible(false);
            n.setManaged(false);
        }

        Button cancel = Components.btn("Cancel");
        Button retry = Components.btn("Try again", "btn-primary");
        retry.setVisible(false);
        retry.setManaged(false);
        HBox footer = new HBox(10, Components.hSpacer(), cancel, retry);

        box.getChildren().addAll(Components.label(title, "modal-title"),
            new HBox(10, spin, status), hint, browser, pasteHelp, pasteRow, footer);
        mw.overlay.showModal(box, false);

        authHandle = OfficialAuth.signIn(mw.stage,
            status::setText,
            result -> {
                SavedAccount acc = toSavedAccount(result);
                mw.accounts.upsert(acc, true);
                mw.overlay.closeModal();
                mw.notifyAccountChanged();
                refresh();
                mw.overlay.toast("Signed in as " + acc.username, false);
            },
            msg -> {
                spin.setVisible(false);
                spin.setManaged(false);
                status.setText(msg);
                status.setStyle("-fx-text-fill: #ff6b6b;");
                browser.setVisible(false);
                browser.setManaged(false);
                for (Node n : new Node[]{pasteHelp, pasteRow}) {
                    n.setVisible(false);
                    n.setManaged(false);
                }
                cancel.setText("Close");
                retry.setVisible(true);
                retry.setManaged(true);
            });

        browser.setOnAction(e -> {
            status.setText("Finish signing in in your browser, then paste the address below.");
            browser.setVisible(false);
            browser.setManaged(false);
            for (Node n : new Node[]{pasteHelp, pasteRow}) {
                n.setVisible(true);
                n.setManaged(true);
            }
            authHandle.openInBrowser();
        });
        go.setOnAction(e -> authHandle.submitUrl(paste.getText()));
        paste.setOnAction(e -> authHandle.submitUrl(paste.getText()));

        cancel.setOnAction(e -> {
            if (authHandle != null) authHandle.cancel();
            mw.overlay.closeModal();
        });
        retry.setOnAction(e -> startMicrosoft(title));
    }

    // ── Result -> SavedAccount ────────────────────────────────────────────────

    /**
     * Builds a SavedAccount from the sign-in result.
     * NOTE: SavedAccount's source was not available when this was written, so the
     * fields are filled by name (several common names are tried). Anything that
     * could not be matched is printed to the console as "[AccountPage] ...".
     * If you see such a line, send SavedAccount.java and it will be wired exactly.
     */
    private static SavedAccount toSavedAccount(OfficialAuth.Result r) {
        SavedAccount a = SavedAccount.offline(r.username());

        // find the authType value this project uses for Microsoft accounts
        for (String type : new String[]{"microsoft", "msa", "Microsoft", "MICROSOFT", "online"}) {
            setAny(a, type, "authType");
            if (a.isMicrosoft()) break;
        }
        if (!a.isMicrosoft())
            System.err.println("[AccountPage] Could not mark account as Microsoft (authType).");

        setAny(a, r.uuid(), "id");
        setAny(a, r.username(), "username");
        setAny(a, r.uuid(), "uuid");
        setAny(a, r.accessToken(), "accessToken", "mcAccessToken", "minecraftToken", "token");
        setAny(a, r.refreshToken(), "refreshToken", "msRefreshToken", "microsoftRefreshToken");
        setAny(a, r.expiresAt(), "expiresAt", "tokenExpiresAt", "expiry", "expires", "tokenExpiry");
        return a;
    }

    /** Sets the first field in {@code names} that exists on the object. */
    private static void setAny(Object target, Object value, String... names) {
        for (String name : names) {
            try {
                Field f = target.getClass().getDeclaredField(name);
                f.setAccessible(true);
                Class<?> t = f.getType();
                if (value instanceof Long l && (t == int.class || t == Integer.class)) {
                    f.set(target, l.intValue());
                } else if (value instanceof Long l && (t == String.class)) {
                    f.set(target, String.valueOf(l));
                } else {
                    f.set(target, value);
                }
                return;
            } catch (NoSuchFieldException ignored) {
                // try next name
            } catch (Exception e) {
                System.err.println("[AccountPage] Could not set " + name + ": " + e);
                return;
            }
        }
        System.err.println("[AccountPage] No matching field for value of: " + String.join("/", names));
    }
}