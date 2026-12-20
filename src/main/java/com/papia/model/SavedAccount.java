package com.papia.model;

public class SavedAccount {
    public String id = "";
    public String username = "";
    public String uuid = "";
    public String authType = "offline";   // "microsoft" | "elyby" | "offline"
    public String accessToken = "";
    public String refreshToken = "";
    /** Ely.by pairs every access token with a client token; refreshing needs both. */
    public String clientToken = "";
    /** The account's own page on the provider, used by the skin buttons. */
    public String profileLink = "";
    public long tokenExpiry = 0;
    public long addedAt = System.currentTimeMillis();

    public boolean isMicrosoft() { return "microsoft".equals(authType); }

    public boolean isElyBy() { return "elyby".equals(authType); }

    /** True for any account whose session a server can actually verify. */
    public boolean isAuthenticated() { return isMicrosoft() || isElyBy(); }

    public boolean isSessionValid() {
        return isAuthenticated() && accessToken != null && !accessToken.isBlank()
            && System.currentTimeMillis() < tokenExpiry;
    }

    /**
     * An Ely.by account. The password is deliberately not a parameter: it is used once by
     * {@link com.papia.manager.ElyByAuth} and never reaches this model or the settings file.
     */
    public static SavedAccount elyBy(String username, String uuid, String accessToken,
                                     String clientToken, long expiry) {
        SavedAccount a = new SavedAccount();
        a.username = username;
        a.uuid = uuid;
        a.authType = "elyby";
        a.accessToken = accessToken;
        a.clientToken = clientToken;
        a.tokenExpiry = expiry;
        a.id = "elyby:" + uuid;
        return a;
    }

    public static SavedAccount offline(String name) {
        SavedAccount a = new SavedAccount();
        a.username = name;
        a.authType = "offline";
        a.id = "offline:" + name.toLowerCase();
        return a;
    }
}