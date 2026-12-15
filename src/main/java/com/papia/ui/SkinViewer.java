package com.papia.ui;

import javafx.animation.AnimationTimer;
import javafx.scene.AmbientLight;
import javafx.scene.Group;
import javafx.scene.PerspectiveCamera;
import javafx.scene.SceneAntialiasing;
import javafx.scene.SubScene;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Rotate;

/** Rotatable 3D Minecraft player preview. Drag with the mouse to rotate. */
public class SkinViewer extends StackPane {

    // Render both sides so the rear skin faces are never discarded by winding/culling differences.
    private static final CullFace CULL = CullFace.NONE;
    private final Group model = new Group();
    private final Rotate rotY = new Rotate(25, Rotate.Y_AXIS);
    private final Rotate rotX = new Rotate(-8, Rotate.X_AXIS);
    private final Rotate wavePose = new Rotate(0, Rotate.Z_AXIS);
    private final AnimationTimer spin;
    private long waveStarted;
    private Group wavingArm;
    private boolean dragging;
    private double lastX, lastY;
    private final PerspectiveCamera cam;

    public SkinViewer() {
        Group world = new Group(model, new AmbientLight(Color.WHITE));
        model.getTransforms().addAll(rotX, rotY);

        SubScene sub = new SubScene(world, 300, 380, true, SceneAntialiasing.BALANCED);
        cam = new PerspectiveCamera(true);
        cam.setFieldOfView(30);
        cam.setNearClip(0.1);
        cam.setFarClip(1000);
        cam.setTranslateZ(-85);
        cam.setTranslateY(-2);
        sub.setCamera(cam);
        sub.setFill(Color.TRANSPARENT);
        sub.widthProperty().bind(widthProperty());
        sub.heightProperty().bind(heightProperty());
        getChildren().add(sub);

        setStyle("-fx-cursor: move;");
        setOnMousePressed(e -> { dragging = true; lastX = e.getSceneX(); lastY = e.getSceneY(); });
        setOnMouseDragged(e -> {
            rotY.setAngle(rotY.getAngle() + (e.getSceneX() - lastX) * 0.8);
            double newXAngle = rotX.getAngle() + (e.getSceneY() - lastY) * 0.5;
            rotX.setAngle(Math.max(-45, Math.min(45, newXAngle)));
            lastX = e.getSceneX();
            lastY = e.getSceneY();
        });
        setOnMouseReleased(e -> dragging = false);

        setOnScroll(e -> {
            double z = cam.getTranslateZ() + e.getDeltaY() * 0.15;
            cam.setTranslateZ(Math.max(-150, Math.min(-40, z)));
        });

        spin = new AnimationTimer() {
            @Override public void handle(long now) {
                if (wavingArm == null || waveStarted == 0) { stop(); return; }
                double t = (now - waveStarted) / 1_000_000_000.0;
                if (t >= 1.35) {
                    wavePose.setAngle(0);
                    waveStarted = 0;
                    stop();
                    return;
                }
                double in = Math.min(1, t / 0.18);
                double out = t < 1.08 ? 1 : Math.max(0, (1.35 - t) / 0.27);
                wavePose.setAngle(in * out * (112 + Math.sin(t * 18) * 24));
            }
        };
    }

    public void dispose() { spin.stop(); }

    public void clear() { model.getChildren().clear(); }

    public void resetView() {
        rotY.setAngle(25);
        rotX.setAngle(-8);
        cam.setTranslateZ(-85);
    }

    public void setSkin(SkinTools.Skin skin) {
        model.getChildren().clear();
        wavingArm = null;
        wavePose.setAngle(0);
        if (skin == null) return;

        Image composited = composite(skin.image);
        PhongMaterial mat = new PhongMaterial(Color.WHITE);
        mat.setDiffuseMap(SkinTools.upscale(composited, 8));

        int aw = skin.slim ? 3 : 4;
        double ax = 4 + aw / 2.0;

        wavingArm = new Group(box(-ax, 6, 0, aw, 12, 4, 0, 40, 16, mat));
        wavingArm.setTranslateY(-10);
        // Minecraft arms rotate from the shoulder joint. The skin cube is positioned
        // below that joint, so pivoting at the group's origin made the hand drift sideways.
        wavePose.setPivotX(-ax);
        wavePose.setPivotY(10);
        wavingArm.getTransforms().add(wavePose);
        model.getChildren().addAll(
            box(0, -14, 0, 8, 8, 8, 0, 0, 0, mat),
            box(0, -4, 0, 8, 12, 4, 0, 16, 16, mat),
            wavingArm,
            box(ax, -4, 0, aw, 12, 4, 0, 32, 48, mat),
            box(-2, 8, 0, 4, 12, 4, 0, 0, 16, mat),
            box(2, 8, 0, 4, 12, 4, 0, 16, 48, mat));
    }

    /** Play a short wave on the currently previewed 3D skin. */
    public void playWave() {
        if (wavingArm == null) return;
        waveStarted = System.nanoTime();
        spin.start();
    }

    private static Image composite(Image src) {
        int w = (int) src.getWidth(), h = (int) src.getHeight();
        PixelReader pr = src.getPixelReader();
        WritableImage out = new WritableImage(w, h);
        PixelWriter pw = out.getPixelWriter();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                pw.setArgb(x, y, pr.getArgb(x, y) | 0xFF000000);
        int[][] map = {
            {32, 0, 0, 0, 32, 16},
            {16, 32, 16, 16, 24, 16},
            {40, 32, 40, 16, 16, 16},
            {48, 48, 32, 48, 16, 16},
            {0, 32, 0, 16, 16, 16},
            {0, 48, 16, 48, 16, 16},
        };
        for (int[] m : map) {
            for (int dy = 0; dy < m[5]; dy++)
                for (int dx = 0; dx < m[4]; dx++) {
                    int sx = m[0] + dx, sy = m[1] + dy;
                    if (sx >= w || sy >= h) continue;
                    int argb = pr.getArgb(sx, sy);
                    if ((argb >>> 24) > 0)
                        pw.setArgb(m[2] + dx, m[3] + dy, argb | 0xFF000000);
                }
        }
        return out;
    }

    /** Box whose UVs follow the Minecraft skin layout (origin u,v on a 64x64 texture). */
    private MeshView box(double cx, double cy, double cz,
                         double w, double h, double d, double inf,
                         int u, int v, PhongMaterial mat) {
        // Expand outer layers only in X/Z. Do not expand vertically: that made
        // the jacket/sleeve texture intrude into the neck/head area.
        float hx = (float) (w / 2 + inf);
        float hy = (float) (h / 2);
        float hz = (float) (d / 2 + inf);
        int iw = (int) w, ih = (int) h, id = (int) d;

        // corners per face: TL, TR, BR, BL (as seen from outside)
        float[][][] c = {
            // back
            {{hx, -hy, hz}, {-hx, -hy, hz}, {-hx, hy, hz}, {hx, hy, hz}},
            // right (x-)
            {{-hx, -hy, hz}, {-hx, -hy, -hz}, {-hx, hy, -hz}, {-hx, hy, hz}},
            // left (x+)
            {{hx, -hy, -hz}, {hx, -hy, hz}, {hx, hy, hz}, {hx, hy, -hz}},
            // bottom
            {{-hx, hy, -hz}, {hx, hy, -hz}, {hx, hy, hz}, {-hx, hy, hz}},
            // top
            {{-hx, -hy, hz}, {hx, -hy, hz}, {hx, -hy, -hz}, {-hx, -hy, -hz}},
            // front (z-, faces the camera)
            {{-hx, -hy, -hz}, {hx, -hy, -hz}, {hx, hy, -hz}, {-hx, hy, -hz}}
        };
        // matching texture rects {x, y, w, h}
        int[][] uv = {
            {u + id + iw + id, v + id, iw, ih}, // back
            {u, v + id, id, ih},                // right
            {u + id + iw, v + id, id, ih},      // left
            {u + id + iw, v, iw, id},           // bottom
            {u + id, v, iw, id},                // top
            {u + id, v + id, iw, ih}            // front
        };

        float[] pts = new float[6 * 4 * 3];
        float[] tex = new float[6 * 4 * 2];
        int[] faces = new int[6 * 2 * 6];
        for (int f = 0; f < 6; f++) {
            for (int k = 0; k < 4; k++) {
                pts[(f * 4 + k) * 3]     = c[f][k][0];
                pts[(f * 4 + k) * 3 + 1] = c[f][k][1];
                pts[(f * 4 + k) * 3 + 2] = c[f][k][2];
            }

            // Half-texel inset avoids sampling neighbouring skin pixels.
            float e = 0.5f / (64f * 8f);
            float x0 = uv[f][0] / 64f + e, y0 = uv[f][1] / 64f + e;
            float x1 = (uv[f][0] + uv[f][2]) / 64f - e;
            float y1 = (uv[f][1] + uv[f][3]) / 64f - e;
            float[] t = {x0, y0, x1, y0, x1, y1, x0, y1};
            System.arraycopy(t, 0, tex, f * 8, 8);

            int p = f * 4, o = f * 12;
            int[] tri = {p, p, p + 1, p + 1, p + 2, p + 2,
                         p, p, p + 2, p + 2, p + 3, p + 3};
            System.arraycopy(tri, 0, faces, o, 12);
        }

        TriangleMesh mesh = new TriangleMesh();
        mesh.getPoints().addAll(pts);
        mesh.getTexCoords().addAll(tex);
        mesh.getFaces().addAll(faces);

        MeshView mv = new MeshView(mesh);
        mv.setMaterial(mat);
        mv.setCullFace(CULL);
        mv.setTranslateX(cx);
        mv.setTranslateY(cy);
        mv.setTranslateZ(cz);
        return mv;
    }
}
