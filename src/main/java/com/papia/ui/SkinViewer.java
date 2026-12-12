package com.papia.ui;

import javafx.animation.AnimationTimer;
import javafx.scene.AmbientLight;
import javafx.scene.Group;
import javafx.scene.PerspectiveCamera;
import javafx.scene.SceneAntialiasing;
import javafx.scene.SubScene;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Rotate;

/** Rotatable 3D Minecraft player preview. Drag with the mouse to rotate. */
public class SkinViewer extends StackPane {

    static CullFace CULL = CullFace.FRONT;
    private final Group model = new Group();
    private final Rotate rotY = new Rotate(25, Rotate.Y_AXIS);
    private final Rotate rotX = new Rotate(-8, Rotate.X_AXIS);
    private final AnimationTimer spin;
    private boolean dragging;
    private double lastX;

    public SkinViewer() {
        Group world = new Group(model, new AmbientLight(Color.WHITE));
        model.getTransforms().addAll(rotX, rotY);

        SubScene sub = new SubScene(world, 300, 380, true, SceneAntialiasing.BALANCED);
        PerspectiveCamera cam = new PerspectiveCamera(true);
        cam.setFieldOfView(30);
        cam.setNearClip(0.1);
        cam.setFarClip(1000);
        cam.setTranslateZ(-85);
        cam.setTranslateY(-2);   // model spans y -18..14: keep it centred
        sub.setCamera(cam);
        sub.setFill(Color.TRANSPARENT);
        sub.widthProperty().bind(widthProperty());
        sub.heightProperty().bind(heightProperty());
        getChildren().add(sub);

        setStyle("-fx-cursor: move;");
        setOnMousePressed(e -> { dragging = true; lastX = e.getSceneX(); });
        setOnMouseDragged(e -> {
            rotY.setAngle(rotY.getAngle() + (e.getSceneX() - lastX) * 0.8);
            lastX = e.getSceneX();
        });
        setOnMouseReleased(e -> dragging = false);

        spin = new AnimationTimer() {
            @Override public void handle(long now) {
                if (!dragging && !model.getChildren().isEmpty())
                    rotY.setAngle(rotY.getAngle() + 0.6);
            }
        };
        spin.start();
    }

    public void dispose() { spin.stop(); }

    public void clear() { model.getChildren().clear(); }

    public void setSkin(SkinTools.Skin skin) {
        model.getChildren().clear();
        if (skin == null) return;

        PhongMaterial base = new PhongMaterial(Color.WHITE);
        base.setDiffuseMap(SkinTools.upscale(SkinTools.opaque(skin.image), 8));
        PhongMaterial over = new PhongMaterial(Color.WHITE);
        over.setDiffuseMap(SkinTools.upscale(skin.image, 8));

        int aw = skin.slim ? 3 : 4;
        double ax = 4 + aw / 2.0;

        // base layers first
        model.getChildren().addAll(
            box(0, -14, 0, 8, 8, 8, 0, 0, 0, base),            // head: -18..-10, sits on the body
            box(0, -4, 0, 8, 12, 4, 0, 16, 16, base),          // body
            box(-ax, -4, 0, aw, 12, 4, 0, 40, 16, base),       // right arm
            box(ax, -4, 0, aw, 12, 4, 0, 32, 48, base),        // left arm
            box(-2, 8, 0, 4, 12, 4, 0, 0, 16, base),           // right leg: 2..14, right under the body
            box(2, 8, 0, 4, 12, 4, 0, 16, 48, base));          // left leg
        // overlay layers after (so transparency blends over the base)
        model.getChildren().addAll(
            box(0, -14, 0, 8, 8, 8, 0.5, 32, 0, over),         // hat
            box(0, -4, 0, 8, 12, 4, 0.25, 16, 32, over),       // jacket
            box(-ax, -4, 0, aw, 12, 4, 0.25, 40, 32, over),    // right sleeve
            box(ax, -4, 0, aw, 12, 4, 0.25, 48, 48, over),     // left sleeve
            box(-2, 8, 0, 4, 12, 4, 0.25, 0, 32, over),        // right pants
            box(2, 8, 0, 4, 12, 4, 0.25, 0, 48, over));        // left pants
    }

    /** Box whose UVs follow the Minecraft skin layout (origin u,v on a 64x64 texture). */
    private MeshView box(double cx, double cy, double cz,
                         double w, double h, double d, double inf,
                         int u, int v, PhongMaterial mat) {
        float hx = (float) (w / 2 + inf), hy = (float) (h / 2 + inf), hz = (float) (d / 2 + inf);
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
            // inset by half a texel of the 8x texture so filtering never pulls in neighbouring
            // skin pixels (that bleed was the "glitter" on edges while spinning)
            float e = 0.5f / (64f * 8f);
            float x0 = uv[f][0] / 64f + e, y0 = uv[f][1] / 64f + e;
            float x1 = (uv[f][0] + uv[f][2]) / 64f - e, y1 = (uv[f][1] + uv[f][3]) / 64f - e;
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
        // draw outward faces only: two-sided see-through overlays z-fought with the base layer
        mv.setCullFace(CULL);
        mv.setTranslateX(cx);
        mv.setTranslateY(cy);
        mv.setTranslateZ(cz);
        return mv;
    }
}