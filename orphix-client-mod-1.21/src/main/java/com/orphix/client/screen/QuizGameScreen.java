package com.orphix.client.screen;

import com.orphix.client.OrphixConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * ORPHIX Quiz Game: a self-contained Minecraft trivia round.
 *
 * <p>Questions and answers live here, so the screen works offline and the menu entry is a real
 * feature rather than a button that opens nothing. The best score is kept in the ORPHIX config.
 */
public class QuizGameScreen extends Screen {

    private static final int ROUND = 10;

    /** @param correct index into {@code answers} */
    private record Question(String text, String[] answers, int correct) {}

    private static final List<Question> BANK = List.of(
        new Question("How many blocks tall is a full stack of scaffolding placed upward?",
            new String[] { "Until it hits a block", "64", "32", "16" }, 0),
        new Question("Which ore is found at the lowest Y levels in 1.21?",
            new String[] { "Diamond", "Deepslate redstone", "Ancient debris", "Emerald" }, 0),
        new Question("What does a Totem of Undying do when you die holding it?",
            new String[] { "Revives you with 1 heart", "Teleports you home", "Nothing", "Drops your items safely" }, 0),
        new Question("Which mob drops Blaze Rods?",
            new String[] { "Blaze", "Ghast", "Wither Skeleton", "Magma Cube" }, 0),
        new Question("How many Eyes of Ender does an End Portal frame need at most?",
            new String[] { "12", "10", "8", "16" }, 0),
        new Question("What is the maximum enchantment level for Sharpness in survival?",
            new String[] { "V", "IV", "X", "III" }, 0),
        new Question("Which block can a piston NOT push?",
            new String[] { "Obsidian", "Dirt", "Stone", "Wool" }, 0),
        new Question("What do you feed a horse to speed up taming?",
            new String[] { "Golden Apple", "Wheat Seeds", "Carrot on a Stick", "Bread" }, 0),
        new Question("Which dimension has no beds you can safely sleep in?",
            new String[] { "The Nether", "The Overworld", "A Mushroom Island", "A Plains biome" }, 0),
        new Question("How much damage does a fully charged bow shot deal at base?",
            new String[] { "9", "4", "20", "6" }, 0),
        new Question("Which fluid turns lava into obsidian on contact from above?",
            new String[] { "Water", "Milk", "Potion", "Honey" }, 0),
        new Question("What is the crafting ingredient unique to a Beacon?",
            new String[] { "Nether Star", "Ender Pearl", "Blaze Powder", "Ghast Tear" }, 0),
        new Question("Which mob is immune to fire damage?",
            new String[] { "Blaze", "Creeper", "Zombie", "Spider" }, 0),
        new Question("How many wooden planks does one log produce?",
            new String[] { "4", "2", "6", "1" }, 0),
        new Question("What does Silk Touch let you collect intact?",
            new String[] { "Ore blocks", "Mob drops", "Potions", "Experience" }, 0)
    );

    private final Screen parent;
    private final List<Question> round = new ArrayList<>();
    private final List<int[]> shuffles = new ArrayList<>();   // answer display order per question

    private int index, score;
    private int picked = -1;
    private long pickedAt;
    private boolean finished;

    private int panelX, panelY, panelW, panelH;

    public QuizGameScreen(Screen parent) {
        super(Component.literal("ORPHIX Quiz Game"));
        this.parent = parent;
        startRound();
    }

    private void startRound() {
        round.clear();
        shuffles.clear();
        List<Question> pool = new ArrayList<>(BANK);
        Collections.shuffle(pool);
        for (int i = 0; i < Math.min(ROUND, pool.size()); i++) {
            Question q = pool.get(i);
            round.add(q);
            Integer[] order = new Integer[q.answers.length];
            for (int j = 0; j < order.length; j++) order[j] = j;
            List<Integer> l = new ArrayList<>(List.of(order));
            Collections.shuffle(l);
            int[] arr = new int[l.size()];
            for (int j = 0; j < arr.length; j++) arr[j] = l.get(j);
            shuffles.add(arr);
        }
        index = 0;
        score = 0;
        picked = -1;
        finished = false;
    }

    @Override
    protected void init() {
        panelW = Math.min(360, width - 24);
        panelH = Math.min(220, height - 24);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;

        clearWidgets();
        if (finished) {
            int bw = Math.min(150, panelW - 40);
            addRenderableWidget(new OrphixButton(panelX + (panelW - bw) / 2, panelY + panelH - 58, bw, 24,
                "Play again", () -> { startRound(); init(); }).primary(true));
            addRenderableWidget(new OrphixButton(panelX + (panelW - bw) / 2, panelY + panelH - 30, bw, 24,
                "Done", this::onClose));
            return;
        }

        int bw = panelW - 32;
        int by = panelY + 76;
        int[] order = shuffles.get(index);
        Question q = round.get(index);
        for (int slot = 0; slot < order.length; slot++) {
            final int answer = order[slot];
            addRenderableWidget(new OrphixButton(panelX + 16, by, bw, 24, q.answers[answer],
                () -> choose(answer)).active(picked < 0));
            by += 28;
        }
    }

    private void choose(int answer) {
        if (picked >= 0) return;
        picked = answer;
        pickedAt = System.currentTimeMillis();
        if (answer == round.get(index).correct) score++;
        init();
    }

    @Override
    public void tick() {
        // brief pause so the right answer is visible before moving on
        if (picked >= 0 && System.currentTimeMillis() - pickedAt > 900) {
            picked = -1;
            if (++index >= round.size()) {
                finished = true;
                OrphixConfig c = OrphixConfig.get();
                if (score > c.quizBestScore) { c.quizBestScore = score; c.save(); }
            }
            init();
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0x90070614, 0xD0070614);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        OrphixUi.roundPanel(g, panelX, panelY, panelW, panelH, 10, 0xF00A0A18, 0xFF56359A);
        OrphixUi.logo(g, panelX + 12, panelY + 10, 18, 1f);
        OrphixUi.pixelText(g, "QUIZ GAME", panelX + 36, panelY + 12, 1, 0xFFFFFFFF);

        OrphixConfig c = OrphixConfig.get();
        if (finished) {
            String head = "Score " + score + " / " + round.size();
            g.drawString(font, head, panelX + (panelW - font.width(head)) / 2, panelY + 60, 0xFFFFFFFF, false);
            String best = "Best " + c.quizBestScore + " / " + ROUND;
            g.drawString(font, best, panelX + (panelW - font.width(best)) / 2, panelY + 76, MUTED, false);
            String verdict = score == round.size() ? "Perfect round."
                : score >= round.size() * 2 / 3 ? "Solid." : "Worth another go.";
            g.drawString(font, verdict, panelX + (panelW - font.width(verdict)) / 2, panelY + 94, ACCENT, false);
            super.render(g, mx, my, pt);
            return;
        }

        String progress = "Question " + (index + 1) + " of " + round.size() + "   ·   Score " + score;
        g.drawString(font, progress, panelX + panelW - font.width(progress) - 12, panelY + 14, MUTED, false);

        // question text, wrapped to the panel
        Question q = round.get(index);
        int ty = panelY + 40;
        for (var line : font.split(Component.literal(q.text), panelW - 32)) {
            g.drawString(font, line, panelX + 16, ty, 0xFFFFFFFF, false);
            ty += 10;
        }

        super.render(g, mx, my, pt);

        // mark the answer once one is picked
        if (picked >= 0) {
            int[] order = shuffles.get(index);
            int by = panelY + 76;
            for (int slot = 0; slot < order.length; slot++) {
                int answer = order[slot];
                if (answer == q.correct)
                    OrphixUi.roundRect(g, panelX + 16, by, 3, 24, 1, 0xFF22C55E);
                else if (answer == picked)
                    OrphixUi.roundRect(g, panelX + 16, by, 3, 24, 1, 0xFFEF4444);
                by += 28;
            }
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
