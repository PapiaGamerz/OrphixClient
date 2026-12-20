package com.orphix.client.cosmetic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.orphix.client.OrphixClient;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ORPHIX capes. The launcher writes config/orphix/cosmetics.json (backend URL, your UUID and
 * your equipped cape). Other players' capes are looked up on the ORPHIX backend and cached.
 * Only capes shipped with ORPHIX Client are rendered; nothing is downloaded and executed.
 */
public final class Cosmetics {

    private static final Map<String, ClientAsset.Texture> CAPES = Map.of(
        "orphix_founder", new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("orphix", "entity/orphix_founder_cape")));

    private static final Map<UUID, Optional<String>> cache = new ConcurrentHashMap<>();
    private static final Map<UUID, Optional<ClientAsset.Texture>> novaSkinCache = new ConcurrentHashMap<>();
    private static final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> novaPending = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> orphixUsers = ConcurrentHashMap.newKeySet();
    private static final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static String api = "";
    private static UUID localUuid;
    private static String localCape;

    private Cosmetics() {}

    public static void init() {
        Path f = FabricLoader.getInstance().getConfigDir().resolve("orphix").resolve("cosmetics.json");
        try {
            if (!Files.exists(f)) return;
            JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            api = o.has("api") && !o.get("api").isJsonNull() ? o.get("api").getAsString().replaceAll("/+$", "") : "";
            if (o.has("uuid") && !o.get("uuid").isJsonNull()) localUuid = parse(o.get("uuid").getAsString());
            localCape = o.has("cape") && !o.get("cape").isJsonNull() ? o.get("cape").getAsString() : null;
        } catch (Exception e) {
            OrphixClient.LOG.warn("Could not read cosmetics.json", e);
        }
    }

    /** The ORPHIX cape texture for this player, or null for none / unknown yet. */
    public static ClientAsset.Texture capeFor(UUID uuid) {
        if (uuid == null) return null;
        if (!com.orphix.client.OrphixConfig.get().showCape) return null;
        if (uuid.equals(localUuid)) return localCape == null ? null : animated(localCape);
        Optional<String> known = cache.get(uuid);
        if (known != null) return known.map(Cosmetics::animated).orElse(null);
        if (!api.isEmpty() && uuid.version() == 4 && pending.add(uuid)) lookup(uuid);   // offline UUIDs (v3) are never public
        return null;
    }

    /**
     * The cape texture for an id, showing its current animation frame.
     *
     * <p>Called once per rendered frame per player. A cape with no animation description comes
     * straight back as its single static texture, so nothing changes for one that has none.
     */
    private static ClientAsset.Texture animated(String capeId) {
        ClientAsset.Texture still = CAPES.get(capeId);
        if (still == null) return null;
        return CapeAnimation.current(capeId, still);
    }

    /** The ORPHIX badge: you (this client), and players the ORPHIX backend confirms use ORPHIX. */
    public static boolean isOrphixUser(UUID uuid) {
        if (uuid == null) return false;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player != null && uuid.equals(mc.player.getUUID())) return true;
        if (uuid.equals(localUuid)) return true;
        if (orphixUsers.contains(uuid)) return true;
        capeFor(uuid);   // starts the backend lookup once (the result fills orphixUsers)
        return false;
    }

    /** The ORPHIX Nova Skin texture for this player, or null for none / unknown yet. */
    public static ClientAsset.Texture novaSkinFor(UUID uuid) {
        if (uuid == null || api.isEmpty()) return null;
        Optional<ClientAsset.Texture> known = novaSkinCache.get(uuid);
        if (known != null) return known.orElse(null);
        if (uuid.version() == 4 && novaPending.add(uuid)) lookupNovaSkin(uuid);
        return null;
    }

    private static void lookupNovaSkin(UUID uuid) {
        String hex = uuid.toString().replace("-", "");
        HttpRequest r = HttpRequest.newBuilder(URI.create(api + "/v1/nova/" + hex))
            .timeout(Duration.ofSeconds(8)).header("User-Agent", "ORPHIX-Client").GET().build();
        http.sendAsync(r, HttpResponse.BodyHandlers.ofByteArray()).whenComplete((resp, err) -> {
            novaPending.remove(uuid);
            if (err != null || resp.statusCode() != 200) { novaSkinCache.put(uuid, Optional.empty()); return; }
            try {
                byte[] png = resp.body();
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    try {
                        NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
                        DynamicTexture dt = new DynamicTexture(() -> "orphix_nova_skin", img);
                        Identifier id = Identifier.fromNamespaceAndPath("orphix", "nova_skin/" + hex);
                        mc.getTextureManager().register(id, dt);
                        novaSkinCache.put(uuid, Optional.of(new ClientAsset.ResourceTexture(id)));
                    } catch (Exception e) {
                        OrphixClient.LOG.warn("Could not load Nova Skin for {}", uuid, e);
                        novaSkinCache.put(uuid, Optional.empty());
                    }
                });
            } catch (Exception e) {
                novaSkinCache.put(uuid, Optional.empty());
            }
        });
    }

    private static void lookup(UUID uuid) {
        HttpRequest r = HttpRequest.newBuilder(URI.create(api + "/v1/capes/" + uuid.toString().replace("-", "")))
            .timeout(Duration.ofSeconds(8)).header("User-Agent", "ORPHIX-Client").GET().build();
        http.sendAsync(r, HttpResponse.BodyHandlers.ofString()).whenComplete((resp, err) -> {
            pending.remove(uuid);
            if (err != null || resp.statusCode() != 200) { cache.put(uuid, Optional.empty()); return; }
            try {
                JsonObject o = JsonParser.parseString(resp.body()).getAsJsonObject();
                String cape = o.get("cape").isJsonNull() ? null : o.get("cape").getAsString();
                if (o.has("orphix") && o.get("orphix").getAsBoolean()) orphixUsers.add(uuid);
                cache.put(uuid, Optional.ofNullable(cape != null && CAPES.containsKey(cape) ? cape : null));
            } catch (Exception e) {
                cache.put(uuid, Optional.empty());
            }
        });
    }

    private static UUID parse(String s) {
        String h = s.replace("-", "");
        if (h.length() != 32) return null;
        return UUID.fromString(h.substring(0, 8) + "-" + h.substring(8, 12) + "-" + h.substring(12, 16) + "-"
            + h.substring(16, 20) + "-" + h.substring(20));
    }
}
