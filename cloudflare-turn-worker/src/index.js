// ORPHIX voice worker: Cloudflare TURN credentials + voice-room signaling.
//
// Why this exists: ORPHIX voice is a custom UDP/PCM transport in the Fabric
// mod, not WebRTC. The old design relayed audio through the ORPHIX backend,
// but the production backend is a Cloudflare Worker (orphix.bond/v1/*) and
// Workers cannot receive or forward arbitrary UDP, so /v1/voice/join never
// existed in production and voice could not connect at all.
//
// This worker fixes that with two jobs:
//   1. GET  /ice-servers          -> short-lived Cloudflare TURN credentials
//   2. POST /voice/room/join      -> room signaling (who is in the room and
//      POST /voice/room/heartbeat    at which TURN-relayed / STUN address)
//      POST /voice/room/leave
//   GET  /health
//
// Each game client uses the TURN credentials to allocate a relayed address
// on Cloudflare's TURN service (RFC 8656) and then sends its PCM voice
// packets peer-to-peer through that relay. No audio passes through this
// worker; it only mints credentials and exchanges addresses.
//
// Secrets (set with `wrangler secret put`, never in wrangler.toml):
//   TURN_KEY_ID       Cloudflare Realtime TURN key id
//   TURN_API_TOKEN    that key's secret (Bearer token for the credentials API)
// Optional:
//   VOICE_SHARED_SECRET  if set, every request except /health must carry it
//                        in the X-Orphix-Voice-Key header. The same value is
//                        entered in the launcher / mod config. This is a
//                        shared app key, not per-user auth: it stops random
//                        internet users minting TURN credentials on your
//                        account, it does not identify individual players.
// Vars:
//   TURN_TTL_SECONDS  credential lifetime, default 86400, clamped 60..172800

const CF_TURN_API = "https://rtc.live.cloudflare.com/v1/turn/keys";
const PEER_TTL_MS = 45_000; // a peer that stops heartbeating is gone
const MAX_PEERS_PER_ROOM = 64;

export default {
  async fetch(request, env) {
    return handleRequest(request, env, fetch);
  },
};

export async function handleRequest(request, env, fetchImpl) {
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";

  if (request.method === "OPTIONS") return cors(new Response(null, { status: 204 }));
  if (path === "/health") return json(200, { ok: true, service: "orphix-voice" });

  if (env.VOICE_SHARED_SECRET) {
    const given = request.headers.get("X-Orphix-Voice-Key") || "";
    if (!timingSafeEqual(given, env.VOICE_SHARED_SECRET)) {
      return json(401, { ok: false, error: "Missing or wrong X-Orphix-Voice-Key" });
    }
  }

  if ((request.method === "GET" || request.method === "POST") &&
      (path === "/ice-servers" || path === "/turn-credentials")) {
    return iceServers(env, fetchImpl);
  }

  if (request.method === "POST" &&
      (path === "/voice/room/join" || path === "/voice/room/heartbeat" || path === "/voice/room/leave")) {
    return roomRequest(request, env, path);
  }

  return json(404, { ok: false, error: "Not found: " + request.method + " " + path });
}

async function iceServers(env, fetchImpl) {
  if (!env.TURN_KEY_ID || !env.TURN_API_TOKEN) {
    return json(503, {
      ok: false,
      error: "TURN is not configured on this worker. Set the TURN_KEY_ID and " +
             "TURN_API_TOKEN secrets (see cloudflare-turn-worker/README.md).",
    });
  }
  const ttl = clampTtl(env.TURN_TTL_SECONDS);
  let upstream;
  try {
    upstream = await fetchImpl(
      `${CF_TURN_API}/${encodeURIComponent(env.TURN_KEY_ID)}/credentials/generate-ice-servers`,
      {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${env.TURN_API_TOKEN}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ ttl }),
      });
  } catch (e) {
    return json(502, { ok: false, error: "Could not reach the Cloudflare TURN credentials API" });
  }
  if (!upstream.ok) {
    // Deliberately do not forward the upstream body: it can echo key details.
    return json(502, {
      ok: false,
      error: `Cloudflare TURN credentials API returned HTTP ${upstream.status}. ` +
             "Check TURN_KEY_ID / TURN_API_TOKEN.",
    });
  }
  let data;
  try {
    data = await upstream.json();
  } catch (e) {
    return json(502, { ok: false, error: "Cloudflare TURN credentials API returned invalid JSON" });
  }
  const servers = normalizeIceServers(data);
  if (!servers.some((s) => s.urls.some((u) => u.startsWith("turn:"))) || !servers.some((s) => s.username)) {
    return json(502, { ok: false, error: "Cloudflare TURN response contained no TURN credentials" });
  }
  return json(200, {
    ok: true,
    iceServers: servers,
    ttl,
    expiresAt: Math.floor(Date.now() / 1000) + ttl,
  });
}

/** Accepts both the array form and the single-object form of iceServers. */
export function normalizeIceServers(data) {
  let raw = data && data.iceServers;
  if (!raw) return [];
  if (!Array.isArray(raw)) raw = [raw];
  const out = [];
  for (const entry of raw) {
    if (!entry) continue;
    const urls = (Array.isArray(entry.urls) ? entry.urls : [entry.urls])
      .filter((u) => typeof u === "string" && u.length > 0);
    if (urls.length === 0) continue;
    const server = { urls };
    if (entry.username) server.username = String(entry.username);
    if (entry.credential) server.credential = String(entry.credential);
    out.push(server);
  }
  return out;
}

export function clampTtl(value) {
  const n = Number.parseInt(value, 10);
  if (!Number.isFinite(n)) return 86400;
  return Math.max(60, Math.min(172800, n)); // Cloudflare rejects ttl > 172800
}

async function roomRequest(request, env, path) {
  let body;
  try {
    body = await request.json();
  } catch (e) {
    return json(400, { ok: false, error: "Request body must be JSON" });
  }
  const roomId = Number.isInteger(body.roomId) ? body.roomId : 0;
  if (!env.VOICE_ROOMS) {
    return json(503, { ok: false, error: "VOICE_ROOMS Durable Object binding is not configured" });
  }
  const stub = env.VOICE_ROOMS.get(env.VOICE_ROOMS.idFromName("room-" + roomId));
  const action = path.endsWith("/join") ? "join" : path.endsWith("/leave") ? "leave" : "heartbeat";
  return stub.fetch("https://voice-room/" + action, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

/**
 * One voice room. Peers heartbeat every ~15 s with the address others should
 * send audio to (their Cloudflare TURN relayed address, or a STUN-discovered
 * address in direct mode). Peers silent for PEER_TTL_MS are dropped.
 */
export class VoiceRoom {
  constructor(state) {
    this.state = state;
    this.peers = new Map(); // sessionId -> peer
  }

  async fetch(request) {
    const action = new URL(request.url).pathname.replace("/", "");
    let body = {};
    try { body = await request.json(); } catch (e) { /* handled below */ }
    const now = Date.now();
    this.prune(now);

    if (action === "leave") {
      if (body.sessionId) this.peers.delete(String(body.sessionId));
      return json(200, { ok: true, peers: this.peerList(null) });
    }
    if (action !== "join" && action !== "heartbeat") {
      return json(404, { ok: false, error: "Unknown room action" });
    }

    const peer = validatePeer(body);
    if (!peer) {
      return json(400, {
        ok: false,
        error: "join/heartbeat need uuid and a relay or srflx address {ip, port}",
      });
    }
    if (action === "join" || !peer.sessionId || !this.peers.has(peer.sessionId)) {
      if (this.peers.size >= MAX_PEERS_PER_ROOM && !this.peers.has(peer.sessionId)) {
        return json(429, { ok: false, error: "Voice room is full" });
      }
      peer.sessionId = peer.sessionId && this.peers.has(peer.sessionId)
        ? peer.sessionId : crypto.randomUUID();
    }
    // One entry per player uuid: a rejoin replaces the stale session.
    for (const [sid, p] of this.peers) {
      if (p.uuid === peer.uuid && sid !== peer.sessionId) this.peers.delete(sid);
    }
    peer.lastSeen = now;
    this.peers.set(peer.sessionId, peer);
    return json(200, { ok: true, sessionId: peer.sessionId, peers: this.peerList(peer.sessionId) });
  }

  prune(now) {
    for (const [sid, p] of this.peers) {
      if (now - p.lastSeen > PEER_TTL_MS) this.peers.delete(sid);
    }
  }

  peerList(excludeSessionId) {
    const out = [];
    for (const p of this.peers.values()) {
      if (p.sessionId === excludeSessionId) continue;
      out.push({
        uuid: p.uuid,
        name: p.name,
        mode: p.mode,
        relay: p.relay,
        srflx: p.srflx,
      });
    }
    return out;
  }
}

export function validatePeer(body) {
  if (!body || typeof body.uuid !== "string" || body.uuid.length === 0 || body.uuid.length > 64) {
    return null;
  }
  const relay = validateAddress(body.relay);
  const srflx = validateAddress(body.srflx);
  if (!relay && !srflx) return null;
  return {
    sessionId: typeof body.sessionId === "string" && body.sessionId.length <= 64
      ? body.sessionId : null,
    uuid: body.uuid,
    name: typeof body.name === "string" ? body.name.slice(0, 32) : "",
    mode: relay ? "turn" : "direct",
    relay,
    srflx,
    lastSeen: 0,
  };
}

function validateAddress(addr) {
  if (!addr || typeof addr.ip !== "string") return null;
  const port = Number(addr.port);
  if (!Number.isInteger(port) || port < 1 || port > 65535) return null;
  if (!isIpv4(addr.ip) && !isIpv6(addr.ip)) return null;
  return { ip: addr.ip, port };
}

function isIpv4(ip) {
  const parts = ip.split(".");
  return parts.length === 4 && parts.every((p) => /^\d{1,3}$/.test(p) && Number(p) <= 255);
}

function isIpv6(ip) {
  return /^[0-9a-fA-F:]+$/.test(ip) && ip.includes(":");
}

function timingSafeEqual(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function cors(response) {
  const headers = new Headers(response.headers);
  headers.set("Access-Control-Allow-Origin", "*");
  headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  headers.set("Access-Control-Allow-Headers", "Content-Type, X-Orphix-Voice-Key");
  return new Response(response.body, { status: response.status, headers });
}

function json(status, value) {
  return cors(new Response(JSON.stringify(value), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  }));
}
