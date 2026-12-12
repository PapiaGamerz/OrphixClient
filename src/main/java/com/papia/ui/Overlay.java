package com.papia.ui;

import javafx.animation.PauseTransition;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.util.Duration;

public final class Overlay {

    public record Item(String icon, String text, boolean danger, boolean separator, Runnable action) {
        public static Item of(String icon, String text, Runnable a) { return new Item(icon, text, false, false, a); }
        public static Item danger(String icon, String text, Runnable a) { return new Item(icon, text, true, false, a); }
        public static Item sep() { return new Item(null, null, false, true, null); }
    }

    private final Pane popLayer = new Pane();
    private final StackPane modalLayer = new StackPane();
    private final VBox toasts = new VBox(8);
    private Region popup;
    private boolean modalDismissable;
    private int modalSeq;

    public Overlay(StackPane host) {
        popLayer.setVisible(false);
        popLayer.setPickOnBounds(true);
        popLayer.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        popLayer.setOnMousePressed(e -> { if (e.getTarget() == popLayer) closePopup(); });

        modalLayer.getStyleClass().add("scrim");
        modalLayer.setVisible(false);
        modalLayer.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        modalLayer.setOnMousePressed(e -> { if (e.getTarget() == modalLayer && modalDismissable) closeModal(); });

        toasts.setAlignment(Pos.BOTTOM_CENTER);
        toasts.setMouseTransparent(true);
        toasts.setPadding(new Insets(0, 0, 28, 0));
        toasts.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(toasts, Pos.BOTTOM_CENTER);

        host.getChildren().addAll(popLayer, modalLayer, toasts);
    }

    // ── popups ────────────────────────────────────────────────────────────────

    public void showPopup(Node anchor, Region content, boolean alignRight) {
        closePopupNow();
        if (!content.getStyleClass().contains("dd-menu")) content.getStyleClass().add("dd-menu");
        popLayer.getChildren().setAll(content);
        popLayer.setMouseTransparent(false);
        popLayer.setVisible(true);
        content.applyCss();
        content.autosize();

        Bounds b = anchor.localToScene(anchor.getBoundsInLocal());
        Point2D p = popLayer.sceneToLocal(b.getMinX(), b.getMinY());
        double w = content.prefWidth(-1);
        double h = content.prefHeight(w);
        double x = alignRight ? p.getX() + b.getWidth() - w : p.getX();
        double y = p.getY() + b.getHeight() + 6;
        x = Math.max(8, Math.min(x, popLayer.getWidth() - w - 8));
        if (y + h > popLayer.getHeight() - 8) y = Math.max(8, p.getY() - h - 6);
        content.relocate(x, y);
        popup = content;
        Anim.popIn(content);
    }

    public void menu(Node anchor, boolean alignRight, Item... items) {
        VBox box = new VBox(2);
        box.setMinWidth(210);
        for (Item it : items) {
            if (it.separator()) box.getChildren().add(Components.sep());
            else box.getChildren().add(menuRow(it.icon(), it.text(), it.danger(), it.action()));
        }
        showPopup(anchor, box, alignRight);
    }

    /** A dropdown row that closes the popup, then runs the action. */
    public HBox menuRow(String icon, String text, boolean danger, Runnable action) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("dd-item");
        if (danger) row.getStyleClass().add("danger");
        if (icon != null) row.getChildren().add(Components.icon(icon, 16, "ico-muted"));
        row.getChildren().add(new Label(text));
        row.setOnMouseClicked(e -> {
            closePopup();
            if (action != null) action.run();
        });
        return row;
    }

    public void closePopup() {
        if (popup == null) return;
        Region p = popup;
        popup = null;
        popLayer.setMouseTransparent(true);
        Anim.fadeOutThen(p, 90, () -> {
            if (popup == null) {
                popLayer.getChildren().clear();
                popLayer.setVisible(false);
            }
        });
    }

    private void closePopupNow() {
        popup = null;
        popLayer.getChildren().clear();
        popLayer.setVisible(false);
    }

    // ── modals ────────────────────────────────────────────────────────────────

    public void showModal(Region content, boolean dismissable) {
        modalSeq++;
        modalDismissable = dismissable;
        if (!content.getStyleClass().contains("modal")) content.getStyleClass().add("modal");
        content.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(content, Pos.CENTER);
        modalLayer.getChildren().setAll(content);
        modalLayer.setVisible(true);
        modalLayer.setOpacity(0);
        Anim.fadeTo(modalLayer, 1, 150);
        Anim.popIn(content);
    }

    public void closeModal() {
        if (!modalLayer.isVisible()) return;
        int seq = ++modalSeq;
        Anim.fadeOutThen(modalLayer, 120, () -> {
            if (seq == modalSeq) {
                modalLayer.setVisible(false);
                modalLayer.getChildren().clear();
                modalLayer.setOpacity(1);
            }
        });
    }

    public void confirm(String title, String message, String confirmText, boolean danger, Runnable onConfirm) {
        VBox box = new VBox(14);
        box.setPadding(new Insets(24));
        box.setPrefWidth(400);
        Label m = Components.label(message, "muted");
        m.setWrapText(true);
        Button cancel = Components.btn("Cancel");
        cancel.setOnAction(e -> closeModal());
        Button ok = Components.btn(confirmText, danger ? "btn-danger" : "btn-primary");
        ok.setOnAction(e -> { closeModal(); onConfirm.run(); });
        HBox row = new HBox(10, Components.hSpacer(), cancel, ok);
        box.getChildren().addAll(Components.label(title, "modal-title"), m, row);
        showModal(box, true);
    }

    /** Closes the top-most overlay; returns true if something was closed (used for ESC). */
    public boolean closeTopmost() {
        if (modalLayer.isVisible() && modalDismissable) { closeModal(); return true; }
        if (popup != null) { closePopup(); return true; }
        return false;
    }

    // ── toasts (call on FX thread) ────────────────────────────────────────────

    public void toast(String message, boolean error) {
        Label l = new Label(message);
        l.getStyleClass().addAll("toast", error ? "toast-error" : "toast-ok");
        l.setOpacity(0);
        toasts.getChildren().add(l);
        Anim.fadeTo(l, 1, 160);
        PauseTransition pt = new PauseTransition(Duration.millis(error ? 4200 : 2400));
        pt.setOnFinished(e -> Anim.fadeOutThen(l, 220, () -> toasts.getChildren().remove(l)));
        pt.play();
    }
}