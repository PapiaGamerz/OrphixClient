package com.papia.ui.pages;

import com.papia.ui.MainWindow;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import java.util.ArrayList;
import java.util.List;

public class ConsolePage extends BasePage {

    public enum LogLevel { DEBUG, INFO, WARN, ERROR }
    public enum LogCategory { GAME, MODS, NETWORK, PERFORMANCE, SYSTEM }

    private record LogEntry(String text, LogLevel level, LogCategory category, long timestamp) {}

    private final List<LogEntry> allEntries = new ArrayList<>();
    private TextFlow logFlow;
    private ScrollPane logScroll;
    private Label lineCountLabel;
    private TextField searchField;
    private boolean autoScroll = true;

    private LogLevel filterLevel = null;
    private LogCategory filterCategory = null;
    private String searchQuery = "";

    private ToggleButton activeFilterBtn = null;
    private ToggleButton activeCatBtn = null;

    public ConsolePage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        VBox content = new VBox(12);
        content.setPadding(new Insets(28, 32, 28, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        VBox.setVgrow(content, Priority.ALWAYS);

        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        VBox titleBox = new VBox(2);
        titleBox.getChildren().addAll(pageTitle("Console"), pageSub("Game output with log levels, categories & filters"));
        lineCountLabel = styledLabel("0 lines", "#7C7C9A", 12);
        Region spacer = hSpacer();

        Button clearBtn = ghostBtn("Clear");
        clearBtn.setOnAction(e -> clearAll());

        ToggleButton autoScrollBtn = new ToggleButton("Auto-scroll");
        autoScrollBtn.setSelected(true);
        autoScrollBtn.setStyle(toggleStyle(true));
        autoScrollBtn.selectedProperty().addListener((o, ov, nv) -> {
            autoScroll = nv;
            autoScrollBtn.setStyle(toggleStyle(nv));
        });

        header.getChildren().addAll(titleBox, spacer, lineCountLabel, autoScrollBtn, clearBtn);

        HBox filterBar = new HBox(8);
        filterBar.setAlignment(Pos.CENTER_LEFT);

        Label levelLabel = styledLabel("Level:", "#a8a8c8", 12);
        ToggleButton allLvl = filterBtn("ALL", true);
        ToggleButton debugBtn = filterBtn("DEBUG", false);
        ToggleButton infoBtn = filterBtn("INFO", false);
        ToggleButton warnBtn = filterBtn("WARN", false);
        ToggleButton errorBtn = filterBtn("ERROR", false);

        activeFilterBtn = allLvl;
        allLvl.setOnAction(e -> { setFilterLevel(null); activateBtn(allLvl, new ToggleButton[]{debugBtn, infoBtn, warnBtn, errorBtn, allLvl}); });
        debugBtn.setOnAction(e -> { setFilterLevel(LogLevel.DEBUG); activateBtn(debugBtn, new ToggleButton[]{allLvl, infoBtn, warnBtn, errorBtn, debugBtn}); });
        infoBtn.setOnAction(e -> { setFilterLevel(LogLevel.INFO); activateBtn(infoBtn, new ToggleButton[]{allLvl, debugBtn, warnBtn, errorBtn, infoBtn}); });
        warnBtn.setOnAction(e -> { setFilterLevel(LogLevel.WARN); activateBtn(warnBtn, new ToggleButton[]{allLvl, debugBtn, infoBtn, errorBtn, warnBtn}); });
        errorBtn.setOnAction(e -> { setFilterLevel(LogLevel.ERROR); activateBtn(errorBtn, new ToggleButton[]{allLvl, debugBtn, infoBtn, warnBtn, errorBtn}); });

        Region sep1 = new Region();
        sep1.setMinWidth(16);

        Label catLabel = styledLabel("Category:", "#a8a8c8", 12);
        ToggleButton allCat = filterBtn("ALL", true);
        ToggleButton gameCat = filterBtn("Game", false);
        ToggleButton modsCat = filterBtn("Mods", false);
        ToggleButton netCat = filterBtn("Network", false);
        ToggleButton perfCat = filterBtn("Perf", false);
        ToggleButton sysCat = filterBtn("System", false);

        activeCatBtn = allCat;
        allCat.setOnAction(e -> { setFilterCategory(null); activateCatBtn(allCat, new ToggleButton[]{gameCat, modsCat, netCat, perfCat, sysCat, allCat}); });
        gameCat.setOnAction(e -> { setFilterCategory(LogCategory.GAME); activateCatBtn(gameCat, new ToggleButton[]{allCat, modsCat, netCat, perfCat, sysCat, gameCat}); });
        modsCat.setOnAction(e -> { setFilterCategory(LogCategory.MODS); activateCatBtn(modsCat, new ToggleButton[]{allCat, gameCat, netCat, perfCat, sysCat, modsCat}); });
        netCat.setOnAction(e -> { setFilterCategory(LogCategory.NETWORK); activateCatBtn(netCat, new ToggleButton[]{allCat, gameCat, modsCat, perfCat, sysCat, netCat}); });
        perfCat.setOnAction(e -> { setFilterCategory(LogCategory.PERFORMANCE); activateCatBtn(perfCat, new ToggleButton[]{allCat, gameCat, modsCat, netCat, sysCat, perfCat}); });
        sysCat.setOnAction(e -> { setFilterCategory(LogCategory.SYSTEM); activateCatBtn(sysCat, new ToggleButton[]{allCat, gameCat, modsCat, netCat, perfCat, sysCat}); });

        Region sep2 = new Region();
        sep2.setMinWidth(16);

        searchField = new TextField();
        searchField.setPromptText("Search logs...");
        searchField.setPrefWidth(200);
        searchField.setStyle(
            "-fx-background-color: #10102a; -fx-text-fill: #eaeaf4;" +
            "-fx-prompt-text-fill: #5a5a7a; -fx-border-color: rgba(139,92,246,0.2);" +
            "-fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 4 8;"
        );
        searchField.textProperty().addListener((o, ov, nv) -> { searchQuery = nv == null ? "" : nv.toLowerCase(); refreshLog(); });

        filterBar.getChildren().addAll(
            levelLabel, allLvl, debugBtn, infoBtn, warnBtn, errorBtn,
            sep1, catLabel, allCat, gameCat, modsCat, netCat, perfCat, sysCat,
            sep2, searchField
        );

        logFlow = new TextFlow();
        logFlow.setPadding(new Insets(12));
        logFlow.setLineSpacing(2);
        logFlow.setStyle("-fx-background-color: #08081a;");

        logScroll = new ScrollPane(logFlow);
        logScroll.setFitToWidth(true);
        logScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        logScroll.setStyle(
            "-fx-background: #08081a; -fx-background-color: #08081a;" +
            "-fx-border-color: rgba(139,92,246,0.15); -fx-border-radius: 10; -fx-background-radius: 10;"
        );
        VBox.setVgrow(logScroll, Priority.ALWAYS);

        HBox statusBar = new HBox(12);
        statusBar.setAlignment(Pos.CENTER_LEFT);
        statusBar.setPadding(new Insets(4, 0, 0, 0));
        Label hint = styledLabel("Tip: Launch Minecraft to see live output here", "#5a5a7a", 11);
        statusBar.getChildren().add(hint);

        content.getChildren().addAll(header, filterBar, logScroll, statusBar);
        root = content;
        // Keep lines collected before this page was first opened.
        refreshLog();
        return root;
    }

    public void appendLine(String line) {
        LogLevel level = detectLevel(line);
        LogCategory cat = detectCategory(line);
        LogEntry entry = new LogEntry(line, level, cat, System.currentTimeMillis());
        allEntries.add(entry);

        if (logFlow != null && matchesFilter(entry)) {
            addLogText(entry);
        }
        updateLineCount();
    }

    public void clear() { clearAll(); }

    private void clearAll() {
        allEntries.clear();
        if (logFlow != null) logFlow.getChildren().clear();
        updateLineCount();
    }

    private void refreshLog() {
        if (logFlow == null) return;
        logFlow.getChildren().clear();
        for (LogEntry e : allEntries) {
            if (matchesFilter(e)) addLogText(e);
        }
        updateLineCount();
        if (autoScroll) Platform.runLater(() -> logScroll.setVvalue(1.0));
    }

    private boolean matchesFilter(LogEntry e) {
        if (filterLevel != null && e.level != filterLevel) return false;
        if (filterCategory != null && e.category != filterCategory) return false;
        if (!searchQuery.isEmpty() && !e.text.toLowerCase().contains(searchQuery)) return false;
        return true;
    }

    private void addLogText(LogEntry entry) {
        String prefix = "[" + entry.level.name() + "] ";
        Text prefixText = new Text(prefix);
        prefixText.setFill(levelColor(entry.level));
        prefixText.setStyle("-fx-font-family: 'Cascadia Code', 'Fira Code', Consolas, monospace; -fx-font-size: 12px;");

        Text lineText = new Text(entry.text + "\n");
        lineText.setFill(Color.web("#9fafbf"));
        lineText.setStyle("-fx-font-family: 'Cascadia Code', 'Fira Code', Consolas, monospace; -fx-font-size: 12px;");

        logFlow.getChildren().addAll(prefixText, lineText);

        if (autoScroll) Platform.runLater(() -> logScroll.setVvalue(1.0));
    }

    private void updateLineCount() {
        long shown = logFlow == null ? 0 : logFlow.getChildren().size() / 2;
        if (lineCountLabel != null)
            lineCountLabel.setText(allEntries.size() + " lines (" + shown + " shown)");
    }

    private Color levelColor(LogLevel level) {
        return switch (level) {
            case DEBUG -> Color.web("#6b7280");
            case INFO  -> Color.web("#8B5CF6");
            case WARN  -> Color.web("#f59e0b");
            case ERROR -> Color.web("#ef4444");
        };
    }

    private LogLevel detectLevel(String line) {
        String lower = line.toLowerCase();
        if (lower.contains("[error]") || lower.contains("exception") || lower.contains("crash") || lower.contains("[severe]"))
            return LogLevel.ERROR;
        if (lower.contains("[warn]") || lower.contains("[warning]") || lower.contains("warning"))
            return LogLevel.WARN;
        if (lower.contains("[debug]") || lower.contains("[trace]") || lower.contains("[fine"))
            return LogLevel.DEBUG;
        return LogLevel.INFO;
    }

    private LogCategory detectCategory(String line) {
        String lower = line.toLowerCase();
        if (lower.contains("fabric") || lower.contains("mod") || lower.contains("mixin") || lower.contains("orphix"))
            return LogCategory.MODS;
        if (lower.contains("netty") || lower.contains("connection") || lower.contains("packet") || lower.contains("server") || lower.contains("socket"))
            return LogCategory.NETWORK;
        if (lower.contains("fps") || lower.contains("memory") || lower.contains("gc") || lower.contains("lag") || lower.contains("tps") || lower.contains("chunk"))
            return LogCategory.PERFORMANCE;
        if (lower.contains("jvm") || lower.contains("java") || lower.contains("system") || lower.contains("os.") || lower.contains("classpath"))
            return LogCategory.SYSTEM;
        return LogCategory.GAME;
    }

    private void setFilterLevel(LogLevel level) { filterLevel = level; refreshLog(); }
    private void setFilterCategory(LogCategory cat) { filterCategory = cat; refreshLog(); }

    private void activateBtn(ToggleButton active, ToggleButton[] all) {
        for (ToggleButton b : all) {
            b.setSelected(b == active);
            b.setStyle(filterBtnStyle(b == active));
        }
        activeFilterBtn = active;
    }

    private void activateCatBtn(ToggleButton active, ToggleButton[] all) {
        for (ToggleButton b : all) {
            b.setSelected(b == active);
            b.setStyle(filterBtnStyle(b == active));
        }
        activeCatBtn = active;
    }

    private ToggleButton filterBtn(String text, boolean active) {
        ToggleButton btn = new ToggleButton(text);
        btn.setSelected(active);
        btn.setStyle(filterBtnStyle(active));
        btn.setMinHeight(26);
        btn.setPrefHeight(26);
        return btn;
    }

    private String filterBtnStyle(boolean active) {
        if (active)
            return "-fx-background-color: rgba(139,92,246,0.3); -fx-text-fill: #c4b5fd;" +
                   "-fx-border-color: rgba(139,92,246,0.5); -fx-border-radius: 6; -fx-background-radius: 6;" +
                   "-fx-font-size: 11px; -fx-padding: 3 10; -fx-cursor: hand;";
        return "-fx-background-color: rgba(255,255,255,0.03); -fx-text-fill: #7C7C9A;" +
               "-fx-border-color: rgba(255,255,255,0.08); -fx-border-radius: 6; -fx-background-radius: 6;" +
               "-fx-font-size: 11px; -fx-padding: 3 10; -fx-cursor: hand;";
    }

    private String toggleStyle(boolean on) {
        if (on)
            return "-fx-background-color: rgba(139,92,246,0.25); -fx-text-fill: #a78bfa;" +
                   "-fx-border-color: rgba(139,92,246,0.4); -fx-border-radius: 6; -fx-background-radius: 6;" +
                   "-fx-font-size: 11px; -fx-padding: 3 10; -fx-cursor: hand;";
        return "-fx-background-color: rgba(255,255,255,0.04); -fx-text-fill: #5a5a7a;" +
               "-fx-border-color: rgba(255,255,255,0.06); -fx-border-radius: 6; -fx-background-radius: 6;" +
               "-fx-font-size: 11px; -fx-padding: 3 10; -fx-cursor: hand;";
    }

    private Label styledLabel(String text, String color, int size) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: " + color + "; -fx-font-size: " + size + "px;");
        return l;
    }
}
