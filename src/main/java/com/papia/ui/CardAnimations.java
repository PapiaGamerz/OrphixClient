package com.papia.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.scene.effect.DropShadow;
import javafx.scene.paint.Color;
import javafx.util.Duration;

public final class CardAnimations {
    private CardAnimations() {}

    public static void animateIn(Node card, int index) {
        card.setOpacity(0);
        card.setTranslateY(20);

        FadeTransition fade = new FadeTransition(Duration.millis(350), card);
        fade.setToValue(1);

        TranslateTransition slide = new TranslateTransition(Duration.millis(350), card);
        slide.setToY(0);
        slide.setInterpolator(Interpolator.EASE_OUT);

        ParallelTransition in = new ParallelTransition(fade, slide);
        in.setDelay(Duration.millis(index * 60L));
        in.play();

        DropShadow glow = new DropShadow(0, Color.web("#8b5cf6", 0.55));
        card.setEffect(glow);

        card.setOnMouseEntered(e -> hover(card, glow, 1.04, -3, 18));
        card.setOnMouseExited(e  -> hover(card, glow, 1.00,  0,  0));
    }

public static void attachHover(Node card) {
    DropShadow glow = new DropShadow(0, Color.web("#8b5cf6", 0.55));
    card.setEffect(glow);
    card.setOnMouseEntered(e -> hover(card, glow, 1.04, -3, 18));
    card.setOnMouseExited(e  -> hover(card, glow, 1.00,  0,  0));
}

    private static void hover(Node n, DropShadow g, double scale, double y, double radius) {
        new Timeline(new KeyFrame(Duration.millis(160),
            new KeyValue(n.scaleXProperty(), scale, Interpolator.EASE_OUT),
            new KeyValue(n.scaleYProperty(), scale, Interpolator.EASE_OUT),
            new KeyValue(n.translateYProperty(), y, Interpolator.EASE_OUT),
            new KeyValue(g.radiusProperty(), radius))).play();
    }
}