# Deploying the ORPHIX backend

Written for: the ORPHIX operator, deploying without a public IPv4 address.

The launcher talks to `https://orphix.bond/v1/...`. Right now that path returns **404**, because
orphix.bond serves only the static website — the backend is not running anywhere. Discord
linking, cape claims and friends cannot work until it is.

You do not need an IPv4 address of your own. Both routes below work from a machine behind
CGNAT with no open ports.

---

## Option A — Fly.io (recommended: always on)

The backend keeps running whether or not your PC is on, which is what you want once other
people use the launcher.

1. **Install flyctl and sign in**

   ```
   iwr https://fly.io/install.ps1 -useb | iex
   fly auth signup
   ```

2. **Create the app** (from `orphix-backend/`)

   ```
   fly launch --no-deploy
   ```

   `fly.toml` in this folder already has the region, health check and volume.

3. **Set the secrets.** These are never committed and never go in the image:

   ```
   fly secrets set ORPHIX_TOKEN_KEY=...
   fly secrets set DISCORD_CLIENT_SECRET=...
   fly secrets set DISCORD_CLIENT_ID=...
   fly secrets set CURSEFORGE_API_KEY=...
   ```

   The values are the ones already in your local `.env`.

4. **Create the database volume**, so the data survives a redeploy:

   ```
   fly volumes create orphix_data --size 1
   ```

5. **Deploy**

   ```
   fly deploy
   ```

   You get a URL like `https://orphix-backend.fly.dev`. Check it:

   ```
   curl https://orphix-backend.fly.dev/v1/health
   ```

   It should answer `{"ok":true}`.

6. **Point orphix.bond/v1 at it.** orphix.bond is already on Cloudflare, so the worker in
   `cloudflare/` forwards just that prefix and leaves the website alone:

   ```
   cd cloudflare
   npx wrangler deploy
   ```

   Edit `BACKEND_ORIGIN` in `wrangler.toml` first if your app has a different name.

7. **Verify**

   ```
   curl https://orphix.bond/v1/health
   ```

   **`{"ok":true}` with HTTP 200 means the launcher will work.** Nothing in the launcher has to
   change: it already calls this URL.

---

## Option B — Cloudflare Tunnel (runs from your PC)

No hosting bill, but **the backend is only reachable while your PC is on and the tunnel is
running**. Fine for testing; not for other people using the launcher.

1. Download `cloudflared` for Windows from
   <https://github.com/cloudflare/cloudflared/releases/latest> (`cloudflared-windows-amd64.exe`).

2. Sign in — this opens a browser and needs your Cloudflare account:

   ```
   cloudflared tunnel login
   ```

3. Create the tunnel and route the hostname:

   ```
   cloudflared tunnel create orphix
   cloudflared tunnel route dns orphix api.orphix.bond
   ```

4. Save this as `%USERPROFILE%\.cloudflared\config.yml`:

   ```yaml
   tunnel: orphix
   credentials-file: C:\Users\<you>\.cloudflared\<tunnel-id>.json

   ingress:
     - hostname: api.orphix.bond
       service: http://localhost:8080
     - service: http_status:404
   ```

5. Start the backend, then the tunnel:

   ```
   java -jar target/orphix-backend-1.0.0.jar
   cloudflared tunnel run orphix
   ```

6. Because this puts the API on `api.orphix.bond` rather than `orphix.bond/v1`, set
   `BACKEND_ORIGIN = "https://api.orphix.bond"` in `cloudflare/wrangler.toml` and deploy the
   worker, **or** change the launcher's services URL in Settings to `https://api.orphix.bond`.

---

## Checking it worked

| Check | Expected |
|---|---|
| `curl https://orphix.bond/v1/health` | `{"ok":true}`, HTTP 200 |
| Launcher → Connect to Discord | opens the Discord authorisation page |
| `curl https://orphix.bond/` | the website, unchanged |

If `/v1/health` still returns 404, the worker route is not live. If it returns 502, the worker
is running but the backend behind it is not.

## Discord redirect URL

Whichever option you pick, add the callback to your Discord application at
<https://discord.com/developers/applications> → OAuth2 → Redirects:

```
https://orphix.bond/v1/auth/discord/callback
```

It must match `ORPHIX_PUBLIC_URL` exactly, or Discord refuses the sign-in.
