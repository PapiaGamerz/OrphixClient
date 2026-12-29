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
    // ORPHIX session for the Ely.by friends identity (separate from the Discord
    // link above, so using Ely.by friends never unlinks Discord capes). Bound
    // to the account it was issued for; switching Ely.by accounts re-exchanges.
    private String elyOrphixSession = "";
    private String elyOrphixAccountId = "";
    private boolean showOnlineStatus = true;
    private String performanceProfile = "balanced";
    private boolean lightweight = false;
    private boolean voiceEnabled = true;
    private boolean pushToTalk = false;
    private int voiceInputVolume = 100;
    private int voiceOutputVolume = 100;
    // Cloudflare TURN worker (cloudflare-turn-worker): mints short-lived TURN
    // credentials and does voice-room signaling. Empty = voice has no TURN
    // path and only works against a backend running the legacy UDP relay.
    private String voiceWorkerUrl = "";
    private String voiceWorkerKey = "";

    public String getServicesUrl() { return servicesUrl == null ? "" : servicesUrl; }
    public void setServicesUrl(String v) { this.servicesUrl = v; }
    public String getOrphixSession() { return orphixSession == null ? "" : orphixSession; }
    public void setOrphixSession(String v) { this.orphixSession = v; }
    public String getElyOrphixSession() { return elyOrphixSession == null ? "" : elyOrphixSession; }
    public void setElyOrphixSession(String v) { this.elyOrphixSession = v; }
    public String getElyOrphixAccountId() { return elyOrphixAccountId == null ? "" : elyOrphixAccountId; }
    public void setElyOrphixAccountId(String v) { this.elyOrphixAccountId = v; }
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
    public String getVoiceWorkerUrl() { return voiceWorkerUrl == null ? "" : voiceWorkerUrl; }
    public void setVoiceWorkerUrl(String v) { this.voiceWorkerUrl = v; }
    public String getVoiceWorkerKey() { return voiceWorkerKey == null ? "" : voiceWorkerKey; }
    public void setVoiceWorkerKey(String v) { this.voiceWorkerKey = v; }

    public Settings() {}

    /** Smallest maximum heap Minecraft can realistically start with. */
    public static final long MIN_RAM_MAX_MB = 1024;
    /** Physical memory left for the OS and everything else while the game runs. */
    public static final long OS_RESERVE_MB = 1536;

    private static final java.util.regex.Pattern RAM_PATTERN =
        java.util.regex.Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*(G|GB|M|MB)?$");

    /**
     * Parses a RAM setting to megabytes: "4G", "1.5G", "1536M", "512.5M" and a
     * plain number (megabytes) are all accepted. Returns -1 when the value is
     * blank, unparsable or not positive - callers must report that instead of
     * silently substituting a default the user never chose.
     */
    public static long parseRamMb(String size) {
        if (size == null || size.isBlank()) return -1;
        var m = RAM_PATTERN.matcher(size.trim().toUpperCase());
        if (!m.matches()) return -1;
        double value;
        try {
            value = Double.parseDouble(m.group(1));
        } catch (NumberFormatException e) {
            return -1;
        }
        String unit = m.group(2);
        double mb = (unit != null && unit.startsWith("G")) ? value * 1024 : value;
        long rounded = Math.round(mb);
        return rounded > 0 ? rounded : -1;
    }

    /**
     * Validates a min/max RAM pair against this PC. Returns a clear,
     * user-facing error, or null when the pair is usable. Nothing is changed
     * here: an invalid saved value stays saved until the user fixes it, and
     * the launch refuses with this message rather than quietly clamping it.
     */
    public static String validateRam(String ramMax, String ramMin) {
        return validateRam(ramMax, ramMin, totalMemoryMb());
    }

    /** Same, with the physical total supplied (0 = unknown, ceiling skipped). */
    public static String validateRam(String ramMax, String ramMin, long totalMb) {
        long maxMb = parseRamMb(ramMax);
        if (maxMb < 0)
            return "Maximum RAM \"" + ramMax + "\" is not a valid size. "
                + "Use a value like 2G, 1.5G or 1536M (at least 1G).";
        if (maxMb < MIN_RAM_MAX_MB)
            return "Maximum RAM is " + maxMb + " MB, which is too little for Minecraft. "
                + "Set maximum RAM to at least 1024 MB (1G) in Settings or the profile.";
        long minMb = parseRamMb(ramMin);
        if (minMb < 0)
            return "Minimum RAM \"" + ramMin + "\" is not a valid size. "
                + "Use a value like 512M or 1G.";
        if (minMb > maxMb)
            return "Minimum RAM (" + minMb + " MB) is larger than maximum RAM ("
                + maxMb + " MB). Lower the minimum or raise the maximum.";
        if (totalMb > 0) {
            long ceilingMb = totalMb - OS_RESERVE_MB;
            if (maxMb > ceilingMb)
                return "Maximum RAM is " + maxMb + " MB, but this PC has " + totalMb
                    + " MB in total and at least " + OS_RESERVE_MB
                    + " MB must stay free for the operating system, so Minecraft can use at most "
                    + Math.max(ceilingMb, 0) + " MB. Lower maximum RAM in Settings or the profile.";
        }
        return null;
    }

    /** Fresh settings with memory sized to this PC (used on first run only). */
    public static Settings withHardwareDefaults() {
        Settings s = new Settings();
        long totalMb = totalMemoryMb();
        if (totalMb <= 0) return s;
        if (totalMb <= 4608)       { s.ramMax = "2G"; s.ramMin = "512M"; }
        else if (totalMb <= 8704)  { s.ramMax = "3G"; s.ramMin = "1G"; }
        else if (totalMb <= 16896) { s.ramMax = "4G"; s.ramMin = "1G"; }
        else                       { s.ramMax = "6G"; s.ramMin = "2G"; }
        // The tier must still pass validateRam() on a small PC: 2G on a 3 GB
        // machine leaves under the OS reserve, so cap the fresh default at
        // what the machine can actually give (rounded down to 256 MB steps).
        // This only sizes a brand-new config; a saved value is never rewritten.
        long ceilingMb = totalMb - OS_RESERVE_MB;
        if (ceilingMb >= MIN_RAM_MAX_MB && parseRamMb(s.ramMax) > ceilingMb) {
            long capped = (ceilingMb / 256) * 256;
            s.ramMax = capped + "M";
            if (parseRamMb(s.ramMin) > capped) s.ramMin = "512M";
        }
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