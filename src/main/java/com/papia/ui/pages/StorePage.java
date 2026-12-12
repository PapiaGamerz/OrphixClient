package com.papia.ui.pages;

import com.papia.ui.Components;
import com.papia.ui.Icons;
import com.papia.ui.MainWindow;
import com.papia.util.LauncherConfig;
import javafx.geometry.Insets;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public class StorePage extends BasePage {

    public StorePage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);

        VBox content = new VBox(22);
        content.setPadding(new Insets(6, 28, 28, 28));

        boolean configured = !LauncherConfig.STORE_URL.isBlank();
        content.getChildren().addAll(
            new VBox(2, pageTitle("Store"), pageSub("Support OrphixClient by purchasing mods and other content")),
            Components.emptyState(Icons.CART,
                configured ? "ORPHIX Store" : "The store isn't open yet",
                configured ? "Opens in your browser." : "Set LauncherConfig.STORE_URL to connect your store.",
                configured ? "Open Store" : null,
                configured ? () -> LauncherConfig.openUrl(LauncherConfig.STORE_URL) : null));

        scroll.setContent(content);
        root = scroll;
        return scroll;
    }
}