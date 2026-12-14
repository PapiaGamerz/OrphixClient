package com.papia.ui.pages;

import com.papia.ui.Components;
import com.papia.ui.MainWindow;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.LinkedHashMap;
import java.util.Map;

public class ShadersPage extends BasePage {

    private FlowPane grid;
    private String activeShader = "none";

    private static final Map<String, ShaderInfo> SHADERS = new LinkedHashMap<>();
    static {
        SHADERS.put("none",           new ShaderInfo("No Shader",           "Vanilla rendering — maximum FPS",                     "OFF",     "#6b7280"));
        SHADERS.put("bsl",            new ShaderInfo("BSL Shaders",         "Beautiful lighting, bloom, and reflections",           "MEDIUM",  "#8B5CF6"));
        SHADERS.put("complementary",  new ShaderInfo("Complementary",       "Atmospheric sky, volumetric fog, PBR support",        "MEDIUM",  "#7C3AED"));
        SHADERS.put("sildurs",        new ShaderInfo("Sildur's Vibrant",    "Classic vibrant colors with great performance",       "LOW",     "#22c55e"));
        SHADERS.put("seus",           new ShaderInfo("SEUS Renewed",        "Path-traced lighting, ultra-realistic water",         "HIGH",    "#ef4444"));
        SHADERS.put("kappa",          new ShaderInfo("Kappa Shader",        "Cinematic look with volumetric clouds",               "HIGH",    "#f59e0b"));
        SHADERS.put("nostalgia",      new ShaderInfo("Nostalgia Shader",    "Classic feel with modern lighting techniques",        "LOW",     "#06b6d4"));
        SHADERS.put("chocapic",       new ShaderInfo("Chocapic13",          "Lightweight with beautiful godrays",                  "LOW",     "#10b981"));
        SHADERS.put("photon",         new ShaderInfo("Photon Shader",       "Path-tracing with incredible realism",                "ULTRA",   "#ec4899"));
    }

    record ShaderInfo(String name, String description, String tier, String color) {}

    public ShadersPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        VBox content = new VBox(20);
        content.setPadding(new Insets(28, 32, 28, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        VBox.setVgrow(content, Priority.ALWAYS);

        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        VBox titleBox = new VBox(2);
        titleBox.getChildren().addAll(pageTitle("Shaders"), pageSub("Iris-compatible shader packs for stunning visuals"));

        Label status = new Label("Iris Integration");
        status.setStyle("-fx-text-fill: #a78bfa; -fx-font-size: 11px; -fx-background-color: rgba(139,92,246,0.15);" +
                        "-fx-padding: 4 10; -fx-background-radius: 12; -fx-border-color: rgba(139,92,246,0.3); -fx-border-radius: 12;");

        header.getChildren().addAll(titleBox, hSpacer(), status);

        HBox infoBar = new HBox(20);
        infoBar.setAlignment(Pos.CENTER_LEFT);
        infoBar.setPadding(new Insets(12, 16, 12, 16));
        infoBar.setStyle("-fx-background-color: rgba(139,92,246,0.06); -fx-background-radius: 10;" +
                         "-fx-border-color: rgba(139,92,246,0.12); -fx-border-radius: 10;");

        Label tip = new Label("Shaders are applied via Iris when Minecraft launches. " +
                              "Select a shader below — ORPHIX will configure it in your active profile.");
        tip.setWrapText(true);
        tip.setStyle("-fx-text-fill: #9a9abc; -fx-font-size: 12px;");
        infoBar.getChildren().add(tip);

        grid = new FlowPane(14, 14);
        grid.setPadding(new Insets(4, 0, 4, 0));

        for (var entry : SHADERS.entrySet()) {
            grid.getChildren().add(shaderCard(entry.getKey(), entry.getValue()));
        }

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        content.getChildren().addAll(header, infoBar, scroll);
        root = content;
        return root;
    }

    private VBox shaderCard(String id, ShaderInfo info) {
        VBox card = new VBox(8);
        card.setPadding(new Insets(16));
        card.setPrefWidth(260);
        card.setMinWidth(240);
        card.setMaxWidth(300);

        boolean isActive = id.equals(activeShader);
        String borderColor = isActive ? "rgba(139,92,246,0.6)" : "rgba(255,255,255,0.06)";
        String bgColor = isActive ? "rgba(139,92,246,0.08)" : "rgba(255,255,255,0.02)";

        card.setStyle("-fx-background-color: " + bgColor + "; -fx-background-radius: 12;" +
                      "-fx-border-color: " + borderColor + "; -fx-border-radius: 12; -fx-cursor: hand;");

        HBox top = new HBox(8);
        top.setAlignment(Pos.CENTER_LEFT);

        Circle dot = new Circle(5, Color.web(info.color));
        Label name = new Label(info.name);
        name.setStyle("-fx-text-fill: #eaeaf4; -fx-font-size: 14px; -fx-font-weight: bold;");

        Label tier = new Label(info.tier);
        String tierBg = switch (info.tier) {
            case "OFF"    -> "rgba(107,114,128,0.2)";
            case "LOW"    -> "rgba(34,197,94,0.15)";
            case "MEDIUM" -> "rgba(139,92,246,0.15)";
            case "HIGH"   -> "rgba(239,68,68,0.15)";
            case "ULTRA"  -> "rgba(236,72,153,0.15)";
            default       -> "rgba(255,255,255,0.05)";
        };
        String tierFill = switch (info.tier) {
            case "OFF"    -> "#9ca3af";
            case "LOW"    -> "#4ade80";
            case "MEDIUM" -> "#a78bfa";
            case "HIGH"   -> "#f87171";
            case "ULTRA"  -> "#f472b6";
            default       -> "#7c7c9a";
        };
        tier.setStyle("-fx-text-fill: " + tierFill + "; -fx-font-size: 10px; -fx-background-color: " + tierBg + ";" +
                      "-fx-padding: 2 6; -fx-background-radius: 8;");

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        top.getChildren().addAll(dot, name, sp, tier);

        Label desc = new Label(info.description);
        desc.setWrapText(true);
        desc.setStyle("-fx-text-fill: #7c7c9a; -fx-font-size: 11px;");

        if (isActive) {
            Label activeLabel = new Label("ACTIVE");
            activeLabel.setStyle("-fx-text-fill: #8B5CF6; -fx-font-size: 10px; -fx-font-weight: bold;");
            card.getChildren().addAll(top, desc, activeLabel);
        } else {
            card.getChildren().addAll(top, desc);
        }

        card.setOnMouseClicked(e -> selectShader(id));

        card.setOnMouseEntered(e -> {
            if (!id.equals(activeShader))
                card.setStyle("-fx-background-color: rgba(139,92,246,0.05); -fx-background-radius: 12;" +
                              "-fx-border-color: rgba(139,92,246,0.25); -fx-border-radius: 12; -fx-cursor: hand;");
        });
        card.setOnMouseExited(e -> {
            boolean active = id.equals(activeShader);
            String bc = active ? "rgba(139,92,246,0.6)" : "rgba(255,255,255,0.06)";
            String bg = active ? "rgba(139,92,246,0.08)" : "rgba(255,255,255,0.02)";
            card.setStyle("-fx-background-color: " + bg + "; -fx-background-radius: 12;" +
                          "-fx-border-color: " + bc + "; -fx-border-radius: 12; -fx-cursor: hand;");
        });

        return card;
    }

    private void selectShader(String id) {
        activeShader = id;
        grid.getChildren().clear();
        for (var entry : SHADERS.entrySet()) {
            grid.getChildren().add(shaderCard(entry.getKey(), entry.getValue()));
        }
    }
}
