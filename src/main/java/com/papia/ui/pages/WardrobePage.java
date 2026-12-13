package com.papia.ui.pages;

import com.papia.ui.Components;
import com.papia.ui.Icons;
import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.*;

import java.util.List;

public class WardrobePage extends BasePage {

    private record CosmeticItem(String name, String icon, String category, boolean owned, boolean equipped) {}

    private static final List<CosmeticItem> ITEMS = List.of(
        new CosmeticItem("ORPHIX Cape",        "🦸", "Cape",   true,  true),
        new CosmeticItem("Fire Wings",          "🔥", "Wings",  false, false),
        new CosmeticItem("Dragon Wings",        "🐉", "Wings",  false, false),
        new CosmeticItem("Angel Halo",          "😇", "Hat",    false, false),
        new CosmeticItem("Crown",               "👑", "Hat",    false, false),
        new CosmeticItem("Neon Aura",           "✨",       "Aura",   false, false),
        new CosmeticItem("Rainbow Trail",       "🌈", "Trail",  false, false),
        new CosmeticItem("Particle Storm",      "🌪️", "Aura",  false, false),
        new CosmeticItem("Bat Wings",           "🦇", "Wings",  false, false),
        new CosmeticItem("Santa Hat",           "🎅", "Hat",    false, false),
        new CosmeticItem("Lightning Aura",      "⚡",       "Aura",   false, false),
        new CosmeticItem("Galaxy Cape",         "🌌", "Cape",   false, false)
    );

    public WardrobePage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);

        VBox content = new VBox(22);
        content.setPadding(new Insets(6, 28, 28, 28));

        content.getChildren().addAll(
            new VBox(2, pageTitle("Wardrobe"), pageSub("Customize your character with capes, wings, hats and effects")),
            buildCategorySection("Capes", "Cape"),
            buildCategorySection("Wings", "Wings"),
            buildCategorySection("Hats", "Hat"),
            buildCategorySection("Auras & Trails", "Aura", "Trail")
        );

        scroll.setContent(content);
        root = scroll;
        return scroll;
    }

    private VBox buildCategorySection(String title, String... categories) {
        Label head = Components.label(title, "section-head");

        FlowPane grid = new FlowPane(14, 14);
        grid.setPadding(new Insets(8, 0, 0, 0));

        List<String> cats = List.of(categories);
        for (CosmeticItem item : ITEMS) {
            if (!cats.contains(item.category())) continue;
            grid.getChildren().add(buildItemCard(item));
        }

        return new VBox(8, head, grid);
    }

    private VBox buildItemCard(CosmeticItem item) {
        Label icon = new Label(item.icon());
        icon.setStyle("-fx-font-size: 36px;");

        Label name = new Label(item.name());
        name.getStyleClass().add("emote-name");
        name.setWrapText(true);

        Label status;
        if (item.equipped()) {
            status = Components.label("EQUIPPED", "badge", "badge-ok");
        } else if (item.owned()) {
            status = Components.label("OWNED", "badge", "badge-accent");
        } else {
            status = Components.label("LOCKED", "badge", "badge-off");
        }

        VBox card = new VBox(8, icon, name, status);
        card.setAlignment(Pos.CENTER);
        card.setMinSize(140, 150);
        card.setPrefSize(140, 150);
        card.setMaxSize(140, 150);
        card.getStyleClass().add("wardrobe-item");
        if (item.equipped()) card.getStyleClass().add("wardrobe-item-equipped");

        card.setOnMouseClicked(e -> {
            if (item.owned()) {
                mw.overlay.toast(item.equipped() ? "Already equipped!" : item.name() + " equipped!", false);
            } else {
                mw.overlay.toast(item.name() + " — Coming soon! Join Discord for updates.", false);
            }
        });

        return card;
    }
}
