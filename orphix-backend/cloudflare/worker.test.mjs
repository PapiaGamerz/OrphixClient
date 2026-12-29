// Friends/chat/presence tests for the ORPHIX worker, focused on the Ely.by
// identity: two Ely.by players must be able to add each other by Ely.by
// username, chat both ways and see real presence with NO Discord connection.
//
// Run:  node --test orphix-backend/cloudflare/worker.test.mjs
import test from "node:test";
import assert from "node:assert/strict";
import worker from "./worker.js";

const ELY = {
  "tok-alice": { id: 1, uuid: "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", username: "AliceEly" },
  "tok-bob": { id: 2, uuid: "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", username: "BobEly" },
};

function makeEnv() {
  const store = new Map();
  return {
    PUBLIC_URL: "https://orphix.bond",
    DISCORD_CLIENT_ID: "x", DISCORD_CLIENT_SECRET: "x",
    DISCORD_GUILD_ID: "x", DISCORD_INVITE_URL: "https://discord.gg/x",
    ELYBY_CLIENT_ID: "orphixclient", ELYBY_CLIENT_SECRET: "x",
    ORPHIX_KV: {
      async get(k) { return store.has(k) ? store.get(k) : null; },
      async put(k, v) { store.set(k, v); },
      async delete(k) { store.delete(k); },
    },
    _store: store,
  };
}

// Ely.by account-info is the only upstream these tests need.
globalThis.fetch = async (url, opts = {}) => {
  if (String(url).includes("account.ely.by/api/account/v1/info")) {
    const tok = (opts.headers?.authorization || "").replace("Bearer ", "");
    const info = ELY[tok];
    return info
      ? new Response(JSON.stringify(info), { status: 200 })
      : new Response("{}", { status: 401 });
  }
  throw new Error("unexpected fetch " + url);
};

async function call(env, method, path, { token, body } = {}) {
  const res = await worker.fetch(new Request("https://orphix.bond" + path, {
    method,
    headers: {
      ...(token ? { authorization: "Bearer " + token } : {}),
      ...(body ? { "content-type": "application/json" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  }), env);
  return { status: res.status, json: await res.json().catch(() => ({})) };
}

async function elySession(env, tok) {
  const r = await call(env, "POST", "/v1/auth/ely/session", { body: { access_token: tok } });
  assert.equal(r.status, 200, JSON.stringify(r.json));
  return r.json;
}

test("ely session exchange verifies token and needs no Discord", async () => {
  const env = makeEnv();
  const a = await elySession(env, "tok-alice");
  assert.equal(a.user.provider, "elyby");
  assert.equal(a.user.id, "ely:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
  assert.ok(a.token);
  const bad = await call(env, "POST", "/v1/auth/ely/session", { body: { access_token: "forged" } });
  assert.equal(bad.status, 401);
  const me = await call(env, "GET", "/v1/me", { token: a.token });
  assert.equal(me.json.discord, null);
  assert.equal(me.json.user.username, "AliceEly");
});

test("ely friend add by username, accept, chat both ways, presence", async () => {
  const env = makeEnv();
  const a = await elySession(env, "tok-alice");
  const b = await elySession(env, "tok-bob");

  // Unknown name: honest 404, no fake friend.
  const ghost = await call(env, "POST", "/v1/friends/request",
    { token: a.token, body: { username: "NobodyHere" } });
  assert.equal(ghost.status, 404);
  assert.match(ghost.json.error, /Ely\.by/);

  // Add by Ely.by username (case-insensitive).
  const req = await call(env, "POST", "/v1/friends/request",
    { token: a.token, body: { username: "bobely" } });
  assert.equal(req.status, 200, JSON.stringify(req.json));

  let fb = await call(env, "GET", "/v1/friends", { token: b.token });
  assert.equal(fb.json.incoming.length, 1);
  assert.equal(fb.json.incoming[0].username, "AliceEly");
  assert.equal(fb.json.incoming[0].provider, "elyby");
  assert.equal(fb.json.me.username, "BobEly");

  // Chat is refused before acceptance.
  const early = await call(env, "POST", "/v1/messages",
    { token: a.token, body: { to: b.user.id, text: "hi" } });
  assert.equal(early.status, 403);

  const acc = await call(env, "POST",
    "/v1/friends/" + encodeURIComponent(a.user.id) + "/accept", { token: b.token, body: {} });
  assert.equal(acc.status, 200, JSON.stringify(acc.json));

  // Presence: nobody heartbeat yet -> offline. After heartbeat -> online.
  let fa = await call(env, "GET", "/v1/friends", { token: a.token });
  assert.equal(fa.json.friends[0].online, false);
  await call(env, "POST", "/v1/me/presence",
    { token: b.token, body: { visible: true, activity: "In game" } });
  fa = await call(env, "GET", "/v1/friends", { token: a.token });
  assert.equal(fa.json.friends[0].online, true);
  assert.equal(fa.json.friends[0].activity, "In game");
  // Hiding online status is honoured.
  await call(env, "POST", "/v1/me/presence", { token: b.token, body: { visible: false } });
  fa = await call(env, "GET", "/v1/friends", { token: a.token });
  assert.equal(fa.json.friends[0].online, false);

  // Message launcher->friend and reply, plus the since/notification poll.
  const m1 = await call(env, "POST", "/v1/messages",
    { token: a.token, body: { to: b.user.id, text: "hello bob" } });
  assert.equal(m1.status, 200);
  const since = await call(env, "GET", "/v1/messages/since?since=0", { token: b.token });
  assert.equal(since.json.messages.length, 1);
  assert.equal(since.json.messages[0].fromName, "AliceEly");
  const m2 = await call(env, "POST", "/v1/messages",
    { token: b.token, body: { to: a.user.id, text: "hi alice" } });
  assert.equal(m2.status, 200);
  const thread = await call(env, "GET",
    "/v1/messages?with=" + encodeURIComponent(b.user.id), { token: a.token });
  assert.deepEqual(thread.json.messages.map((m) => m.text), ["hello bob", "hi alice"]);
  assert.ok(thread.json.messages[1].at > thread.json.messages[0].at);

  // Remove works with ely: ids too.
  const rm = await call(env, "DELETE",
    "/v1/friends/" + encodeURIComponent(b.user.id), { token: a.token });
  assert.equal(rm.status, 200);
  fa = await call(env, "GET", "/v1/friends", { token: a.token });
  assert.equal(fa.json.friends.length, 0);
});

test("unauthenticated friends call is a neutral 401", async () => {
  const env = makeEnv();
  const r = await call(env, "GET", "/v1/friends");
  assert.equal(r.status, 401);
  assert.doesNotMatch(r.json.error, /Connect Discord first/);
});
