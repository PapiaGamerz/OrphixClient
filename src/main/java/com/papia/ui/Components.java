package com.papia.ui;

import com.papia.model.SavedAccount;
import javafx.animation.TranslateTransition;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;
import javafx.util.Duration;
import javafx.scene.Node;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Components {
    private Components() {}

    private static final Map<String, Image> IMG_CACHE = new ConcurrentHashMap<>();
    private static final String STEVE_UUID = "8667ba71b85a4004af54457a9734eed7";

    // ── basics ────────────────────────────────────────────────────────────────

    public static Pane icon(String path, double size, String... classes) {
        SVGPath svg = new SVGPath();
        svg.setContent(path);
        svg.getStyleClass().add("ico");
        svg.getStyleClass().addAll(classes);
        svg.getTransforms().add(new Scale(size / 24.0, size / 24.0, 0, 0));
        Pane p = new Pane(svg);
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);
        p.setMouseTransparent(true);
        return p;
    }

    public static Label label(String text, String... classes) {
        Label l = new Label(text);
        l.getStyleClass().addAll(classes);
        return l;
    }

    public static Button btn(String text, String... classes) {
        Button b = new Button(text);
        b.getStyleClass().setAll("btn");
        b.getStyleClass().addAll(classes);
        b.setFocusTraversable(false);
        Anim.press(b);
        return b;
    }

    public static Button iconBtn(String path, String... classes) {
        Button b = btn("", classes);
        b.setGraphic(icon(path, 16, "ico-muted"));
        return b;
    }

    public static Region hSpacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    public static Region vSpacer() {
        Region r = new Region();
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    public static Region sep() {
        Region r = new Region();
        r.getStyleClass().add("sep");
        r.setMinHeight(1);
        r.setPrefHeight(1);
        r.setMaxHeight(1);
        return r;
    }

    public static void clipRounded(Region r, double radius) {
        Rectangle c = new Rectangle();
        c.setArcWidth(radius * 2);
        c.setArcHeight(radius * 2);
        c.widthProperty().bind(r.widthProperty());
        c.heightProperty().bind(r.heightProperty());
        r.setClip(c);
    }

    public static VBox emptyState(String iconPath, String title, String sub, String btnText, Runnable action) {
        VBox v = new VBox(10);
        v.setAlignment(Pos.CENTER);
        v.setPadding(new Insets(44, 32, 44, 32));
        v.getStyleClass().addAll("card", "empty-state");
        Label s = label(sub, "muted");
        s.setWrapText(true);
        s.setMaxWidth(380);
        s.setStyle("-fx-text-alignment: center;");
        v.getChildren().addAll(icon(iconPath, 34, "ico-muted"), label(title, "row-title"), s);
        if (btnText != null && action != null) {
            Button b = btn(btnText, "btn-primary");
            b.setOnAction(e -> action.run());
            v.getChildren().add(b);
        }
        return v;
    }

    // ── skins / avatars ───────────────────────────────────────────────────────

    public static List<String> headUrls(String uuid, boolean ms, int px) {
        String id = (ms && uuid != null && !uuid.isBlank()) ? uuid : STEVE_UUID;
        return List.of("https://mc-heads.net/avatar/" + id + "/" + px,
                       "https://crafatar.com/avatars/" + id + "?size=" + px + "&overlay");
    }

    public static List<String> bodyUrls(String uuid, boolean ms, int px) {
        String id = (ms && uuid != null && !uuid.isBlank()) ? uuid : STEVE_UUID;
        return List.of("https://mc-heads.net/body/" + id + "/" + px,
                       "https://crafatar.com/renders/body/" + id + "?scale=6&overlay");
    }

    public static StackPane avatar(SavedAccount a, double size) {
        // An Ely.by account's head comes from Ely.by, by nickname. Passing its UUID to the
        // Mojang-backed renderers only ever produced Steve, because Mojang has never heard
        // of it.
        if (a != null && a.isElyBy() && a.username != null && !a.username.isBlank())
            return elyAvatar(a.username, size);
        return avatar(a == null ? null : a.uuid, a == null ? null : a.username,
            a != null && a.isMicrosoft(), size);
    }

    /**
     * The avatar for an Ely.by account: its skin is fetched and the head cropped out, because
     * Ely.by renders no avatars and the Mojang-backed renderers do not know its nicknames.
     * The initial stays visible until the head arrives, and stays if it never does.
     */
    private static StackPane elyAvatar(String username, double size) {
        StackPane p = avatarFrom(List.of(), username, size);
        ImageView iv = (ImageView) p.getChildren().get(1);
        Node letter = p.getChildren().get(0);
        int px = (int) Math.round(size * 2);

        Thread t = new Thread(() -> {
            Image head = SkinTools.elyByHead(username, px);
            if (head == null) return;
            javafx.application.Platform.runLater(() -> {
                iv.setImage(head);
                letter.setVisible(false);
            });
        }, "orphix-ely-avatar");
        t.setDaemon(true);
        t.start();
        return p;
    }

    /** Builds the avatar tile from an explicit list of sources. */
    private static StackPane avatarFrom(List<String> urls, String username, double size) {
        StackPane p = new StackPane();
        p.getStyleClass().add("avatar");
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);

        String initial = username == null || username.isBlank() ? "?" : username.substring(0, 1).toUpperCase();
        Label letter = label(initial, "avatar-letter");
        letter.setStyle("-fx-font-size: " + (int) (size * 0.45) + "px;");

        ImageView iv = new ImageView();
        iv.setFitWidth(size);
        iv.setFitHeight(size);
        iv.setSmooth(false);

        Rectangle clip = new Rectangle(size, size);
        clip.setArcWidth(size * 0.5);
        clip.setArcHeight(size * 0.5);
        p.setClip(clip);

        p.getChildren().addAll(letter, iv);
        loadInto(iv, urls, letter);
        return p;
    }

    public static StackPane avatar(String uuid, String username, boolean ms, double size) {
        StackPane p = new StackPane();
        p.getStyleClass().add("avatar");
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);

        String initial = username == null || username.isBlank() ? "?" : username.substring(0, 1).toUpperCase();
        Label letter = label(initial, "avatar-letter");
        letter.setStyle("-fx-font-size: " + (int) (size * 0.45) + "px;");

        ImageView iv = new ImageView();
        iv.setFitWidth(size);
        iv.setFitHeight(size);
        iv.setSmooth(false);

        Rectangle clip = new Rectangle(size, size);
        clip.setArcWidth(size * 0.5);
        clip.setArcHeight(size * 0.5);
        p.setClip(clip);

        p.getChildren().addAll(letter, iv);
        loadInto(iv, headUrls(uuid, ms, (int) Math.round(size * 2)), letter);
        return p;
    }

    public static StackPane avatarPlaceholder(double size) {
        StackPane p = new StackPane(icon(Icons.PERSON, size * 0.55, "ico-muted"));
        p.getStyleClass().add("avatar");
        p.setMinSize(size, size);
        p.setPrefSize(size, size);
        p.setMaxSize(size, size);
        return p;
    }

    /** Loads the first URL that works; hides `placeholder` once an image arrives. */
    public static void loadInto(ImageView iv, List<String> urls, Node placeholder) {
        loadInto(iv, urls, 0, placeholder);
    }

    private static void loadInto(ImageView iv, List<String> urls, int i, Node placeholder) {
        if (i >= urls.size()) return;
        String url = urls.get(i);
        Image cached = IMG_CACHE.get(url);
        if (cached != null) {
            iv.setImage(cached);
            if (placeholder != null) placeholder.setVisible(false);
            return;
        }
        Image img = new Image(url, 0, 0, true, false, true);
        img.errorProperty().addListener((o, a, err) -> {
            if (err) loadInto(iv, urls, i + 1, placeholder);
        });
        img.progressProperty().addListener((o, a, p) -> {
            if (p.doubleValue() >= 1.0 && !img.isError()) {
                IMG_CACHE.put(url, img);
                iv.setImage(img);
                if (placeholder != null) placeholder.setVisible(false);
            }
        });
    }

    // ── toggle switch ─────────────────────────────────────────────────────────

    public static final class Toggle extends StackPane {
        private final BooleanProperty selected = new SimpleBooleanProperty();
        private final Region thumb = new Region();

        public Toggle(boolean initial) {
            getStyleClass().add("toggle");
            setMinSize(44, 24);
            setPrefSize(44, 24);
            setMaxSize(44, 24);
            thumb.getStyleClass().add("toggle-thumb");
            thumb.setMinSize(18, 18);
            thumb.setPrefSize(18, 18);
            thumb.setMaxSize(18, 18);
            StackPane.setAlignment(thumb, Pos.CENTER_LEFT);
            StackPane.setMargin(thumb, new Insets(0, 0, 0, 3));
            getChildren().add(thumb);
            setCursor(Cursor.HAND);
            selected.set(initial);
            apply(false);
            setOnMouseClicked(e -> selected.set(!selected.get()));
            selected.addListener((o, a, b) -> apply(true));
        }

        private void apply(boolean animate) {
            getStyleClass().remove("on");
            if (selected.get()) getStyleClass().add("on");
            double tx = selected.get() ? 20 : 0;
            if (animate && Anim.enabled) {
                TranslateTransition t = new TranslateTransition(Duration.millis(140), thumb);
                t.setToX(tx);
                t.play();
            } else {
                thumb.setTranslateX(tx);
            }
        }

        public BooleanProperty selectedProperty() { return selected; }
        public boolean isSelected() { return selected.get(); }
        public void setSelected(boolean v) { selected.set(v); }
    }
}