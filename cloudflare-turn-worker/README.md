# ORPHIX voice worker (Cloudflare TURN + room signaling)

This worker is what makes ORPHIX voice chat work across different networks.

**Why it is needed:** ORPHIX voice is a custom UDP/PCM transport in the mod,
not WebRTC. It used to relay audio through the ORPHIX backend, but the
production backend is a Cloudflare Worker (`orphix.bond/v1/*`) and Workers
cannot receive or forward UDP — so the voice join endpoint never existed in
production and voice could not connect. This worker instead:

1. `GET /ice-servers` — mints **short-lived Cloudflare TURN credentials**
   (your TURN key secret never leaves Cloudflare).
2. `POST /voice/room/join|heartbeat|leave` — room signaling: players
   exchange the TURN-relayed address others should send audio to.

Each game client allocates a relayed address on Cloudflare's TURN service
and sends voice packets peer-to-peer through that relay. No audio passes
through this worker.

## Setup (one time, ~5 minutes)

### 1. Create a Cloudflare TURN key

1. Log in at <https://dash.cloudflare.com>.
2. Open **Realtime** (in the left sidebar; on some accounts it is under
   **Calls**).
3. Open **TURN** and create a TURN key (e.g. name it `orphix-voice`).
4. Copy the **key ID** and the **key secret / API token** it shows. The
   secret is shown once — treat it like a password. Do not paste it into
   chat, code, or this repo.

### 2. Deploy this worker with Wrangler

Install Wrangler if needed, then from the repo root:

```powershell
npm install -g wrangler
wrangler login
cd cloudflare-turn-worker
wrangler secret put TURN_KEY_ID
wrangler secret put TURN_API_TOKEN
wrangler deploy
```

`wrangler secret put` prompts you to paste each value; nothing is written
to a file. `TURN_KEY_ID` is the key ID from step 1, `TURN_API_TOKEN` is
the key secret (Cloudflare's docs call it `TURN_KEY_API_TOKEN`; this
worker reads `TURN_API_TOKEN`).

Optional but recommended — a shared app key so random internet users
cannot mint TURN credentials on your account:

```powershell
wrangler secret put VOICE_SHARED_SECRET
```

Pick any long random value. You will enter the same value in the launcher
(step 3). It is a shared app key, not per-user auth.

`wrangler deploy` prints your worker URL, like
`https://orphix-voice.<your-subdomain>.workers.dev`.

### 3. Point ORPHIX at the worker

**Launcher (recommended):** open the launcher → **Voice Chat** page → set
**Voice worker URL** to the worker URL from step 2, and **Voice worker
key** to your `VOICE_SHARED_SECRET` if you set one. The launcher writes
these into the game config at every launch.

**Or in-game config:** edit `config/orphix-client.json` in the game
folder and set:

```json
"voiceWorkerUrl": "https://orphix-voice.<your-subdomain>.workers.dev",
"voiceWorkerKey": ""
```

(`voiceWorkerKey` only if you set `VOICE_SHARED_SECRET`.)

### 4. Check it

```powershell
curl https://orphix-voice.<your-subdomain>.workers.dev/health
curl https://orphix-voice.<your-subdomain>.workers.dev/ice-servers
```

`/health` returns `{"ok":true,...}`. `/ice-servers` returns STUN + TURN
servers with a short-lived username/credential (add
`-H "X-Orphix-Voice-Key: <your secret>"` if you set one). If it returns
503, the `TURN_KEY_ID` / `TURN_API_TOKEN` secrets are missing; a 502
means Cloudflare rejected them — re-check the values from step 1.

### 5. Test voice with two clients

1. Launch the game through the ORPHIX launcher on two PCs **on different
   networks** (e.g. home Wi-Fi and a phone hotspot — same-LAN testing does
   not prove NAT traversal).
2. Both join any world/server. Voice connects automatically; the in-game
   voice screen (Shift+V on 1.21, or ORPHIX settings → Voice) should say
   **Connected via Cloudflare TURN** and show the other player in the call.
3. Talk: voice activation is on by default, or enable push-to-talk
   (hold **B**) in voice settings. **M** toggles mute.
4. If it says "Connected direct (STUN only)", TURN credentials or
   allocation failed — check step 4 and the game log
   (`ORPHIX Voice:` lines). Direct mode may still work on home networks
   but can fail behind symmetric NAT / CGNAT.

## Notes

- Credential lifetime is `TURN_TTL_SECONDS` in `wrangler.toml`
  (default 86400 = 24 h, Cloudflare maximum 172800). Clients cache
  credentials until shortly before expiry and reconnect automatically if
  the allocation or signaling drops.
- Everyone who joins a world lands in the same global voice room (room 0),
  as before. Per-server rooms are future work.
- Audio is unencrypted PCM inside the TURN relay path (TURN itself does
  not encrypt payloads; WebRTC would add SRTP). Do not treat voice as
  private against the relay operator. Adding encryption is future work.
- Run the worker tests with `node --test` in this folder.
