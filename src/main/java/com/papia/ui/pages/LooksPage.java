package com.papia.ui.pages;

import com.papia.model.SavedAccount;
import com.papia.manager.ElyBySkins;
import com.papia.model.SavedAccount;
import com.papia.services.OrphixServices;
import com.papia.ui.*;
import com.papia.util.LauncherConfig;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Skin (3D preview, custom PNG) and ORPHIX cosmetics: Discord-linked free ORPHIX cape. */
public class LooksPage extends BasePage {

    private static final String CARD = "-fx-background-color: #10102a; -fx-background-radius: 14;" +
                                       "-fx-border-color: #26262e; -fx-border-radius: 14;";

    private SkinViewer viewer;
    private StackPane viewerBox;
    private Label viewerHint, skinStatus, accountLabel;
    private Button applyBtn, resetBtn;
    private SkinTools.Skin pending;
    private File pendingFile;
    private VBox capeCard, novaCard, redeemCard;
    private Label novaStatus, redeemStatus, premiumBadge;
    private int capeToken;

    public LooksPage(MainWindow mw) { super(mw); }

    @Override
    public Region build() {
        VBox head = new VBox(2, pageTitle("Looks"), pageSub("Your skin and ORPHIX cosmetics"));

        // ── 3D preview ───────────────────────────────────────────────────
        viewer = new SkinViewer();
        viewerHint = new Label("No custom skin yet. Choose a PNG to preview it here.");
        viewerHint.setWrapText(true);
        viewerHint.setMaxWidth(260);
        viewerHint.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        viewerHint.setMouseTransparent(true);
        viewerBox = new StackPane(viewer, viewerHint);
        viewerBox.setPrefSize(260, 340);
        viewerBox.setMinWidth(220);
        viewerBox.setMaxWidth(280);
        viewerBox.setMaxHeight(360);
        viewerBox.setStyle(CARD + "-fx-background-color: radial-gradient(center 50% 45%, radius 60%, #1a0e2e, #0e0e1e);");
        accountLabel = new Label();
        accountLabel.setStyle("-fx-text-fill: white; -fx-font-size: 15px; -fx-font-weight: bold;");
        Label drag = new Label("Drag to rotate · Scroll to zoom");
        drag.setStyle("-fx-text-fill: #6b6b78; -fx-font-size: 11px;");
        StackPane.setAlignment(accountLabel, Pos.TOP_LEFT);
        StackPane.setMargin(accountLabel, new Insets(14, 16, 0, 16));
        StackPane.setAlignment(drag, Pos.BOTTOM_CENTER);
        StackPane.setMargin(drag, new Insets(0, 0, 12, 0));
        viewerBox.getChildren().addAll(accountLabel, drag);

        // ── skin card ────────────────────────────────────────────────────
        Label skinTitle = new Label("Skin");
        skinTitle.setStyle("-fx-text-fill: white; -fx-font-size: 16px; -fx-font-weight: bold;");
        Label skinSub = new Label("Preview any Minecraft skin PNG (64×64 or classic 64×32) in 3D. In game, Microsoft "
            + "accounts use the skin set on minecraft.net.");
        skinSub.setWrapText(true);
        skinSub.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        Button choose = primaryBtn("Choose PNG…");
        choose.setOnAction(e -> chooseSkin());
        applyBtn = ghostBtn("Apply");
        applyBtn.setDisable(true);
        applyBtn.setOnAction(e -> applySkin());
        resetBtn = ghostBtn("Reset");
        resetBtn.setOnAction(e -> resetSkin());
        Button web = ghostBtn("Edit on minecraft.net");
        web.setOnAction(e -> LauncherConfig.openUrl(LauncherConfig.SKIN_EDIT_URL));
        skinStatus = new Label();
        skinStatus.setWrapText(true);
        skinStatus.setStyle("-fx-font-size: 12px;");
        // Ely.by skin management. Both only mean anything for an Ely.by account, so they are
        // disabled rather than hidden: the player can see the feature exists and why it is off.
        elySkinBtn = ghostBtn("ELY.BY SKIN");
        elySkinBtn.setOnAction(e -> openElyProfile());
        elyRefreshBtn = ghostBtn("Refresh Ely.by Skin");
        elyRefreshBtn.setOnAction(e -> refreshElySkin(true));
        updateElyButtons();

        FlowPane skinBtns = new FlowPane(8, 8, choose, applyBtn, resetBtn, web,
            elySkinBtn, elyRefreshBtn);
        VBox skinCard = new VBox(8, skinTitle, skinSub, skinBtns, skinStatus);
        skinCard.setPadding(new Insets(14));
        skinCard.setStyle(CARD);

        // ── cape card ────────────────────────────────────────────────────
        capeCard = new VBox(10);
        capeCard.setPadding(new Insets(14));
        capeCard.setStyle(CARD);

        // ── redeem code card ─────────────────────────────────────────────
        redeemCard = new VBox(8);
        redeemCard.setPadding(new Insets(14));
        redeemCard.setStyle(CARD);
        Label redeemTitle = cardTitle("Redeem Code");
        Label redeemSub = muted("Enter a premium code to unlock Nova Skins and other premium features.");
        premiumBadge = new Label();
        premiumBadge.setStyle("-fx-text-fill: #a78bfa; -fx-font-size: 12px; -fx-font-weight: bold;");
        TextField codeField = new TextField();
        codeField.setPromptText("Enter redeem code…");
        codeField.setMaxWidth(280);
        codeField.setStyle("-fx-background-color: #1e1e26; -fx-text-fill: white; -fx-prompt-text-fill: #6b6b78;"
            + "-fx-background-radius: 8; -fx-border-color: #3a3a44; -fx-border-radius: 8; -fx-padding: 8 12;");
        Button redeemBtn = primaryBtn("Redeem");
        redeemBtn.setOnAction(e -> redeemCode(codeField, redeemBtn));
        redeemStatus = new Label();
        redeemStatus.setWrapText(true);
        redeemStatus.setStyle("-fx-font-size: 12px;");
        HBox redeemRow = new HBox(8, codeField, redeemBtn);
        redeemRow.setAlignment(Pos.CENTER_LEFT);
        redeemCard.getChildren().addAll(redeemTitle, redeemSub, premiumBadge, redeemRow, redeemStatus);

        // ── nova skin card ───────────────────────────────────────────────
        novaCard = new VBox(8);
        novaCard.setPadding(new Insets(14));
        novaCard.setStyle(CARD);
        Label novaTitle = cardTitle("Nova Skin");
        Label novaSub = muted("Upload a 128×128 pixel custom skin visible to all ORPHIX players in game. "
            + "Requires premium — redeem a code above to unlock.");
        Button novaChoose = primaryBtn("Upload Nova Skin…");
        novaChoose.setOnAction(e -> chooseNovaSkin());
        novaStatus = new Label();
        novaStatus.setWrapText(true);
        novaStatus.setStyle("-fx-font-size: 12px;");
        novaCard.getChildren().addAll(novaTitle, novaSub, novaChoose, novaStatus);

        VBox right = new VBox(12, skinCard, capeCard, redeemCard, novaCard);
        HBox.setHgrow(right, Priority.ALWAYS);
        right.setMinWidth(0);

        HBox body = new HBox(14, viewerBox, right);
        VBox content = new VBox(16, head, body);
        content.setPadding(new Insets(22, 26, 26, 26));
        content.setStyle("-fx-background-color: #0c0c0f;");
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setStyle("-fx-background: #0c0c0f; -fx-background-color: #0c0c0f;");
        root = sp;
        return root;
    }

    @Override
    public void onShow() {
        refreshSkin();
        refreshCape();
        refreshPremium();
    }

    // ── skin ──────────────────────────────────────────────────────────────

    private void refreshSkin() {
        SavedAccount a = mw.accounts.active();
        accountLabel.setText(a == null ? "No account" : a.username);
        pending = null;
        pendingFile = null;
        applyBtn.setDisable(true);
        skinStatus.setText("");
        resetBtn.setDisable(a == null || !SkinTools.hasSaved(mw, a));
        viewerHint.setVisible(false);
        // custom skin -> Microsoft account skin -> Steve (network work off the FX thread)
        Thread.ofVirtual().start(() -> {
            SkinTools.Skin skin = SkinTools.resolve(mw, a);
            javafx.application.Platform.runLater(() -> {
                if (pending != null) return;          // the user already picked a new file
                if (skin != null) viewer.setSkin(skin);
                else { viewer.clear(); viewerHint.setVisible(true); }
            });
        });
    }

    private void chooseSkin() {
        if (mw.accounts.active() == null) { mw.requestAddAccount(); return; }
        FileChooser fc = new FileChooser();
        fc.setTitle("Choose a Minecraft skin (PNG)");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG skin", "*.png"));
        File f = fc.showOpenDialog(mw.stage);
        if (f == null) return;
        try {
            SkinTools.Skin s = SkinTools.read(f);
            pending = s;
            pendingFile = f;
            viewer.setSkin(s);
            viewerHint.setVisible(false);
            applyBtn.setDisable(false);
            setSkinStatus("Valid skin ✓ (" + (s.slim ? "slim / Alex" : "classic / Steve") + " arms). Press Apply to keep it.", true);
        } catch (Exception ex) {
            pending = null;
            pendingFile = null;
            applyBtn.setDisable(true);
            setSkinStatus(ex.getMessage(), false);
        }
    }

    private void applySkin() {
        SavedAccount a = mw.accounts.active();
        if (a == null || pendingFile == null) return;
        if (!a.isMicrosoft()) {
            try {
                SkinTools.save(mw, a, pendingFile);
                mw.notifyAccountChanged();
                refreshSkin();
                setSkinStatus("Skin applied in ORPHIX.", true);
            } catch (Exception ex) {
                setSkinStatus("Could not apply: " + ex.getMessage(), false);
            }
            return;
        }
        // Microsoft account: upload to the account so it shows in game and to everyone
        File file = pendingFile;
        boolean slim = pending != null && pending.slim;
        applyBtn.setDisable(true);
        setSkinStatus("Uploading skin to your Microsoft account...", true);
        Thread.ofVirtual().start(() -> {
            try {
                SavedAccount fresh = mw.accounts.ensureFresh(a);
                com.papia.manager.OfficialAuth.uploadSkin(fresh.accessToken, file.toPath(), slim);
                SkinTools.reset(mw, a);   // the account skin is now the source of truth
                javafx.application.Platform.runLater(() -> {
                    mw.notifyAccountChanged();
                    pending = null;
                    pendingFile = null;
                    refreshSkin();
                    setSkinStatus("Skin uploaded ✓  It shows in game and to other players.", true);
                });
            } catch (Exception ex) {
                javafx.application.Platform.runLater(() -> {
                    applyBtn.setDisable(false);
                    setSkinStatus("Upload failed: " + ex.getMessage(), false);
                });
            }
        });
    }

    private void resetSkin() {
        SavedAccount a = mw.accounts.active();
        if (a == null) return;
        try {
            SkinTools.reset(mw, a);
            mw.notifyAccountChanged();
            viewer.resetView();
            refreshSkin();
            setSkinStatus("Skin reset.", true);
        } catch (Exception ex) {
            setSkinStatus("Could not reset: " + ex.getMessage(), false);
        }
    }

    private void setSkinStatus(String text, boolean ok) {
        skinStatus.setText(text);
        skinStatus.setStyle("-fx-font-size: 12px; -fx-text-fill: " + (ok ? "#4ade80" : "#ff6b6b") + ";");
    }

    // ── Ely.by skins ─────────────────────────────────────────

    private Button elySkinBtn, elyRefreshBtn;

    private SavedAccount elyAccount() {
        SavedAccount a = mw.accounts.active();
        return a != null && a.isElyBy() ? a : null;
    }

    /** Greys the Ely.by buttons out unless an Ely.by account is the active one. */
    private void updateElyButtons() {
        boolean on = elyAccount() != null;
        if (elySkinBtn != null) {
            elySkinBtn.setDisable(!on);
            elySkinBtn.setTooltip(on ? null
                : new Tooltip("Sign in with an Ely.by account to manage its skin."));
        }
        if (elyRefreshBtn != null) elyRefreshBtn.setDisable(!on);
    }

    /**
     * Opens the account's own Ely.by page, where skins are uploaded.
     *
     * <p>The launcher never asks for an Ely.by password and never uploads a skin itself: that
     * belongs on ely.by, and the launcher only reads the result back.
     */
    private void openElyProfile() {
        SavedAccount a = elyAccount();
        if (a == null) return;
        String link = a.profileLink != null && !a.profileLink.isBlank()
            ? a.profileLink : ElyBySkins.profileFallback(a.username);
        LauncherConfig.openUrl(link);
        mw.overlay.toast("Change your skin on ely.by, then press Refresh Ely.by Skin.", false);
    }

    /**
     * Reads the account's current skin from Ely.by and shows it on the model.
     *
     * @param announce true when the user asked, so the result is worth a message
     */
    private void refreshElySkin(boolean announce) {
        SavedAccount a = elyAccount();
        if (a == null) return;
        if (announce) mw.overlay.toast("Checking ely.by for your skin\u2026", false);

        Thread worker = new Thread(() -> {
            try {
                // Through SkinTools so a legacy 64x32 / HD Ely.by sheet is normalized
                // to the 64x64 layout the viewer samples, slim flag included.
                SkinTools.Skin skin = SkinTools.elyBy(a.username);
                if (skin == null) {
                    if (announce) Platform.runLater(() ->
                        mw.overlay.toast("That Ely.by account has no skin set yet.", false));
                    return;
                }

                Platform.runLater(() -> {
                    if (viewer == null) return;
                    viewer.setSkin(skin);
                    if (announce) mw.overlay.toast("Skin updated from ely.by.", false);
                });
            } catch (Exception ex) {
                if (!announce) return;
                String m = ex.getMessage() == null ? "Could not reach ely.by." : ex.getMessage();
                Platform.runLater(() -> mw.overlay.toast(m, true));
            }
        }, "orphix-ely-skin");
        worker.setDaemon(true);
        worker.start();
    }

    // ── cape ──────────────────────────────────────────────────────────────

    private void refreshCape() {
        capeCard.getChildren().setAll(cardTitle("ORPHIX Cape"),
            muted("A free, original ORPHIX cosmetic for members of the ORPHIX Discord. "
                + "It is shown in ORPHIX Client only — it is not a Mojang cape."));
        OrphixServices s = mw.services;
        if (!s.configured()) {
            capeCard.getChildren().add(notice("Online features are not set up in this launcher build. "
                + "Add the ORPHIX backend address in Settings → ORPHIX services."));
            Button join = primaryBtn("Join ORPHIX Discord");
            join.setOnAction(e -> LauncherConfig.openUrl(LauncherConfig.DISCORD_URL));
            capeCard.getChildren().add(join);
            return;
        }
        if (!s.linked()) {
            Button connect = primaryBtn("Connect Discord");
            connect.setOnAction(e -> DiscordConnect.start(mw, this::refreshCape));
            capeCard.getChildren().addAll(steps(false, false, false, false), connect);
            return;
        }
        Label loading = muted("Loading your ORPHIX account...");
        capeCard.getChildren().add(loading);
        int token = ++capeToken;
        Thread.ofVirtual().start(() -> {
            try {
                OrphixServices.Me me = s.me();
                // Re-check Discord membership live: joining the server unlocks and equips the cape
                if (!me.member()) {
                    try { if (s.refreshMembership()) me = s.me(); } catch (Exception ignored) { }
                }
                OrphixServices.Me shown = me;
                Platform.runLater(() -> { if (token == capeToken) renderLinked(shown); });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    if (token != capeToken) return;
                    capeCard.getChildren().remove(loading);
                    capeCard.getChildren().add(notice(ex.getMessage()));
                    if (!s.linked()) {
                        Button connect = primaryBtn("Connect Discord");
                        connect.setOnAction(e -> DiscordConnect.start(mw, this::refreshCape));
                        capeCard.getChildren().add(connect);
                    }
                });
            }
        });
    }

    private volatile boolean watching;

    /** After "Join" is clicked: checks membership every 10 s for 5 minutes, then shows the cape. */
    private void watchForMembership() {
        if (watching) return;
        watching = true;
        Thread.ofVirtual().start(() -> {
            try {
                for (int i = 0; i < 30; i++) {
                    Thread.sleep(10_000);
                    boolean member;
                    try { member = mw.services.refreshMembership(); } catch (Exception e) { continue; }
                    if (member) {
                        Platform.runLater(() -> {
                            mw.overlay.toast("You have claimed a cape! The ORPHIX Cape is unlocked and equipped.", false);
                            refreshCape();
                        });
                        return;
                    }
                }
            } catch (InterruptedException ignored) {
            } finally {
                watching = false;
            }
        });
    }

    /**
     * Loads the cape texture off the UI thread and hands it to the 3D viewer.
     *
     * <p>A failure here is silent on purpose: the cape is decoration on a page that works
     * without it, and the card beside the model already reports anything that matters about
     * the account.
     */
    private void showCapeOnModel(OrphixServices.Cape cape) {
        if (viewer == null) return;
        if (cape == null || cape.textureUrl() == null || cape.textureUrl().isBlank()) {
            viewer.setCape(null);
            return;
        }
        String url = cape.textureUrl();
        int token = capeToken;
        Thread.ofVirtual().start(() -> {
            try {
                javafx.scene.image.Image img = new javafx.scene.image.Image(url, false);
                if (img.isError()) return;
                // Same saved placement the wardrobe editor writes, per cape id.
                SkinViewer.CosmeticTransform t = SkinTools.loadCosmeticTransform(mw, cape.id());
                Platform.runLater(() -> { if (token == capeToken && viewer != null) viewer.setCape(img, t); });
            } catch (Exception ignored) { }
        });
    }

    private void renderLinked(OrphixServices.Me me) {
        OrphixServices.Cape cape = me.capes().stream()
            .filter(c -> "orphix_founder".equals(c.id())).findFirst()
            .orElse(me.capes().isEmpty() ? null : me.capes().get(0));
        boolean owned = cape != null && cape.owned();
        boolean equipped = cape != null && cape.id().equals(me.equipped());

        Label who = new Label("Discord: " + me.discordName());
        who.setStyle("-fx-text-fill: #c8c8d0; -fx-font-size: 12px;");
        Button disconnect = ghostBtn("Disconnect");
        disconnect.setOnAction(e -> mw.overlay.confirm("Disconnect Discord",
            "Sign out of ORPHIX services on this PC? Your cape stays in your account.", "Disconnect", false,
            () -> Thread.ofVirtual().start(() -> { mw.services.logout(); Platform.runLater(this::refreshCape); })));
        HBox account = new HBox(10, who, hSpacer(), disconnect);
        account.setAlignment(Pos.CENTER_LEFT);

        HBox preview = new HBox(18, capePreview(cape), steps(true, me.member(), owned, equipped));
        preview.setAlignment(Pos.CENTER_LEFT);

        // Put the cape on the character the page is already showing. Only when it is actually
        // equipped: owning one and wearing it are different things, and the model should match
        // what the player would look like in game.
        showCapeOnModel(equipped ? cape : null);

        FlowPane actions = new FlowPane(8, 8);
        if (!me.member()) {
            Button join = primaryBtn("Join ORPHIX Discord");
            String invite = me.inviteUrl() == null || me.inviteUrl().isBlank() ? LauncherConfig.DISCORD_URL : me.inviteUrl();
            join.setOnAction(e -> { LauncherConfig.openUrl(invite); watchForMembership(); });
            Button check = ghostBtn("I've joined — check again");
            check.setOnAction(e -> run(check, () -> {
                boolean member = mw.services.refreshMembership();
                Platform.runLater(() -> {
                    if (!member) mw.overlay.toast("Not a member of the ORPHIX Discord yet.", true);
                    else mw.overlay.toast("You have claimed a cape! The ORPHIX Cape is unlocked and equipped.", false);
                    refreshCape();
                });
            }));
            actions.getChildren().addAll(join, check);
        } else if (!owned && cape != null) {
            Button claim = primaryBtn("Claim free cape");
            claim.setOnAction(e -> run(claim, () -> {
                mw.services.claimCape(cape.id());
                mw.services.equipCape(cape.id());
                Platform.runLater(() -> {
                    mw.overlay.toast("You have claimed a cape! The ORPHIX Cape is unlocked and equipped.", false);
                    refreshCape();
                    // The home preview reads the same entitlement, so tell it to look again;
                    // otherwise a cape claimed here stayed invisible on the home screen until
                    // the launcher was restarted.
                    mw.notifyAccountChanged();
                });
            }));
            actions.getChildren().add(claim);
        } else if (owned) {
            Button equip = equipped ? ghostBtn("Unequip") : primaryBtn("Equip");
            equip.setOnAction(e -> run(equip, () -> {
                mw.services.equipCape(equipped ? null : cape.id());
                Platform.runLater(() -> { refreshCape(); mw.notifyAccountChanged(); });
            }));
            actions.getChildren().add(equip);
        }

        Label mc = muted(me.minecraftVerified()
            ? "Visible to other ORPHIX players as " + me.minecraftName() + "."
            : "Only you will see it until you link your Microsoft Minecraft account.");
        Button verify = ghostBtn(me.minecraftVerified() ? "Re-link Minecraft account" : "Show cape to other players");
        verify.setOnAction(e -> run(verify, () -> {
            mw.services.verifyMinecraft(mw.accounts.active());
            Platform.runLater(() -> { mw.overlay.toast("Minecraft account linked", false); refreshCape(); });
        }));
        if (owned) actions.getChildren().add(verify);

        capeCard.getChildren().setAll(cardTitle("ORPHIX Cape"), account, preview, actions);
        if (cape != null && !"orphix_founder".equals(cape.id()))
            capeCard.getChildren().add(notice(
                "This cape is on your account, but the current ORPHIX Client mod build "
                + "only renders the ORPHIX Founder cape in game."));
        if (owned) capeCard.getChildren().add(mc);
    }

    /** Runs a network action off the FX thread with the button disabled; errors become toasts. */
    private void run(Button b, ThrowingRunnable r) {
        b.setDisable(true);
        Thread.ofVirtual().start(() -> {
            try { r.run(); }
            catch (Exception ex) { Platform.runLater(() -> mw.overlay.toast(ex.getMessage(), true)); }
            finally { Platform.runLater(() -> b.setDisable(false)); }
        });
    }

    private interface ThrowingRunnable { void run() throws Exception; }

    // ── premium / redeem ───────────────────────────────────────────────

    private void refreshPremium() {
        OrphixServices s = mw.services;
        if (!s.configured() || !s.linked()) {
            premiumBadge.setText("");
            novaStatus.setText("");
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                boolean premium = s.isPremium();
                Platform.runLater(() -> premiumBadge.setText(premium ? "★ Premium Active" : ""));
            } catch (Exception ignored) {
                Platform.runLater(() -> premiumBadge.setText(""));
            }
        });
    }

    private void redeemCode(TextField field, Button btn) {
        String code = field.getText().trim();
        if (code.isEmpty()) { setRedeemStatus("Enter a code first.", false); return; }
        OrphixServices s = mw.services;
        if (!s.configured() || !s.linked()) { setRedeemStatus("Connect your Discord account first.", false); return; }
        btn.setDisable(true);
        setRedeemStatus("Redeeming…", true);
        Thread.ofVirtual().start(() -> {
            try {
                OrphixServices.RedeemResult r = s.redeemCode(code);
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    field.clear();
                    setRedeemStatus(r.message(), true);
                    refreshPremium();
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    setRedeemStatus(ex.getMessage(), false);
                });
            }
        });
    }

    private void setRedeemStatus(String text, boolean ok) {
        redeemStatus.setText(text);
        redeemStatus.setStyle("-fx-font-size: 12px; -fx-text-fill: " + (ok ? "#4ade80" : "#ff6b6b") + ";");
    }

    // ── nova skin ─────────────────────────────────────────────────────────

    private void chooseNovaSkin() {
        OrphixServices s = mw.services;
        if (!s.configured() || !s.linked()) {
            setNovaStatus("Connect your Discord account first.", false);
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("Choose a Nova Skin (128×128 PNG)");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG image", "*.png"));
        File f = fc.showOpenDialog(mw.stage);
        if (f == null) return;
        try {
            BufferedImage img = ImageIO.read(f);
            if (img == null) throw new IOException("Not a valid image file.");
            if (img.getWidth() != 128 || img.getHeight() != 128)
                throw new IOException("Nova Skin must be exactly 128×128 pixels (got "
                    + img.getWidth() + "×" + img.getHeight() + ").");
            byte[] data = Files.readAllBytes(f.toPath());
            setNovaStatus("Uploading…", true);
            Thread.ofVirtual().start(() -> {
                try {
                    s.uploadNovaSkin(data, 0);
                    Platform.runLater(() -> setNovaStatus("Nova Skin uploaded ✓  Visible to all ORPHIX players.", true));
                } catch (Exception ex) {
                    Platform.runLater(() -> setNovaStatus("Upload failed: " + ex.getMessage(), false));
                }
            });
        } catch (Exception ex) {
            setNovaStatus(ex.getMessage(), false);
        }
    }

    private void setNovaStatus(String text, boolean ok) {
        novaStatus.setText(text);
        novaStatus.setStyle("-fx-font-size: 12px; -fx-text-fill: " + (ok ? "#4ade80" : "#ff6b6b") + ";");
    }

    private Node capePreview(OrphixServices.Cape cape) {
        StackPane box = new StackPane();
        box.setMinSize(110, 150);
        box.setMaxSize(110, 150);
        box.setStyle("-fx-background-color: #0a0a1a; -fx-background-radius: 12; -fx-border-color: rgba(139,92,246,0.08); -fx-border-radius: 12;");
        if (cape != null && cape.textureUrl() != null) {
            // Printed outer face of the cape texture: x 1..11, y 1..17 on a 64x32
            // sheet. (x 12..22 is the inner face against the player's back; showing
            // it here previewed the wrong side of the cape.)
            Image tex = new Image(cape.textureUrl(), true);
            ImageView iv = new ImageView(tex);
            iv.setSmooth(false);
            iv.setFitWidth(70);
            iv.setFitHeight(112);
            tex.progressProperty().addListener((o, a, b) -> {
                if (b.doubleValue() >= 1 && tex.getWidth() > 0) {
                    double k = tex.getWidth() / 64.0;
                    iv.setViewport(new Rectangle2D(1 * k, 1 * k, 10 * k, 16 * k));
                }
            });
            box.getChildren().add(iv);
        }
        return box;
    }

    private VBox steps(boolean linked, boolean member, boolean owned, boolean equipped) {
        return new VBox(8,
            step("1", "Connect Discord", linked),
            step("2", "Join the ORPHIX Discord server", member),
            step("3", "Claim your free ORPHIX Cape", owned),
            step("4", "Equipped in ORPHIX Client", equipped));
    }

    private HBox step(String n, String text, boolean done) {
        Label dot = new Label(done ? "✓" : n);
        dot.setMinSize(22, 22);
        dot.setAlignment(Pos.CENTER);
        dot.setStyle(done
            ? "-fx-background-color: #7c3aed; -fx-text-fill: white; -fx-background-radius: 11; -fx-font-weight: bold; -fx-font-size: 11px;"
            : "-fx-border-color: #3a3a44; -fx-border-radius: 11; -fx-text-fill: #8b8b9a; -fx-font-size: 11px;");
        Label l = new Label(text);
        l.setStyle("-fx-text-fill: " + (done ? "#e8e8ec" : "#8b8b9a") + "; -fx-font-size: 12px;");
        HBox row = new HBox(10, dot, l);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private Label cardTitle(String t) {
        Label l = new Label(t);
        l.setStyle("-fx-text-fill: white; -fx-font-size: 16px; -fx-font-weight: bold;");
        return l;
    }

    private Label muted(String t) {
        Label l = new Label(t);
        l.setWrapText(true);
        l.setStyle("-fx-text-fill: #8b8b9a; -fx-font-size: 12px;");
        return l;
    }

    private Label notice(String t) {
        Label l = muted(t);
        l.setStyle("-fx-text-fill: #fbbf24; -fx-font-size: 12px; -fx-background-color: rgba(251,191,36,.07);" +
                   "-fx-background-radius: 8; -fx-padding: 10 12;");
        return l;
    }
}
