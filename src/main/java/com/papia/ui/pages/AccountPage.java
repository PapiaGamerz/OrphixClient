package com.papia.ui.pages;

import com.papia.manager.OfficialAuth;
import com.papia.model.SavedAccount;
import com.papia.ui.*;
import com.papia.util.LauncherConfig;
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
        HBox top = new HBox(8, dot, Components.hSpacer(), skins, more);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(12));
        StackPane.setAlignment(top, Pos.TOP_CENTER);

        // bottom info
        HBox badges = new HBox(6, Components.label(a.isMicrosoft() ? "Microsoft" : "Offline", "badge",
            a.isMicrosoft() ? "badge-ms" : "badge-off"));
        if (a.isMicrosoft() && !a.isSessionValid())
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
        mw.overlay.toast("Selected " + a.username, false);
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

        TextField name = new TextField();
        name.setPromptText("Username (3–16 characters)");
        Label err = Components.label("", "row-desc");
        err.setStyle("-fx-text-fill: #ff6b6b;");
        Button add = Components.btn("Add", "btn-primary");
        HBox field = new HBox(8, name, add);
        HBox.setHgrow(name, Priority.ALWAYS);
        Runnable doAdd = () -> {
            String n = name.getText().trim();
            if (!n.matches("[A-Za-z0-9_]{3,16}")) {
                err.setText("Use 3–16 letters, numbers or underscores.");
                return;
            }
            mw.accounts.upsert(SavedAccount.offline(n), true);
            mw.overlay.closeModal();
            mw.notifyAccountChanged();
            refresh();
            mw.overlay.toast("Added offline account " + n, false);
        };
        add.setOnAction(e -> doAdd.run());
        name.setOnAction(e -> doAdd.run());

        VBox off = new VBox(10, Components.label("Offline account", "row-title"),
            Components.label("Singleplayer only • custom username", "row-desc"), field, err);
        off.getStyleClass().add("option-row");
        off.setStyle("-fx-cursor: default;");

        Button close = Components.btn("Close");
        close.setOnAction(e -> mw.overlay.closeModal());
        box.getChildren().addAll(Components.label("Add an account", "modal-title"), sub, ms, off,
            new HBox(Components.hSpacer(), close));
        mw.overlay.showModal(box, true);
        name.requestFocus();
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