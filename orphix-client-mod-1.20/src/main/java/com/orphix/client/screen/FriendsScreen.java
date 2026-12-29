package com.orphix.client.screen;

import com.orphix.client.friends.FriendsClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.orphix.client.screen.OrphixUi.*;

/**
 * In-game ORPHIX friends: add by Ely.by username (no Discord needed), accept
 * requests, see real online status and chat. Same backend account as the
 * launcher Friends panel, so a friend added here appears there and a message
 * sent here reaches their launcher (and vice versa).
 */
public class FriendsScreen extends Screen {

    private final Screen parent;
    private FriendsClient.Friends data;
    private FriendsClient.Friend selected;          // open conversation, or null for the list
    private List<FriendsClient.Message> messages = List.of();
    private String status = "";
    private String addText = "";
    private String msgText = "";
    private int scroll;
    private int ticks;
    private boolean loading;

    public FriendsScreen(Screen parent) {
        super(Component.literal("ORPHIX Friends"));
        this.parent = parent;
    }

    private int panelW() { return Math.min(430, width - 16); }
    private int panelX() { return (width - panelW()) / 2; }

    @Override
    protected void init() {
        int x = panelX(), w = panelW();
        if (!FriendsClient.configured()) {
            addRenderableWidget(new OrphixButton(width / 2 - 60, height - 34, 120, 20, "Done", this::onClose));
            return;
        }
        if (selected == null) {
            EditBox add = new EditBox(font, x, 36, w - 96, 20, Component.literal("Ely.by username"));
            add.setHint(Component.literal("Ely.by username of an ORPHIX player"));
            add.setMaxLength(64);
            add.setValue(addText);
            add.setResponder(v -> addText = v);
            addRenderableWidget(add);
            addRenderableWidget(new OrphixButton(x + w - 88, 36, 88, 20, "Add friend", this::sendRequest).primary(true));
            addRenderableWidget(new OrphixButton(x + w - 88, height - 34, 88, 20, "Refresh", this::refresh));
        } else {
            EditBox msg = new EditBox(font, x, height - 62, w - 96, 20, Component.literal("Message"));
            msg.setHint(Component.literal("Write a message..."));
            msg.setMaxLength(1000);
            msg.setValue(msgText);
            msg.setResponder(v -> msgText = v);
            addRenderableWidget(msg);
            addRenderableWidget(new OrphixButton(x + w - 88, height - 62, 88, 20, "Send", this::sendMessage).primary(true));
            addRenderableWidget(new OrphixButton(x, height - 34, 88, 20, "< Friends", () -> {
                selected = null; messages = List.of(); status = ""; rebuildWidgets(); refresh();
            }));
        }
        if (selected == null)
            addRenderableWidget(new OrphixButton(x, height - 34, 88, 20, "Done", this::onClose));
        if (selected == null) buildRows(x, w);
        if (data == null && !loading) refresh();
    }

    /** Row buttons for requests/friends, laid out under the add box. */
    private void buildRows(int x, int w) {
        if (data == null) return;
        List<Object[]> rows = rows();
        int y = 66;
        int maxY = height - 56;
        for (int i = scroll; i < rows.size() && y + 22 <= maxY; i++) {
            FriendsClient.Friend f = (FriendsClient.Friend) rows.get(i)[0];
            String kind = (String) rows.get(i)[1];
            int bx = x + w;
            if (kind.equals("incoming")) {
                addRenderableWidget(new OrphixButton(bx - 64, y, 64, 20, "Reject",
                    () -> act(() -> FriendsClient.reject(f.id(), this::afterAction, this::fail))));
                addRenderableWidget(new OrphixButton(bx - 134, y, 64, 20, "Accept",
                    () -> act(() -> FriendsClient.accept(f.id(), this::afterAction, this::fail))).primary(true));
            } else if (kind.equals("outgoing")) {
                addRenderableWidget(new OrphixButton(bx - 72, y, 72, 20, "Cancel",
                    () -> act(() -> FriendsClient.remove(f.id(), this::afterAction, this::fail))));
            } else {
                addRenderableWidget(new OrphixButton(bx - 44, y, 44, 20, "Remove",
                    () -> act(() -> FriendsClient.remove(f.id(), this::afterAction, this::fail))));
                addRenderableWidget(new OrphixButton(bx - 108, y, 58, 20, "Chat", () -> {
                    selected = f; messages = List.of(); status = "Loading messages...";
                    rebuildWidgets(); loadMessages();
                }).primary(true));
            }
            y += 24;
        }
    }

    private List<Object[]> rows() {
        List<Object[]> rows = new ArrayList<>();
        if (data == null) return rows;
        for (FriendsClient.Friend f : data.incoming()) rows.add(new Object[]{f, "incoming"});
        for (FriendsClient.Friend f : data.friends()) rows.add(new Object[]{f, "friend"});
        for (FriendsClient.Friend f : data.outgoing()) rows.add(new Object[]{f, "outgoing"});
        return rows;
    }

    private void refresh() {
        if (!FriendsClient.configured() || loading) return;
        loading = true;
        FriendsClient.friends(f -> {
            loading = false;
            data = f;
            if (selected == null) { status = ""; rebuildWidgets(); }
        }, this::fail);
        if (selected != null) loadMessages();
    }

    private void loadMessages() {
        if (selected == null) return;
        FriendsClient.messages(selected.id(), msgs -> {
            messages = msgs;
            status = msgs.isEmpty() ? "No messages yet. Say hello." : "";
        }, this::fail);
    }

    private void sendRequest() {
        String name = addText == null ? "" : addText.trim();
        if (name.isEmpty()) { status = "Type your friend's Ely.by username first."; return; }
        status = "Sending request to " + name + "...";
        FriendsClient.request(name, () -> {
            addText = "";
            status = "Friend request sent to " + name;
            refresh();
        }, this::fail);
    }

    private void sendMessage() {
        String text = msgText == null ? "" : msgText.trim();
        if (text.isEmpty() || selected == null) return;
        FriendsClient.send(selected.id(), text, () -> {
            msgText = "";
            rebuildWidgets();
            loadMessages();
        }, this::fail);
    }

    private interface Call { void run(); }
    private void act(Call c) { status = "Working..."; c.run(); }
    private void afterAction() { status = ""; refresh(); }
    private void fail(String msg) { loading = false; status = msg; }

    @Override
    public void tick() {
        // Keep presence/list/conversation current while the screen is open.
        if (++ticks % 100 == 0) refresh();
    }

        @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) {   // Enter / keypad Enter
            if (selected != null) { sendMessage(); return true; }
            sendRequest(); return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

        @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int max = Math.max(0, rows().size() - 8);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(delta)));
        rebuildWidgets();
        return true;
    }

        @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF00A0A18);
        int x = panelX(), w = panelW();
        String title = selected == null ? "ORPHIX Friends"
            : selected.name() + (selected.online() ? "  (online)" : "  (offline)");
        g.drawString(font, title, x, 14, TEXT, false);
        if (!FriendsClient.username().isEmpty()) {
            String me = FriendsClient.username()
                + ("elyby".equals(FriendsClient.provider()) ? " (Ely.by)" : "");
            g.drawString(font, me, x + w - font.width(me), 14, MUTED, false);
        }
        if (!FriendsClient.configured()) {
            g.drawString(font, clip(FriendsClient.notConfiguredReason(), w), x, 44, MUTED, false);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }
        if (selected != null) {
            int y = height - 74;
            for (int i = messages.size() - 1; i >= 0 && y > 40; i--) {
                FriendsClient.Message m = messages.get(i);
                String line = (m.mine() ? "You: " : selected.name() + ": ") + m.text();
                g.drawString(font, clip(line, w), x, y, m.mine() ? TEXT : 0xFFB9A6E8, false);
                y -= 12;
            }
        } else if (data == null) {
            g.drawString(font, "Loading friends...", x, 66, MUTED, false);
        } else {
            List<Object[]> rows = rows();
            if (rows.isEmpty())
                g.drawString(font, "No friends yet. Add one by Ely.by username above.", x, 66, MUTED, false);
            int y = 66;
            int maxY = height - 56;
            for (int i = scroll; i < rows.size() && y + 22 <= maxY; i++) {
                FriendsClient.Friend f = (FriendsClient.Friend) rows.get(i)[0];
                String kind = (String) rows.get(i)[1];
                panel(g, x, y, w, 20, SURFACE, BORDER);
                int dot = kind.equals("friend") && f.online() ? 0xFF22C55E : 0xFF4A4A55;
                g.fill(x + 8, y + 7, x + 14, y + 13, dot);
                String sub = switch (kind) {
                    case "incoming" -> "Wants to be your friend";
                    case "outgoing" -> "Request pending";
                    default -> f.online()
                        ? (f.activity() == null || f.activity().isBlank() ? "Online" : f.activity())
                        : "Offline";
                };
                g.drawString(font, clip(f.name(), 150), x + 20, y + 3, TEXT, false);
                g.drawString(font, clip(sub, 170), x + 20, y + 12, MUTED, false);
                y += 24;
            }
        }
        if (!status.isEmpty())
            g.drawString(font, clip(status, w), x, height - 44, 0xFFF0B429, false);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private String clip(String text, int maxWidth) {
        if (text == null) return "";
        if (font.width(text) <= maxWidth) return text;
        StringBuilder b = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (font.width(b.toString() + c + "..") > maxWidth) break;
            b.append(c);
        }
        return b + "..";
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
