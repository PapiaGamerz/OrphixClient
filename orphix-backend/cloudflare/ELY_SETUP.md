# Ely.by sign-in — configuration checklist

Written for: the ORPHIX operator.

The whole OAuth flow is built and deployed. It is **inactive until an Ely.by application is
registered**, because only you can do that — it needs your Ely.by account. Right now
`/v1/auth/ely/start` answers HTTP 503 and says so plainly rather than half-working.

## 1. Register the application

Go to <https://account.ely.by/dev/applications> and create an application.

| Field | Value |
|---|---|
| Type | **Website** |
| Name | ORPHIX Launcher |
| Website | `https://orphix.bond` |
| Redirect URI | `https://orphix.bond/v1/auth/ely/callback` |

The redirect URI must match **exactly**, character for character. Ely.by refuses the sign-in
otherwise.

## 2. Put the credentials on the backend

```powershell
cd orphix-backend\cloudflare
npx wrangler secret put ELYBY_CLIENT_SECRET      # paste when asked
```

Then add the client id to `wrangler.toml` under `[vars]`:

```toml
ELYBY_CLIENT_ID = "your-client-id"
```

and deploy:

```powershell
npx wrangler deploy
```

The **client secret is never put in `wrangler.toml`**, never in the launcher, and never in the
installer. It is used in one place: the token exchange inside the worker.

## 3. Check it

```bash
curl -i "https://orphix.bond/v1/auth/ely/start?session=test"
```

- **503** — credentials still missing.
- **302 to `account.ely.by`** — working. Open that URL in a browser to see the Ely.by consent
  screen.

## How the flow runs

```
Launcher  ──> opens browser at  /v1/auth/ely/start?session=<random>
Browser   ──> account.ely.by    (sign in, or register, then allow ORPHIX)
Ely.by    ──> /v1/auth/ely/callback?code=...&state=...
Backend   ──> exchanges the code for tokens, reads /api/account/v1/info
Backend   ──> issues a one-time ticket, bounces the browser to
              orphix://auth/ely?ticket=...
Launcher  ──> redeems the ticket at /v1/auth/ely/redeem with its session
```

What this buys:

- The **launcher never sees the client secret or the authorization code.**
- The `state` is single use — a replayed callback is refused.
- The **ticket carries no Ely.by token**: it is an opaque claim, valid for two minutes, usable
  once, and released only to the launcher window whose session started the sign-in. Two
  launchers signing in at the same time cannot be handed each other's account.
- `account_email` is **not** requested. ORPHIX has no use for the address.
- Scopes requested: `account_info minecraft_server_session offline_access`.
  `minecraft_server_session` is what lets the account join online servers;
  `offline_access` is what makes a refresh token available.

## Windows protocol

The launcher registers `orphix://` under `HKCU\Software\Classes\orphix` on start — no
administrator rights needed. An existing registration is reused; it is only rewritten when the
stored command does not point at this installation, so moving the launcher repairs it.

A link opened while the launcher is running is handed to the running window over loopback, so
a sign-in never leaves a second launcher open.

## What is still untested

The exchange with Ely.by itself — the authorize redirect, the token exchange and
`/api/account/v1/info` — **has not been run end to end**, because it needs a registered
application and a real person clicking Allow. The endpoints were each checked for real:

| Endpoint | Response |
|---|---|
| `GET https://account.ely.by/oauth2/v1` | 200 |
| `POST https://account.ely.by/api/oauth2/v1/token` | 400 `unsupported_grant_type` (correct OAuth error) |
| `GET https://account.ely.by/api/account/v1/info` | 401 without a token |
| `GET https://skinsystem.ely.by/textures/{name}` | 200 with the texture JSON |

The code is written against those, not against guesses.
