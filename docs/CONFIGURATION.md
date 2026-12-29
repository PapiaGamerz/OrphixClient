# ORPHIX Client — configuration

Written for: whoever deploys and operates ORPHIX (backend, launcher release, mod build).

Everything ORPHIX needs from outside the codebase lives in environment variables.
Copy `.env.example` to `.env` and fill it in. `.env` is git-ignored.

```sh
cp .env.example .env
```

---

## 1. What is blocked on what

ORPHIX's online features all run through one service: `orphix-backend`. Until that
service is reachable at `ORPHIX_PUBLIC_URL`, these stay off — the client reports the
real reason rather than pretending to connect:

| Feature | Needs |
|---|---|
| Cape claim | backend running + Discord OAuth |
| Voice chat | backend running + **UDP** port open |
| Friends and chat | backend running + Ely.by sign-in (or Discord OAuth) |
| Online presence | backend running |
| Skin sync | backend running + a skin upload route (not implemented yet) |

The content manager is separate: Modrinth needs no credentials, CurseForge does.

---

## 2. Required values

### `ORPHIX_TOKEN_KEY` — required

32 random bytes, base64. Encrypts stored Discord tokens.

```sh
openssl rand -base64 32
```

Generate it **once** and keep it safe. Changing it invalidates every stored Discord
link, and every user has to link again. The backend refuses to start without it.

### `ORPHIX_PUBLIC_URL` — required

The public HTTPS origin of the API, for example `https://orphix.bond`.

It must be the **same origin the mod calls**. The mod reads its API URL from
`config/orphix/cosmetics.json` in the game directory, written by the launcher from
`LauncherConfig.SERVICES_URL`. If you move the backend to its own host, change
`SERVICES_URL` in `src/main/java/com/papia/util/LauncherConfig.java` to match, or the
mod keeps calling the old origin and every request 404s.

### `DISCORD_CLIENT_SECRET` — required

From <https://discord.com/developers/applications> → your app → OAuth2.

In that same page add the redirect URI, character for character:

```
<ORPHIX_PUBLIC_URL>/v1/auth/discord/callback
```

A mismatch here is the usual cause of a link that starts and never completes.

---

## 3. Serving the API next to the website

`orphix.bond` currently serves the Flask site. The mod calls `/v1/...` on the same
origin, so the web server has to pass those paths through to the backend. With nginx:

```nginx
location /v1/ {
    proxy_pass http://127.0.0.1:8080;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
}
```

Voice does **not** go through nginx. It is raw UDP on `PORT + 1` (8081 by default),
straight to the backend host. Open that port in the firewall and in any cloud
security group, or voice connects and then transmits nothing.

Hosts that only forward HTTP — most free PaaS tiers — cannot carry the voice relay.
Everything else works there; voice needs a host that allows inbound UDP.

---

## 4. Running the backend

```sh
cd orphix-backend
mvn -q package -DskipTests
set -a; . ../.env; set +a
java -jar target/orphix-backend-1.0.0.jar
```

Expected output:

```
ORPHIX Voice Relay listening on UDP port 8081
ORPHIX backend listening on port 8080 (public URL https://orphix.bond)
```

Check it:

```sh
curl https://orphix.bond/v1/health      # {"ok":true}
```

`/v1/voice/join` answering `401 {"error":"Not signed in"}` without a token is
correct — it means the route is live and auth is enforced.

---

## 5. Optional values

| Variable | Effect when blank |
|---|---|
| `DISCORD_RPC_APP_ID` | Rich Presence off; no fake status is shown |
| `CURSEFORGE_API_KEY` | CurseForge browsing disabled; Modrinth still works |
| `MODRINTH_USER_AGENT` | falls back to a generic agent; set it to be a good API citizen |

---

## 6. Rules about secrets

- Never put `DISCORD_CLIENT_SECRET`, `ORPHIX_TOKEN_KEY` or `CURSEFORGE_API_KEY` in the
  mod JAR, the launcher JAR, or git. The mod only ever holds a short-lived account
  token the backend issues at link time.
- A BCrypt string (`$2a$10$...`) is a **password verifier, not an API token**. It can
  only be checked server-side against a password. It is not a credential to send.
- The backend redacts tokens from its logs. Keep it that way when adding routes.
- Rotate anything that has been pasted into a chat, an issue or a screenshot.
