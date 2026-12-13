package com.papia.ui.pages;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.papia.ui.CardAnimations;
import com.papia.ui.MainWindow;
import com.papia.util.ServerPinger;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;

import java.io.ByteArrayInputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Saved multiplayer servers with live status; Join launches the selected profile into the server. */
public class ServersPage extends BasePage {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Persisted entry (servers.json in the launcher data folder). */
    public static final class Saved {
        String name = "";
        String address = "";
        Saved() {}
        Saved(String name, String address) { this.name = name; this.address = address; }
    }

    private final List<Saved> servers = new ArrayList<>();
    private VBox list;
    private TextField nameField, addressField;
    private Label formError;
    private int pingRound;

    public ServersPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        Label title = pageTitle("Servers");
        Label sub = pageSub("Save your favourite servers and join them with the selected profile");
        Button refresh = ghostBtn("Refresh");
        refresh.setOnAction(e -> render(true));
        HBox header = new HBox(12, new VBox(2, title, sub), hSpacer(), refresh);
        header.setAlignment(Pos.CENTER_LEFT);

        nameField = field("Server name", 200);
        addressField = field("Address, e.g. play.example.net or 192.168.1.5:25565", 340);
        HBox.setHgrow(addressField, Priority.ALWAYS);
        Button add = primaryBtn("Add server");
        add.setOnAction(e -> addServer());
        addressField.setOnAction(e -> addServer());
        formError = new Label();
        formError.setStyle("-fx-text-fill: #ff6b6b; -fx-font-size: 12px;");
        HBox form = new HBox(10, nameField, addressField, add);
        form.setAlignment(Pos.CENTER_LEFT);
        VBox formCard = new VBox(8, form, formError);
        formCard.setPadding(new Insets(14, 16, 14, 16));
        formCard.setStyle("-fx-background-color: #10102a; -fx-background-radius: 12;" +
                          "-fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 12;");

        list = new VBox(10);

        VBox content = new VBox(18, header, formCard, list);
        content.setPadding(new Insets(28, 32, 32, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setStyle("-fx-background: #0a0a1a; -fx-background-color: #0a0a1a;");
        load();
        root = sp;
        return root;
    }

    @Override
    public void onShow() { render(true); }

    // ── data ──────────────────────────────────────────────────────────────

    private Path file() { return mw.pm.getDataRoot().resolve("servers.json"); }

    private void load() {
        servers.clear();
        if (!Files.exists(file())) return;
        try (Reader r = Files.newBufferedReader(file())) {
            List<Saved> l = GSON.fromJson(r, new TypeToken<List<Saved>>() {}.getType());
            if (l != null) servers.addAll(l);
        } catch (Exception e) {
            System.err.println("[ServersPage] Could not read servers.json: " + e);
        }
    }

    private void save() {
        try {
            Files.createDirectories(file().getParent());
            try (Writer w = Files.newBufferedWriter(file())) { GSON.toJson(servers, w); }
        } catch (Exception e) {
            mw.overlay.toast("Could not save servers: " + e.getMessage(), true);
        }
    }

    private void addServer() {
        String address = addressField.getText() == null ? "" : addressField.getText().trim();
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (address.isEmpty()) { formError.setText("Enter the server address."); return; }
        try {
            ServerPinger.Address a = ServerPinger.parse(address);
            if (a.host().isBlank() || a.port() < 1 || a.port() > 65535) throw new IllegalArgumentException();
        } catch (Exception e) {
            formError.setText("That doesn't look like a server address.");
            return;
        }
        for (Saved s : servers)
            if (s.address.equalsIgnoreCase(address)) { formError.setText("This server is already saved."); return; }
        servers.add(new Saved(name.isEmpty() ? address : name, address));
        save();
        formError.setText("");
        nameField.clear();
        addressField.clear();
        render(true);
    }

    // ── view ──────────────────────────────────────────────────────────────

    private void render(boolean ping) {
        list.getChildren().clear();
        if (servers.isEmpty()) {
            Label h = new Label("No servers yet");
            h.setStyle("-fx-text-fill: #e8e8ec; -fx-font-size: 15px; -fx-font-weight: bold;");
            Label s = new Label("Add a server above to see who's online and join it in one click.");
            s.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
            VBox empty = new VBox(6, h, s);
            empty.setAlignment(Pos.CENTER);
            empty.setPadding(new Insets(40));
            list.getChildren().add(empty);
            return;
        }
        int round = ++pingRound;
        int i = 0;
        for (Saved s : servers) {
            HBox row = serverRow(s, round, ping);
            list.getChildren().add(row);
            CardAnimations.animateIn(row, i++);
        }
    }

    private HBox serverRow(Saved s, int round, boolean ping) {
        StackPane icon = new StackPane();
        icon.setMinSize(52, 52);
        icon.setMaxSize(52, 52);
        icon.setStyle("-fx-background-color: linear-gradient(to bottom, #1e1e26, #18181e); -fx-background-radius: 12;"
            + "-fx-border-color: rgba(255,255,255,0.06); -fx-border-radius: 12;");
        Label letter = new Label(s.name.isEmpty() ? "?" : s.name.substring(0, 1).toUpperCase());
        letter.setStyle("-fx-text-fill: #a78bfa; -fx-font-size: 20px; -fx-font-weight: bold;");
        icon.getChildren().add(letter);

        Label statusDot = new Label("●");
        statusDot.setStyle("-fx-text-fill: #4a4a58; -fx-font-size: 8px;");

        Label name = new Label(s.name);
        name.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: bold;");
        Label addr = new Label(s.address);
        addr.setStyle("-fx-text-fill: #5a5a68; -fx-font-size: 11px;");
        Label motd = new Label(ping ? "Pinging..." : "");
        motd.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        motd.setMaxWidth(520);
        HBox nameRow = new HBox(6, statusDot, name, addr);
        nameRow.setAlignment(Pos.CENTER_LEFT);
        VBox info = new VBox(3, nameRow, motd);
        HBox.setHgrow(info, Priority.ALWAYS);
        info.setMinWidth(0);

        Label players = new Label("");
        players.setStyle("-fx-text-fill: #e8e8ec; -fx-font-size: 13px; -fx-font-weight: bold;");
        Label meta = new Label("");
        meta.setStyle("-fx-text-fill: #5a5a68; -fx-font-size: 11px;");
        VBox stats = new VBox(2, players, meta);
        stats.setAlignment(Pos.CENTER_RIGHT);
        stats.setMinWidth(120);

        Button join = primaryBtn("Join");
        join.setOnAction(e -> mw.requestLaunch(s.address));
        Button remove = dangerBtn("Remove");
        remove.setOnAction(e -> mw.overlay.confirm("Remove server", "Remove " + s.name + " from your list?",
            "Remove", true, () -> { servers.remove(s); save(); render(false); }));
        HBox actions = new HBox(8, join, remove);
        actions.setAlignment(Pos.CENTER_RIGHT);
        actions.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);

        HBox row = new HBox(14, icon, info, stats, actions);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(12, 16, 12, 12));
        row.setStyle("-fx-background-color: linear-gradient(to right, #0e0e1e, #0a0a1a); -fx-background-radius: 12;"
            + "-fx-border-color: rgba(255,255,255,0.05); -fx-border-radius: 12;");

        if (ping) {
            Thread.ofVirtual().start(() -> {
                try {
                    ServerPinger.Status st = ServerPinger.ping(s.address, 5000);
                    Platform.runLater(() -> {
                        if (round != pingRound) return;
                        statusDot.setStyle("-fx-text-fill: #4ade80; -fx-font-size: 8px;");
                        motd.setText(st.motd().isBlank() ? "A Minecraft server" : st.motd().replace('\n', ' '));
                        players.setText(st.online() + " / " + st.max() + " online");
                        meta.setText((st.pingMs() >= 0 ? st.pingMs() + " ms  ·  " : "") + st.version());
                        if (st.favicon() != null) {
                            ImageView iv = new ImageView(new Image(new ByteArrayInputStream(st.favicon()), 52, 52, true, false));
                            iv.setStyle("-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.3), 4, 0, 0, 0);");
                            icon.getChildren().setAll(iv);
                        }
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        if (round != pingRound) return;
                        statusDot.setStyle("-fx-text-fill: #ff6b6b; -fx-font-size: 8px;");
                        motd.setText("Can't reach this server");
                        motd.setStyle("-fx-text-fill: #ff8a8a; -fx-font-size: 12px;");
                        players.setText("Offline");
                        players.setStyle("-fx-text-fill: #ff8a8a; -fx-font-size: 13px; -fx-font-weight: bold;");
                    });
                }
            });
        }
        return row;
    }

    private TextField field(String prompt, double width) {
        TextField tf = new TextField();
        tf.setPromptText(prompt);
        tf.setPrefWidth(width);
        tf.setStyle("-fx-background-color: #12122a; -fx-text-fill: #e8e8ec; -fx-prompt-text-fill: #5f5f6c;" +
                    "-fx-border-color: #2a2a30; -fx-border-radius: 8; -fx-background-radius: 8;" +
                    "-fx-font-size: 13px; -fx-padding: 9 12;");
        return tf;
    }
}
