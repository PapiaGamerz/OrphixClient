package com.papia.ui.pages;

import com.papia.ui.Components;
import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.*;

public abstract class BasePage {

    protected final MainWindow mw;
    protected Region root;

    public BasePage(MainWindow mw) {
        this.mw = mw;
    }

    /** Build and return the page's root pane (called once). */
    public abstract Region build();

    /** Called every time this page becomes visible. */
    public void onShow() {}

    public Region getRoot() { return root; }

    // ── Palette constants (kept for older pages) ──────────────────────────────

    protected static final String BG       = "#0a0a1a";
    protected static final String SURFACE  = "#0e0e1e";
    protected static final String SURFACE2 = "#12122a";
    protected static final String BORDER   = "rgba(139,92,246,.08)";
    protected static final String BORDER2  = "rgba(139,92,246,.15)";
    protected static final String CYAN     = "#8b5cf6";
    protected static final String TEXT     = "#eaeaf4";
    protected static final String MUTED    = "#7c7c9a";
    protected static final String DANGER   = "#ef4444";
    protected static final String SUCCESS  = "#22c55e";

    // ── Shared helpers (now backed by the stylesheet) ─────────────────────────

    protected Label pageTitle(String text)    { return Components.label(text, "page-title"); }
    protected Label pageSub(String text)      { return Components.label(text, "page-sub"); }
    protected Label sectionTitle(String text) { return Components.label(text, "section-title"); }

    protected Button primaryBtn(String text)  { return Components.btn(text, "btn-primary"); }
    protected Button ghostBtn(String text)    { return Components.btn(text); }
    protected Button dangerBtn(String text)   { return Components.btn(text, "btn-danger", "btn-small"); }

    protected VBox card() {
        VBox v = new VBox(10);
        v.getStyleClass().add("card");
        v.setPadding(new Insets(18));
        return v;
    }

    protected Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    protected Region hSpacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }
}