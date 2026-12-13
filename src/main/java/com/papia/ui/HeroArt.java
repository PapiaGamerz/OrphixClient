package com.papia.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

public final class HeroArt extends Pane {
    private final Canvas canvas = new Canvas();
    private final ImageView bgImage = new ImageView();
    private final long seed;
    private double lastW = -1, lastH = -1;
    private boolean hasImage;

    public HeroArt(long seed) {
        this.seed = seed;
        bgImage.setPreserveRatio(false);
        bgImage.setSmooth(true);
        bgImage.setMouseTransparent(true);
        bgImage.setVisible(false);
        getChildren().addAll(canvas, bgImage);
        setMinSize(0, 0);
        setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        setMouseTransparent(true);
    }

    public void loadBackground(Path dataRoot) {
        for (String name : new String[]{"hero-bg.png", "hero-bg.jpg"}) {
            Path bg = dataRoot.resolve("ui").resolve(name);
            if (Files.isRegularFile(bg)) {
                try {
                    Image img = new Image(bg.toUri().toString(), 0, 0, true, true);
                    if (!img.isError()) { applyImage(img); return; }
                } catch (Exception ignored) {}
            }
        }
        try {
            var stream = getClass().getResourceAsStream("/images/hero-bg.jpg");
            if (stream != null) {
                Image img = new Image(stream);
                if (!img.isError()) { applyImage(img); return; }
            }
        } catch (Exception ignored) {}
        hasImage = false;
        bgImage.setVisible(false);
        canvas.setVisible(true);
    }

    private void applyImage(Image img) {
        bgImage.setImage(img);
        hasImage = true;
        bgImage.setVisible(true);
        canvas.setVisible(false);
        forceRedraw();
    }

    private void forceRedraw() {
        lastW = -1;
        lastH = -1;
        requestLayout();
    }

    @Override
    protected void layoutChildren() {
        double w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (hasImage) {
            bgImage.setFitWidth(w);
            bgImage.setFitHeight(h);
        }
        if (w != lastW || h != lastH) {
            canvas.setWidth(w);
            canvas.setHeight(h);
            lastW = w;
            lastH = h;
            if (!hasImage) draw(w, h);
        }
    }

    private void draw(double w, double h) {
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);

        // deep indigo/purple gradient sky
        g.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
            new Stop(0.0, Color.web("#030310")),
            new Stop(0.20, Color.web("#0a0828")),
            new Stop(0.45, Color.web("#14103a")),
            new Stop(0.65, Color.web("#1a0a30")),
            new Stop(0.80, Color.web("#0e0820")),
            new Stop(1.0, Color.web("#080614"))));
        g.fillRect(0, 0, w, h);

        // purple nebula glow
        g.setFill(new RadialGradient(0, 0, w * 0.65, h * 0.4, w * 0.5, false,
            CycleMethod.NO_CYCLE,
            new Stop(0, Color.rgb(139, 92, 246, 0.14)),
            new Stop(0.4, Color.rgb(99, 102, 241, 0.06)),
            new Stop(1, Color.TRANSPARENT)));
        g.fillRect(0, 0, w, h);

        // secondary pink glow
        g.setFill(new RadialGradient(0, 0, w * 0.3, h * 0.6, w * 0.35, false,
            CycleMethod.NO_CYCLE,
            new Stop(0, Color.rgb(236, 72, 153, 0.06)),
            new Stop(0.5, Color.rgb(236, 72, 153, 0.02)),
            new Stop(1, Color.TRANSPARENT)));
        g.fillRect(0, 0, w, h);

        Random r = new Random(seed);

        // stars
        for (int i = 0; i < 90; i++) {
            double brightness = 0.3 + r.nextDouble() * 0.7;
            double sz = r.nextDouble() < 0.12 ? 2.5 : (r.nextDouble() < 0.4 ? 2 : 1.5);
            g.setFill(Color.rgb(255, 255, 255, brightness * 0.5));
            g.fillOval(r.nextDouble() * w, r.nextDouble() * h * 0.5, sz, sz);
        }

        // horizon glow line
        double horizonY = h * 0.62;
        g.setFill(new LinearGradient(0, horizonY - h * 0.06, 0, horizonY + h * 0.02,
            false, CycleMethod.NO_CYCLE,
            new Stop(0, Color.TRANSPARENT),
            new Stop(0.5, Color.rgb(139, 92, 246, 0.08)),
            new Stop(1, Color.TRANSPARENT)));
        g.fillRect(0, horizonY - h * 0.06, w, h * 0.08);

        double b = Math.max(8, Math.round(h / 22.0));

        // mountain silhouettes
        Color[] mountainColors = {
            Color.web("#0c0820"), Color.web("#0e0a24"), Color.web("#100e28")
        };
        double[] mountainBase = {0.52, 0.58, 0.64};
        for (int L = 0; L < 3; L++) {
            Color mc = mountainColors[L];
            double p1 = r.nextDouble() * 10, p2 = r.nextDouble() * 10;
            g.setFill(mc);
            g.beginPath();
            g.moveTo(0, h);
            int cols = (int) Math.ceil(w / (b * 0.8)) + 1;
            for (int i = 0; i <= cols; i++) {
                double x = i * b * 0.8;
                double y = h * mountainBase[L]
                    + Math.sin(i * 0.22 + p1) * b * 2.5
                    + Math.sin(i * 0.08 + p2) * b * 4
                    + Math.sin(i * 0.5 + p1 * 2) * b * 0.8;
                g.lineTo(x, y);
            }
            g.lineTo(w, h);
            g.closePath();
            g.fill();
        }

        // terrain
        Color fog = Color.web("#0a0820");
        Color grass = Color.web("#1a3a2e");
        Color dirt = Color.web("#1a1030");
        double[] base = {0.70, 0.80, 0.90};
        int terrainCols = (int) Math.ceil(w / b) + 1;

        for (int L = 0; L < 3; L++) {
            double f = (2 - L) * 0.3;
            Color gc = grass.interpolate(fog, f);
            Color dc = dirt.interpolate(fog, f);
            double p1 = r.nextDouble() * 10, p2 = r.nextDouble() * 10;
            for (int i = 0; i < terrainCols; i++) {
                double x = i * b;
                double y = h * base[L]
                    + Math.sin(i * 0.35 + p1) * b * 1.5
                    + Math.sin(i * 0.13 + p2) * b * 2;
                double yq = Math.round(y / b) * b;
                double shade = 0.85 + r.nextDouble() * 0.15;
                g.setFill(gc.deriveColor(0, 1, shade, 1));
                g.fillRect(x, yq, b + 0.5, b);
                g.setFill(dc.deriveColor(0, 1, shade, 1));
                g.fillRect(x, yq + b, b + 0.5, Math.max(0, h - yq - b));

                if (L == 1 && r.nextDouble() < 0.06) {
                    Color trunk = Color.web("#14081a").interpolate(fog, f);
                    Color leaves = Color.web("#0e1a2a").interpolate(fog, f);
                    g.setFill(trunk);
                    g.fillRect(x + b * 0.3, yq - 3 * b, b * 0.4, 3 * b);
                    g.setFill(leaves);
                    g.fillRect(x - b * 0.5, yq - 5 * b, 2 * b, 2.5 * b);
                    g.fillRect(x - b * 0.2, yq - 6 * b, 1.4 * b, 1.5 * b);
                }
            }
        }

        // bottom fog
        g.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
            new Stop(0.0, Color.TRANSPARENT),
            new Stop(0.6, Color.TRANSPARENT),
            new Stop(1.0, Color.rgb(8, 6, 20, 0.6))));
        g.fillRect(0, 0, w, h);
    }
}
