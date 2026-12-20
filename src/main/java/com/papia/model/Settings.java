package com.papia.model;

import java.util.ArrayList;
import java.util.List;

public class Settings {
    private String ramMax = "4G";
    private String ramMin = "1G";
    private String jvmArgs = "";
    private String resolution = "";
    private boolean keepOpen = true;
    private String javaPath = "";
    private String authType = "offline";
    private String username = "";
    private String accessToken = "";
    private String refreshToken = "";
    private String uuid = "";
    private long tokenExpiry = 0;

    // new
    private String activeAccountId = "";
    private String lastProfile = "";
    private List<SavedAccount> accounts = new ArrayList<>();
    private boolean animations = true;
    private boolean heroArt = true;
    private boolean showNews = true;
    private boolean showPartners = true;
    private boolean showFriends = true;
    // ORPHIX online services (Discord link, capes, friends)
    private String servicesUrl = "";
    private String orphixSession = "";
    private boolean showOnlineStatus = true;
    private String performanceProfile = "balanced";
    private boolean lightweight = false;
    private boolean voiceEnabled = true;
    private boolean pushToTalk = false;
    private int voiceInputVolume = 100;
    private int voiceOutputVolume = 100;

    public String getServicesUrl() { return servicesUrl == null ? "" : servicesUrl; }
    public void setServicesUrl(String v) { this.servicesUrl = v; }
    public String getOrphixSession() { return orphixSession == null ? "" : orphixSession; }
    public void setOrphixSession(String v) { this.orphixSession = v; }
    public boolean isShowOnlineStatus() { return showOnlineStatus; }
    public void setShowOnlineStatus(boolean v) { this.showOnlineStatus = v; }
    public String getPerformanceProfile() { return performanceProfile == null ? "balanced" : performanceProfile; }
    public void setPerformanceProfile(String v) { this.performanceProfile = v; }
    public boolean isLightweight() { return lightweight; }
    public void setLightweight(boolean v) { this.lightweight = v; }
    public boolean isVoiceEnabled() { return voiceEnabled; }
    public void setVoiceEnabled(boolean v) { this.voiceEnabled = v; }
    public boolean isPushToTalk() { return pushToTalk; }
    public void setPushToTalk(boolean v) { this.pushToTalk = v; }
    public int getVoiceInputVolume() { return voiceInputVolume; }
    public void setVoiceInputVolume(int v) { this.voiceInputVolume = v; }
    public int getVoiceOutputVolume() { return voiceOutputVolume; }
    public void setVoiceOutputVolume(int v) { this.voiceOutputVolume = v; }

    public Settings() {}

    /** Fresh settings with memory sized to this PC (used on first run only). */
    public static Settings withHardwareDefaults() {
        Settings s = new Settings();
        long totalMb = totalMemoryMb();
        if (totalMb <= 0) return s;
        if (totalMb <= 4608)       { s.ramMax = "2G"; s.ramMin = "512M"; }
        else if (totalMb <= 8704)  { s.ramMax = "3G"; s.ramMin = "1G"; }
        else if (totalMb <= 16896) { s.ramMax = "4G"; s.ramMin = "1G"; }
        else                       { s.ramMax = "6G"; s.ramMin = "2G"; }
        return s;
    }

    /** Physical memory of this PC in MB, or 0 when it cannot be read. */
    public static long totalMemoryMb() {
        try {
            var os = (com.sun.management.OperatingSystemMXBean)
                java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            return os.getTotalMemorySize() / (1024 * 1024);
        } catch (Throwable t) {
            return 0;
        }
    }

    public String getRamMax() { return ramMax; }
    public String getRamMin() { return ramMin; }
    public String getJvmArgs() { return jvmArgs; }
    public String getResolution() { return resolution; }
    public boolean isKeepOpen() { return keepOpen; }
    public String getJavaPath() { return javaPath; }
    public String getAuthType() { return authType; }
    public String getUsername() { return username; }
    public String getAccessToken() { return accessToken; }
    public String getRefreshToken() { return refreshToken; }
    public String getUuid() { return uuid; }
    public long getTokenExpiry() { return tokenExpiry; }
    public String getActiveAccountId() { return activeAccountId == null ? "" : activeAccountId; }
    public String getLastProfile() { return lastProfile == null ? "" : lastProfile; }
    public List<SavedAccount> getAccounts() {
        if (accounts == null) accounts = new ArrayList<>();
        return accounts;
    }
    // এই দুইটা field যোগ করো:
private boolean discordRpc   = true;   // default on
private String  gameDataDir  = "";     // "" = default path

// Getters:
public boolean isDiscordRpc()       { return discordRpc; }
public String  getGameDataDir()     { return gameDataDir; }

// Setters:
public void setDiscordRpc(boolean v)    { this.discordRpc = v; }
public void setGameDataDir(String v)    { this.gameDataDir = v; }
    public boolean isAnimations() { return animations; }
    public boolean isHeroArt() { return heroArt; }
    public boolean isShowNews() { return showNews; }
    public boolean isShowPartners() { return showPartners; }
    public boolean isShowFriends() { return showFriends; }

    public void setRamMax(String v) { this.ramMax = v; }
    public void setRamMin(String v) { this.ramMin = v; }
    public void setJvmArgs(String v) { this.jvmArgs = v; }
    public void setResolution(String v) { this.resolution = v; }
    public void setKeepOpen(boolean v) { this.keepOpen = v; }
    public void setJavaPath(String v) { this.javaPath = v; }
    public void setAuthType(String v) { this.authType = v; }
    public void setUsername(String v) { this.username = v; }
    public void setAccessToken(String v) { this.accessToken = v; }
    public void setRefreshToken(String v) { this.refreshToken = v; }
    public void setUuid(String v) { this.uuid = v; }
    public void setTokenExpiry(long v) { this.tokenExpiry = v; }
    public void setActiveAccountId(String v) { this.activeAccountId = v; }
    public void setLastProfile(String v) { this.lastProfile = v; }
    public void setAnimations(boolean v) { this.animations = v; }
    public void setHeroArt(boolean v) { this.heroArt = v; }
    public void setShowNews(boolean v) { this.showNews = v; }
    public void setShowPartners(boolean v) { this.showPartners = v; }
    public void setShowFriends(boolean v) { this.showFriends = v; }

    public boolean isMicrosoftLoggedIn() {
        return "microsoft".equals(authType)
            && accessToken != null && !accessToken.isBlank()
            && System.currentTimeMillis() < tokenExpiry;
    }

    public boolean isElyByLoggedIn() {
        return "elyby".equals(authType)
            && accessToken != null && !accessToken.isBlank()
            && System.currentTimeMillis() < tokenExpiry;
    }

    /**
     * True when the active account carries a session a server can verify, whichever provider
     * issued it. Offline accounts are never authenticated, however the name is spelled.
     */
    public boolean isAuthenticated() { return isMicrosoftLoggedIn() || isElyByLoggedIn(); }
}