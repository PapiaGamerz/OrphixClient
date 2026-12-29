// Run with: node --test   (from cloudflare-turn-worker/)
import test from "node:test";
import assert from "node:assert/strict";
import { handleRequest, VoiceRoom, normalizeIceServers, clampTtl, validatePeer }
  from "../src/index.js";

const ENV = { TURN_KEY_ID: "key-123", TURN_API_TOKEN: "secret-token" };

function req(path, options = {}) {
  return new Request("https://voice.example.workers.dev" + path, options);
}

function mockCfFetch(capture) {
  return async (url, init) => {
    capture.url = url;
    capture.init = init;
    return new Response(JSON.stringify({
      iceServers: [
        { urls: ["stun:stun.cloudflare.com:3478"] },
        {
          urls: ["turn:turn.cloudflare.com:3478?transport=udp",
                 "turn:turn.cloudflare.com:443?transport=udp"],
          username: "user-abc",
          credential: "pass-xyz",
        },
      ],
    }), { status: 201, headers: { "Content-Type": "application/json" } });
  };
}

test("ice-servers calls Cloudflare with the key secret and returns credentials", async () => {
  const capture = {};
  const res = await handleRequest(req("/ice-servers"), ENV, mockCfFetch(capture));
  assert.equal(res.status, 200);
  assert.equal(capture.url,
    "https://rtc.live.cloudflare.com/v1/turn/keys/key-123/credentials/generate-ice-servers");
  assert.equal(capture.init.headers.Authorization, "Bearer secret-token");
  assert.deepEqual(JSON.parse(capture.init.body), { ttl: 86400 });
  const body = await res.json();
  assert.equal(body.ok, true);
  assert.equal(body.ttl, 86400);
  assert.ok(body.expiresAt > Math.floor(Date.now() / 1000));
  assert.equal(body.iceServers[1].username, "user-abc");
  // the long-lived secret must never be returned to clients
  assert.ok(!JSON.stringify(body).includes("secret-token"));
});

test("ice-servers without secrets is an honest 503, not fake credentials", async () => {
  const res = await handleRequest(req("/ice-servers"), {}, mockCfFetch({}));
  assert.equal(res.status, 503);
  const body = await res.json();
  assert.match(body.error, /TURN_KEY_ID/);
});

test("upstream failure is a 502 and does not echo the upstream body", async () => {
  const failing = async () => new Response("key secret-token rejected", { status: 401 });
  const res = await handleRequest(req("/ice-servers"), ENV, failing);
  assert.equal(res.status, 502);
  assert.ok(!(await res.text()).includes("secret-token"));
});

test("shared secret header is enforced when configured", async () => {
  const env = { ...ENV, VOICE_SHARED_SECRET: "app-key" };
  const denied = await handleRequest(req("/ice-servers"), env, mockCfFetch({}));
  assert.equal(denied.status, 401);
  const allowed = await handleRequest(
    req("/ice-servers", { headers: { "X-Orphix-Voice-Key": "app-key" } }),
    env, mockCfFetch({}));
  assert.equal(allowed.status, 200);
  const health = await handleRequest(req("/health"), env, mockCfFetch({}));
  assert.equal(health.status, 200);
});

test("ttl is clamped to Cloudflare's limits", () => {
  assert.equal(clampTtl(undefined), 86400);
  assert.equal(clampTtl("3600"), 3600);
  assert.equal(clampTtl("999999"), 172800);
  assert.equal(clampTtl("5"), 60);
});

test("normalizeIceServers accepts the single-object form", () => {
  const servers = normalizeIceServers({
    iceServers: { urls: "turn:turn.cloudflare.com:3478?transport=udp",
                  username: "u", credential: "p" },
  });
  assert.deepEqual(servers, [{
    urls: ["turn:turn.cloudflare.com:3478?transport=udp"], username: "u", credential: "p",
  }]);
  assert.deepEqual(normalizeIceServers({}), []);
});

test("validatePeer requires a uuid and a real address", () => {
  assert.equal(validatePeer({ relay: { ip: "1.2.3.4", port: 5000 } }), null);
  assert.equal(validatePeer({ uuid: "abc" }), null);
  assert.equal(validatePeer({ uuid: "abc", relay: { ip: "not-an-ip", port: 5000 } }), null);
  assert.equal(validatePeer({ uuid: "abc", relay: { ip: "1.2.3.4", port: 0 } }), null);
  const peer = validatePeer({ uuid: "abc", relay: { ip: "1.2.3.4", port: 5000 } });
  assert.equal(peer.mode, "turn");
});

async function roomCall(room, action, body) {
  const res = await room.fetch(new Request("https://voice-room/" + action, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  }));
  return { status: res.status, body: await res.json() };
}

test("room join/heartbeat/leave exchanges peer relay addresses", async () => {
  const room = new VoiceRoom({});
  const a = await roomCall(room, "join",
    { uuid: "uuid-a", name: "A", relay: { ip: "203.0.113.1", port: 40001 } });
  assert.equal(a.status, 200);
  assert.deepEqual(a.body.peers, []);
  const b = await roomCall(room, "join",
    { uuid: "uuid-b", name: "B", relay: { ip: "203.0.113.2", port: 40002 } });
  assert.equal(b.body.peers.length, 1);
  assert.equal(b.body.peers[0].uuid, "uuid-a");
  assert.deepEqual(b.body.peers[0].relay, { ip: "203.0.113.1", port: 40001 });

  const hb = await roomCall(room, "heartbeat",
    { sessionId: a.body.sessionId, uuid: "uuid-a", relay: { ip: "203.0.113.1", port: 40001 } });
  assert.equal(hb.body.peers.length, 1);
  assert.equal(hb.body.peers[0].uuid, "uuid-b");

  await roomCall(room, "leave", { sessionId: b.body.sessionId });
  const after = await roomCall(room, "heartbeat",
    { sessionId: a.body.sessionId, uuid: "uuid-a", relay: { ip: "203.0.113.1", port: 40001 } });
  assert.deepEqual(after.body.peers, []);
});

test("room rejects a join without an address and replaces stale sessions", async () => {
  const room = new VoiceRoom({});
  const bad = await roomCall(room, "join", { uuid: "uuid-a" });
  assert.equal(bad.status, 400);
  await roomCall(room, "join", { uuid: "uuid-a", relay: { ip: "203.0.113.1", port: 1 } });
  const rejoin = await roomCall(room, "join",
    { uuid: "uuid-a", relay: { ip: "203.0.113.9", port: 2 } });
  assert.deepEqual(rejoin.body.peers, []); // old session replaced, not duplicated
});
