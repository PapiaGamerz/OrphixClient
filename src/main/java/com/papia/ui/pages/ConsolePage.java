package com.papia.ui.pages;

import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public class ConsolePage extends BasePage {

    private TextArea output;

    public ConsolePage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        VBox content = new VBox(16);
        content.setPadding(new Insets(28, 32, 28, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        VBox.setVgrow(content, Priority.ALWAYS);

        // Header
        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        VBox titleBox = new VBox(2);
        titleBox.getChildren().addAll(pageTitle("Console"), pageSub("Game output and launch log"));
        Button clearBtn = ghostBtn("Clear");
        clearBtn.setOnAction(e -> output.clear());
        header.getChildren().addAll(titleBox, hSpacer(), clearBtn);

        output = new TextArea();
        output.setEditable(false);
        output.setText("— Launch Minecraft to see output here —\n");
        output.setStyle(
            "-fx-background-color: #10102a; -fx-text-fill: #9fafbf;" +
            "-fx-font-family: 'Cascadia Code', 'Fira Code', Consolas, monospace; -fx-font-size: 12px;" +
            "-fx-border-color: rgba(255,255,255,.08); -fx-border-radius: 10; -fx-background-radius: 10;" +
            "-fx-control-inner-background: #10102a;"
        );
        VBox.setVgrow(output, Priority.ALWAYS);

        content.getChildren().addAll(header, output);
        root = content;
        return root;
    }

    public void appendLine(String line) {
        output.appendText(line + "\n");
        output.positionCaret(output.getLength());
    }

    public void clear() { output.clear(); }
}
