package com.papia.manager;

import com.papia.model.SavedAccount;
import com.papia.model.Settings;

import java.io.IOException;
import java.util.List;

/** Multi-account layer on top of Settings. The active account is mirrored into the flat Settings fields,
 *  so LaunchManager keeps working unchanged. */
public class AccountManager {

    private final Settings s;
    private final ProfileManager pm;

    public AccountManager(Settings s, ProfileManager pm) {
        this.s = s;
        this.pm = pm;
        migrate();
    }

    public List<SavedAccount> all() { return List.copyOf(s.getAccounts()); }

    public SavedAccount active() {
        String id = s.getActiveAccountId();
        for (SavedAccount a : s.getAccounts()) if (a.id.equals(id)) return a;
        return null;
    }

    /**
     * Makes sure a Microsoft account has a Minecraft token that is valid for at least 10 more
     * minutes, refreshing it silently with the saved refresh token. Call off the FX thread.
     * Returns the (possibly updated) account; offline accounts are returned unchanged.
     */
    public synchronized SavedAccount ensureFresh(SavedAccount a) throws Exception {
        if (a == null || !a.isMicrosoft()) return a;
        if (a.accessToken != null && !a.accessToken.isBlank()
                && a.tokenExpiry > System.currentTimeMillis() + 10 * 60_000L) return a;
        OfficialAuth.Result r = OfficialAuth.refresh(a.refreshToken);
        a.username = r.username();
        a.uuid = r.uuid();
        a.accessToken = r.accessToken();
        if (r.refreshToken() != null && !r.refreshToken().isBlank()) a.refreshToken = r.refreshToken();
        a.tokenExpiry = r.expiresAt();
        upsert(a, false);
        return a;
    }

    public void select(String id) {
        for (SavedAccount a : s.getAccounts()) {
            if (a.id.equals(id)) {
                apply(a);
                save();
                return;
            }
        }
    }

    public void upsert(SavedAccount acc, boolean makeActive) {
        List<SavedAccount> list = s.getAccounts();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(acc.id)) {
                acc.addedAt = list.get(i).addedAt;   // keep original "date added"
                list.set(i, acc);
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(acc);
        if (makeActive || acc.id.equals(s.getActiveAccountId())) apply(acc);
        save();
    }

    public void remove(String id) {
        boolean wasActive = id.equals(s.getActiveAccountId());
        s.getAccounts().removeIf(a -> a.id.equals(id));
        if (wasActive) {
            if (!s.getAccounts().isEmpty()) {
                apply(s.getAccounts().get(0));
            } else {
                s.setActiveAccountId("");
                s.setUsername("");
                s.setAuthType("offline");
                s.setAccessToken("");
                s.setRefreshToken("");
                s.setUuid("");
                s.setTokenExpiry(0);
            }
        }
        save();
    }

    // ── internals ─────────────────────────────────────────────────────────────

    private void migrate() {
        boolean changed = false;
        if (s.getAccounts().isEmpty() && s.getUsername() != null && !s.getUsername().isBlank()) {
            SavedAccount a = new SavedAccount();
            a.authType = "microsoft".equals(s.getAuthType()) ? "microsoft" : "offline";
            a.username = s.getUsername();
            a.uuid = nz(s.getUuid());
            a.accessToken = nz(s.getAccessToken());
            a.refreshToken = "";
            a.tokenExpiry = s.getTokenExpiry();
            a.id = a.isMicrosoft()
                ? "ms:" + (a.uuid.isBlank() ? a.username.toLowerCase() : a.uuid)
                : "offline:" + a.username.toLowerCase();
            s.getAccounts().add(a);
            s.setActiveAccountId(a.id);
            changed = true;
        }
        if (active() == null && !s.getAccounts().isEmpty()) {
            apply(s.getAccounts().get(0));
            changed = true;
        }
        if (changed) save();
    }

    private void apply(SavedAccount a) {
        s.setActiveAccountId(a.id);
        s.setAuthType(a.authType);
        s.setUsername(a.username);
        s.setUuid(nz(a.uuid));
        s.setAccessToken(nz(a.accessToken));
        s.setRefreshToken(nz(a.refreshToken));
        s.setTokenExpiry(a.tokenExpiry);
    }

    private void save() {
        try { pm.saveSettings(s); } catch (IOException e) { e.printStackTrace(); }
    }

    private static String nz(String v) { return v == null ? "" : v; }
}