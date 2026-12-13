package com.papia.ui;

import javafx.scene.Scene;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Theme {
    private Theme() {}

    public static void install(Scene scene, Path dataRoot) {
        try {
            Path dir = dataRoot.resolve("ui");
            Files.createDirectories(dir);
            Path f = dir.resolve("papia.css");
            Files.writeString(f, CSS);
            scene.getStylesheets().add(f.toUri().toString());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static final String CSS = """
.root {
    -bg: #0c0c0f; -surface: #141418; -surface2: #18181e; -surface3: #1e1e26;
    -border: rgba(255,255,255,0.06); -border2: rgba(255,255,255,0.12);
    -accent: #f97316; -accent2: #fb923c; -text: #e8e8ec; -muted: #8b8b9a;
    -danger: #ff6b6b; -success: #22c55e; -warn: #d29922;
    -fx-font-family: "Segoe UI", "Inter", sans-serif;
    -fx-font-size: 13px;
    -fx-background-color: -bg;
}
.app-root { -fx-background-color: -bg; -fx-border-color: #1a1a20; -fx-border-width: 1; }
.label { -fx-text-fill: -text; }
.muted { -fx-text-fill: -muted; }
.page-title { -fx-text-fill: -text; -fx-font-size: 26px; -fx-font-weight: bold; }
.page-sub { -fx-text-fill: -muted; -fx-font-size: 13px; }
.section-title { -fx-text-fill: -muted; -fx-font-size: 11px; -fx-font-weight: bold; }
.section-head { -fx-text-fill: -text; -fx-font-size: 17px; -fx-font-weight: bold; }
.row-title { -fx-text-fill: -text; -fx-font-size: 14px; -fx-font-weight: bold; }
.row-desc { -fx-text-fill: -muted; -fx-font-size: 12px; }
.kicker { -fx-text-fill: -accent; -fx-font-size: 11px; -fx-font-weight: bold; }
.modal-title { -fx-text-fill: -text; -fx-font-size: 19px; -fx-font-weight: bold; }

/* ── icons ── */
.ico { -fx-fill: -text; }
.ico-muted { -fx-fill: -muted; }
.ico-accent { -fx-fill: -accent; }
.ico-danger { -fx-fill: -danger; }
.ico-dark { -fx-fill: #1a0800; }
.ico-nav { -fx-fill: -muted; }

/* ── sidebar / header ── */
.sidebar { -fx-background-color: linear-gradient(to bottom, #101014, #0a0a0d); -fx-border-color: #1a1a20; -fx-border-width: 0 1 0 0; }
.logo-row { -fx-border-color: -border; -fx-border-width: 0 0 1 0; }
.header { -fx-background-color: transparent; }
.header-title { -fx-text-fill: -muted; -fx-font-size: 12px; -fx-font-weight: bold; }
.nav-item { -fx-background-radius: 10; }
.nav-hover { -fx-background-color: rgba(255,255,255,0.04); -fx-background-radius: 10; }
.nav-active-bg { -fx-background-color: linear-gradient(to right, rgba(249,115,22,0.22), rgba(249,115,22,0.02)); -fx-background-radius: 10; }
.nav-indicator { -fx-background-color: linear-gradient(to bottom, #fb923c, #ea580c); -fx-background-radius: 2; -fx-effect: dropshadow(gaussian, rgba(249,115,22,0.8), 10, 0, 0, 0); }
.nav-label { -fx-text-fill: #6b6b78; -fx-font-size: 13px; -fx-font-weight: bold; }
.nav-item:hover .nav-label { -fx-text-fill: -text; }
.nav-item:hover .ico-nav { -fx-fill: -text; }
.nav-item.active .nav-label { -fx-text-fill: -accent; }
.nav-item.active .ico-nav { -fx-fill: -accent; }
.nav-small .nav-label { -fx-font-size: 12px; }
.chip { -fx-background-color: -surface; -fx-background-radius: 12; -fx-border-color: -border; -fx-border-radius: 12; -fx-padding: 6 12 6 8; -fx-cursor: hand; }
.chip:hover { -fx-background-color: -surface2; -fx-border-color: -border2; }
.chip-title { -fx-text-fill: -text; -fx-font-weight: bold; -fx-font-size: 13px; }
.chip-sub { -fx-text-fill: -muted; -fx-font-size: 11px; }

/* ── buttons ── */
.btn { -fx-cursor: hand; -fx-background-radius: 10; -fx-border-radius: 10; -fx-padding: 9 16; -fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: -text; -fx-background-color: rgba(255,255,255,0.07); -fx-border-color: -border2; -fx-background-insets: 0; }
.btn:hover { -fx-background-color: rgba(255,255,255,0.13); }
.btn:disabled { -fx-opacity: 0.45; }
.btn-primary { -fx-background-color: -accent; -fx-text-fill: #1a0800; -fx-border-color: transparent; }
.btn-primary:hover { -fx-background-color: derive(-accent, 22%); }
.btn-danger { -fx-background-color: rgba(255,107,107,0.14); -fx-text-fill: -danger; -fx-border-color: rgba(255,107,107,0.3); }
.btn-danger:hover { -fx-background-color: rgba(255,107,107,0.26); }
.btn-small { -fx-padding: 6 12; -fx-font-size: 12px; -fx-background-radius: 8; -fx-border-radius: 8; }
.btn-link { -fx-background-color: transparent; -fx-border-color: transparent; -fx-text-fill: -muted; -fx-padding: 4 8; }
.btn-link:hover { -fx-background-color: rgba(255,255,255,0.06); -fx-text-fill: -text; }
.btn-cta { -fx-background-color: linear-gradient(to bottom, #f59a1a, #d97006); -fx-text-fill: #0c0400; -fx-font-size: 17px; -fx-font-weight: 900; -fx-background-radius: 14 0 0 14; -fx-border-color: transparent; -fx-effect: dropshadow(gaussian, rgba(249,115,22,0.55), 28, 0, 0, 5); }
.btn-cta:hover { -fx-background-color: linear-gradient(to bottom, #ffb03a, #ea8c14); -fx-effect: dropshadow(gaussian, rgba(249,115,22,0.75), 36, 0, 0, 6); }
.btn-cta:disabled { -fx-opacity: 0.5; }
.btn-cta-side { -fx-background-color: linear-gradient(to bottom, #d97006, #b85c04); -fx-background-radius: 0 14 14 0; -fx-border-color: transparent; -fx-padding: 0 16; }
.btn-cta-side:hover { -fx-background-color: linear-gradient(to bottom, #ea8c14, #c96a08); }
.btn-cta-side .ico { -fx-fill: #1b1000; }
.win-btn { -fx-background-color: transparent; -fx-background-radius: 0; -fx-border-color: transparent; -fx-padding: 0; -fx-min-width: 46; -fx-pref-width: 46; -fx-min-height: 58; -fx-pref-height: 58; }
.win-btn:hover { -fx-background-color: rgba(255,255,255,0.08); }
.win-btn .ico { -fx-fill: -muted; }
.win-btn:hover .ico { -fx-fill: -text; }
.win-close:hover { -fx-background-color: #e5484d; }
.win-close:hover .ico { -fx-fill: white; }

/* ── cards ── */
.card { -fx-background-color: linear-gradient(to bottom, #141418, #111114); -fx-background-radius: 14; -fx-border-color: rgba(255,255,255,0.05); -fx-border-radius: 14; }
.card-hover:hover { -fx-border-color: rgba(249,115,22,0.35); -fx-effect: dropshadow(gaussian, rgba(249,115,22,0.08), 24, 0, 0, 0); }
.card-selected { -fx-border-color: -accent; -fx-effect: dropshadow(gaussian, rgba(249,115,22,0.3), 20, 0, 0, 0); }
.card-selected:hover { -fx-border-color: -accent; }
.card-add { -fx-background-color: rgba(255,255,255,0.015); -fx-background-radius: 14; -fx-border-color: rgba(255,255,255,0.15); -fx-border-style: dashed; -fx-border-radius: 14; -fx-cursor: hand; }
.card-add:hover { -fx-border-color: -accent; -fx-background-color: rgba(249,115,22,0.05); }
.empty-state { -fx-background-color: rgba(255,255,255,0.02); }
.profile-icon { -fx-background-color: -surface2; -fx-background-radius: 12; -fx-min-width: 44; -fx-min-height: 44; -fx-pref-width: 44; -fx-pref-height: 44; -fx-alignment: center; -fx-font-size: 22px; }
.sep { -fx-background-color: -border; }
.badge { -fx-padding: 2 8; -fx-background-radius: 6; -fx-font-size: 10px; -fx-font-weight: bold; }
.badge-ms { -fx-background-color: rgba(0,120,212,0.3); -fx-text-fill: #6cb6ff; }
.badge-off { -fx-background-color: rgba(255,255,255,0.12); -fx-text-fill: -muted; }
.badge-warn { -fx-background-color: rgba(210,153,34,0.22); -fx-text-fill: #e3b341; }
.badge-ok { -fx-background-color: rgba(63,185,80,0.2); -fx-text-fill: #56d364; }
.badge-accent { -fx-background-color: rgba(249,115,22,0.16); -fx-text-fill: -accent; }
.badge-purple { -fx-background-color: rgba(185,110,255,0.18); -fx-text-fill: #c09eff; }
.warn-chip { -fx-background-color: rgba(210,153,34,0.18); -fx-border-color: rgba(210,153,34,0.45); -fx-background-radius: 8; -fx-border-radius: 8; -fx-padding: 5 10; }
.warn-chip .label { -fx-text-fill: #e3b341; -fx-font-size: 12px; }
.news-title { -fx-text-fill: -text; -fx-font-size: 13px; -fx-font-weight: bold; }

/* ── hero ── */
.hero { -fx-background-color: linear-gradient(to bottom right, #1a1008, #0c0c0f); -fx-background-radius: 18; -fx-border-color: rgba(249,115,22,0.1); -fx-border-radius: 18; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.5), 30, 0, 0, 8); }
.hero-shade { -fx-background-color: linear-gradient(to right, rgba(10,10,13,0.96) 0%, rgba(10,10,13,0.7) 45%, rgba(10,10,13,0.1) 100%); }
.hero-shade-bottom { -fx-background-color: linear-gradient(to top, rgba(10,10,13,0.9) 0%, transparent 50%); }
.hero-version { -fx-font-size: 42px; -fx-font-weight: 900; -fx-text-fill: white; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.7), 16, 0, 0, 3); }
.hero-user { -fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: rgba(255,255,255,0.85); -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.5), 6, 0, 0, 1); }
.hero-meta { -fx-text-fill: rgba(255,255,255,0.6); -fx-font-size: 12px; }
.acct-card { -fx-background-radius: 16; -fx-border-radius: 16; }
.acct-shade { -fx-background-color: linear-gradient(to top, rgba(17,17,20,0.92) 0%, rgba(17,17,20,0.15) 70%); }
.acct-name { -fx-text-fill: white; -fx-font-size: 20px; -fx-font-weight: bold; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.7), 6, 0, 0, 1); }
.acct-date { -fx-text-fill: rgba(255,255,255,0.7); -fx-font-size: 11px; }
.sel-dot { -fx-background-color: rgba(0,0,0,0.45); -fx-background-radius: 20; -fx-border-color: rgba(255,255,255,0.55); -fx-border-radius: 20; -fx-border-width: 2; -fx-min-width: 24; -fx-min-height: 24; -fx-pref-width: 24; -fx-pref-height: 24; -fx-max-width: 24; -fx-max-height: 24; }
.sel-dot.on { -fx-background-color: -accent; -fx-border-color: -accent; }
.avatar { -fx-background-color: #2a1a0a; -fx-background-radius: 9; }
.avatar-letter { -fx-text-fill: -accent; -fx-font-weight: bold; }

/* ── dropdown / modal / toast ── */
.dd-menu { -fx-background-color: #1c1c22; -fx-background-radius: 12; -fx-border-color: -border2; -fx-border-radius: 12; -fx-padding: 6; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.6), 24, 0, 0, 10); }
.dd-item { -fx-padding: 9 12; -fx-background-radius: 8; -fx-cursor: hand; }
.dd-item:hover { -fx-background-color: rgba(255,255,255,0.07); }
.dd-item.danger .label { -fx-text-fill: -danger; }
.dd-item.danger .ico-muted { -fx-fill: -danger; }
.dd-item:hover .ico-muted { -fx-fill: -text; }
.dd-header { -fx-text-fill: -muted; -fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 8 12 4 12; }
.scrim { -fx-background-color: rgba(6,6,8,0.75); }
.modal { -fx-background-color: #141418; -fx-background-radius: 18; -fx-border-color: rgba(255,255,255,0.08); -fx-border-radius: 18; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.8), 44, 0, 0, 16); }
.toast { -fx-background-color: #18181e; -fx-background-radius: 10; -fx-border-color: rgba(255,255,255,0.08); -fx-border-radius: 10; -fx-padding: 10 18; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.65), 20, 0, 0, 6); }
.toast-error { -fx-border-color: rgba(255,107,107,0.55); }
.toast-ok { -fx-border-color: rgba(63,185,80,0.55); }
.option-row { -fx-background-color: -surface2; -fx-background-radius: 12; -fx-border-color: -border; -fx-border-radius: 12; -fx-padding: 14 16; -fx-cursor: hand; }
.option-row:hover { -fx-border-color: rgba(249,115,22,0.5); }
.code-box { -fx-background-color: #111114; -fx-background-radius: 12; -fx-border-color: rgba(249,115,22,0.4); -fx-border-radius: 12; -fx-padding: 14 24; }
.code-text { -fx-font-size: 30px; -fx-font-weight: bold; -fx-text-fill: -accent; -fx-font-family: "Consolas", monospace; }

/* ── inputs ── */
.text-field, .text-area { -fx-background-color: -surface2; -fx-background-insets: 0; -fx-background-radius: 9; -fx-border-color: -border2; -fx-border-radius: 9; -fx-text-fill: -text; -fx-prompt-text-fill: #5b6573; -fx-padding: 9 12; -fx-highlight-fill: rgba(249,115,22,0.35); -fx-highlight-text-fill: white; }
.text-field:focused, .text-area:focused { -fx-border-color: -accent; }
.text-area { -fx-control-inner-background: -surface2; }
.text-area .content { -fx-background-color: -surface2; }
.search-box { -fx-background-color: -surface; -fx-background-radius: 10; -fx-border-color: -border2; -fx-border-radius: 10; -fx-padding: 0 12; -fx-alignment: center-left; }
.search-box .text-field { -fx-background-color: transparent; -fx-border-color: transparent; -fx-padding: 9 0 9 8; }
.combo-box-base { -fx-background-color: -surface2; -fx-background-insets: 0; -fx-background-radius: 9; -fx-border-color: -border2; -fx-border-radius: 9; }
.combo-box-base:focused { -fx-background-color: -surface2; -fx-background-insets: 0; -fx-border-color: -accent; }
.combo-box-base .arrow-button { -fx-background-color: transparent; }
.combo-box-base .arrow { -fx-background-color: -muted; }
.combo-box-base > .text-input { -fx-background-color: transparent; -fx-border-color: transparent; -fx-text-fill: -text; }
.combo-box .list-cell { -fx-text-fill: -text; -fx-background-color: transparent; -fx-padding: 8 12; }
.combo-box-popup .list-view { -fx-background-color: -surface2; -fx-background-radius: 8; -fx-border-color: -border2; -fx-border-radius: 8; }
.combo-box-popup .list-view .list-cell { -fx-text-fill: -text; -fx-background-color: transparent; }
.combo-box-popup .list-view .list-cell:filled:hover, .combo-box-popup .list-view .list-cell:filled:selected { -fx-background-color: rgba(249,115,22,0.15); }
.toggle { -fx-background-color: rgba(255,255,255,0.16); -fx-background-radius: 12; }
.toggle.on { -fx-background-color: -accent; }
.toggle-thumb { -fx-background-color: white; -fx-background-radius: 9; }

/* ── scroll / progress ── */
.scroll-pane, .scroll-pane > .viewport { -fx-background-color: transparent; }
.scroll-pane { -fx-padding: 0; -fx-background-insets: 0; }
.scroll-pane .corner { -fx-background-color: transparent; }
.scroll-bar { -fx-background-color: transparent; }
.scroll-bar:vertical { -fx-pref-width: 10; }
.scroll-bar:horizontal { -fx-pref-height: 0; -fx-opacity: 0; }
.scroll-bar .track { -fx-background-color: transparent; }
.scroll-bar .thumb { -fx-background-color: rgba(255,255,255,0.14); -fx-background-radius: 5; }
.scroll-bar .thumb:hover { -fx-background-color: rgba(255,255,255,0.26); }
.scroll-bar .increment-button, .scroll-bar .decrement-button { -fx-padding: 0; -fx-background-color: transparent; }
.scroll-bar .increment-arrow, .scroll-bar .decrement-arrow { -fx-padding: 0; -fx-shape: ""; }
.progress-bar > .track { -fx-background-color: rgba(255,255,255,0.1); -fx-background-radius: 4; -fx-background-insets: 0; }
.progress-bar > .bar { -fx-background-color: linear-gradient(to right, #ffb03a, #e8820c); -fx-background-radius: 4; -fx-background-insets: 0; -fx-padding: 0; }
.progress-indicator { -fx-progress-color: -accent; }
""";
}