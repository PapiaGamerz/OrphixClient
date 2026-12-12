package com.papia.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;

import java.util.Random;

public final class HeroArt extends Pane {
    private final Canvas canvas = new Canvas();
    private final long seed;
    private double lastW = -1, lastH = -1;

    public HeroArt(long seed) {
        this.seed = seed;
        getChildren().add(canvas);
        setMinSize(0, 0);
        setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        setMouseTransparent(true);
    }

    @Override
    protected void layoutChildren() {
        double w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (w != lastW || h != lastH) {
            canvas.setWidth(w);
            canvas.setHeight(h);
            lastW = w;
            lastH = h;
            draw(w, h);
        }
    }

    private void draw(double w, double h) {
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        g.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
            new Stop(0, Color.web("#070d1a")),
            new Stop(0.5, Color.web("#12354a")),
            new Stop(1, Color.web("#c77a2b"))));
        g.fillRect(0, 0, w, h);

        Random r = new Random(seed);
        double b = Math.max(8, Math.round(h / 20.0));

        for (int i = 0; i < 45; i++) {
            g.setFill(Color.rgb(255, 255, 255, 0.25 + r.nextDouble() * 0.6));
            double sz = r.nextBoolean() ? 2 : 3;
            g.fillRect(r.nextDouble() * w, r.nextDouble() * h * 0.45, sz, sz);
        }

        double mx = w * (0.55 + r.nextDouble() * 0.3), my = h * 0.12;
        g.setFill(Color.web("#dfe8f2"));
        g.fillRect(mx, my, b * 1.6, b * 1.6);
        g.setFill(Color.web("#b9c7d8"));
        g.fillRect(mx + b * 0.5, my + b * 0.5, b * 0.5, b * 0.5);

        double[] base = {0.58, 0.68, 0.80};
        Color fog = Color.web("#14324a");
        Color grass = Color.web("#5da93a");
        Color dirt = Color.web("#7a5230");
        int cols = (int) Math.ceil(w / b) + 1;

        for (int L = 0; L < 3; L++) {
            double f = (2 - L) * 0.28;
            Color gc = grass.interpolate(fog, f);
            Color dc = dirt.interpolate(fog, f);
            double p1 = r.nextDouble() * 10, p2 = r.nextDouble() * 10;
            for (int i = 0; i < cols; i++) {
                double x = i * b;
                double y = h * base[L] + Math.sin(i * 0.35 + p1) * b * 2 + Math.sin(i * 0.13 + p2) * b * 3;
                double yq = Math.round(y / b) * b;
                double shade = 0.92 + r.nextDouble() * 0.12;
                g.setFill(gc.deriveColor(0, 1, shade, 1));
                g.fillRect(x, yq, b + 0.5, b);
                g.setFill(dc.deriveColor(0, 1, shade, 1));
                g.fillRect(x, yq + b, b + 0.5, Math.max(0, h - yq - b));
                if (L == 1 && r.nextDouble() < 0.07) {
                    g.setFill(Color.web("#5b3d1e").interpolate(fog, f));
                    g.fillRect(x + b * 0.3, yq - 2 * b, b * 0.4, 2 * b);
                    g.setFill(Color.web("#2f7a2a").interpolate(fog, f));
                    g.fillRect(x - b, yq - 4 * b, 3 * b, 2 * b);
                }
            }
        }
    }
}