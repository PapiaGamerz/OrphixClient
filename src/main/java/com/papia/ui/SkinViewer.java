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
import javafx.scene.transform.Scale;

/**
 * Rotatable 3D Minecraft player preview. Drag with the mouse to rotate.
 *
 * <p>Model space is the vanilla 32px-tall player, mapped to JavaFX (y down, front
 * toward -Z) by {@code yFx = 14 - yMc}: head 8x8x8 at yMc 24..32 (yFx -18..-10),
 * torso 8x12x4 at yMc 12..24 (yFx -10..2), arms 4px (classic) or 3px (slim) wide
 * spanning x 4..8 / 4..7 from each shoulder, legs 4x12x4 at yMc 0..12 centred on
 * x +/-2. The outer layer (hat/jacket/sleeves/trousers) is separate geometry grown
 * by 0.5px (hat) / 0.25px (body parts), as in game, not flattened into the base.
 */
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
    private Group capeNode;
    private Image capeImage;
    private CosmeticTransform capeTransform = new CosmeticTransform();

    /**
     * Placement of a cosmetic (the ORPHIX cape) on the preview model: XYZ offset in
     * model pixels, XYZ rotation in degrees about the shoulder line, uniform scale.
     * Defaults are the standard in-game cape position.
     */
    public static final class CosmeticTransform {
        public double x, y, z;
        public double rotX, rotY, rotZ;
        public double scale = 1.0;

        public CosmeticTransform copy() {
            CosmeticTransform t = new CosmeticTransform();
            t.x = x; t.y = y; t.z = z;
            t.rotX = rotX; t.rotY = rotY; t.rotZ = rotZ;
            t.scale = scale;
            return t;
        }

        /** Keeps a hand-edited or stale saved transform from losing the cosmetic. */
        public CosmeticTransform clamped() {
            CosmeticTransform t = copy();
            t.x = clamp(t.x, -8, 8); t.y = clamp(t.y, -8, 8); t.z = clamp(t.z, -8, 8);
            t.rotX = clamp(t.rotX, -180, 180);
            t.rotY = clamp(t.rotY, -180, 180);
            t.rotZ = clamp(t.rotZ, -180, 180);
            t.scale = clamp(t.scale, 0.5, 1.5);
            return t;
        }

        private static double clamp(double v, double lo, double hi) {
            return Double.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : lo == 0.5 ? 1.0 : 0.0;
        }
    }
    /** Positive tilts the hem away from the body; the top stays on the shoulders. */
    private static final double CAPE_HANG_DEGREES = 6;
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
        // Once the panel has a size, settle on a distance that shows all of the model.
        javafx.application.Platform.runLater(this::keepModelInView);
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
            // The near limit is worked out from the panel, not fixed: a flat -40 let the
            // player be zoomed in until the arms and legs were cut off at the edges, which
            // reads as a broken model rather than a zoomed one.
            cam.setTranslateZ(Math.max(-150, Math.min(-fitDistance(), z)));
        });

        // A panel that gets narrower needs the camera further back for the model to still fit.
        widthProperty().addListener((o, a, b) -> keepModelInView());
        heightProperty().addListener((o, a, b) -> keepModelInView());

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

    public void clear() {
        model.getChildren().clear();
        capeNode = null;
        // Drop the cape too: keeping it meant the previous account's cape reappeared
        // on the next account's model until its own cape check finished.
        capeImage = null;
        capeTransform = new CosmeticTransform();
        wavingArm = null;
    }

    public void resetView() {
        rotY.setAngle(25);
        rotX.setAngle(-8);
        cam.setTranslateZ(-Math.max(85, fitDistance() * 1.12));
    }

    /**
     * The closest the camera may sit and still show the whole player.
     *
     * <p>The model is 16 wide across the arms and 32 tall. With a vertical field of view the
     * height sets one limit and the panel's aspect sets the other, so a narrow panel needs
     * more distance than a square one. Without this the zoom clamp was a constant that
     * happened to suit one panel size and cropped every other.
     */
    private double fitDistance() {
        double halfTan = Math.tan(Math.toRadians(cam.getFieldOfView() / 2));
        if (halfTan <= 0) return 85;

        final double halfHeight = 17, halfWidth = 9;   // the model, with a little margin
        double byHeight = halfHeight / halfTan;

        double w = getWidth(), h = getHeight();
        double aspect = (w > 0 && h > 0) ? w / h : 260.0 / 340.0;
        double byWidth = halfWidth / (halfTan * aspect);

        return Math.max(byHeight, byWidth);
    }

    /** Pushes the camera back if the panel has become too narrow for the current distance. */
    private void keepModelInView() {
        double min = fitDistance();
        if (-cam.getTranslateZ() < min) cam.setTranslateZ(-min);
    }

    public void setSkin(SkinTools.Skin skin) {
        model.getChildren().clear();
        capeNode = null;
        wavingArm = null;
        wavePose.setAngle(0);
        if (skin == null) return;

        // Base layer is opaque in game; the outer layer keeps its alpha so a hat or
        // jacket only covers where the skin actually paints it. They are separate
        // boxes grown like the vanilla model (hat +0.5, jacket/sleeves/trousers
        // +0.25) instead of being flattened onto the base texture.
        PhongMaterial base = new PhongMaterial(Color.WHITE);
        base.setDiffuseMap(SkinTools.upscale(SkinTools.opaque(skin.image), 8)); base.setSelfIlluminationMap(base.getDiffuseMap()); base.setSpecularColor(Color.BLACK);
        PhongMaterial outer = new PhongMaterial(Color.WHITE);
        outer.setDiffuseMap(SkinTools.upscale(skin.image, 8)); outer.setSelfIlluminationMap(outer.getDiffuseMap()); outer.setSpecularColor(Color.BLACK);

        int aw = skin.slim ? 3 : 4;
        double ax = 4 + aw / 2.0;   // classic centre +/-6 (x 4..8), slim +/-5.5 (x 4..7)

        // Right arm (player's right, viewer left) in its own group for the wave.
        // Group origin is the shoulder line (yFx -10); the arm cube hangs y 0..12
        // below it. The vanilla arm pivot is x -5, 2px below the shoulder, for both
        // classic and slim arms -- pivoting lower (this used to pivot at y 10, near
        // the wrist) makes the whole arm orbit instead of rotating at the shoulder.
        wavingArm = new Group(
            box(-ax, 6, 0, aw, 12, 4, 0, 40, 16, base),
            box(-ax, 6, 0, aw, 12, 4, 0.25, 40, 32, outer));
        wavingArm.setTranslateY(-10);
        wavePose.setPivotX(-5);
        wavePose.setPivotY(2);
        wavePose.setPivotZ(0);
        wavingArm.getTransforms().add(wavePose);
        model.getChildren().addAll(
            box(0, -14, 0, 8, 8, 8, 0, 0, 0, base),            // head
            box(0, -14, 0, 8, 8, 8, 0.5, 32, 0, outer),        // hat
            box(0, -4, 0, 8, 12, 4, 0, 16, 16, base),          // torso
            box(0, -4, 0, 8, 12, 4, 0.25, 16, 32, outer),      // jacket
            wavingArm,                                          // right arm + sleeve
            box(ax, -4, 0, aw, 12, 4, 0, 32, 48, base),        // left arm
            box(ax, -4, 0, aw, 12, 4, 0.25, 48, 48, outer),    // left sleeve
            box(-2, 8, 0, 4, 12, 4, 0, 0, 16, base),           // right leg
            box(-2, 8, 0, 4, 12, 4, 0.25, 0, 32, outer),       // right trouser
            box(2, 8, 0, 4, 12, 4, 0, 16, 48, base),           // left leg
            box(2, 8, 0, 4, 12, 4, 0.25, 0, 48, outer));       // left trouser

        // Rebuilding the body drops the cape with it, so put it back.
        if (capeImage != null) buildCape();
    }

    /**
     * Shows a cape on the model's back, or removes it when given null.
     *
     * <p>The texture is a Minecraft cape sheet: the cape itself is the 10x16 area at (1,1) on a
     * 64x32 layout, the rest of the sheet being the elytra. Larger sheets are accepted as long
     * as they keep those proportions, which is how a 512x256 cape works unchanged.
     */
    public void setCape(Image cape) {
        setCape(cape, null);
    }

    /** As {@link #setCape(Image)}, with a saved placement for this cosmetic. */
    public void setCape(Image cape, CosmeticTransform transform) {
        capeImage = cape;
        capeTransform = transform == null ? new CosmeticTransform() : transform.clamped();
        if (capeNode != null) {
            model.getChildren().remove(capeNode);
            capeNode = null;
        }
        if (cape != null && !model.getChildren().isEmpty()) buildCape();
    }

    /** Moves the cape already on the model; used by the wardrobe placement editor. */
    public void applyCapeTransform(CosmeticTransform transform) {
        capeTransform = transform == null ? new CosmeticTransform() : transform.clamped();
        if (capeNode != null) layoutCape();
    }

    public CosmeticTransform capeTransform() { return capeTransform.copy(); }

    public boolean hasCape() { return capeNode != null; }

    private void buildCape() {
        PhongMaterial mat = new PhongMaterial(Color.WHITE);
        mat.setDiffuseMap(capeImage);

        // The body this viewer builds: head at y -18..-10, torso -10..+2 and 4 deep, so the
        // torso's back face is at z = +2 and the shoulders are at y = -10. A Minecraft cape is
        // 10 wide, 16 tall and 1 thick, hanging from the shoulders.
        final double w = 10, h = 16, d = 1;
        final double shoulders = -10, backFace = 2;
        double cy = shoulders + h / 2;          // -2: top edge level with the shoulders
        double cz = backFace + d / 2;           // 2.5: sitting against the torso's back

        // swapFacing puts the cape's printed side on the +Z face, which is the side a viewer
        // behind the player sees. No rotation is involved, so the cape cannot end up in front.
        MeshView cloth = box(0, cy, cz, w, h, d, 0, 0, 0, mat, 64, 32, true);

        capeNode = new Group(cloth);
        layoutCape();
        model.getChildren().add(capeNode);
    }

    /**
     * Positions the cape node from {@link #capeTransform}.
     *
     * <p>A cape hangs away from the back rather than flat against it, so the default
     * placement already includes a small hang angle. Rotation and scale pivot on the
     * top outer edge (the shoulder line), so the hem swings out while no corner rises
     * above the shoulders and none dips inside the torso. Pivoting at the model origin
     * instead was what put the cape in front of the player.
     */
    private void layoutCape() {
        final double shoulders = -10, backFace = 2, d = 1;
        CosmeticTransform t = capeTransform;
        capeNode.setTranslateX(t.x);
        capeNode.setTranslateY(t.y);
        capeNode.setTranslateZ(t.z);
        Rotate rx = new Rotate(CAPE_HANG_DEGREES + t.rotX, Rotate.X_AXIS);
        Rotate ry = new Rotate(t.rotY, Rotate.Y_AXIS);
        Rotate rz = new Rotate(t.rotZ, Rotate.Z_AXIS);
        Scale sc = new Scale(t.scale, t.scale, t.scale);
        for (Rotate r : new Rotate[]{rx, ry, rz}) {
            r.setPivotX(0);
            r.setPivotY(shoulders);
            r.setPivotZ(backFace + d);
        }
        sc.setPivotX(0);
        sc.setPivotY(shoulders);
        sc.setPivotZ(backFace + d);
        capeNode.getTransforms().setAll(rz, ry, rx, sc);
    }

    /** Play a short wave on the currently previewed 3D skin. */
    public void playWave() {
        if (wavingArm == null) return;
        waveStarted = System.nanoTime();
        spin.start();
    }

    /** Box whose UVs follow the Minecraft skin layout (origin u,v on a 64x64 texture). */
    private MeshView box(double cx, double cy, double cz,
                         double w, double h, double d, double inf,
                         int u, int v, PhongMaterial mat) {
        return box(cx, cy, cz, w, h, d, inf, u, v, mat, 64, 64);
    }

    /**
     * The same box, but told how large the texture it samples is.
     *
     * <p>A skin is laid out on 64x64; a cape is laid out on 64x32, so its rows sit at twice the
     * V of a skin's. Passing the sheet size keeps one mapping routine for both instead of a
     * second copy that would drift out of step with this one.
     */
    private MeshView box(double cx, double cy, double cz,
                         double w, double h, double d, double inf,
                         int u, int v, PhongMaterial mat, int sheetW, int sheetH) {
        return box(cx, cy, cz, w, h, d, inf, u, v, mat, sheetW, sheetH, false);
    }

    /**
     * @param swapFacing swaps which texture rect the +Z and -Z faces take. A skin box wears its
     *                   visible side toward the camera, but a cape's visible side faces away
     *                   from the player, and on a cape sheet those two rects are the other way
     *                   round. Swapping here keeps the cape upright and the right way out
     *                   without rotating the model, which is what moved it to the front before.
     */
    private MeshView box(double cx, double cy, double cz,
                         double w, double h, double d, double inf,
                         int u, int v, PhongMaterial mat, int sheetW, int sheetH,
                         boolean swapFacing) {
        // Grow on every axis, like the vanilla outer layer (hat +0.5, jacket /
        // sleeves / trousers +0.25). Growing only X/Z left the hat's top face level
        // with the head's, so hair painted on top z-fought instead of sitting proud.
        float hx = (float) (w / 2 + inf);
        float hy = (float) (h / 2 + inf);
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
        int[] far  = swapFacing ? new int[]{u + id,              v + id, iw, ih}
                                : new int[]{u + id + iw + id, v + id, iw, ih};
        int[] near = swapFacing ? new int[]{u + id + iw + id, v + id, iw, ih}
                                : new int[]{u + id,              v + id, iw, ih};
        int[][] uv = {
            far,                                // back  (z+)
            {u, v + id, id, ih},                // right
            {u + id + iw, v + id, id, ih},      // left
            {u + id + iw, v, iw, id},           // bottom
            {u + id, v, iw, id},                // top
            near                                // front (z-)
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
            float ex = 0.5f / (sheetW * 8f), ey = 0.5f / (sheetH * 8f);
            float x0 = uv[f][0] / (float) sheetW + ex, y0 = uv[f][1] / (float) sheetH + ey;
            float x1 = (uv[f][0] + uv[f][2]) / (float) sheetW - ex;
            float y1 = (uv[f][1] + uv[f][3]) / (float) sheetH - ey;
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
