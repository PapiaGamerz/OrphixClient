package com.papia.ui.pages;

import com.papia.ui.Components;
import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.*;

import java.util.List;

public class EmotesPage extends BasePage {

    private record Emote(String name, String icon, String key, boolean owned) {}

    private static final List<Emote> EMOTES = List.of(
        new Emote("Wave",        "👋", "1", true),
        new Emote("Thumbs Up",   "👍", "2", true),
        new Emote("Clap",        "👏", "3", true),
        new Emote("Heart",       "❤️", "4", true),
        new Emote("GG",          "🏆", "5", true),
        new Emote("Dance",       "🕺", "6", true),
        new Emote("Laugh",       "😂", "7", true),
        new Emote("Salute",      "🫡", "8", true),
        new Emote("Facepalm",    "🤦", "9", true),
        new Emote("Flex",        "💪", "0", true),
        new Emote("Fire",        "🔥", "-", false),
        new Emote("Ice",         "❄️", "-", false),
        new Emote("Lightning",   "⚡",       "-", false),
        new Emote("Sparkle",     "✨",       "-", false),
        new Emote("Skull",       "💀", "-", false),
        new Emote("Party",       "🎉", "-", false)
    );

    public EmotesPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);

        VBox content = new VBox(22);
        content.setPadding(new Insets(6, 28, 28, 28));

        Label hint = Components.label(
            "Press B in-game to open the emote wheel. Use number keys 1-0 for quick emotes.", "row-desc");
        hint.setWrapText(true);

        content.getChildren().addAll(
            new VBox(2, pageTitle("Emotes"), pageSub("Express yourself with in-game emotes and reactions")),
            hint,
            buildSection("Available Emotes", true),
            buildSection("Premium Emotes", false)
        );

        scroll.setContent(content);
        root = scroll;
        return scroll;
    }

    private VBox buildSection(String title, boolean owned) {
        Label head = Components.label(title, "section-head");

        FlowPane grid = new FlowPane(12, 12);
        grid.setPadding(new Insets(8, 0, 0, 0));

        for (Emote emote : EMOTES) {
            if (emote.owned() != owned) continue;
            grid.getChildren().add(buildEmoteCard(emote));
        }

        return new VBox(8, head, grid);
    }

    private VBox buildEmoteCard(Emote emote) {
        Label icon = new Label(emote.icon());
        icon.getStyleClass().add("emote-icon");

        Label name = new Label(emote.name());
        name.getStyleClass().add("emote-name");

        Label key;
        if (emote.owned()) {
            key = Components.label("Key: " + emote.key(), "badge", "badge-accent");
        } else {
            key = Components.label("LOCKED", "badge", "badge-off");
        }

        VBox card = new VBox(6, icon, name, key);
        card.setAlignment(Pos.CENTER);
        card.setMinSize(110, 120);
        card.setPrefSize(110, 120);
        card.setMaxSize(110, 120);
        card.getStyleClass().add("emote-card");

        card.setOnMouseClicked(e -> {
            if (emote.owned()) {
                mw.overlay.toast(emote.icon() + " " + emote.name() + "! Press " + emote.key() + " in-game.", false);
            } else {
                mw.overlay.toast(emote.name() + " — Premium emote. Coming soon!", false);
            }
        });

        return card;
    }
}
