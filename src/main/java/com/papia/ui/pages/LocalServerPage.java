package com.papia.ui.pages;

import com.papia.manager.JavaManager;
import com.papia.manager.PaperServer;
import com.papia.ui.MainWindow;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.util.Duration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Local Paper servers, laid out like a hosting panel: a grid of server cards, and a detail
 * view with a live console, uptime and a file browser.
 *
 * <p>Everything shown comes from the real server: the console is its own stdout, the player
 * list is built from its join/leave lines, and the file browser reads the server folder.
 */
public class LocalServerPage extends BasePage {

    private static final String CARD =
        "-fx-background-color: linear-gradient(to bottom, #15102c, #0d0b1f);"
        + "-fx-background-radius: 14; -fx-border-color: rgba(255,255,255,0.07);"
        + "-fx-border-radius: 14; -fx-padding: 16;";
    private static final String CARD_HOVER =
        "-fx-background-color: linear-gradient(to bottom, #1d1540, #110e28);"
        + "-fx-background-radius: 14; -fx-border-color: #8b5cf6;"
        + "-fx-border-radius: 14; -fx-padding: 16;";

    private final List<PaperServer> servers = new ArrayList<>();
    private PaperServer current;

    private StackPane pageRoot;
    private VBox listView, detailView;
    private FlowPane cards;

    private TextArea consoleView;
    private TextField commandField;
    private Label detailName, detailStatus, detailAddress, detailUptime, detailPlayers;
    private Button startBtn, stopBtn, eulaBtn;

    private ListView<String> fileList;
    private Label pathLabel;
    private String cwd = "";
    private List<PaperServer.Entry> cwdEntries = List.of();

    private Timeline ticker;

    private static final String[] SECTIONS =
        { "Console", "Files", "Startup", "Backups", "Delete" };
    private final java.util.Map<String, Button> navButtons = new java.util.LinkedHashMap<>();
    private StackPane sectionBody;
    private String section = "Console";
    private Spinner<Integer> ramSpin, portSpin;
    private TextField argsField;
    private ListView<String> backupList;
    private List<Path> backupPaths = List.of();

    public LocalServerPage(MainWindow mw) { super(mw); }

    private Path serversRoot() { return mw.pm.getDataRoot().resolve("servers"); }

    @Override
    public Region build() {
        listView = buildList();
        detailView = buildDetail();
        detailView.setVisible(false);
        detailView.setManaged(false);

        pageRoot = new StackPane(listView, detailView);
        pageRoot.setStyle("-fx-background-color: #0a0a1a;");

        // one timer refreshes uptime, players and status while a server is open
        ticker = new Timeline(new KeyFrame(Duration.seconds(1), e -> tick()));
        ticker.setCycleCount(Animation.INDEFINITE);
        ticker.play();

        loadServers();
        root = pageRoot;
        return root;
    }

    // ── server grid ───────────────────────────────────────────────────────

    private VBox buildList() {
        Label title = pageTitle("Local Servers");
        Label subtitle = pageSub("Paper servers on this computer · play with friends on your network");
        Button create = primaryBtn("+ Create New Server");
        create.setOnAction(e -> createDialog());
        HBox header = new HBox(14, new VBox(2, title, subtitle), hSpacer(), create);
        header.setAlignment(Pos.CENTER_LEFT);

        cards = new FlowPane(14, 14);
        cards.setPrefWrapLength(900);

        ScrollPane sp = new ScrollPane(cards);
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        VBox.setVgrow(sp, Priority.ALWAYS);

        VBox box = new VBox(18, header, sp);
        box.setPadding(new Insets(28, 32, 28, 32));
        return box;
    }

    /** One box per server, the same card language as the Servers page. */
    private Region serverCard(PaperServer srv) {
        Label name = new Label(srv.name());
        name.setStyle("-fx-text-fill: white; -fx-font-size: 15px; -fx-font-weight: bold;");

        boolean up = srv.running();
        Region dot = new Region();
        dot.setPrefSize(9, 9);
        dot.setStyle("-fx-background-radius: 5; -fx-background-color: "
            + (up ? "#22c55e" : srv.installed() ? "#8b8b9a" : "#ef4444") + ";");
        Label state = new Label(up ? "Running" : srv.installed() ? "Stopped" : "Not installed");
        state.setStyle("-fx-text-fill: #a9a9c4; -fx-font-size: 11px;");
        HBox stateRow = new HBox(6, dot, state);
        stateRow.setAlignment(Pos.CENTER_LEFT);

        Label addr = new Label(PaperServer.lanAddress(srv.port()));
        addr.setStyle("-fx-text-fill: #c4a7ff; -fx-font-size: 11px;");

        Label players = new Label(up ? srv.players().size() + " online" : "—");
        players.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 11px;");

        VBox card = new VBox(8, name, stateRow, addr, players);
        card.setPrefWidth(250);
        card.setStyle(CARD);
        card.setOnMouseEntered(e -> card.setStyle(CARD_HOVER));
        card.setOnMouseExited(e -> card.setStyle(CARD));
        card.setOnMouseClicked(e -> openServer(srv));
        card.setCursor(javafx.scene.Cursor.HAND);
        return card;
    }

    private void loadServers() {
        servers.clear();
        try {
            Path rootDir = serversRoot();
            if (Files.isDirectory(rootDir)) {
                try (var s = Files.list(rootDir)) {
                    s.filter(Files::isDirectory).forEach(d ->
                        servers.add(new PaperServer(d, d.getFileName().toString())));
                }
            }
        } catch (Exception ignored) { }
        renderCards();
    }

    private void renderCards() {
        cards.getChildren().clear();
        if (servers.isEmpty()) {
            VBox empty = new VBox(8);
            empty.setAlignment(Pos.CENTER);
            empty.setPadding(new Insets(46));
            empty.setPrefWidth(520);
            empty.setStyle("-fx-background-color: rgba(255,255,255,0.02); -fx-background-radius: 14;"
                + "-fx-border-color: rgba(255,255,255,0.06); -fx-border-radius: 14;");
            Label h = new Label("No local servers yet");
            h.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 16px; -fx-font-weight: bold;");
            Label d = new Label("Create one and ORPHIX downloads Paper from papermc.io.");
            d.setStyle("-fx-text-fill: #85859c; -fx-font-size: 12px;");
            empty.getChildren().addAll(h, d);
            cards.getChildren().add(empty);
            return;
        }
        servers.forEach(s -> cards.getChildren().add(serverCard(s)));
    }

    // ── detail: console, stats, files ─────────────────────────────────────

    private VBox buildDetail() {
        Button back = ghostBtn("← All servers");
        back.setOnAction(e -> showList());

        detailName = new Label("");
        detailName.setStyle("-fx-text-fill: white; -fx-font-size: 20px; -fx-font-weight: 800;");
        detailStatus = stat("");
        HBox titleRow = new HBox(14, back, new VBox(2, detailName, detailStatus));
        titleRow.setAlignment(Pos.CENTER_LEFT);

        startBtn = primaryBtn("Start");
        stopBtn = ghostBtn("Stop");
        Button restart = ghostBtn("Restart");
        eulaBtn = ghostBtn("Accept EULA");
        startBtn.setOnAction(e -> startCurrent());
        stopBtn.setOnAction(e -> async(() -> current.stop()));
        restart.setOnAction(e -> async(() -> { current.stop(); Platform.runLater(this::startCurrent); }));
        eulaBtn.setOnAction(e -> acceptEula());
        Button kill = ghostBtn("Kill");
        kill.setOnAction(e -> killCurrent());
        HBox controls = new HBox(8, startBtn, stopBtn, restart, kill, eulaBtn);
        controls.setAlignment(Pos.CENTER_RIGHT);
        HBox header = new HBox(12, titleRow, hSpacer(), controls);
        header.setAlignment(Pos.CENTER_LEFT);

        detailUptime  = statTile("UPTIME", "—");
        detailAddress = statTile("LAN ADDRESS", "—");
        detailPlayers = statTile("PLAYERS", "—");
        HBox stats = new HBox(12,
            tile("UPTIME", detailUptime), tile("LAN ADDRESS", detailAddress),
            tile("PLAYERS", detailPlayers));

        sectionBody = new StackPane(consolePane(), filesPane(), startupPane(), backupsPane(), deletePane());
        VBox.setVgrow(sectionBody, Priority.ALWAYS);

        VBox nav = new VBox(6);
        nav.setPrefWidth(150);
        for (String item : SECTIONS) nav.getChildren().add(navButton(item));

        HBox body = new HBox(16, nav, sectionBody);
        HBox.setHgrow(sectionBody, Priority.ALWAYS);
        VBox.setVgrow(body, Priority.ALWAYS);

        VBox box = new VBox(16, header, stats, body);
        box.setPadding(new Insets(28, 32, 28, 32));
        return box;
    }

    private Button navButton(String name) {
        Button b = new Button(name);
        b.setMaxWidth(Double.MAX_VALUE);
        b.setAlignment(Pos.CENTER_LEFT);
        b.setOnAction(e -> showSection(name));
        navButtons.put(name, b);
        styleNav(b, name.equals(section));
        return b;
    }

    private void styleNav(Button b, boolean active) {
        b.setStyle(active
            ? "-fx-background-color: linear-gradient(to right, #8b5cf6, #6d3fd4);"
              + "-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 12px;"
              + "-fx-background-radius: 10; -fx-padding: 10 14 10 14; -fx-cursor: hand;"
            : "-fx-background-color: rgba(255,255,255,0.04); -fx-text-fill: #c4c4da;"
              + "-fx-font-size: 12px; -fx-background-radius: 10; -fx-padding: 10 14 10 14;"
              + "-fx-cursor: hand;");
    }

    private void showSection(String name) {
        section = name;
        navButtons.forEach((k, b) -> styleNav(b, k.equals(name)));
        for (var node : sectionBody.getChildren()) {
            boolean on = name.equals(node.getUserData());
            node.setVisible(on);
            node.setManaged(on);
        }
        if ("Files".equals(name)) refreshFiles();
        if ("Backups".equals(name)) refreshBackups();
        if ("Startup".equals(name)) loadStartup();
    }

    private Label stat(String s) {
        Label l = new Label(s);
        l.setStyle("-fx-text-fill: #a9a9c4; -fx-font-size: 12px;");
        return l;
    }

    private Label statTile(String caption, String value) {
        Label l = new Label(value);
        l.setStyle("-fx-text-fill: white; -fx-font-size: 15px; -fx-font-weight: bold;");
        return l;
    }

    private VBox tile(String caption, Label value) {
        Label c = new Label(caption);
        c.setStyle("-fx-text-fill: #7a7a95; -fx-font-size: 10px; -fx-font-weight: bold;");
        VBox v = new VBox(4, c, value);
        v.setPadding(new Insets(12, 18, 12, 18));
        v.setStyle("-fx-background-color: rgba(255,255,255,0.03); -fx-background-radius: 12;"
            + "-fx-border-color: rgba(255,255,255,0.06); -fx-border-radius: 12;");
        HBox.setHgrow(v, Priority.ALWAYS);
        v.setMaxWidth(Double.MAX_VALUE);
        return v;
    }

    private Region consolePane() {
        consoleView = new TextArea();
        consoleView.setEditable(false);
        consoleView.setStyle("-fx-control-inner-background: #07070f; -fx-text-fill: #cfd0e0;"
            + "-fx-font-family: 'Consolas','monospace'; -fx-font-size: 11px;"
            + "-fx-background-radius: 10;");
        VBox.setVgrow(consoleView, Priority.ALWAYS);

        commandField = new TextField();
        commandField.setPromptText("Type a command and press Enter — e.g. op YourName");
        commandField.setStyle("-fx-background-color: #12121f; -fx-text-fill: #e8e8ec;"
            + "-fx-prompt-text-fill: #6b6b80; -fx-background-radius: 10; -fx-padding: 9 12 9 12;");
        commandField.setOnKeyPressed(ev -> {
            if (ev.getCode() != KeyCode.ENTER || current == null) return;
            String cmd = commandField.getText().trim();
            if (cmd.isEmpty()) return;
            current.send(cmd);
            commandField.clear();
        });

        VBox v = new VBox(10, consoleView, commandField);
        v.setUserData("Console");
        return v;
    }

    private Region filesPane() {
        pathLabel = new Label("/");
        pathLabel.setStyle("-fx-text-fill: #c4a7ff; -fx-font-size: 12px; -fx-font-weight: bold;");

        Button up = ghostBtn("Up");
        Button importBtn = ghostBtn("Import...");
        Button exportBtn = ghostBtn("Export...");
        Button deleteBtn = ghostBtn("Delete");
        Button refresh = ghostBtn("Refresh");
        Button openFolder = ghostBtn("Open in Explorer");

        up.setOnAction(e -> {
            int i = cwd.lastIndexOf('/');
            cwd = i <= 0 ? "" : cwd.substring(0, i);
            refreshFiles();
        });
        importBtn.setOnAction(e -> importFile());
        exportBtn.setOnAction(e -> exportSelected());
        deleteBtn.setOnAction(e -> deleteSelected());
        refresh.setOnAction(e -> refreshFiles());
        openFolder.setOnAction(e -> openFolder());

        HBox bar = new HBox(8, up, importBtn, exportBtn, deleteBtn, refresh, hSpacer(), openFolder);
        bar.setAlignment(Pos.CENTER_LEFT);

        fileList = new ListView<>();
        fileList.setStyle("-fx-control-inner-background: #0c0c18; -fx-background-color: #0c0c18;");
        fileList.setOnMouseClicked(ev -> {
            if (ev.getClickCount() < 2) return;
            int i = fileList.getSelectionModel().getSelectedIndex();
            if (i < 0 || i >= cwdEntries.size()) return;
            PaperServer.Entry entry = cwdEntries.get(i);
            if (entry.directory()) {
                cwd = cwd.isEmpty() ? entry.name() : cwd + "/" + entry.name();
                refreshFiles();
            }
        });
        VBox.setVgrow(fileList, Priority.ALWAYS);

        Button newFolder = ghostBtn("New Folder");
        Button newFile = ghostBtn("New File");
        Button rename = ghostBtn("Rename");
        newFolder.setOnAction(e -> createEntry(true));
        newFile.setOnAction(e -> createEntry(false));
        rename.setOnAction(e -> renameSelected());
        bar.getChildren().addAll(newFolder, newFile, rename);

        VBox v = new VBox(10, pathLabel, bar, fileList);
        v.setUserData("Files");
        return v;
    }

    private Region startupPane() {
        ramSpin = new Spinner<>(512, 32768, 2048, 256);
        portSpin = new Spinner<>(1024, 65535, 25565, 1);
        argsField = new TextField();
        argsField.setPromptText("Extra JVM arguments (optional)");

        Button save = primaryBtn("Save startup settings");
        save.setOnAction(e -> saveStartup());

        GridPane g = new GridPane();
        g.setHgap(12); g.setVgap(12);
        g.addRow(0, label("RAM (MB)"), ramSpin);
        g.addRow(1, label("Port"), portSpin);
        g.addRow(2, label("JVM arguments"), argsField);

        Label note = stat("Changes apply the next time the server starts.");
        VBox v = new VBox(14, g, save, note);
        v.setUserData("Startup");
        return v;
    }

    private Region backupsPane() {
        backupList = new ListView<>();
        backupList.setStyle("-fx-control-inner-background: #0c0c18; -fx-background-color: #0c0c18;");
        VBox.setVgrow(backupList, Priority.ALWAYS);

        Button create = primaryBtn("Create backup now");
        Button restore = ghostBtn("Restore selected");
        Button refresh = ghostBtn("Refresh");
        create.setOnAction(e -> createBackup());
        restore.setOnAction(e -> restoreBackup());
        refresh.setOnAction(e -> refreshBackups());
        HBox bar = new HBox(8, create, restore, refresh);

        Label note = stat("Backups are zip archives kept beside the server folder. "
            + "Restoring takes a fresh backup of the current state first.");
        note.setWrapText(true);

        VBox v = new VBox(12, bar, backupList, note);
        v.setUserData("Backups");
        return v;
    }

    private Region deletePane() {
        Button forget = ghostBtn("Remove from ORPHIX");
        Button wipe = new Button("Delete server data");
        wipe.setStyle("-fx-background-color: #b91c1c; -fx-text-fill: white; -fx-font-weight: bold;"
            + "-fx-background-radius: 10; -fx-padding: 10 16 10 16; -fx-cursor: hand;");
        forget.setOnAction(e -> mw.overlay.toast(
            "ORPHIX lists every folder under servers/, so removing the record alone is not "
            + "possible yet — move the folder out of servers/ to hide it.", true));
        wipe.setOnAction(e -> deleteServerData());

        Label a = stat("Remove from ORPHIX: forgets the server here and leaves every file on disk.");
        Label b = stat("Delete server data: erases the server folder, worlds included. "
            + "ORPHIX offers to back it up first.");
        a.setWrapText(true); b.setWrapText(true);

        VBox v = new VBox(12, a, forget, new Separator(), b, wipe);
        v.setUserData("Delete");
        return v;
    }

    private Label label(String s) {
        Label l = new Label(s);
        l.setStyle("-fx-text-fill: #c9c9dd; -fx-font-size: 12px;");
        return l;
    }

    // ── navigation ────────────────────────────────────────────────────────

    private void openServer(PaperServer srv) {
        current = srv;
        cwd = "";
        detailName.setText(srv.name());
        consoleView.setText(String.join("\n", srv.console()));
        consoleView.positionCaret(consoleView.getText().length());
        refreshDetail();
        showSection("Console");
        listView.setVisible(false); listView.setManaged(false);
        detailView.setVisible(true); detailView.setManaged(true);
    }

    private void showList() {
        current = null;
        detailView.setVisible(false); detailView.setManaged(false);
        listView.setVisible(true); listView.setManaged(true);
        renderCards();
    }

    /** Keeps uptime, players and the status line moving while a server is open. */
    private void tick() {
        if (current == null || !detailView.isVisible()) return;
        refreshDetail();
    }

    private void refreshDetail() {
        if (current == null) return;
        boolean up = current.running();
        startBtn.setDisable(up);
        stopBtn.setDisable(!up);
        eulaBtn.setDisable(current.eulaAccepted());

        detailStatus.setText((up ? "Running" : current.installed() ? "Stopped" : "Not installed")
            + (current.eulaAccepted() ? "" : "  ·  EULA not accepted"));
        detailAddress.setText(PaperServer.lanAddress(current.port()));
        detailPlayers.setText(up
            ? (current.players().isEmpty() ? "0 online" : String.join(", ", current.players()))
            : "—");

        var d = current.uptime();
        detailUptime.setText(up
            ? String.format("%dh %02dm %02ds", d.toHours(), d.toMinutesPart(), d.toSecondsPart())
            : "—");
    }

    private void refreshFiles() {
        if (current == null) return;
        pathLabel.setText("/" + cwd);
        try {
            cwdEntries = current.list(cwd);
            List<String> rows = new ArrayList<>();
            for (PaperServer.Entry e : cwdEntries) {
                rows.add(e.directory()
                    ? "[DIR]  " + e.name()
                    : String.format("       %-40s %s", e.name(), humanSize(e.size())));
            }
            fileList.setItems(FXCollections.observableArrayList(rows));
        } catch (Exception e) {
            fileList.setItems(FXCollections.observableArrayList("Could not read: " + e.getMessage()));
        }
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format("%.1f MB", bytes / 1024.0 / 1024.0);
    }

    // ── actions ───────────────────────────────────────────────────────────

    private void startCurrent() {
        if (current == null) return;
        PaperServer srv = current;
        Thread.ofVirtual().start(() -> {
            try {
                String java = new JavaManager(mw.pm.getRuntimeDir())
                    .ensureJava(21, msg -> Platform.runLater(() -> detailStatus.setText(msg)));
                srv.start(java, 2048, line -> Platform.runLater(() -> {
                    if (srv == current) consoleView.appendText(line + "\n");
                }));
                Platform.runLater(this::refreshDetail);
            } catch (Exception e) {
                Platform.runLater(() -> {
                    detailStatus.setText("Could not start: " + e.getMessage());
                    mw.overlay.toast("Server did not start: " + e.getMessage(), true);
                });
            }
        });
    }

    private void acceptEula() {
        if (current == null) return;
        Alert a = new Alert(Alert.AlertType.CONFIRMATION,
            "Running a Minecraft server requires accepting Mojang's EULA "
            + "(https://aka.ms/MinecraftEULA). Accept it for this server?",
            ButtonType.YES, ButtonType.NO);
        a.setHeaderText("Minecraft EULA");
        if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        try { current.acceptEula(); refreshDetail(); }
        catch (Exception e) { mw.overlay.toast("Could not write eula.txt: " + e.getMessage(), true); }
    }

    private void importFile() {
        if (current == null) return;
        FileChooser fc = new FileChooser();
        fc.setTitle("Import into /" + cwd);
        var f = fc.showOpenDialog(root.getScene().getWindow());
        if (f == null) return;
        try {
            current.importFile(f.toPath(), cwd);
            refreshFiles();
            mw.overlay.toast("Imported " + f.getName(), false);
        } catch (Exception e) {
            mw.overlay.toast("Import failed: " + e.getMessage(), true);
        }
    }

    private void exportSelected() {
        PaperServer.Entry sel = selected();
        if (sel == null || sel.directory()) {
            mw.overlay.toast("Pick a file to export.", true);
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("Export " + sel.name());
        fc.setInitialFileName(sel.name());
        var dest = fc.showSaveDialog(root.getScene().getWindow());
        if (dest == null) return;
        try {
            current.export(cwd.isEmpty() ? sel.name() : cwd + "/" + sel.name(), dest.toPath());
            mw.overlay.toast("Exported to " + dest.getName(), false);
        } catch (Exception e) {
            mw.overlay.toast("Export failed: " + e.getMessage(), true);
        }
    }

    private void deleteSelected() {
        PaperServer.Entry sel = selected();
        if (sel == null) return;
        Alert a = new Alert(Alert.AlertType.CONFIRMATION,
            "Delete " + sel.name() + (sel.directory() ? " and everything in it?" : "?"),
            ButtonType.YES, ButtonType.NO);
        a.setHeaderText("Delete from the server folder");
        if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        try {
            current.delete(cwd.isEmpty() ? sel.name() : cwd + "/" + sel.name());
            refreshFiles();
        } catch (Exception e) {
            mw.overlay.toast("Delete failed: " + e.getMessage(), true);
        }
    }

    private PaperServer.Entry selected() {
        int i = fileList.getSelectionModel().getSelectedIndex();
        return i >= 0 && i < cwdEntries.size() ? cwdEntries.get(i) : null;
    }

    private void openFolder() {
        if (current == null) return;
        try {
            new ProcessBuilder("explorer.exe",
                current.dir().resolve(cwd.replace('/', '\\')).toString()).start();
        } catch (Exception e) {
            mw.overlay.toast("Could not open the folder: " + e.getMessage(), true);
        }
    }

    private void async(Runnable task) {
        if (current == null) return;
        Thread.ofVirtual().start(() -> {
            try { task.run(); } catch (Exception ignored) { }
            Platform.runLater(this::refreshDetail);
        });
    }

    private void killCurrent() {
        if (current == null || !current.running()) return;
        Alert a = new Alert(Alert.AlertType.WARNING,
            "Kill forcibly terminates the server process. Anything it has not already written "
            + "— including recent world changes — is lost. Use Stop for a clean shutdown.\n\n"
            + "Kill " + current.name() + " anyway?",
            ButtonType.YES, ButtonType.NO);
        a.setHeaderText("Force-terminate the server");
        if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        current.kill();
        refreshDetail();
    }

    private void createEntry(boolean folder) {
        if (current == null) return;
        TextInputDialog d = new TextInputDialog(folder ? "new-folder" : "new-file.txt");
        d.setHeaderText("Create a new " + (folder ? "folder" : "file") + " in /" + cwd);
        d.setTitle(folder ? "New Folder" : "New File");
        String name = d.showAndWait().orElse("").trim();
        if (name.isEmpty()) return;
        try {
            if (folder) current.createFolder(cwd, name); else current.createFile(cwd, name);
            refreshFiles();
        } catch (Exception e) {
            mw.overlay.toast("Could not create it: " + e.getMessage(), true);
        }
    }

    private void renameSelected() {
        PaperServer.Entry sel = selected();
        if (sel == null || current == null) return;
        TextInputDialog d = new TextInputDialog(sel.name());
        d.setHeaderText("Rename " + sel.name());
        d.setTitle("Rename");
        String name = d.showAndWait().orElse("").trim();
        if (name.isEmpty() || name.equals(sel.name())) return;
        try {
            current.rename(cwd, sel.name(), name);
            refreshFiles();
        } catch (Exception e) {
            mw.overlay.toast("Rename failed: " + e.getMessage(), true);
        }
    }

    private void loadStartup() {
        if (current == null) return;
        var st = current.startup();
        ramSpin.getValueFactory().setValue(st.ramMb());
        portSpin.getValueFactory().setValue(st.port());
        argsField.setText(st.javaArgs());
    }

    private void saveStartup() {
        if (current == null) return;
        try {
            current.saveStartup(new PaperServer.Startup(
                ramSpin.getValue(), portSpin.getValue(), argsField.getText()));
            mw.overlay.toast("Saved. They apply at the next start.", false);
            refreshDetail();
        } catch (Exception e) {
            mw.overlay.toast("Could not save: " + e.getMessage(), true);
        }
    }

    private void refreshBackups() {
        if (current == null) return;
        try {
            backupPaths = current.backups();
            backupList.setItems(FXCollections.observableArrayList(
                backupPaths.stream().map(b -> {
                    try {
                        return b.getFileName() + "   (" + humanSize(Files.size(b)) + ")";
                    } catch (Exception e) {
                        return b.getFileName().toString();
                    }
                }).toList()));
        } catch (Exception e) {
            backupList.setItems(FXCollections.observableArrayList("Could not list: " + e.getMessage()));
        }
    }

    private void createBackup() {
        if (current == null) return;
        PaperServer srv = current;
        if (srv.running())
            mw.overlay.toast("The server is running — the backup may catch it mid-write.", true);
        Thread.ofVirtual().start(() -> {
            try {
                srv.backup(msg -> Platform.runLater(() -> mw.overlay.toast(msg, false)));
                Platform.runLater(this::refreshBackups);
            } catch (Exception e) {
                Platform.runLater(() -> mw.overlay.toast("Backup failed: " + e.getMessage(), true));
            }
        });
    }

    private void restoreBackup() {
        int i = backupList.getSelectionModel().getSelectedIndex();
        if (current == null || i < 0 || i >= backupPaths.size()) return;
        Path zip = backupPaths.get(i);
        Alert a = new Alert(Alert.AlertType.CONFIRMATION,
            "Restore " + zip.getFileName() + " over " + current.name() + "?\n\n"
            + "The current state is backed up first, so this can be undone.",
            ButtonType.YES, ButtonType.NO);
        a.setHeaderText("Restore backup");
        if (a.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        PaperServer srv = current;
        Thread.ofVirtual().start(() -> {
            try {
                srv.restore(zip, msg -> Platform.runLater(() -> mw.overlay.toast(msg, false)));
                Platform.runLater(() -> { refreshFiles(); refreshBackups(); });
            } catch (Exception e) {
                Platform.runLater(() -> mw.overlay.toast("Restore failed: " + e.getMessage(), true));
            }
        });
    }

    private void deleteServerData() {
        if (current == null) return;
        PaperServer srv = current;
        if (srv.running()) {
            mw.overlay.toast("Stop the server before deleting its data.", true);
            return;
        }
        Alert a = new Alert(Alert.AlertType.CONFIRMATION,
            "This erases " + srv.dir() + " and everything in it, worlds included.\n\n"
            + "Yes = back it up first, then delete.\nNo = delete without a backup.\n"
            + "Cancel = keep everything.",
            ButtonType.YES, ButtonType.NO, ButtonType.CANCEL);
        a.setHeaderText("Delete " + srv.name() + " and all its data?");
        ButtonType choice = a.showAndWait().orElse(ButtonType.CANCEL);
        if (choice == ButtonType.CANCEL) return;
        boolean withBackup = choice == ButtonType.YES;

        Thread.ofVirtual().start(() -> {
            try {
                if (withBackup) srv.backup(msg -> Platform.runLater(() -> mw.overlay.toast(msg, false)));
                // release every handle first, or Windows refuses to delete the jar and worlds
                srv.releaseForDeletion();
                srv.delete("");
                Files.deleteIfExists(srv.dir());
                Platform.runLater(() -> {
                    mw.overlay.toast(srv.name() + " deleted."
                        + (withBackup ? " A backup was kept." : ""), false);
                    showList();
                    loadServers();
                });
            } catch (Exception e) {
                Platform.runLater(() -> mw.overlay.toast("Delete failed: " + e.getMessage(), true));
            }
        });
    }

    private void createDialog() {
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle("New Paper server");
        d.setHeaderText("ORPHIX downloads Paper from papermc.io and sets it up here.");

        TextField name = new TextField("My Server");
        ComboBox<String> version = new ComboBox<>();
        version.setPromptText("Loading versions...");
        Spinner<Integer> ram = new Spinner<>(1024, 16384, 2048, 512);
        Spinner<Integer> port = new Spinner<>(1024, 65535, 25565, 1);

        GridPane g = new GridPane();
        g.setHgap(10); g.setVgap(10); g.setPadding(new Insets(12));
        g.addRow(0, new Label("Name"), name);
        g.addRow(1, new Label("Minecraft version"), version);
        g.addRow(2, new Label("RAM (MB)"), ram);
        g.addRow(3, new Label("Port"), port);
        d.getDialogPane().setContent(g);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        Thread.ofVirtual().start(() -> {
            try {
                List<String> vs = PaperServer.availableVersions();
                Platform.runLater(() -> {
                    version.setItems(FXCollections.observableArrayList(vs));
                    if (!vs.isEmpty()) version.getSelectionModel().select(0);
                });
            } catch (Exception e) {
                Platform.runLater(() -> version.setPromptText("Could not reach papermc.io"));
            }
        });

        if (d.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        String mc = version.getValue();
        if (mc == null || mc.isBlank()) {
            mw.overlay.toast("Pick a Minecraft version first.", true);
            return;
        }
        String folderName = name.getText().trim().replaceAll("[^A-Za-z0-9 _-]", "");
        if (folderName.isEmpty()) folderName = "Server";

        PaperServer srv = new PaperServer(serversRoot().resolve(folderName), folderName);
        int ramMb = ram.getValue(), p = port.getValue();
        Thread.ofVirtual().start(() -> {
            try {
                srv.install(mc, ramMb, p, msg -> Platform.runLater(() -> mw.overlay.toast(msg, false)));
                Platform.runLater(() -> {
                    loadServers();
                    mw.overlay.toast("Paper " + mc + " installed. Accept the EULA, then Start.", false);
                });
            } catch (Exception e) {
                Platform.runLater(() ->
                    mw.overlay.toast("Paper install failed: " + e.getMessage(), true));
            }
        });
    }
}
