package com.papia.ui.pages;

import com.papia.ui.Components;
import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.ArrayList;
import java.util.List;

public class LocalServerPage extends BasePage {

    private record ServerEntry(String name, String version, String motd, int port, boolean running) {}

    private final List<ServerEntry> servers = new ArrayList<>(List.of(
        new ServerEntry("My World", "1.21", "A Minecraft Server", 25565, false),
        new ServerEntry("Creative Build", "1.20.4", "Creative building server", 25566, false),
        new ServerEntry("SMP Server", "1.21", "Survival multiplayer", 25567, false)
    ));

    private VBox serverList;

    public LocalServerPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        VBox content = new VBox(16);
        content.setPadding(new Insets(28, 32, 28, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        VBox.setVgrow(content, Priority.ALWAYS);

        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        VBox titleBox = new VBox(2);
        titleBox.getChildren().addAll(pageTitle("Local Servers"), pageSub("Create and manage Minecraft servers on your machine"));

        Button createBtn = primaryBtn("+ New Server");
        createBtn.setOnAction(e -> showCreateDialog());
        header.getChildren().addAll(titleBox, hSpacer(), createBtn);

        HBox infoBar = new HBox(20);
        infoBar.setAlignment(Pos.CENTER_LEFT);
        infoBar.setPadding(new Insets(12, 16, 12, 16));
        infoBar.setStyle("-fx-background-color: rgba(139,92,246,0.06); -fx-background-radius: 10;" +
                         "-fx-border-color: rgba(139,92,246,0.12); -fx-border-radius: 10;");

        HBox stats = new HBox(24);
        stats.setAlignment(Pos.CENTER_LEFT);
        stats.getChildren().addAll(
            statItem("Total Servers", String.valueOf(servers.size()), "#8B5CF6"),
            statItem("Running", String.valueOf(servers.stream().filter(ServerEntry::running).count()), "#22c55e"),
            statItem("Stopped", String.valueOf(servers.stream().filter(s -> !s.running()).count()), "#7c7c9a")
        );
        infoBar.getChildren().add(stats);

        serverList = new VBox(10);
        refreshList();

        ScrollPane scroll = new ScrollPane(serverList);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        HBox footer = new HBox(12);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(8, 0, 0, 0));
        Label hint = new Label("Servers run locally on your machine. Port-forwarding needed for external players.");
        hint.setStyle("-fx-text-fill: #5a5a7a; -fx-font-size: 11px;");
        footer.getChildren().add(hint);

        content.getChildren().addAll(header, infoBar, scroll, footer);
        root = content;
        return root;
    }

    private void refreshList() {
        serverList.getChildren().clear();
        for (int i = 0; i < servers.size(); i++) {
            serverList.getChildren().add(serverCard(servers.get(i), i));
        }
        if (servers.isEmpty()) {
            Label empty = new Label("No servers yet. Click '+ New Server' to create one.");
            empty.setStyle("-fx-text-fill: #5a5a7a; -fx-font-size: 13px;");
            empty.setPadding(new Insets(40));
            serverList.setAlignment(Pos.CENTER);
            serverList.getChildren().add(empty);
        }
    }

    private HBox serverCard(ServerEntry server, int index) {
        HBox card = new HBox(16);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(16, 20, 16, 20));
        String borderColor = server.running ? "rgba(34,197,94,0.3)" : "rgba(255,255,255,0.06)";
        card.setStyle("-fx-background-color: rgba(255,255,255,0.02); -fx-background-radius: 12;" +
                      "-fx-border-color: " + borderColor + "; -fx-border-radius: 12;");

        Circle statusDot = new Circle(5, server.running ? Color.web("#22c55e") : Color.web("#4a4a6a"));

        VBox info = new VBox(3);
        HBox.setHgrow(info, Priority.ALWAYS);

        HBox nameRow = new HBox(8);
        nameRow.setAlignment(Pos.CENTER_LEFT);
        Label name = new Label(server.name);
        name.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 14px; -fx-font-weight: bold;");
        Label ver = new Label(server.version);
        ver.setStyle("-fx-text-fill: #a78bfa; -fx-font-size: 11px; -fx-background-color: rgba(139,92,246,0.12);" +
                     "-fx-padding: 1 6; -fx-background-radius: 6;");
        nameRow.getChildren().addAll(name, ver);

        Label motd = new Label(server.motd);
        motd.setStyle("-fx-text-fill: #7c7c9a; -fx-font-size: 11px;");

        Label port = new Label("Port: " + server.port);
        port.setStyle("-fx-text-fill: #5a5a7a; -fx-font-size: 10px;");

        info.getChildren().addAll(nameRow, motd, port);

        HBox actions = new HBox(8);
        actions.setAlignment(Pos.CENTER_RIGHT);

        if (server.running) {
            Button stopBtn = dangerBtn("Stop");
            stopBtn.setOnAction(e -> toggleServer(index));
            actions.getChildren().add(stopBtn);
        } else {
            Button startBtn = primaryBtn("Start");
            startBtn.setOnAction(e -> toggleServer(index));
            Button deleteBtn = ghostBtn("Delete");
            deleteBtn.setOnAction(e -> deleteServer(index));
            actions.getChildren().addAll(startBtn, deleteBtn);
        }

        card.getChildren().addAll(statusDot, info, actions);

        card.setOnMouseEntered(e -> card.setStyle("-fx-background-color: rgba(139,92,246,0.04); -fx-background-radius: 12;" +
                      "-fx-border-color: rgba(139,92,246,0.2); -fx-border-radius: 12;"));
        card.setOnMouseExited(e -> card.setStyle("-fx-background-color: rgba(255,255,255,0.02); -fx-background-radius: 12;" +
                      "-fx-border-color: " + borderColor + "; -fx-border-radius: 12;"));

        return card;
    }

    private void toggleServer(int index) {
        ServerEntry s = servers.get(index);
        servers.set(index, new ServerEntry(s.name, s.version, s.motd, s.port, !s.running));
        refreshList();
    }

    private void deleteServer(int index) {
        servers.remove(index);
        refreshList();
    }

    private void showCreateDialog() {
        mw.overlay.showModal(createDialog(), true);
    }

    private VBox createDialog() {
        VBox dialog = new VBox(14);
        dialog.setPadding(new Insets(24));
        dialog.setMaxWidth(420);
        dialog.setStyle("-fx-background-color: #0e0e1e; -fx-background-radius: 14;" +
                        "-fx-border-color: rgba(139,92,246,0.2); -fx-border-radius: 14;" +
                        "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.5), 30, 0, 0, 10);");

        Label title = new Label("Create Local Server");
        title.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 18px; -fx-font-weight: bold;");

        TextField nameField = styledField("Server Name");
        ComboBox<String> versionBox = new ComboBox<>();
        versionBox.getItems().addAll("1.21", "1.20.4", "1.20.2", "1.19.4");
        versionBox.setValue("1.21");
        versionBox.setStyle("-fx-background-color: #10102a; -fx-border-color: rgba(139,92,246,0.2);" +
                            "-fx-border-radius: 8; -fx-background-radius: 8;");
        versionBox.setMaxWidth(Double.MAX_VALUE);

        TextField motdField = styledField("Server MOTD");
        TextField portField = styledField("Port (default: 25565)");
        portField.setText("25565");

        HBox buttons = new HBox(10);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        Button cancel = ghostBtn("Cancel");
        cancel.setOnAction(e -> mw.overlay.closeTopmost());
        Button create = primaryBtn("Create");
        create.setOnAction(e -> {
            String n = nameField.getText().isBlank() ? "New Server" : nameField.getText();
            String m = motdField.getText().isBlank() ? "A Minecraft Server" : motdField.getText();
            int p;
            try { p = Integer.parseInt(portField.getText()); } catch (Exception ex) { p = 25565; }
            servers.add(new ServerEntry(n, versionBox.getValue(), m, p, false));
            refreshList();
            mw.overlay.closeTopmost();
        });
        buttons.getChildren().addAll(cancel, create);

        dialog.getChildren().addAll(title,
            fieldLabel("Name"), nameField,
            fieldLabel("Version"), versionBox,
            fieldLabel("MOTD"), motdField,
            fieldLabel("Port"), portField,
            buttons);
        return dialog;
    }

    private TextField styledField(String prompt) {
        TextField f = new TextField();
        f.setPromptText(prompt);
        f.setStyle("-fx-background-color: #10102a; -fx-text-fill: #eaeaf4;" +
                   "-fx-prompt-text-fill: #5a5a7a; -fx-border-color: rgba(139,92,246,0.2);" +
                   "-fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 8 12;");
        return f;
    }

    private Label fieldLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: #a8a8c8; -fx-font-size: 12px;");
        return l;
    }

    private VBox statItem(String label, String value, String color) {
        VBox v = new VBox(2);
        v.setAlignment(Pos.CENTER);
        Label val = new Label(value);
        val.setStyle("-fx-text-fill: " + color + "; -fx-font-size: 18px; -fx-font-weight: bold;");
        Label lbl = new Label(label);
        lbl.setStyle("-fx-text-fill: #7c7c9a; -fx-font-size: 11px;");
        v.getChildren().addAll(val, lbl);
        return v;
    }
}
