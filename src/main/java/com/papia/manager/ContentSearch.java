package com.papia.manager;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Searching Modrinth for shader packs and data packs.
 *
 * <p>Modrinth needs no API key, so the search runs straight from the launcher and nothing
 * secret has to be shipped inside the EXE. Every result carries the Minecraft versions and
 * loaders it declares, and the install side refuses anything that does not match the profile,
 * so an incompatible pack is never written into a game folder.
 */
public final class ContentSearch {

    /** What Modrinth calls the kinds of content this launcher installs. */
    public enum Kind {
        SHADER("shader"), DATAPACK("datapack"), MOD("mod");

        public final String projectType;
        Kind(String t) { this.projectType = t; }
    }

    private final ModrinthClient modrinth;

    public ContentSearch(ModrinthClient modrinth) { this.modrinth = modrinth; }

    /** One search result, flattened to what the UI needs to show and install. */
    public record Hit(String id, String slug, String title, String author, String description,
                      String iconUrl, int downloads, List<String> gameVersions,
                      List<String> loaders, Kind kind) {

        public boolean supports(String mcVersion) {
            return mcVersion == null || mcVersion.isBlank() || gameVersions.contains(mcVersion);
        }
    }

    /**
     * Searches one kind of content.
     *
     * @param query      free text; may be blank to browse by popularity
     * @param mcVersion  the Minecraft version to filter to, or blank for all
     * @param limit      how many results to ask for, capped by Modrinth at 100
     */
    public List<Hit> search(Kind kind, String query, String mcVersion, int limit) throws Exception {
        StringBuilder facets = new StringBuilder("[[\"project_type:").append(kind.projectType).append("\"]");
        if (mcVersion != null && !mcVersion.isBlank())
            facets.append(",[\"versions:").append(mcVersion).append("\"]");
        // A shader pack is loaded by Iris, so it is published for the iris/optifine loaders;
        // a data pack is loaded by the game itself and carries no loader facet at all.
        if (kind == Kind.SHADER) facets.append(",[\"categories:iris\",\"categories:optifine\"]");
        facets.append("]");

        String url = ModrinthClient.API + "/search"
            + "?limit=" + Math.max(1, Math.min(100, limit))
            + "&index=" + (query == null || query.isBlank() ? "downloads" : "relevance")
            + "&facets=" + enc(facets.toString())
            + (query == null || query.isBlank() ? "" : "&query=" + enc(query.trim()));

        JsonElement root = modrinth.fetchJson(url);
        if (!root.isJsonObject() || !root.getAsJsonObject().has("hits")) return List.of();

        List<Hit> out = new ArrayList<>();
        for (JsonElement e : root.getAsJsonObject().getAsJsonArray("hits")) {
            JsonObject h = e.getAsJsonObject();
            out.add(new Hit(
                str(h, "project_id"),
                str(h, "slug"),
                str(h, "title"),
                str(h, "author"),
                str(h, "description"),
                str(h, "icon_url"),
                h.has("downloads") && !h.get("downloads").isJsonNull() ? h.get("downloads").getAsInt() : 0,
                strings(h, "versions"),
                strings(h, "loaders"),
                kind));
        }
        return out;
    }

    /**
     * The newest published version of a project that fits this Minecraft version, or null.
     * Returning null rather than the newest of all versions is deliberate: installing a pack
     * built for another version is how worlds and shader setups get broken.
     */
    public JsonObject bestVersion(String idOrSlug, String mcVersion, Kind kind) throws Exception {
        String url = ModrinthClient.API + "/project/" + enc(idOrSlug) + "/version";
        JsonElement root = modrinth.fetchJson(url);
        if (!root.isJsonArray()) return null;

        for (JsonElement e : root.getAsJsonArray()) {
            JsonObject v = e.getAsJsonObject();
            if (mcVersion == null || mcVersion.isBlank()) return v;
            for (String gv : strings(v, "game_versions"))
                if (gv.equals(mcVersion)) return v;
        }
        return null;
    }

    /** The dependencies a version declares as required, as project ids. */
    public List<String> requiredDependencies(JsonObject version) {
        List<String> out = new ArrayList<>();
        if (version == null || !version.has("dependencies")) return out;
        JsonElement deps = version.get("dependencies");
        if (!deps.isJsonArray()) return out;
        for (JsonElement e : deps.getAsJsonArray()) {
            JsonObject d = e.getAsJsonObject();
            String type = str(d, "dependency_type");
            String id = str(d, "project_id");
            if ("required".equals(type) && !id.isBlank()) out.add(id);
        }
        return out;
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static List<String> strings(JsonObject o, String k) {
        List<String> out = new ArrayList<>();
        if (!o.has(k) || !o.get(k).isJsonArray()) return out;
        JsonArray a = o.getAsJsonArray(k);
        for (JsonElement e : a) if (!e.isJsonNull()) out.add(e.getAsString());
        return out;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
