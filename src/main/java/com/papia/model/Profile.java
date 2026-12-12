package com.papia.model;

import java.util.Objects;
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

public class Profile {
    private String name = "Unnamed";
    private String version = "";
    private String versionType = "release";   // "release" | "snapshot"
    private boolean mods = false;
    private String fabricLoader = "";
    private String icon = "🌿";
    private long created = System.currentTimeMillis();
    private long lastPlayed = 0;               // 0 = never
    private String profileType = null;         // "orphix" | "vanilla" | "fabric"
    // per-profile overrides; blank = use the launcher-wide setting
    private String ramMax = "";
    private String jvmArgs = "";
    private String javaPath = "";

    public Profile() {}

    public Profile(String name, String version, String versionType,
                   boolean mods, String fabricLoader, String icon) {
        this.name = name;
        this.version = version;
        this.versionType = versionType;
        this.mods = mods;
        this.fabricLoader = fabricLoader;
        this.icon = icon;
        normalize();
    }

    /** Call right after deserializing to repair null/missing fields. */
    public Profile normalize() {
        if (name == null || name.isBlank())        name = "Unnamed";
        if (version == null)                       version = "";
        if (versionType == null || versionType.isBlank()) versionType = "release";
        if (fabricLoader == null)                  fabricLoader = "";
        if (icon == null || icon.isBlank())        icon = "🌿";
        if (created <= 0)                          created = System.currentTimeMillis();
        if (lastPlayed < 0)                        lastPlayed = 0;
        if (profileType == null || profileType.isBlank())
            profileType = mods ? "fabric" : "vanilla";
        if (ramMax == null)   ramMax = "";
        if (jvmArgs == null)  jvmArgs = "";
        if (javaPath == null) javaPath = "";
        return this;
    }

    /** Short display name of the profile type: ORPHIX, Fabric or Vanilla. */
    public String typeLabel() {
        return switch (profileType == null ? "" : profileType) {
            case "orphix" -> "ORPHIX";
            case "fabric" -> "Fabric";
            default       -> mods ? "Fabric" : "Vanilla";
        };
    }
    public static void animateIn(Node card, int index) {
    card.setOpacity(0);
    card.setTranslateY(20);

    FadeTransition fade = new FadeTransition(Duration.millis(350), card);
    fade.setToValue(1);

    TranslateTransition slide = new TranslateTransition(Duration.millis(350), card);
    slide.setToY(0);
    slide.setInterpolator(Interpolator.EASE_OUT);

    ParallelTransition in = new ParallelTransition(fade, slide);
    in.setDelay(Duration.millis(index * 60L));   // stagger
    in.play();

    DropShadow glow = new DropShadow(0, Color.web("#4ade80"));
    card.setEffect(glow);

    card.setOnMouseEntered(e -> hover(card, glow, 1.04, -3, 18));
    card.setOnMouseExited(e  -> hover(card, glow, 1.00,  0,  0));
}

private static void hover(Node n, DropShadow g, double scale, double y, double radius) {
    Timeline t = new Timeline(new KeyFrame(Duration.millis(160),
        new KeyValue(n.scaleXProperty(), scale, Interpolator.EASE_OUT),
        new KeyValue(n.scaleYProperty(), scale, Interpolator.EASE_OUT),
        new KeyValue(n.translateYProperty(), y, Interpolator.EASE_OUT),
        new KeyValue(g.radiusProperty(), radius)));
    t.play();
}

    public String getName()         { return name; }
    public String getVersion()      { return version; }
    public String getVersionType()  { return versionType; }
    public boolean isMods()         { return mods; }
    public String getFabricLoader() { return fabricLoader; }
    public String getIcon()         { return icon; }
    public long getCreated()        { return created; }
    public long getLastPlayed()     { return lastPlayed; }
    public boolean isNeverPlayed()  { return lastPlayed == 0; }
    public String getProfileType()  { return profileType; }
    public void setProfileType(String t) { this.profileType = t; }
    public String getRamMax()       { return ramMax; }
    public String getJvmArgs()      { return jvmArgs; }
    public String getJavaPath()     { return javaPath; }
    public void setRamMax(String v)   { this.ramMax = v; }
    public void setJvmArgs(String v)  { this.jvmArgs = v; }
    public void setJavaPath(String v) { this.javaPath = v; }

    public void setName(String name)           { this.name = name; }
    public void setVersion(String version)     { this.version = version; }
    public void setVersionType(String vt)      { this.versionType = vt; }
    public void setMods(boolean mods)          { this.mods = mods; }
    public void setFabricLoader(String fl)     { this.fabricLoader = fl; }
    public void setIcon(String icon)           { this.icon = icon; }
    public void setCreated(long created)       { this.created = created; }
    public void setLastPlayed(long lastPlayed) { this.lastPlayed = lastPlayed; }

    @Override public boolean equals(Object o) {
        return o instanceof Profile p && Objects.equals(name, p.name);
    }
    @Override public int hashCode() { return Objects.hash(name); }
    @Override public String toString() { return name + " (" + version + ")"; }
}