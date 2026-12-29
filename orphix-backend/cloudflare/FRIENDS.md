# ORPHIX friends / chat / presence — Ely.by identity (no Discord required)

## What was broken

Friends were keyed entirely to Discord: the only way to get an ORPHIX session
was Discord OAuth linking, friend lookup only searched Discord usernames
(`name:<discord-name>`), friend ids in URLs only matched `[0-9]{5,25}`, and
every error said "Connect Discord first". An Ely.by account therefore could
never add a friend or chat. Presence also had no heartbeat (only the
"show online" toggle pinged once), so everyone showed offline after 2 minutes,
and the in-game mod had no friends UI at all.

## Architecture now

Provider-neutral ORPHIX user records in the existing KV namespace:

| Key | Value |
| --- | --- |
| `u:<discordId>` | Discord-linked user (legacy, unchanged) |
| `u:ely:<mc-uuid-hex>` | Ely.by user (`provider: "elyby"`, username = Ely.by name) |
| `name:ely:<lower-username>` | → `ely:<hex>` (friend-add lookup) |
| `name:<lower-username>` | → Discord id (legacy lookup) |
| `mc:<uuid-hex>` | → owner id (cape lookup, now generic) |
| `s:<session>` | → `u:<id>` (opaque ORPHIX session, 30 days) |
| `dm:<idA>:<idB>` | last 200 messages of the pair (ids sorted) |

Identity flow for Ely.by (no Discord anywhere):

1. Launcher holds the Ely.by access token from the existing Ely.by OAuth
   sign-in. When friends/chat/presence is first needed (or at game launch),
   it calls `POST /v1/auth/ely/session {access_token}`.
2. The worker verifies the token live against Ely.by
   (`GET account.ely.by/api/account/v1/info`), upserts `u:ely:<uuid>`,
   refreshes the `name:ely:` index, and returns an opaque ORPHIX session.
   The Ely.by token is not stored. A forged username/UUID gets nothing.
3. The Ely.by OAuth callback also registers the user, so other players can
   find the Ely.by username before its owner first opens Friends.
4. The launcher stores that session separately from the Discord session
   (`elyOrphixSession`, bound to the account id) and writes it into the
   shared `config/orphix/cosmetics.json` (`token`, `username`, `provider`,
   `showOnline`) at launch. The in-game mod reads the same file, so launcher
   and game share one friends account.
5. Friend add (`POST /v1/friends/request {username}`) checks the Ely.by
   index first, then Discord, so Ely.by and Discord-linked players can add
   each other. `{provider:"elyby"|"discord"}` pins the namespace.
6. Presence: launcher heartbeats `POST /v1/me/presence` every 45s while
   open; the mod heartbeats while the game runs (`activity: "In game"`).
   Online = heartbeat within 2 minutes AND `visible !== false`. No
   heartbeat, no online dot — nothing is faked.
7. Chat: existing `GET/POST /v1/messages` (friends only), plus
   `GET /v1/messages/since?since=<ms>` for notification polling across all
   friends (launcher toasts, in-game chat lines). Message timestamps are
   strictly increasing so same-millisecond sends are not swallowed by
   `since` polling.

Honest not-configured states: no backend URL → launcher/mod say online
features are not set up; no Ely.by/Discord identity → they say to sign in
with Ely.by (or connect Discord); unknown username → 404 explaining the
other player must sign in with Ely.by in ORPHIX once. No fake friends,
no fake online status.

The Java backend (`orphix-backend/src`) is NOT updated: production is this
worker (orphix.bond/v1), and the Java backend still has Discord-only
friends with no Ely.by endpoints and no messages endpoints. Do not point
the launcher at it for friends.

## Deploy / config steps (owner must do)

No new bindings, secrets, or KV namespaces. `ELYBY_CLIENT_ID` /
`ELYBY_CLIENT_SECRET` must already be set for Ely.by sign-in (see
ELY_SETUP.md) — the session exchange itself only needs Ely.by's
account-info endpoint, but without the app configured users cannot sign in
with Ely.by in the first place.

```powershell
cd E:\OrphixClient\orphix-backend\cloudflare
npx wrangler deploy
```

Then ship a launcher + mod build containing this change. Until the worker
is deployed, the new launcher's Ely.by friends calls will 404 against the
old worker (the launcher says the backend is not running that endpoint).

Verify after deploy:

```powershell
curl https://orphix.bond/v1/health
# with a real Ely.by access token from a signed-in launcher:
curl -X POST https://orphix.bond/v1/auth/ely/session -H "content-type: application/json" -d "{\"access_token\":\"<token>\"}"
# expect: {"token":"...","user":{"id":"ely:<uuid>","username":"...","provider":"elyby",...}}
```

## Tests

```powershell
node --test orphix-backend/cloudflare/worker.test.mjs
```

Covers: Ely.by session exchange + forged-token rejection, add by Ely.by
username, accept, chat refused before acceptance, presence online/hidden,
message + reply + `since` poll, remove, neutral 401. (Mock KV + mocked
Ely.by account-info; no Discord involved.)

## Limitations (honest)

- KV is eventually consistent and read-modify-write: two simultaneous
  actions on the same record (e.g. both sides accepting at once, or a
  presence heartbeat racing a friend accept) can overwrite each other.
  Acceptable at current scale; a Durable Object per user/conversation is
  the upgrade path if this grows.
- `messages/since` reads each friend's conversation list (KV has no query
  engine) and returns at most the newest 100.
- Only the last 200 messages per conversation are kept.
- Name collision: if an Ely.by username equals someone else's Discord
  username, the Ely.by player is found first (unless `provider` is pinned).
- Microsoft/offline accounts have no friends identity of their own; they
  can still use friends via a Discord link.
- The mod's token comes from the launcher-written cosmetics.json, so
  launching Minecraft without ORPHIX Launcher (or with an old launcher)
  shows the honest not-configured message in the Friends screen.
