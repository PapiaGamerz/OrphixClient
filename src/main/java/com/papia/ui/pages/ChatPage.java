package com.papia.ui.pages;

import com.papia.services.OrphixServices;
import com.papia.ui.*;
import com.papia.util.LauncherConfig;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ORPHIX friends: add people by Ely.by username (no Discord needed) or by
 * Discord username. Uses the ORPHIX-native friends system (Discord does not
 * share personal friend lists with OAuth apps).
 */
public class ChatPage extends BasePage {

    private static final String CARD = "-fx-background-color: #10102a; -fx-background-radius: 12;" +
                                       "-fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 12;";

    private VBox body;
    private Label countLabel;
    private final Timeline poll = new Timeline(new KeyFrame(Duration.seconds(30), e -> reload(false)));
    private final Set<String> seenIncoming = new HashSet<>();
    private long newestMessageAt = -1;   // -1 = first poll only sets the watermark
    private int token;
    private boolean visible;

    public ChatPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        countLabel = new Label();
        countLabel.setStyle("-fx-text-fill: #8b8b9a; -fx-background-color: #22222a; -fx-background-radius: 6;" +
                            "-fx-padding: 3 10; -fx-font-size: 12px;");
        HBox header = new HBox(12, new VBox(2, pageTitle("Friends"),
            pageSub("Friends who use ORPHIX — add by Ely.by username")), countLabel, hSpacer());
        header.setAlignment(Pos.CENTER_LEFT);

        body = new VBox(14);
        VBox content = new VBox(20, header, body);
        content.setPadding(new Insets(28, 32, 32, 32));
        content.setStyle("-fx-background-color: #0a0a1a;");
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setStyle("-fx-background: #0a0a1a; -fx-background-color: #0a0a1a;");
        poll.setCycleCount(Animation.INDEFINITE);
        sp.visibleProperty().addListener((o, a, b) -> {
            visible = b;
            if (b) poll.play(); else poll.stop();
        });
        root = sp;
        return root;
    }

    @Override
    public void onShow() { reload(true); }

    private void reload(boolean showLoading) {
        OrphixServices s = mw.services;
        countLabel.setText("");
        if (!s.configured()) {
            body.getChildren().setAll(infoCard("Online features are not set up",
                "Add the ORPHIX backend address in Settings → ORPHIX services to use friends.", null));
            return;
        }
        if (!s.friendsReady()) {
            // Ely.by is the primary identity: no Discord connection required.
            // Discord linking stays as the alternative for non-Ely.by accounts.
            Button connect = primaryBtn("Connect Discord");
            connect.setOnAction(e -> DiscordConnect.start(mw, () -> reload(true)));
            body.getChildren().setAll(infoCard("Sign in with Ely.by to find your friends",
                "Friends work with your Ely.by account: add people by their Ely.by username, "
                + "see who is online and chat, in the launcher and in game. No Discord "
                + "connection needed. (Or connect Discord instead.) "
                + "Only friends you accept can see your status.", connect));
            return;
        }
        if (showLoading) body.getChildren().setAll(new Label("Loading friends...") {{
            setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 13px;");
        }});
        int t = ++token;
        Thread.ofVirtual().start(() -> {
            try {
                OrphixServices.Friends f = s.friends();
                // Toast messages that arrived since the last poll, so a reply
                // reaches the launcher even with no conversation open.
                java.util.List<OrphixServices.Incoming> fresh = java.util.List.of();
                try {
                    fresh = s.messagesSince(Math.max(0, newestMessageAt));
                } catch (Exception ignored) { }
                boolean firstPoll = newestMessageAt < 0;
                for (OrphixServices.Incoming m : fresh)
                    if (m.at() > newestMessageAt) newestMessageAt = m.at();
                if (newestMessageAt < 0) newestMessageAt = System.currentTimeMillis();
                java.util.List<OrphixServices.Incoming> toToast = firstPoll ? java.util.List.of() : fresh;
                Platform.runLater(() -> {
                    if (t != token) return;
                    for (OrphixServices.Incoming m : toToast)
                        mw.overlay.toast((m.fromName() == null ? "Friend" : m.fromName())
                            + ": " + m.text(), false);
                    render(f);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    if (t != token) return;
                    if (!s.friendsReady()) { reload(true); return; }
                    body.getChildren().setAll(infoCard("Could not load friends", ex.getMessage(), null));
                });
            }
        });
    }

    private void render(OrphixServices.Friends f) {
        long online = f.friends().stream().filter(OrphixServices.Friend::online).count();
        countLabel.setText(f.friends().size() + " friends · " + online + " online");

        // notify about new requests (not on the first load)
        boolean first = seenIncoming.isEmpty();
        for (OrphixServices.Friend r : f.incoming()) {
            if (seenIncoming.add(r.id()) && !first && !visible)
                mw.overlay.toast(r.name() + " sent you a friend request", false);
        }

        TextField name = new TextField();
        name.setPromptText("Ely.by username of an ORPHIX player");
        name.setStyle("-fx-background-color: #12122a; -fx-text-fill: #e8e8ec; -fx-prompt-text-fill: #5f5f6c;" +
                      "-fx-border-color: #2a2a30; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 9 12;");
        HBox.setHgrow(name, Priority.ALWAYS);
        Button add = primaryBtn("Send request");
        Runnable send = () -> {
            String n = name.getText() == null ? "" : name.getText().trim();
            if (n.isEmpty()) return;
            act(add, () -> mw.services.requestFriend(n), "Friend request sent to " + n);
            name.clear();
        };
        add.setOnAction(e -> send.run());
        name.setOnAction(e -> send.run());
        CheckBox showOnline = new CheckBox("Show when I'm online");
        showOnline.setSelected(mw.settings.isShowOnlineStatus());
        showOnline.setStyle("-fx-text-fill: #c8c8d0; -fx-font-size: 12px;");
        showOnline.setOnAction(e -> {
            mw.settings.setShowOnlineStatus(showOnline.isSelected());
            try { mw.pm.saveSettings(mw.settings); } catch (Exception ignored) {}
            Thread.ofVirtual().start(() -> { try { mw.services.presence(null); } catch (Exception ignored) {} });
        });
        HBox addRow = new HBox(10, name, add);
        addRow.setAlignment(Pos.CENTER_LEFT);
        VBox addCard = new VBox(10, addRow, showOnline);
        addCard.setPadding(new Insets(14, 16, 14, 16));
        addCard.setStyle(CARD);

        body.getChildren().setAll(addCard);

        if (!f.incoming().isEmpty()) {
            body.getChildren().add(section("REQUESTS · " + f.incoming().size()));
            for (OrphixServices.Friend r : f.incoming()) {
                Button accept = primaryBtn("Accept");
                accept.setOnAction(e -> act(accept, () -> mw.services.acceptFriend(r.id()), "You and " + r.name() + " are now friends"));
                Button reject = ghostBtn("Reject");
                reject.setOnAction(e -> act(reject, () -> mw.services.rejectFriend(r.id()), null));
                body.getChildren().add(row(r, "Wants to be your friend", accept, reject));
            }
        }

        body.getChildren().add(section("FRIENDS · " + f.friends().size()));
        if (f.friends().isEmpty()) {
            body.getChildren().add(infoCard("No friends yet",
                "Send a request using your friend's Ely.by username. They just need to sign in with Ely.by in ORPHIX once — no Discord needed.", null));
        }
        List<OrphixServices.Friend> sorted = f.friends().stream()
            .sorted((a, b) -> Boolean.compare(b.online(), a.online())).toList();
        int i = 0;
        for (OrphixServices.Friend fr : sorted) {
            java.util.List<Button> btns = new java.util.ArrayList<>();
            if (fr.online() && fr.activity() != null && fr.activity().contains(".")) {
                Button join = primaryBtn("Join");
                join.setGraphic(Components.icon(Icons.PLAY, 13, "ico-dark"));
                join.setOnAction(e -> {
                    SoundFX.click();
                    mw.requestLaunch(fr.activity());
                });
                btns.add(join);
            }
            Button chat = primaryBtn("Chat");
            chat.setOnAction(e -> { SoundFX.click(); openConversation(fr); });
            btns.add(chat);
            // Only Discord-linked friends have a Discord profile to open;
            // Ely.by friends (id ely:<uuid>) deliberately get no such button.
            if ("discord".equals(fr.provider())) {
                Button discord = ghostBtn("Discord");
                discord.setOnAction(e -> LauncherConfig.openUrl("https://discord.com/users/" + fr.id()));
                btns.add(discord);
            }
            Button more = ghostBtn("⋯");
            more.setOnAction(e -> mw.overlay.menu(more, true,
                Overlay.Item.danger(Icons.DELETE, "Remove friend", () -> mw.overlay.confirm("Remove friend",
                    "Remove " + fr.name() + " from your friends?", "Remove", true,
                    () -> act(more, () -> mw.services.removeFriend(fr.id()), null)))));
            btns.add(more);
            String status = fr.online() ? (fr.activity() == null || fr.activity().isBlank() ? "Online" : fr.activity()) : "Offline";
            HBox r = row(fr, status, btns.toArray(new Button[0]));
            body.getChildren().add(r);
            CardAnimations.animateIn(r, i++);
        }

        if (!f.outgoing().isEmpty()) {
            body.getChildren().add(section("SENT · " + f.outgoing().size()));
            for (OrphixServices.Friend o : f.outgoing()) {
                Button cancel = ghostBtn("Cancel");
                cancel.setOnAction(e -> act(cancel, () -> mw.services.removeFriend(o.id()), null));
                body.getChildren().add(row(o, "Request pending", cancel));
            }
        }
    }

    // -- conversation ------------------------------------------------------

    private Timeline chatPoll;

    /**
     * Opens the conversation with one friend.
     *
     * <p>Messages are fetched and sent off the UI thread, and the view polls for new ones while
     * it is open. The poll stops when the window closes, so a conversation left behind cannot
     * keep the launcher talking to the backend.
     */
    private void openConversation(OrphixServices.Friend fr) {
        VBox box = new VBox(10);
        box.setPadding(new Insets(20));
        box.setPrefWidth(460);

        Label title = Components.label(fr.name(), "modal-title");
        Label sub = Components.label(fr.online() ? "Online" : "Offline", "muted");

        VBox thread = new VBox(6);
        thread.setPadding(new Insets(4));
        ScrollPane scroll = new ScrollPane(thread);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(280);
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");

        Label state = Components.label("Loading messages\u2026", "muted");
        thread.getChildren().add(state);

        TextField input = new TextField();
        input.setPromptText("Write a message\u2026");
        HBox.setHgrow(input, Priority.ALWAYS);
        Button send = Components.btn("Send", "btn-primary");

        Button close = Components.btn("Close");
        close.setOnAction(e -> {
            if (chatPoll != null) { chatPoll.stop(); chatPoll = null; }
            mw.overlay.closeModal();
        });

        // The newest timestamp already shown, so a poll asks only for what is new.
        long[] newest = {0};
        java.util.function.Consumer<List<OrphixServices.Message>> append = msgs -> {
            if (msgs.isEmpty()) return;
            thread.getChildren().remove(state);
            for (OrphixServices.Message m : msgs) {
                thread.getChildren().add(bubble(m, fr));
                if (m.at() > newest[0]) newest[0] = m.at();
            }
            scroll.setVvalue(1.0);
        };

        Runnable fetch = () -> Thread.ofVirtual().start(() -> {
            try {
                List<OrphixServices.Message> msgs = mw.services.messages(fr.id(), newest[0]);
                Platform.runLater(() -> {
                    if (msgs.isEmpty() && newest[0] == 0)
                        state.setText("No messages yet. Say hello.");
                    else append.accept(msgs);
                });
            } catch (Exception ex) {
                String m = ex.getMessage() == null ? "Could not load messages." : ex.getMessage();
                Platform.runLater(() -> { if (newest[0] == 0) state.setText(m); });
            }
        });

        Runnable doSend = () -> {
            String text = input.getText() == null ? "" : input.getText().trim();
            if (text.isEmpty()) return;
            input.clear();
            send.setDisable(true);
            Thread.ofVirtual().start(() -> {
                try {
                    OrphixServices.Message sent = mw.services.sendMessage(fr.id(), text);
                    Platform.runLater(() -> {
                        send.setDisable(false);
                        append.accept(List.of(sent));
                    });
                } catch (Exception ex) {
                    String m = ex.getMessage() == null ? "Could not send that message." : ex.getMessage();
                    Platform.runLater(() -> {
                        send.setDisable(false);
                        input.setText(text);          // give the text back rather than losing it
                        mw.overlay.toast(m, true);
                    });
                }
            });
        };
        send.setOnAction(e -> doSend.run());
        input.setOnAction(e -> doSend.run());

        box.getChildren().addAll(new VBox(2, title, sub), scroll,
            new HBox(8, input, send), new HBox(Components.hSpacer(), close));
        mw.overlay.showModal(box, true);
        input.requestFocus();

        fetch.run();
        if (chatPoll != null) chatPoll.stop();
        chatPoll = new Timeline(new KeyFrame(Duration.seconds(5), e -> fetch.run()));
        chatPoll.setCycleCount(Animation.INDEFINITE);
        chatPoll.play();
    }

    /** One message, aligned right when it is ours. */
    private Node bubble(OrphixServices.Message m, OrphixServices.Friend fr) {
        Label text = new Label(m.text());
        text.setWrapText(true);
        text.setMaxWidth(300);
        text.setPadding(new Insets(7, 11, 7, 11));
        text.setStyle(m.mine()
            ? "-fx-background-color: #56359A; -fx-background-radius: 10; -fx-text-fill: #ffffff;"
            : "-fx-background-color: #1A1A33; -fx-background-radius: 10; -fx-text-fill: #EAEAF4;");
        HBox line = new HBox(text);
        line.setAlignment(m.mine() ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return line;
    }

    private void act(Button b, Call c, String okMsg) {
        b.setDisable(true);
        Thread.ofVirtual().start(() -> {
            try {
                c.run();
                Platform.runLater(() -> {
                    if (okMsg != null) mw.overlay.toast(okMsg, false);
                    reload(false);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> { b.setDisable(false); mw.overlay.toast(ex.getMessage(), true); });
            }
        });
    }

    private interface Call { void run() throws Exception; }

    private HBox row(OrphixServices.Friend f, String status, Button... actions) {
        StackPane avatar = new StackPane();
        avatar.setMinSize(40, 40);
        avatar.setMaxSize(40, 40);
        Circle bg = new Circle(20, javafx.scene.paint.Color.web("#2a1a0a"));
        Label initial = new Label(f.name() == null || f.name().isEmpty() ? "?" : f.name().substring(0, 1).toUpperCase());
        initial.setStyle("-fx-text-fill: #a78bfa; -fx-font-weight: bold; -fx-font-size: 16px;");
        avatar.getChildren().addAll(bg, initial);
        if (f.avatarUrl() != null) {
            ImageView iv = new ImageView(new Image(f.avatarUrl(), 40, 40, true, true, true));
            iv.setClip(new Circle(20, 20, 20));
            avatar.getChildren().add(iv);
        }
        Circle dot = new Circle(6, javafx.scene.paint.Color.web(f.online() ? "#22c55e" : "#4a4a55"));
        dot.setStroke(javafx.scene.paint.Color.web("#10102a"));
        dot.setStrokeWidth(2);
        StackPane.setAlignment(dot, Pos.BOTTOM_RIGHT);
        if ("friend".equals(f.status())) avatar.getChildren().add(dot);

        Label name = new Label(f.name());
        name.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: bold;");
        Label st = new Label(status);
        st.setStyle("-fx-text-fill: " + (f.online() ? "#4ade80" : "#8b8b9a") + "; -fx-font-size: 12px;");
        VBox info = new VBox(2, name, st);
        HBox.setHgrow(info, Priority.ALWAYS);

        HBox r = new HBox(12, avatar, info);
        r.getChildren().addAll(actions);
        r.setAlignment(Pos.CENTER_LEFT);
        r.setPadding(new Insets(10, 14, 10, 12));
        r.setStyle(CARD);
        return r;
    }

    private Label section(String t) {
        Label l = new Label(t);
        l.setStyle("-fx-text-fill: #6b6b78; -fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 6 0 0 2;");
        return l;
    }

    private VBox infoCard(String title, String text, Button action) {
        Label h = new Label(title);
        h.setStyle("-fx-text-fill: #e8e8ec; -fx-font-size: 15px; -fx-font-weight: bold;");
        Label s = new Label(text);
        s.setWrapText(true);
        s.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        VBox v = new VBox(8, h, s);
        if (action != null) v.getChildren().add(action);
        v.setPadding(new Insets(20));
        v.setStyle(CARD);
        return v;
    }
}
