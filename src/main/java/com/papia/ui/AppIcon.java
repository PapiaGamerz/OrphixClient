package com.papia.ui;

import javafx.scene.image.Image;
import javafx.stage.Stage;

public final class AppIcon {
    private static Image icon;

    private AppIcon() {}

    public static Image get() {
        if (icon == null) icon = load("/images/orphix_64.png", 0);
        return icon;
    }

    public static void apply(Stage stage) {
        stage.getIcons().setAll(get());
    }

    public static Image load(String path, double width) {
        var in = AppIcon.class.getResourceAsStream(path);
        if (in == null) throw new IllegalStateException("Missing resource: " + path);
        return width > 0 ? new Image(in, width, 0, true, true) : new Image(in);
    }
}