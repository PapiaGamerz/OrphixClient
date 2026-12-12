package com.papia.manager;

import com.google.gson.JsonObject;
import com.papia.util.HttpUtil;

import java.util.List;

public final class PartnerRegistry {
    private PartnerRegistry() {}

    public record PartnerServer(String name, String address, String description) {}
    public record Status(boolean online, int players, int maxPlayers) {}

    /** TODO: add your real partner servers, e.g. new PartnerServer("Hypixel", "mc.hypixel.net", "Minigames") */
    private static final List<PartnerServer> SERVERS = List.of();

    public static List<PartnerServer> list() { return SERVERS; }

    /** Real status from api.mcsrvstat.us. Returns null when unknown (UI then shows nothing). */
    public static Status ping(String address) {
        try {
            JsonObject o = HttpUtil.fetchJson("https://api.mcsrvstat.us/3/" + address).getAsJsonObject();
            boolean on = o.has("online") && o.get("online").getAsBoolean();
            int p = 0, m = 0;
            if (o.has("players") && o.get("players").isJsonObject()) {
                JsonObject pl = o.getAsJsonObject("players");
                if (pl.has("online")) p = pl.get("online").getAsInt();
                if (pl.has("max")) m = pl.get("max").getAsInt();
            }
            return new Status(on, p, m);
        } catch (Exception e) {
            return null;
        }
    }
}