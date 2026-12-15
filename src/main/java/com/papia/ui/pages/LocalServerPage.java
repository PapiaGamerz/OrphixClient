package com.papia.ui.pages;

import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.*;

/** Honest empty state until the launcher has a real Paper server lifecycle manager. */
public class LocalServerPage extends BasePage {
    public LocalServerPage(MainWindow mw) { super(mw); }

    @Override public Region build() {
        VBox content = new VBox(18);
        content.setPadding(new Insets(28, 32, 28, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        Label title = pageTitle("Local Servers");
        Label subtitle = pageSub("Create and manage Paper servers on this computer");
        Button create = primaryBtn("+ Create New Server");
        create.setOnAction(e -> mw.overlay.toast(
            "Paper server installation is not implemented yet. No server was created.", true));
        HBox header = new HBox(14, new VBox(2, title, subtitle), hSpacer(), create);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox empty = new VBox(10);
        empty.setAlignment(Pos.CENTER);
        empty.setPadding(new Insets(48));
        empty.setStyle("-fx-background-color: rgba(255,255,255,0.02); -fx-background-radius: 14;" +
            "-fx-border-color: rgba(255,255,255,0.06); -fx-border-radius: 14;");
        Label heading = new Label("No local servers");
        heading.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 17px; -fx-font-weight: bold;");
        Label detail = new Label("Servers will appear here after a Paper server is installed.");
        detail.setStyle("-fx-text-fill: #85859c; -fx-font-size: 12px;");
        empty.getChildren().addAll(heading, detail);
        VBox.setVgrow(empty, Priority.ALWAYS);
        content.getChildren().addAll(header, empty);
        root = content;
        return root;
    }
}
