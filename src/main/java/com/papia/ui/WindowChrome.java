package com.papia.ui;

import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

public final class WindowChrome {
    private WindowChrome() {}

    public static void makeDraggable(Node handle, Stage stage) {
        final double[] off = new double[2];
        final boolean[] dragging = {false};

        handle.setOnMousePressed(e -> {
            if (!stage.isMaximized()) {
                off[0] = e.getScreenX() - stage.getX();
                off[1] = e.getScreenY() - stage.getY();
                dragging[0] = true;
            }
            e.consume();
        });

        handle.setOnMouseDragged(e -> {
            if (!stage.isMaximized() && dragging[0]) {
                stage.setX(e.getScreenX() - off[0]);
                stage.setY(e.getScreenY() - off[1]);
            }
            e.consume();
        });

        handle.setOnMouseReleased(e -> {
            dragging[0] = false;
            e.consume();
        });

        handle.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && e.getTarget() instanceof Node n
                    && (n == handle || n.getStyleClass().contains("drag-ok"))) {
                stage.setMaximized(!stage.isMaximized());
            }
        });
    }

    public static void enableResize(Stage stage, Scene scene, double border) {
        final int[] edge = {0};
        // [screenX, screenY, stageX, stageY, stageW, stageH]
        final double[] st = new double[6];

        scene.addEventFilter(MouseEvent.MOUSE_MOVED, e -> {
            if (stage.isMaximized()) {
                scene.setCursor(Cursor.DEFAULT);
                edge[0] = 0;
                return;
            }
            edge[0] = hitTest(e.getSceneX(), e.getSceneY(), scene.getWidth(), scene.getHeight(), border);
            scene.setCursor(cursorFor(edge[0]));
        });

        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            // Re-evaluate edge on press — avoids stale edge from fast mouse moves
            if (!stage.isMaximized()) {
                edge[0] = hitTest(e.getSceneX(), e.getSceneY(), scene.getWidth(), scene.getHeight(), border);
            } else {
                edge[0] = 0;
            }

            if (edge[0] != 0) {
                st[0] = e.getScreenX();
                st[1] = e.getScreenY();
                st[2] = stage.getX();
                st[3] = stage.getY();
                st[4] = stage.getWidth();
                st[5] = stage.getHeight();
                e.consume();
            }
        });

        scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            int m = edge[0];
            if (m == 0) return;

            double dx = e.getScreenX() - st[0];
            double dy = e.getScreenY() - st[1];
            double minW = Math.max(stage.getMinWidth(), 1);
            double minH = Math.max(stage.getMinHeight(), 1);

            // Compute new bounds first, then apply — avoids feedback jitter
            double newX = st[2], newY = st[3];
            double newW = st[4], newH = st[5];

            if ((m & 2) != 0) newW = Math.max(minW, st[4] + dx);
            if ((m & 8) != 0) newH = Math.max(minH, st[5] + dy);

            if ((m & 1) != 0) {
                newW = Math.max(minW, st[4] - dx);
                newX = st[2] + (st[4] - newW); // anchor right edge
            }
            if ((m & 4) != 0) {
                newH = Math.max(minH, st[5] - dy);
                newY = st[3] + (st[5] - newH); // anchor bottom edge
            }

            // Apply all at once to reduce flicker on Windows
            stage.setX(newX);
            stage.setY(newY);
            stage.setWidth(newW);
            stage.setHeight(newH);

            e.consume();
        });

        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (edge[0] != 0) {
                edge[0] = 0;
                scene.setCursor(Cursor.DEFAULT);
                e.consume();
            }
        });
    }

    // Extracted hit-test so both MOVED and PRESSED use identical logic
    private static int hitTest(double sx, double sy, double w, double h, double b) {
        int m = 0;
        if (sx < b)     m |= 1;
        if (sx > w - b) m |= 2;
        if (sy < b)     m |= 4;
        if (sy > h - b) m |= 8;
        return m;
    }

    private static Cursor cursorFor(int m) {
        return switch (m) {
            case 1, 2  -> Cursor.H_RESIZE;
            case 4, 8  -> Cursor.V_RESIZE;
            case 5     -> Cursor.NW_RESIZE;
            case 6     -> Cursor.NE_RESIZE;
            case 9     -> Cursor.SW_RESIZE;
            case 10    -> Cursor.SE_RESIZE;
            default    -> Cursor.DEFAULT;
        };
    }
}