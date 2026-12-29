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
    -bg: #0a0a1a; -surface: #0e0e1e; -surface2: #12122a; -surface3: #18183a;
    -border: rgba(139,92,246,0.08); -border2: rgba(139,92,246,0.15);
    -accent: #8b5cf6; -accent2: #a78bfa; -text: #eaeaf4; -muted: #7c7c9a;
    -danger: #ef4444; -success: #22c55e; -warn: #eab308;
    -purple: #8b5cf6; -cyan: #06b6d4; -pink: #ec4899; -indigo: #6366f1;
    -fx-font-family: "Segoe UI", "Inter", sans-serif;
    -fx-font-size: 13.5px;
    -fx-background-color: -bg;
}
.app-root { -fx-background-color: linear-gradient(to bottom right, #0a0a1a, #0c0818); -fx-border-color: #1a1830; -fx-border-width: 1; }
.label { -fx-text-fill: -text; }
.muted { -fx-text-fill: -muted; }
.page-title { -fx-text-fill: -text; -fx-font-size: 30px; -fx-letter-spacing: 0.2; -fx-font-weight: bold; }
.page-sub { -fx-text-fill: -muted; -fx-font-size: 13.5px; }
.section-title { -fx-text-fill: rgba(139,92,246,0.7); -fx-font-size: 11px; -fx-font-weight: bold; -fx-letter-spacing: 1; }
.section-head { -fx-text-fill: -text; -fx-font-size: 17px; -fx-font-weight: bold; }
.row-title { -fx-text-fill: -text; -fx-font-size: 14px; -fx-font-weight: bold; }
.row-desc { -fx-text-fill: -muted; -fx-font-size: 12px; }
.kicker { -fx-text-fill: -accent; -fx-font-size: 11px; -fx-font-weight: bold; }
.modal-title { -fx-text-fill: -text; -fx-font-size: 20px; -fx-font-weight: bold; }

/* ── icons ── */
.ico { -fx-fill: -text; }
.ico-muted { -fx-fill: -muted; }
.ico-accent { -fx-fill: -accent; }
.ico-danger { -fx-fill: -danger; }
.ico-dark { -fx-fill: #0a0a1a; }
.ico-nav { -fx-fill: -muted; }

/* ── sidebar ── */
.sidebar {
    -fx-background-color: linear-gradient(to bottom, #0c0c1e, #08081a);
    -fx-border-color: rgba(139,92,246,0.06);
    -fx-border-width: 0 1 0 0;
}
.sidebar-logo { -fx-padding: 20 16 16 16; }
.sidebar-brand { -fx-text-fill: white; -fx-font-size: 16px; -fx-font-weight: 900; }
.sidebar-sub { -fx-text-fill: rgba(139,92,246,0.5); -fx-font-size: 10px; -fx-font-weight: 600; }

/* ── top bar ── */
.top-bar {
    -fx-background-color: linear-gradient(to right, #0c0c1e, #0a0a1a);
    -fx-border-color: rgba(139,92,246,0.06);
    -fx-border-width: 0 0 1 0;
}
.header-title { -fx-text-fill: -muted; -fx-font-size: 12px; -fx-font-weight: bold; }

/* ── nav items (vertical) ── */
.nav-item { -fx-background-radius: 12; -fx-padding: 10 14; -fx-cursor: hand; }
.nav-item:hover { -fx-background-color: rgba(139,92,246,0.08); }
.nav-label { -fx-text-fill: #6a6a88; -fx-font-size: 13.5px; -fx-font-weight: 600; }
.nav-item:hover .nav-label { -fx-text-fill: -text; }
.nav-item:hover .ico-nav { -fx-fill: -text; }

/* ── account chip ── */
.chip { -fx-background-color: rgba(139,92,246,0.06); -fx-background-radius: 14; -fx-border-color: rgba(139,92,246,0.12); -fx-border-radius: 14; -fx-padding: 6 14 6 8; -fx-cursor: hand; }
.chip:hover { -fx-background-color: rgba(139,92,246,0.12); -fx-border-color: rgba(139,92,246,0.25); }
.chip-title { -fx-text-fill: -text; -fx-font-weight: bold; -fx-font-size: 13.5px; }
.chip-sub { -fx-text-fill: -accent; -fx-font-size: 11px; }

/* ── buttons ── */
.btn { -fx-cursor: hand; -fx-background-radius: 12; -fx-border-radius: 12; -fx-padding: 10 18; -fx-font-size: 13.5px; -fx-font-weight: bold; -fx-text-fill: -text; -fx-background-color: rgba(139,92,246,0.06); -fx-border-color: rgba(139,92,246,0.12); -fx-background-insets: 0; }
.btn:hover { -fx-background-color: rgba(139,92,246,0.14); -fx-border-color: rgba(139,92,246,0.3); }
.btn:disabled { -fx-opacity: 0.4; }
.btn-primary { -fx-background-color: linear-gradient(to bottom right, #7c3aed, #6d28d9); -fx-text-fill: #fff; -fx-border-color: transparent; -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.4), 14, 0, 0, 3); }
.btn-primary:hover { -fx-background-color: linear-gradient(to bottom right, #8b5cf6, #7c3aed); -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.6), 20, 0, 0, 4); }
.btn-danger { -fx-background-color: rgba(239,68,68,0.12); -fx-text-fill: -danger; -fx-border-color: rgba(239,68,68,0.25); }
.btn-danger:hover { -fx-background-color: rgba(239,68,68,0.22); }
.btn-small { -fx-padding: 6 12; -fx-font-size: 12px; -fx-background-radius: 8; -fx-border-radius: 8; }
.btn-link { -fx-background-color: transparent; -fx-border-color: transparent; -fx-text-fill: -muted; -fx-padding: 4 8; }
.btn-link:hover { -fx-background-color: rgba(139,92,246,0.08); -fx-text-fill: -text; }

/* ── play button (hero) ── */
.btn-cta { -fx-background-color: linear-gradient(to right, #7c3aed, #6d28d9); -fx-text-fill: #fff; -fx-font-size: 17px; -fx-font-weight: 900; -fx-background-radius: 14 0 0 14; -fx-border-color: transparent; -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.6), 32, 0, 0, 5); }
.btn-cta:hover { -fx-background-color: linear-gradient(to right, #8b5cf6, #7c3aed); -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.8), 40, 0, 0, 6); }
.btn-cta:disabled { -fx-opacity: 0.5; }
.btn-cta-side { -fx-background-color: linear-gradient(to bottom, #5b21b6, #4c1d95); -fx-background-radius: 0 14 14 0; -fx-border-color: transparent; -fx-padding: 0 16; }
.btn-cta-side:hover { -fx-background-color: linear-gradient(to bottom, #6d28d9, #5b21b6); }
.btn-cta-side .ico { -fx-fill: white; }
.btn-cta-glow { -fx-background-color: linear-gradient(to right, #7c3aed, #6d28d9); -fx-text-fill: #fff; -fx-font-size: 18px; -fx-font-weight: 900; -fx-background-radius: 14 0 0 14; -fx-border-color: transparent; -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.7), 36, 0, 0, 6); -fx-padding: 14 34; }
.btn-cta-glow:hover { -fx-background-color: linear-gradient(to right, #8b5cf6, #7c3aed); -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.9), 44, 0, 0, 8); }

/* ── window controls ── */
.win-btn { -fx-background-color: transparent; -fx-background-radius: 8; -fx-border-color: transparent; -fx-border-radius: 8; -fx-padding: 0; -fx-min-width: 38; -fx-pref-width: 38; -fx-max-width: 38; -fx-min-height: 36; -fx-pref-height: 36; -fx-max-height: 36; -fx-alignment: center; -fx-content-display: graphic-only; -fx-background-insets: 0; }
.win-btn:hover { -fx-background-color: rgba(139,92,246,0.14); }
.win-btn .ico { -fx-fill: #5a5a78; }
.win-btn .ico-muted { -fx-fill: #5a5a78; }
.win-btn:hover .ico, .win-btn:hover .ico-muted { -fx-fill: -text; }
.win-close:hover { -fx-background-color: #ef4444; }
.win-close:hover .ico, .win-close:hover .ico-muted { -fx-fill: white; }

/* ── cards ── */
.card { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.06); -fx-border-radius: 16; }
.card-hover:hover { -fx-border-color: rgba(139,92,246,0.3); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.15), 28, 0, 0, 0); }
.card-selected { -fx-border-color: rgba(139,92,246,0.6); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.25), 24, 0, 0, 0); }
.card-selected:hover { -fx-border-color: rgba(139,92,246,0.6); }
.card-add { -fx-background-color: rgba(139,92,246,0.02); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.15); -fx-border-style: dashed; -fx-border-radius: 16; -fx-cursor: hand; }
.card-add:hover { -fx-border-color: -accent; -fx-background-color: rgba(139,92,246,0.06); }
.empty-state { -fx-background-color: rgba(139,92,246,0.02); }
.profile-icon { -fx-background-color: rgba(139,92,246,0.1); -fx-background-radius: 14; -fx-min-width: 44; -fx-min-height: 44; -fx-pref-width: 44; -fx-pref-height: 44; -fx-alignment: center; -fx-font-size: 22px; }
.sep { -fx-background-color: rgba(139,92,246,0.06); }
.badge { -fx-padding: 3 10; -fx-background-radius: 8; -fx-font-size: 10px; -fx-font-weight: bold; }
.badge-ms { -fx-background-color: rgba(99,102,241,0.25); -fx-text-fill: #818cf8; }
.badge-off { -fx-background-color: rgba(255,255,255,0.08); -fx-text-fill: -muted; }
.badge-warn { -fx-background-color: rgba(234,179,8,0.18); -fx-text-fill: #eab308; }
.badge-ok { -fx-background-color: rgba(34,197,94,0.15); -fx-text-fill: #22c55e; }
.badge-accent { -fx-background-color: rgba(139,92,246,0.14); -fx-text-fill: -accent; }
.badge-purple { -fx-background-color: rgba(139,92,246,0.15); -fx-text-fill: #a78bfa; }
.warn-chip { -fx-background-color: rgba(234,179,8,0.14); -fx-border-color: rgba(234,179,8,0.35); -fx-background-radius: 8; -fx-border-radius: 8; -fx-padding: 5 10; }
.warn-chip .label { -fx-text-fill: #eab308; -fx-font-size: 12px; }
.news-title { -fx-text-fill: -text; -fx-font-size: 13.5px; -fx-font-weight: bold; }

/* ── hero ── */
.hero { -fx-background-color: linear-gradient(to bottom right, #0e0820, #0a0a1a); -fx-background-radius: 20; -fx-border-color: rgba(139,92,246,0.12); -fx-border-radius: 20; -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.15), 40, 0, 0, 12); }
.hero-shade { -fx-background-color: linear-gradient(to right, rgba(10,8,26,0.97) 0%, rgba(10,8,26,0.8) 35%, rgba(10,8,26,0.25) 70%, transparent 100%); }
.hero-shade-bottom { -fx-background-color: linear-gradient(to top, rgba(10,8,26,0.95) 0%, rgba(10,8,26,0.3) 40%, transparent 70%); }
.hero-version { -fx-font-size: 40px; -fx-font-weight: 900; -fx-text-fill: white; -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.4), 20, 0, 0, 2); }
.hero-user { -fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: rgba(255,255,255,0.92); -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.6), 8, 0, 0, 1); }
.hero-meta { -fx-text-fill: rgba(255,255,255,0.5); -fx-font-size: 12px; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.5), 4, 0, 0, 1); }
.acct-card { -fx-background-radius: 18; -fx-border-radius: 18; }
.acct-shade { -fx-background-color: linear-gradient(to top, rgba(14,14,30,0.94) 0%, rgba(14,14,30,0.1) 70%); }
.acct-name { -fx-text-fill: white; -fx-font-size: 20px; -fx-font-weight: bold; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.7), 6, 0, 0, 1); }
.acct-date { -fx-text-fill: rgba(255,255,255,0.65); -fx-font-size: 11px; }
.sel-dot { -fx-background-color: rgba(0,0,0,0.5); -fx-background-radius: 20; -fx-border-color: rgba(255,255,255,0.5); -fx-border-radius: 20; -fx-border-width: 2; -fx-min-width: 24; -fx-min-height: 24; -fx-pref-width: 24; -fx-pref-height: 24; -fx-max-width: 24; -fx-max-height: 24; }
.sel-dot.on { -fx-background-color: -accent; -fx-border-color: -accent; }
.avatar { -fx-background-color: rgba(139,92,246,0.12); -fx-background-radius: 10; }
.avatar-letter { -fx-text-fill: -accent; -fx-font-weight: bold; }

/* ── dropdown / modal / toast ── */
.dd-menu { -fx-background-color: #12122a; -fx-background-radius: 14; -fx-border-color: rgba(139,92,246,0.12); -fx-border-radius: 14; -fx-padding: 6; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.7), 28, 0, 0, 12); }
.dd-item { -fx-padding: 9 12; -fx-background-radius: 10; -fx-cursor: hand; }
.dd-item:hover { -fx-background-color: rgba(139,92,246,0.1); }
.dd-item.danger .label { -fx-text-fill: -danger; }
.dd-item.danger .ico-muted { -fx-fill: -danger; }
.dd-item:hover .ico-muted { -fx-fill: -text; }
.dd-header { -fx-text-fill: rgba(139,92,246,0.5); -fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 8 12 4 12; }
.scrim { -fx-background-color: rgba(4,4,12,0.85); }
.modal { -fx-background-color: linear-gradient(to bottom right, #12122a, #0e0e20); -fx-background-radius: 20; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 20; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.85), 48, 0, 0, 18); }
.toast { -fx-background-color: #12122a; -fx-background-radius: 12; -fx-border-color: rgba(139,92,246,0.12); -fx-border-radius: 12; -fx-padding: 10 18; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.7), 20, 0, 0, 6); }
.toast-error { -fx-border-color: rgba(239,68,68,0.5); }
.toast-ok { -fx-border-color: rgba(34,197,94,0.5); }
.option-row { -fx-background-color: rgba(139,92,246,0.04); -fx-background-radius: 14; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 14; -fx-padding: 14 16; -fx-cursor: hand; }
.option-row:hover { -fx-border-color: rgba(139,92,246,0.4); -fx-background-color: rgba(139,92,246,0.08); }
.wardrobe-tabs { -fx-background-color: transparent; -fx-tab-min-height: 34px; -fx-tab-max-height: 34px; }
.wardrobe-tabs > .tab-header-area > .tab-header-background { -fx-background-color: transparent; }
.wardrobe-tabs .tab { -fx-background-color: #15132d; -fx-background-radius: 10 10 0 0; -fx-border-color: rgba(151,104,255,.22); -fx-border-radius: 10 10 0 0; -fx-padding: 4 10; }
.wardrobe-tabs .tab:selected { -fx-background-color: linear-gradient(to bottom, #7328ef, #351276); -fx-border-color: #a56cff; }
.wardrobe-tabs .tab .tab-label { -fx-text-fill: #c9bee3; -fx-font-weight: bold; }
.wardrobe-tabs .tab:selected .tab-label { -fx-text-fill: white; }
.wardrobe-tabs > .tab-content-area { -fx-background-color: transparent; -fx-border-color: transparent; }
.wardrobe-tabs .tab:hover { -fx-background-color: #1d1840; -fx-border-color: rgba(167,139,250,.5); }
.wardrobe-tabs .tab:selected .tab-label { -fx-text-fill: white; }
.code-box { -fx-background-color: #0e0e20; -fx-background-radius: 14; -fx-border-color: rgba(139,92,246,0.35); -fx-border-radius: 14; -fx-padding: 14 24; }
.code-text { -fx-font-size: 30px; -fx-font-weight: bold; -fx-text-fill: -accent; -fx-font-family: "Consolas", monospace; }

/* ── inputs ── */
.text-field, .text-area { -fx-background-color: rgba(139,92,246,0.04); -fx-background-insets: 0; -fx-background-radius: 12; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 12; -fx-text-fill: -text; -fx-prompt-text-fill: #4a4a68; -fx-padding: 10 14; -fx-highlight-fill: rgba(139,92,246,0.3); -fx-highlight-text-fill: white; }
.text-field:focused, .text-area:focused { -fx-border-color: rgba(139,92,246,0.5); -fx-background-color: rgba(139,92,246,0.06); }
.text-area { -fx-control-inner-background: rgba(139,92,246,0.04); }
.text-area .content { -fx-background-color: rgba(139,92,246,0.04); }
.search-box { -fx-background-color: rgba(139,92,246,0.04); -fx-background-radius: 12; -fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 12; -fx-padding: 0 12; -fx-alignment: center-left; }
.search-box .text-field { -fx-background-color: transparent; -fx-border-color: transparent; -fx-padding: 9 0 9 8; }
.combo-box-base { -fx-background-color: rgba(139,92,246,0.04); -fx-background-insets: 0; -fx-background-radius: 10; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 10; }
.combo-box-base:focused { -fx-background-color: rgba(139,92,246,0.06); -fx-background-insets: 0; -fx-border-color: rgba(139,92,246,0.5); }
.combo-box-base .arrow-button { -fx-background-color: transparent; }
.combo-box-base .arrow { -fx-background-color: -muted; }
.combo-box-base > .text-input { -fx-background-color: transparent; -fx-border-color: transparent; -fx-text-fill: -text; }
.combo-box .list-cell { -fx-text-fill: -text; -fx-background-color: transparent; -fx-padding: 8 12; }
.combo-box-popup .list-view { -fx-background-color: #12122a; -fx-background-radius: 10; -fx-border-color: rgba(139,92,246,0.12); -fx-border-radius: 10; }
.combo-box-popup .list-view .list-cell { -fx-text-fill: -text; -fx-background-color: transparent; }
.combo-box-popup .list-view .list-cell:filled:hover, .combo-box-popup .list-view .list-cell:filled:selected { -fx-background-color: rgba(139,92,246,0.14); }
.toggle { -fx-background-color: rgba(255,255,255,0.12); -fx-background-radius: 14; }
.toggle.on { -fx-background-color: linear-gradient(to right, #7c3aed, #6d28d9); }
.toggle-thumb { -fx-background-color: white; -fx-background-radius: 10; }

/* ── scroll / progress ── */
.scroll-pane, .scroll-pane > .viewport { -fx-background-color: transparent; }
.scroll-pane { -fx-padding: 0; -fx-background-insets: 0; }
.scroll-pane .corner { -fx-background-color: transparent; }
.scroll-bar { -fx-background-color: transparent; }
.scroll-bar:vertical { -fx-pref-width: 8; }
.scroll-bar:horizontal { -fx-pref-height: 0; -fx-opacity: 0; }
.scroll-bar .track { -fx-background-color: transparent; }
.scroll-bar .thumb { -fx-background-color: rgba(139,92,246,0.2); -fx-background-radius: 4; }
.scroll-bar .thumb:hover { -fx-background-color: rgba(139,92,246,0.4); }
.scroll-bar .increment-button, .scroll-bar .decrement-button { -fx-padding: 0; -fx-background-color: transparent; }
.scroll-bar .increment-arrow, .scroll-bar .decrement-arrow { -fx-padding: 0; -fx-shape: ""; }
.progress-bar > .track { -fx-background-color: rgba(139,92,246,0.08); -fx-background-radius: 5; -fx-background-insets: 0; }
.progress-bar > .bar { -fx-background-color: linear-gradient(to right, #7c3aed, #6d28d9); -fx-background-radius: 5; -fx-background-insets: 0; -fx-padding: 0; }
.progress-indicator { -fx-progress-color: -accent; }

/* ── performance profile cards ── */
.perf-card { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.06); -fx-border-radius: 16; -fx-padding: 18; -fx-cursor: hand; }
.perf-card:hover { -fx-border-color: rgba(139,92,246,0.3); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.1), 24, 0, 0, 0); }
.perf-card-selected { -fx-border-color: rgba(139,92,246,0.6); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.2), 20, 0, 0, 0); }
.perf-title { -fx-text-fill: -text; -fx-font-size: 15px; -fx-font-weight: bold; }
.perf-desc { -fx-text-fill: -muted; -fx-font-size: 12px; }
.perf-badge { -fx-padding: 3 10; -fx-background-radius: 8; -fx-font-size: 11px; -fx-font-weight: bold; }
.perf-badge-green { -fx-background-color: rgba(34,197,94,0.12); -fx-text-fill: #22c55e; }
.perf-badge-yellow { -fx-background-color: rgba(234,179,8,0.12); -fx-text-fill: #eab308; }
.perf-badge-orange { -fx-background-color: rgba(139,92,246,0.12); -fx-text-fill: #8b5cf6; }

/* ── stat tiles (homepage) ── */
.stat-tile { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 14; -fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 14; -fx-padding: 14 18; }
.stat-value { -fx-text-fill: -text; -fx-font-size: 24px; -fx-font-weight: 900; }
.stat-label { -fx-text-fill: -muted; -fx-font-size: 11px; -fx-font-weight: bold; }

/* ── wardrobe / emotes ── */
.wardrobe-item { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.06); -fx-border-radius: 16; -fx-padding: 16; -fx-cursor: hand; }
.wardrobe-item:hover { -fx-border-color: rgba(139,92,246,0.35); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.1), 20, 0, 0, 0); }
.wardrobe-item-equipped { -fx-border-color: rgba(139,92,246,0.6); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.2), 24, 0, 0, 0); }
.wardrobe-preview { -fx-background-color: rgba(139,92,246,0.04); -fx-background-radius: 12; }
.emote-card { -fx-background-color: rgba(139,92,246,0.04); -fx-background-radius: 14; -fx-border-color: rgba(139,92,246,0.06); -fx-border-radius: 14; -fx-padding: 20; -fx-cursor: hand; -fx-alignment: center; }
.emote-card:hover { -fx-background-color: rgba(139,92,246,0.08); -fx-border-color: rgba(139,92,246,0.25); }
.emote-icon { -fx-font-size: 32px; }
.emote-name { -fx-text-fill: -text; -fx-font-size: 12px; -fx-font-weight: 600; }

/* ── explore feature cards ── */
.explore-card {
    -fx-background-radius: 18;
    -fx-border-radius: 18;
    -fx-border-color: rgba(255,255,255,0.06);
    -fx-padding: 20;
    -fx-cursor: hand;
    -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.3), 16, 0, 0, 4);
}
.explore-card:hover { -fx-border-color: rgba(255,255,255,0.15); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.2), 24, 0, 0, 6); }
.explore-title { -fx-text-fill: white; -fx-font-size: 16px; -fx-font-weight: bold; }
.explore-desc { -fx-text-fill: rgba(255,255,255,0.7); -fx-font-size: 12px; }
.explore-arrow { -fx-background-color: rgba(255,255,255,0.15); -fx-background-radius: 20; -fx-min-width: 32; -fx-min-height: 32; -fx-pref-width: 32; -fx-pref-height: 32; -fx-max-width: 32; -fx-max-height: 32; -fx-alignment: center; -fx-cursor: hand; }
.explore-arrow:hover { -fx-background-color: rgba(255,255,255,0.25); }

/* ── voice chat panel ── */
.voice-panel { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 16; -fx-padding: 16; }
.voice-title { -fx-text-fill: white; -fx-font-size: 15px; -fx-font-weight: bold; }
.voice-mute-btn { -fx-background-color: linear-gradient(to right, #7c3aed, #6d28d9); -fx-background-radius: 20; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 24; -fx-cursor: hand; -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.4), 10, 0, 0, 2); }
.voice-mute-btn:hover { -fx-background-color: linear-gradient(to right, #8b5cf6, #7c3aed); }

/* ── player profile panel ── */
.profile-panel { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 16; -fx-padding: 16; }
.profile-name { -fx-text-fill: white; -fx-font-size: 16px; -fx-font-weight: bold; }
.profile-rank { -fx-text-fill: -accent; -fx-font-size: 12px; }
.level-badge { -fx-background-color: linear-gradient(to right, #ec4899, #be185d); -fx-background-radius: 6; -fx-padding: 2 10; -fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold; }

/* ── quick actions ── */
.quick-action { -fx-background-color: rgba(139,92,246,0.06); -fx-background-radius: 12; -fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 12; -fx-padding: 10 16; -fx-cursor: hand; }
.quick-action:hover { -fx-background-color: rgba(139,92,246,0.12); -fx-border-color: rgba(139,92,246,0.2); }

/* ── performance widget ── */
.perf-widget { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 16; -fx-padding: 16; }
.fps-value { -fx-text-fill: #22c55e; -fx-font-size: 36px; -fx-font-weight: 900; }
.perf-label-sm { -fx-text-fill: -muted; -fx-font-size: 11px; }

/* ── news card ── */
.news-card { -fx-background-color: linear-gradient(to bottom right, #10102a, #0c0c20); -fx-background-radius: 16; -fx-border-color: rgba(139,92,246,0.1); -fx-border-radius: 16; -fx-padding: 16; }

/* ── orphix plus card ── */
.plus-card { -fx-background-color: linear-gradient(to bottom right, rgba(234,179,8,0.08), rgba(234,179,8,0.02)); -fx-background-radius: 14; -fx-border-color: rgba(234,179,8,0.15); -fx-border-radius: 14; -fx-padding: 14; }
.plus-title { -fx-text-fill: #eab308; -fx-font-size: 13.5px; -fx-font-weight: bold; }
.plus-sub { -fx-text-fill: rgba(234,179,8,0.6); -fx-font-size: 11px; }
.plus-btn { -fx-background-color: linear-gradient(to right, #eab308, #ca8a04); -fx-background-radius: 8; -fx-text-fill: #0a0a1a; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 5 14; -fx-cursor: hand; }
.plus-btn:hover { -fx-background-color: linear-gradient(to right, #facc15, #eab308); }

/* ── lightweight mode ── */
.lightweight .btn-cta-glow { -fx-effect: none; }
.lightweight .btn-cta-glow:hover { -fx-effect: none; }
.lightweight .card-hover:hover { -fx-effect: none; }
.lightweight .perf-card-selected { -fx-effect: none; }
.lightweight .wardrobe-item:hover { -fx-effect: none; }
.lightweight .wardrobe-item-equipped { -fx-effect: none; }
.lightweight .explore-card { -fx-effect: none; }
.lightweight .explore-card:hover { -fx-effect: none; }
/* ===== ORPHIX premium polish: violet/graphite, blocky cube edges =====
   Sharper corners, a lit top bevel and a hard bottom edge make every control
   read like a Minecraft block face instead of a soft web pill. This layer
   overrides the base styles above; layout and behaviour are unchanged. */
.root { -fx-font-family: "Inter", "Segoe UI", "Helvetica Neue", "SF Pro Text", sans-serif; }
.app-root { -fx-background-color: linear-gradient(to bottom right, #0b0b16, #0d0819 55%, #08080f); -fx-border-color: rgba(139,92,246,0.22); }
.sidebar { -fx-background-color: linear-gradient(to bottom, #10101e, #0a0a14); -fx-border-color: rgba(139,92,246,0.14); }
.top-bar { -fx-background-color: linear-gradient(to right, #10101e, #0b0b16); -fx-border-color: rgba(139,92,246,0.14); }

/* buttons A-to-Z: cube bevel, press travel, visible keyboard focus */
.btn { -fx-background-radius: 8; -fx-border-radius: 8; -fx-background-color: linear-gradient(to bottom, #1a1a2e, #12121f); -fx-border-color: rgba(167,139,250,0.28) rgba(0,0,0,0.55) rgba(0,0,0,0.7) rgba(167,139,250,0.18); -fx-border-width: 1 1 2 1; }
.btn:hover { -fx-background-color: linear-gradient(to bottom, #23233c, #171728); -fx-border-color: rgba(167,139,250,0.55) rgba(0,0,0,0.55) rgba(0,0,0,0.7) rgba(167,139,250,0.35); }
.btn:pressed { -fx-translate-y: 1; -fx-background-color: linear-gradient(to bottom, #12121f, #0d0d18); -fx-border-width: 1; }
.btn:focused { -fx-border-color: #a78bfa; -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.55), 12, 0, 0, 0); }
.btn-primary { -fx-background-color: linear-gradient(to bottom, #8b5cf6, #6d28d9 55%, #5b21b6); -fx-border-color: rgba(221,214,254,0.65) rgba(0,0,0,0.45) rgba(0,0,0,0.65) rgba(221,214,254,0.35); -fx-border-width: 1 1 3 1; }
.btn-primary:hover { -fx-background-color: linear-gradient(to bottom, #a78bfa, #7c3aed 55%, #6d28d9); }
.btn-primary:pressed { -fx-translate-y: 2; -fx-border-width: 1 1 1 1; }
.btn-danger { -fx-background-radius: 8; -fx-border-radius: 8; -fx-border-width: 1 1 2 1; }
.btn-danger:pressed { -fx-translate-y: 1; }
.btn-small { -fx-background-radius: 6; -fx-border-radius: 6; }
.btn-link { -fx-background-radius: 6; -fx-border-radius: 6; }
.btn-link:focused { -fx-border-color: rgba(167,139,250,0.6); }
.btn-cta, .btn-cta-glow { -fx-background-color: linear-gradient(to bottom, #8b5cf6, #6d28d9 60%, #4c1d95); -fx-background-radius: 10 0 0 10; -fx-border-color: rgba(221,214,254,0.7) transparent rgba(0,0,0,0.7) rgba(221,214,254,0.4); -fx-border-width: 1 0 4 1; }
.btn-cta:hover, .btn-cta-glow:hover { -fx-background-color: linear-gradient(to bottom, #a78bfa, #7c3aed 60%, #5b21b6); }
.btn-cta:pressed, .btn-cta-glow:pressed { -fx-translate-y: 2; -fx-border-width: 1 0 1 1; }
.btn-cta-side { -fx-background-radius: 0 10 10 0; -fx-border-color: rgba(221,214,254,0.5) rgba(0,0,0,0.5) rgba(0,0,0,0.7) transparent; -fx-border-width: 1 1 4 0; }
.btn-cta-side:pressed { -fx-translate-y: 2; -fx-border-width: 1 1 1 0; }
.win-btn { -fx-background-radius: 6; -fx-border-radius: 6; }
.plus-btn { -fx-background-radius: 6; -fx-border-width: 1 1 2 1; -fx-border-color: rgba(255,255,255,0.5) rgba(0,0,0,0.4) rgba(0,0,0,0.55) rgba(255,255,255,0.3); }
.plus-btn:pressed { -fx-translate-y: 1; }

/* nav + chips: square cube tiles */
.nav-item { -fx-background-radius: 8; -fx-border-radius: 8; -fx-border-color: transparent; -fx-border-width: 1; }
.nav-item:hover { -fx-background-color: linear-gradient(to right, rgba(139,92,246,0.16), rgba(139,92,246,0.04)); -fx-border-color: rgba(139,92,246,0.25); }
.chip { -fx-background-radius: 10; -fx-border-radius: 10; -fx-border-width: 1 1 2 1; }
.chip:pressed { -fx-translate-y: 1; }

/* cards: graphite block with violet top edge */
.card, .perf-widget, .news-card { -fx-background-color: linear-gradient(to bottom right, #141424, #0e0e1a); -fx-background-radius: 10; -fx-border-radius: 10; -fx-border-color: rgba(167,139,250,0.28) rgba(139,92,246,0.10) rgba(0,0,0,0.6) rgba(139,92,246,0.10); -fx-border-width: 1 1 2 1; }
.card-hover:hover { -fx-border-color: rgba(167,139,250,0.55) rgba(139,92,246,0.3) rgba(0,0,0,0.6) rgba(139,92,246,0.3); -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.28), 26, 0, 0, 6); }
.card-selected { -fx-border-color: #8b5cf6; -fx-border-width: 1 1 3 1; }
.card-add { -fx-background-radius: 10; -fx-border-radius: 10; }
.hero { -fx-background-radius: 14; -fx-border-radius: 14; -fx-border-color: rgba(167,139,250,0.35) rgba(139,92,246,0.14) rgba(0,0,0,0.65) rgba(139,92,246,0.14); -fx-border-width: 1 1 3 1; }
.modal { -fx-background-radius: 14; -fx-border-radius: 14; -fx-border-color: rgba(167,139,250,0.35) rgba(139,92,246,0.14) rgba(0,0,0,0.7) rgba(139,92,246,0.14); -fx-border-width: 1 1 3 1; }
.toast { -fx-background-radius: 8; -fx-border-radius: 8; -fx-border-width: 1 1 3 1; }
.dd-menu { -fx-background-radius: 10; -fx-border-radius: 10; }
.dd-item { -fx-background-radius: 6; -fx-border-radius: 6; }
.option-row { -fx-background-radius: 10; -fx-border-radius: 10; -fx-border-width: 1 1 2 1; }
.quick-action { -fx-background-radius: 8; -fx-border-radius: 8; -fx-border-width: 1 1 2 1; }
.quick-action:hover { -fx-border-color: rgba(167,139,250,0.45); }
.profile-icon { -fx-background-radius: 8; }
.badge { -fx-background-radius: 5; }
.code-box { -fx-background-radius: 10; -fx-border-radius: 10; -fx-border-width: 1 1 3 1; }

/* inputs: inset cube wells with violet focus */
.text-field, .text-area, .search-box, .combo-box-base { -fx-background-radius: 8; -fx-border-radius: 8; -fx-background-color: linear-gradient(to bottom, #0c0c18, #101020); }
.text-field:focused, .text-area:focused, .combo-box-base:focused { -fx-border-color: #8b5cf6; -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.4), 10, 0, 0, 0); }
.combo-box-popup .list-view { -fx-background-radius: 8; -fx-border-radius: 8; }
.toggle { -fx-background-radius: 6; }
.toggle-thumb { -fx-background-radius: 4; }
.scroll-bar .thumb { -fx-background-radius: 3; }
.scroll-bar .thumb:hover { -fx-background-color: rgba(139,92,246,0.55); }

/* reusable cube decorations */
.cube { -fx-background-color: linear-gradient(to bottom right, #8b5cf6, #5b21b6); -fx-background-radius: 3; -fx-border-color: rgba(221,214,254,0.7) rgba(0,0,0,0.5) rgba(0,0,0,0.65) rgba(221,214,254,0.35); -fx-border-width: 1 1 2 1; -fx-border-radius: 3; }
.cube-dim { -fx-background-color: linear-gradient(to bottom right, #26263c, #141424); -fx-background-radius: 3; -fx-border-color: rgba(167,139,250,0.3) rgba(0,0,0,0.5) rgba(0,0,0,0.6) rgba(167,139,250,0.15); -fx-border-width: 1 1 2 1; -fx-border-radius: 3; }
.cube-row { -fx-spacing: 5; -fx-alignment: center-left; }

/* ── stage C polish: graphite/violet depth, focus visibility ── */
.card, .profile-panel, .news-card, .perf-card {
    -fx-background-color: linear-gradient(to bottom right, #14142e, #0b0b1e);
    -fx-border-color: rgba(151,104,255,0.14);
}
.card-hover:hover, .perf-card:hover {
    -fx-border-color: rgba(167,139,250,0.45);
    -fx-effect: dropshadow(gaussian, rgba(124,58,237,0.28), 26, 0, 0, 4);
}
.btn:focused, .btn-primary:focused, .nav-item:focused, .chip:focused {
    -fx-border-color: rgba(196,167,255,0.85);
    -fx-effect: dropshadow(gaussian, rgba(139,92,246,0.45), 12, 0, 0, 0);
}
.text-field:focused, .choice-box:focused, .combo-box:focused {
    -fx-border-color: rgba(167,139,250,0.7);
}
.scroll-pane > .viewport { -fx-background-color: transparent; }
""";
}
