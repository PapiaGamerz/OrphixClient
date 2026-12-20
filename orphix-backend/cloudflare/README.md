# ORPHIX backend on Cloudflare

Written for: the ORPHIX operator, deploying without a public IPv4 address.

This is the whole backend, running as a Cloudflare Worker. **No server, no IPv4, no always-on
PC.** orphix.bond is already on Cloudflare, so this runs on the same edge that already serves
the website, and only `/v1/*` goes to it — the site itself is untouched.

It answers exactly the same HTTP contract as the Java backend, so **the launcher needs no
change at all**.

## Why the Discord callback alone was not enough

Adding `https://orphix.bond/v1/auth/discord/callback` to the Discord developer portal tells
Discord *"you may send users to this address"*. It does not put anything **at** that address.
Discord was sending users there, and orphix.bond answered 404, because only the static website
was being served. This worker is the thing that answers.

## Deploy

Run the script. It does every step, including pasting the KV id into `wrangler.toml` for you:

```powershell
cd orphix-backend\cloudflare
.\deploy.ps1
```

> **`wrangler : The term 'wrangler' is not recognized`**
> That means two things: you were in the wrong folder, and wrangler is not installed globally.
> Neither matters — `npx` fetches it on demand, which is what the script uses. It must be run
> from this folder, because `wrangler.toml` lives here.

### Or by hand

```powershell
cd orphix-backend\cloudflare
npx wrangler login                             # opens a browser, your Cloudflare account
npx wrangler kv namespace create ORPHIX_KV     # prints an id
```

Paste that id into `wrangler.toml` under `[[kv_namespaces]]`, then:

```powershell
npx wrangler secret put DISCORD_CLIENT_SECRET  # paste the value from your .env
npx wrangler deploy
```

Note the `npx` in front of every command.

## Check it

```bash
curl https://orphix.bond/v1/health
```

`{"ok":true}` with HTTP 200 means the launcher will work.

## Two things to set in Discord

At <https://discord.com/developers/applications> → your app:

1. **OAuth2 → Redirects**, add exactly:

   ```
   https://orphix.bond/v1/auth/discord/callback
   ```

2. **Bot → invite it to your server** with the `CREATE_INSTANT_INVITE` permission, if you want
   `guilds.join` to add people automatically. Without it they get the normal invite link
   instead, which still works.

## The cape image

The cape texture is read from KV so it can be replaced without a redeploy:

```bash
wrangler kv key put --binding ORPHIX_KV "cape:orphix_founder" --path cape.png
```

Until that is uploaded, `/v1/capes/texture/orphix_founder.png` answers 404 — the worker does
not invent a texture.

## What was tested

Run locally with `wrangler dev`, against the real routes the launcher calls:

| Check | Result |
|---|---|
| `GET /v1/health` | 200 `{"ok":true}` |
| `POST /v1/link/start` | 200, returns linkId + URL |
| `GET /v1/auth/discord/start` | 302 to `discord.com/oauth2/authorize` |
| `POST /v1/link/poll` | 200 `{"status":"pending"}` |
| `GET /v1/me` with a session | 200, shape the launcher parses |
| `POST /v1/me/capes/equip` owned | 200 |
| `POST /v1/me/capes/equip` not owned | 403 |
| `GET /v1/me` without a token | 401 |
| callback with a forged state | 400 |
| callback with a replayed state | 400 |
| callback with no code (cancelled) | 400 |
| unknown route | 404 |
| cape texture not uploaded | 404 |

**Not yet tested against real Discord:** the token exchange and guild-membership check need a
real user to click through the authorisation page. Those paths are written against Discord's
documented API but have not been exercised end to end.

## Security notes

- `DISCORD_CLIENT_SECRET` is a Cloudflare secret, never in `wrangler.toml` and never sent to
  the launcher. The token exchange happens only here.
- The OAuth `state` is single use: it is deleted the moment the callback claims it, so a
  replayed callback cannot link an account twice.
- The session token is handed to the launcher exactly once, by `link/poll`.
- A cape is granted only after guild membership is re-checked live against Discord with the
  user's own token — never because a callback arrived.
- Capes already granted are never removed when a user is re-linked.
