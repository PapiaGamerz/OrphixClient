# ORPHIX Backend

Small Java 21 service behind ORPHIX Launcher's online features:

- **Connect Discord** (OAuth2, one-time state, 10-minute links)
- **ORPHIX Discord membership check** (user token, scope `guilds.members.read`; no bot token needed)
- **Free ORPHIX Founder Cape** (claim requires membership; shown in game by ORPHIX Client)
- **Minecraft account proof** via Mojang `hasJoined` (the Minecraft token never reaches this server)
- **Friends** (requests, accept/reject, online status with a privacy switch)

Discord tokens are stored AES-GCM encrypted; session tokens only as SHA-256 hashes.

## 1. Discord application

1. https://discord.com/developers/applications → New Application → **OAuth2**.
2. Add redirect: `https://YOUR-DOMAIN/v1/auth/discord/callback`.
3. Copy **Client ID** and **Client Secret** (secret stays on the server only).
4. In Discord, enable Developer Mode → right-click your ORPHIX server → **Copy Server ID**.
5. Create a permanent invite link for the server.

## 2. Run

```bash
mvn package
export ORPHIX_PUBLIC_URL=https://api.example.com
export DISCORD_CLIENT_ID=1568877806929059931   # ORPHIX app (default)
export DISCORD_CLIENT_SECRET=...
export DISCORD_GUILD_ID=1580269569816403980   # OrphixClient server (default)
export DISCORD_INVITE_URL=https://discord.gg/2SSs3aBMWQ   # default
export ORPHIX_TOKEN_KEY=$(openssl rand -base64 32)   # keep it; changing it invalidates stored Discord tokens
export ORPHIX_DB=/var/lib/orphix/orphix.db
java -jar target/orphix-backend-1.0.0.jar
```

Put it behind HTTPS (Caddy / nginx). The service listens on `PORT` (default 8080).

## 3. Point the launcher at it

Set `SERVICES_URL` in `src/main/java/com/papia/util/LauncherConfig.java` to `ORPHIX_PUBLIC_URL`
(or start the launcher with `-Dorphix.api=https://api.example.com`).

## Tests

`mvn test` runs the full API against a fake Discord + Mojang (sign-in, state replay,
membership, cape claim/equip, Minecraft proof, friends, privacy, token encryption).
