package com.papia.model;

public class SavedAccount {
    public String id = "";
    public String username = "";
    public String uuid = "";
    public String authType = "offline";   // "microsoft" | "offline"
    public String accessToken = "";
    public String refreshToken = "";
    public long tokenExpiry = 0;
    public long addedAt = System.currentTimeMillis();

    public boolean isMicrosoft() { return "microsoft".equals(authType); }

    public boolean isSessionValid() {
        return isMicrosoft() && accessToken != null && !accessToken.isBlank()
            && System.currentTimeMillis() < tokenExpiry;
    }

    public static SavedAccount offline(String name) {
        SavedAccount a = new SavedAccount();
        a.username = name;
        a.authType = "offline";
        a.id = "offline:" + name.toLowerCase();
        return a;
    }
}