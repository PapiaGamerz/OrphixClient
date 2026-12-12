package com.orphix.backend;

import java.util.Base64;
import java.util.Map;

/** Backend configuration, read from environment variables (never from the launcher). */
public record Config(
        int port,
        String publicUrl,
        String discordClientId,
        String discordClientSecret,
        String discordGuildId,
        String discordInviteUrl,
        String discordApi,
        String discordAuthorizeUrl,
        String mojangSessionApi,
        String dbPath,
        byte[] tokenKey) {

    public static Config fromEnv(Map<String, String> env) {
        String key = env.getOrDefault("ORPHIX_TOKEN_KEY", "");
        byte[] keyBytes = key.isBlank() ? null : Base64.getDecoder().decode(key);
        if (keyBytes == null || keyBytes.length != 32)
            throw new IllegalStateException("ORPHIX_TOKEN_KEY must be 32 random bytes, base64-encoded "
                + "(e.g. `openssl rand -base64 32`). It encrypts stored Discord tokens.");
        return new Config(
            Integer.parseInt(env.getOrDefault("PORT", "8080")),
            require(env, "ORPHIX_PUBLIC_URL").replaceAll("/+$", ""),
            // ORPHIX Discord application (public id). The client secret is never in the code.
            env.getOrDefault("DISCORD_CLIENT_ID", "1568877806929059931"),
            require(env, "DISCORD_CLIENT_SECRET"),
            // the official ORPHIX Discord server ("OrphixClient"); override for testing
            env.getOrDefault("DISCORD_GUILD_ID", "1580269569816403980"),
            env.getOrDefault("DISCORD_INVITE_URL", "https://discord.gg/2SSs3aBMWQ"),
            env.getOrDefault("DISCORD_API", "https://discord.com/api/v10"),
            env.getOrDefault("DISCORD_AUTHORIZE_URL", "https://discord.com/oauth2/authorize"),
            env.getOrDefault("MOJANG_SESSION_API", "https://sessionserver.mojang.com"),
            env.getOrDefault("ORPHIX_DB", "orphix.db"),
            keyBytes);
    }

    private static String require(Map<String, String> env, String name) {
        String v = env.get(name);
        if (v == null || v.isBlank()) throw new IllegalStateException("Missing environment variable " + name);
        return v;
    }

    public String redirectUri() { return publicUrl + "/v1/auth/discord/callback"; }
}
