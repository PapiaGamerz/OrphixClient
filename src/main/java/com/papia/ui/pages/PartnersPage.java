package com.papia.ui.pages;

import com.papia.manager.PartnerRegistry;
import com.papia.manager.PartnerRegistry.PartnerServer;
import com.papia.ui.*;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;

import java.util.List;

public class PartnersPage extends BasePage {

    private FlowPane flow;

    public PartnersPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

        VBox content = new VBox(22);
        content.setPadding(new Insets(6, 28, 28, 28));
        flow = new FlowPane(18, 18);
        content.getChildren().addAll(
            new VBox(2, pageTitle("Partner Servers"), pageSub("Servers recommended by OrphixClient")), flow);

        scroll.setContent(content);
        root = scroll;
        return scroll;
    }

    @Override
    public void onShow() {
        flow.getChildren().clear();
        List<PartnerServer> list = PartnerRegistry.list();
        if (list.isEmpty()) {
            flow.getChildren().add(Components.emptyState(Icons.GROUP, "No partner servers yet",
                "Add servers to PartnerRegistry.SERVERS and they'll appear here with live status.", null, null));
            return;
        }
        for (PartnerServer s : list) flow.getChildren().add(card(mw, s));
    }

    /** Shared by the home page and this page. Status is a real lookup; nothing is shown if it fails. */
    public static Node card(MainWindow mw, PartnerServer s) {
        VBox card = new VBox();
        card.getStyleClass().addAll("card", "card-hover");
        card.setPrefWidth(300);
        card.setMinWidth(0);
        Components.clipRounded(card, 14);

        StackPane banner = new StackPane();
        banner.setPrefHeight(84);
        banner.setMinHeight(84);
        Region shade = new Region();
        shade.getStyleClass().add("acct-shade");
        Label name = Components.label(s.name(), "acct-name");
        StackPane.setAlignment(name, Pos.BOTTOM_LEFT);
        StackPane.setMargin(name, new Insets(0, 0, 10, 14));
        banner.getChildren().addAll(new HeroArt(s.name().hashCode()), shade, name);

        Label addr = Components.label(s.address(), "row-desc");
        Label status = Components.label("", "badge");
        status.setVisible(false);
        status.setManaged(false);
        Button copy = Components.btn("Copy address", "btn-small");
        copy.setOnAction(e -> {
            ClipboardContent cc = new ClipboardContent();
            cc.putString(s.address());
            Clipboard.getSystemClipboard().setContent(cc);
            mw.overlay.toast("Copied " + s.address(), false);
        });

        HBox row = new HBox(8, addr, Components.hSpacer(), status);
        row.setAlignment(Pos.CENTER_LEFT);
        VBox body = new VBox(8, row);
        if (s.description() != null && !s.description().isBlank()) {
            Label d = Components.label(s.description(), "muted");
            d.setWrapText(true);
            body.getChildren().add(d);
        }
        body.getChildren().add(copy);
        body.setPadding(new Insets(12, 14, 14, 14));

        card.getChildren().addAll(banner, body);
        Anim.hoverLift(card);

        Thread.ofVirtual().start(() -> {
            PartnerRegistry.Status st = PartnerRegistry.ping(s.address());
            if (st == null) return;
            Platform.runLater(() -> {
                status.setText(st.online() ? "● " + st.players() + "/" + st.maxPlayers() : "● Offline");
                status.getStyleClass().add(st.online() ? "badge-ok" : "badge-off");
                status.setVisible(true);
                status.setManaged(true);
            });
        });
        return card;
    }
}