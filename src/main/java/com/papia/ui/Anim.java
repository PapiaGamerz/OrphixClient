package com.papia.ui;

import javafx.animation.*;
import javafx.scene.Node;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;

/** Lightweight one-shot animations only. Nothing here loops, so idle CPU/GPU stays at zero. */
public final class Anim {
    private Anim() {}

    public static volatile boolean enabled = true;
    private static final Interpolator EASE = Interpolator.SPLINE(0.2, 0.8, 0.2, 1.0);

    private static void play(Node n, String key, Animation a) {
        Object prev = n.getProperties().put("anim." + key, a);
        if (prev instanceof Animation p) p.stop();
        a.play();
    }

    public static void fadeTo(Node n, double to, int ms) {
        if (!enabled) { n.setOpacity(to); return; }
        FadeTransition t = new FadeTransition(Duration.millis(ms), n);
        t.setToValue(to);
        t.setInterpolator(EASE);
        play(n, "fade", t);
    }

    public static void fadeOutThen(Node n, int ms, Runnable done) {
        if (!enabled) { n.setOpacity(0); if (done != null) done.run(); return; }
        FadeTransition t = new FadeTransition(Duration.millis(ms), n);
        t.setToValue(0);
        t.setOnFinished(e -> { if (done != null) done.run(); });
        play(n, "fade", t);
    }

    public static void slideTo(Node n, double y, int ms) {
        if (!enabled) { n.setTranslateY(y); return; }
        TranslateTransition t = new TranslateTransition(Duration.millis(ms), n);
        t.setToY(y);
        t.setInterpolator(EASE);
        play(n, "slide", t);
    }

    public static void slideXTo(Node n, double x, int ms) {
        if (!enabled) { n.setTranslateX(x); return; }
        TranslateTransition t = new TranslateTransition(Duration.millis(ms), n);
        t.setToX(x);
        t.setInterpolator(EASE);
        play(n, "slidex", t);
    }

    public static void scaleTo(Node n, double s, int ms) {
        if (!enabled) { n.setScaleX(s); n.setScaleY(s); return; }
        ScaleTransition t = new ScaleTransition(Duration.millis(ms), n);
        t.setToX(s);
        t.setToY(s);
        t.setInterpolator(EASE);
        play(n, "scale", t);
    }

    public static void scaleYTo(Node n, double s, int ms) {
        if (!enabled) { n.setScaleY(s); return; }
        ScaleTransition t = new ScaleTransition(Duration.millis(ms), n);
        t.setToY(s);
        t.setInterpolator(EASE);
        play(n, "scaley", t);
    }

    public static void pageIn(Node n) {
        if (!enabled) { n.setOpacity(1); n.setTranslateY(0); return; }
        n.setOpacity(0);
        n.setTranslateY(14);
        fadeTo(n, 1, 220);
        slideTo(n, 0, 260);
    }

    public static void popIn(Node n) {
        if (!enabled) { n.setOpacity(1); return; }
        n.setOpacity(0);
        n.setScaleX(0.95);
        n.setScaleY(0.95);
        n.setTranslateY(-4);
        fadeTo(n, 1, 140);
        scaleTo(n, 1, 160);
        slideTo(n, 0, 160);
    }

    public static void pulse(Node n) {
        if (!enabled) return;
        ScaleTransition t = new ScaleTransition(Duration.millis(130), n);
        t.setToX(1.04);
        t.setToY(1.04);
        t.setAutoReverse(true);
        t.setCycleCount(2);
        play(n, "scale", t);
    }

    public static void hoverLift(Node n) {
        n.addEventHandler(MouseEvent.MOUSE_ENTERED, e -> slideTo(n, -3, 140));
        n.addEventHandler(MouseEvent.MOUSE_EXITED, e -> slideTo(n, 0, 160));
    }

    public static void hoverScale(Node n, double s) {
        n.getProperties().put("hoverScale", s);
        n.addEventHandler(MouseEvent.MOUSE_ENTERED, e -> scaleTo(n, s, 140));
        n.addEventHandler(MouseEvent.MOUSE_EXITED, e -> scaleTo(n, 1.0, 160));
    }

    public static void press(Node n) {
        n.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> scaleTo(n, 0.96, 70));
        n.addEventHandler(MouseEvent.MOUSE_RELEASED, e -> {
            Object o = n.getProperties().get("hoverScale");
            scaleTo(n, n.isHover() && o instanceof Double d ? d : 1.0, 120);
        });
    }
}