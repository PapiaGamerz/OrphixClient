/**
 * The ORPHIX backend, as a Cloudflare Worker.
 *
 * Why this exists: the launcher calls https://orphix.bond/v1/..., but the operator has no
 * IPv4 address to host a server from, so the Java backend has nowhere to run. A Worker needs
 * no address and no machine - Cloudflare already terminates orphix.bond, and this runs there.
 * State lives in a KV namespace instead of SQLite.
 *
 * It speaks the same HTTP contract as the Java backend, so the launcher needs no change.
 *
 * Bindings required (see wrangler.toml):
 *   ORPHIX_KV              KV namespace
 *   DISCORD_CLIENT_ID      var
 *   DISCORD_CLIENT_SECRET  secret
 *   DISCORD_GUILD_ID       var
 *   DISCORD_INVITE_URL     var
 *   PUBLIC_URL             var, e.g. https://orphix.bond
 */

const DISCORD_API = "https://discord.com/api/v10";
const CAPES = { orphix_founder: "ORPHIX Cape" };
const AUTO_CAPE = "orphix_founder";
const LINK_TTL_S = 600;          // a sign-in link is good for ten minutes
const SESSION_TTL_S = 60 * 60 * 24 * 30;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;

    // Anything outside /v1 belongs to the website, which Cloudflare serves as before.
    if (!path.startsWith("/v1/")) return fetch(request);

    try {
      return await route(request, env, url, path);
    } catch (err) {
      if (err instanceof HttpError) return json(err.status, { error: err.message });
      return json(500, { error: "ORPHIX services hit an unexpected error." });
    }
  },
};

async function route(request, env, url, path) {
  const method = request.method;

  if (method === "GET" && path === "/v1/health") return json(200, { ok: true });

  if (method === "POST" && path === "/v1/link/start") return linkStart(env);
  if (method === "GET" && path === "/v1/auth/discord/start") return authStart(env, url);
  if (method === "GET" && path === "/v1/auth/discord/callback") return authCallback(env, url);
  if (method === "POST" && path === "/v1/link/poll") return linkPoll(env, request);

  const capeTex = path.match(/^\/v1\/capes\/texture\/([a-z_]+)\.png$/);
  if (method === "GET" && capeTex) return capeTexture(env, capeTex[1]);
  if (method === "GET" && path === "/v1/brand/logo.png") return brandLogo(env);

  // What the in-game mod asks for another player's cape. Public on purpose: it says only
  // whether a Minecraft id wears an ORPHIX cape, which is what everyone in the world sees
  // anyway.
  const capeLookup = path.match(/^\/v1\/capes\/([0-9a-fA-F]{32}|[0-9a-fA-F-]{36})$/);
  if (method === "GET" && capeLookup) return capeForMinecraft(env, capeLookup[1]);

  // Ely.by sign-in. The browser drives the first two; the launcher redeems the ticket.
  if (method === "GET" && path === "/v1/auth/ely/start") return elyStart(env, url);
  if (method === "GET" && path === "/v1/auth/ely/callback") return elyCallback(env, url);
  if (method === "POST" && path === "/v1/auth/ely/redeem") return elyRedeem(env, request);
  if (method === "POST" && path === "/v1/auth/ely/refresh") return elyRefresh(env, request);

  // Routes are matched before the session is checked, so an unknown path answers 404 rather
  // than 401 - a wrong URL is not an authorisation problem, and saying so saves a false trail
  // when something is misconfigured.
  const authed = new Set([
    "GET /v1/me",
    "POST /v1/logout",
    "POST /v1/me/member/refresh",
    "POST /v1/me/capes/claim",
    "POST /v1/me/capes/equip",
    "POST /v1/me/presence",
    "POST /v1/me/minecraft",
    "GET /v1/friends",
    "POST /v1/friends/request",
    "GET /v1/messages",
    "POST /v1/messages",
  ]);
  // Routes with an id in them are matched separately.
  const friendAction = path.match(/^\/v1\/friends\/([0-9]{5,25})(?:\/(accept|reject))?$/);
  if (!authed.has(`${method} ${path}`) && !friendAction)
    throw new HttpError(404, "No such ORPHIX endpoint.");

  const uid = await requireSession(env, request);

  if (friendAction) {
    const other = friendAction[1];
    const action = friendAction[2];
    if (method === "POST" && action === "accept") return acceptFriend(env, uid, other);
    if (method === "POST" && action === "reject") return rejectFriend(env, uid, other);
    if (method === "DELETE" && !action) return removeFriend(env, uid, other);
    throw new HttpError(404, "No such ORPHIX endpoint.");
  }

  if (method === "GET" && path === "/v1/friends") return friends(env, uid);
  if (method === "POST" && path === "/v1/friends/request") return requestFriend(env, request, uid);
  if (method === "GET" && path === "/v1/messages") return readMessages(env, url, uid);
  if (method === "POST" && path === "/v1/messages") return sendMessage(env, request, uid);
  if (method === "POST" && path === "/v1/me/minecraft") return setMinecraft(env, request, uid);

  if (method === "GET" && path === "/v1/me") return me(env, uid);
  if (method === "POST" && path === "/v1/logout") return logout(env, request);
  if (method === "POST" && path === "/v1/me/member/refresh")
    return json(200, { member: await refreshMember(env, uid) });
  if (method === "POST" && path === "/v1/me/capes/claim") return claim(env, request, uid);
  if (method === "POST" && path === "/v1/me/capes/equip") return equip(env, request, uid);
  // /v1/me/presence: the launcher calls this while it is open, and it is what makes a friend
  // show as online. Nothing else writes lastSeen, so without it everyone looks offline.
  const presenceBody = await readJson(request);
  const presenceUser = await getJson(env, uid);
  if (presenceUser) {
    presenceUser.lastSeen = Date.now();
    if (presenceBody.activity !== undefined) presenceUser.activity = presenceBody.activity;
    if (presenceBody.status !== undefined) presenceUser.status = presenceBody.status;
    await env.ORPHIX_KV.put(uid, JSON.stringify(presenceUser));
  }
  return json(200, { ok: true });
}

// ── Discord link ────────────────────────────────────────────────────────────

/** Starts a sign-in: the launcher opens the returned URL and then polls linkId. */
async function linkStart(env) {
  const linkId = token();
  const state = token();
  await env.ORPHIX_KV.put(`link:${linkId}`, JSON.stringify({ state, status: "pending" }),
    { expirationTtl: LINK_TTL_S });
  // The state is stored both ways so the callback can find the link from Discord's state.
  await env.ORPHIX_KV.put(`state:${state}`, linkId, { expirationTtl: LINK_TTL_S });
  return json(200, { linkId, url: `${env.PUBLIC_URL}/v1/auth/discord/start?link=${linkId}` });
}

/** Sends the browser to Discord's own authorisation page. */
async function authStart(env, url) {
  const linkId = url.searchParams.get("link") || "";
  const link = await getJson(env, `link:${linkId}`);
  if (!link || link.status !== "pending")
    return page(400, "This sign-in link expired",
      "Sign-in links are good for ten minutes. Press Connect Discord in the launcher to get "
      + "a fresh one.");

  const authorize = new URL(`${DISCORD_API.replace("/api/v10", "")}/oauth2/authorize`);
  authorize.searchParams.set("client_id", env.DISCORD_CLIENT_ID);
  authorize.searchParams.set("redirect_uri", `${env.PUBLIC_URL}/v1/auth/discord/callback`);
  authorize.searchParams.set("response_type", "code");
  // guilds.join is only requested so the bot may add the user to the server on request;
  // identify and guilds are what the cape check actually reads.
  authorize.searchParams.set("scope", "identify guilds guilds.join");
  authorize.searchParams.set("state", link.state);
  authorize.searchParams.set("prompt", "consent");

  return new Response(null, {
    status: 302,
    headers: { Location: authorize.toString(), "Cache-Control": "no-store" },
  });
}

/** Discord sends the user back here with a code. This is where the account is linked. */
async function authCallback(env, url) {
  const state = url.searchParams.get("state") || "";
  const code = url.searchParams.get("code");

  // The state is single use: claiming it here stops a replayed callback from linking again.
  const linkId = state ? await env.ORPHIX_KV.get(`state:${state}`) : null;
  if (!linkId)
    return page(400, "Sign-in could not be verified",
      "The link is invalid, already used or expired. Try again from ORPHIX Launcher.");
  await env.ORPHIX_KV.delete(`state:${state}`);

  const link = await getJson(env, `link:${linkId}`);
  if (!link)
    return page(400, "This sign-in link has expired", "Try again from ORPHIX Launcher.");

  if (!code) {
    await env.ORPHIX_KV.put(`link:${linkId}`, JSON.stringify({ ...link, status: "cancelled" }),
      { expirationTtl: LINK_TTL_S });
    return page(400, "Discord sign-in was cancelled",
      "Nothing was linked. Press Connect Discord in the launcher to try again.");
  }

  let tokens, discordUser, member;
  try {
    tokens = await exchangeCode(env, code);
    discordUser = await discordMe(tokens.access_token);
    member = await isMember(env, tokens.access_token);
  } catch (e) {
    return page(502, "Discord sign-in failed",
      "Discord did not complete the authorisation. Try again from ORPHIX Launcher.");
  }

  const uid = `u:${discordUser.id}`;
  const existing = (await getJson(env, uid)) || { capes: [], equipped: null };

  const user = {
    discordId: discordUser.id,
    username: discordUser.global_name || discordUser.username,
    avatar: discordUser.avatar,
    member,
    tokens,
    tokenExpiry: Date.now() + (tokens.expires_in || 604800) * 1000,
    capes: existing.capes || [],       // capes already granted are never taken away
    equipped: existing.equipped || null,
    mcUuid: existing.mcUuid || null,
    mcName: existing.mcName || null,
  };

  // The cape is granted by membership, not by the callback arriving.
  if (member && !user.capes.includes(AUTO_CAPE)) {
    user.capes.push(AUTO_CAPE);
    if (!user.equipped) user.equipped = AUTO_CAPE;
  }
  await env.ORPHIX_KV.put(uid, JSON.stringify(user));
  // A name index, so a friend request can find someone by the name they are shown as.
  // Rewritten on every link, which keeps it right when a Discord name changes.
  await env.ORPHIX_KV.put(`name:${user.username.toLowerCase()}`, user.discordId);

  const session = token();
  await env.ORPHIX_KV.put(`s:${session}`, uid, { expirationTtl: SESSION_TTL_S });
  await env.ORPHIX_KV.put(`link:${linkId}`,
    JSON.stringify({ ...link, status: "done", session }), { expirationTtl: LINK_TTL_S });

  const avatar = user.avatar
    ? `https://cdn.discordapp.com/avatars/${user.discordId}/${user.avatar}.png?size=128`
    : null;

  return page(200,
    member ? "Your cape is unlocked" : "Discord is connected",
    member
      ? `Welcome, ${user.username}. The ORPHIX cape is on your account and the launcher is `
        + "picking it up now."
      : `Welcome, ${user.username}. Join the ORPHIX Discord server to unlock the cape, then `
        + "press Refresh in the launcher.",
    {
      kind: "ok",
      avatar,
      // Only offer the invite when it is the thing standing in their way.
      action: member ? null : { href: env.DISCORD_INVITE_URL, label: "Join the Discord" },
    });
}

/** The launcher polls this until the browser half is finished. */
async function linkPoll(env, request) {
  const body = await readJson(request);
  const linkId = body.linkId || "";
  const link = await getJson(env, `link:${linkId}`);
  if (!link) return json(200, { status: "expired" });

  if (link.status === "done" && link.session) {
    // Handed out exactly once, so a stolen linkId cannot replay it.
    await env.ORPHIX_KV.put(`link:${linkId}`, JSON.stringify({ ...link, status: "delivered", session: null }),
      { expirationTtl: 60 });
    return json(200, { status: "done", token: link.session });
  }
  if (link.status === "pending") return json(200, { status: "pending" });
  return json(200, { status: "expired" });
}

// ── account ─────────────────────────────────────────────────────────────────

async function me(env, uid) {
  const u = await getJson(env, uid);
  if (!u) throw new HttpError(401, "Your Discord link expired. Connect Discord again.");

  const capes = Object.entries(CAPES).map(([id, name]) => ({
    id,
    name,
    owned: (u.capes || []).includes(id),
    textureUrl: `/v1/capes/texture/${id}.png`,
  }));

  return json(200, {
    discord: {
      id: u.discordId,
      username: u.username,
      avatarUrl: u.avatar
        ? `https://cdn.discordapp.com/avatars/${u.discordId}/${u.avatar}.png?size=128`
        : null,
    },
    member: !!u.member,
    inviteUrl: env.DISCORD_INVITE_URL,
    capes,
    equipped: u.equipped || null,
    minecraft: u.mcUuid ? { uuid: u.mcUuid, name: u.mcName, verified: true } : null,
  });
}

async function logout(env, request) {
  const bearer = bearerToken(request);
  if (bearer) await env.ORPHIX_KV.delete(`s:${bearer}`);
  return json(200, { ok: true });
}

/** Asks Discord again whether the user is in the ORPHIX server, refreshing the token first. */
async function refreshMember(env, uid) {
  const u = await getJson(env, uid);
  if (!u || !u.tokens) throw new HttpError(409, "Connect Discord again.");

  let tokens = u.tokens;
  if (Date.now() > u.tokenExpiry - 60_000) {
    try {
      tokens = await refreshTokens(env, tokens.refresh_token);
      u.tokens = tokens;
      u.tokenExpiry = Date.now() + (tokens.expires_in || 604800) * 1000;
    } catch (e) {
      throw new HttpError(409, "Your Discord authorization expired. Connect Discord again.");
    }
  }

  const member = await isMember(env, tokens.access_token);
  u.member = member;
  if (member && !(u.capes || []).includes(AUTO_CAPE)) {
    u.capes = [...(u.capes || []), AUTO_CAPE];
    if (!u.equipped) u.equipped = AUTO_CAPE;
  }
  await env.ORPHIX_KV.put(uid, JSON.stringify(u));
  return member;
}

async function claim(env, request, uid) {
  const body = await readJson(request);
  const cape = body.cape;
  if (!CAPES[cape]) throw new HttpError(400, "Unknown cape");

  // Checked live against Discord, so a cape is never granted on the client's say-so.
  if (!(await refreshMember(env, uid)))
    throw new HttpError(403, "Join the ORPHIX Discord server to claim this cape.");

  const u = await getJson(env, uid);
  if (!(u.capes || []).includes(cape)) u.capes = [...(u.capes || []), cape];
  if (!u.equipped) u.equipped = cape;
  await env.ORPHIX_KV.put(uid, JSON.stringify(u));
  return json(200, { ok: true, cape });
}

async function equip(env, request, uid) {
  const body = await readJson(request);
  const cape = body.cape === undefined || body.cape === null ? null : String(body.cape);
  const u = await getJson(env, uid);
  if (cape && !(u.capes || []).includes(cape))
    throw new HttpError(403, "You don't own this cape.");
  u.equipped = cape;
  await env.ORPHIX_KV.put(uid, JSON.stringify(u));
  return json(200, { ok: true, equipped: cape });
}

/** The ORPHIX logo, for the sign-in pages. Kept in KV so it is not inlined into the script. */
async function brandLogo(env) {
  const png = await env.ORPHIX_KV.get("brand:logo", "arrayBuffer");
  if (!png) throw new HttpError(404, "No logo uploaded.");
  return new Response(png, {
    headers: { "content-type": "image/png", "cache-control": "public, max-age=86400" },
  });
}

/** The cape image, kept in KV so it can be replaced without a redeploy. */
async function capeTexture(env, id) {
  if (!CAPES[id]) throw new HttpError(404, "Unknown cape");
  const png = await env.ORPHIX_KV.get(`cape:${id}`, "arrayBuffer");
  if (!png) throw new HttpError(404, "That cape has no texture uploaded yet.");
  return new Response(png, {
    headers: { "content-type": "image/png", "cache-control": "public, max-age=3600" },
  });
}

// ── Discord calls ───────────────────────────────────────────────────────────

async function exchangeCode(env, code) {
  return discordToken(env, {
    grant_type: "authorization_code",
    code,
    redirect_uri: `${env.PUBLIC_URL}/v1/auth/discord/callback`,
  });
}

async function refreshTokens(env, refreshToken) {
  return discordToken(env, { grant_type: "refresh_token", refresh_token: refreshToken });
}

/** The client secret is used only here, on the server side: it never reaches the launcher. */
async function discordToken(env, fields) {
  const form = new URLSearchParams({
    client_id: env.DISCORD_CLIENT_ID,
    client_secret: env.DISCORD_CLIENT_SECRET,
    ...fields,
  });
  const res = await fetch(`${DISCORD_API}/oauth2/token`, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: form,
  });
  if (!res.ok) throw new HttpError(502, "Discord refused the token exchange.");
  return res.json();
}

async function discordMe(accessToken) {
  const res = await fetch(`${DISCORD_API}/users/@me`, {
    headers: { authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) throw new HttpError(502, "Discord did not return the account.");
  return res.json();
}

/** True when the user is in the ORPHIX guild, read with their own token. */
async function isMember(env, accessToken) {
  const res = await fetch(`${DISCORD_API}/users/@me/guilds`, {
    headers: { authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) return false;
  const guilds = await res.json();
  return Array.isArray(guilds) && guilds.some((g) => g.id === env.DISCORD_GUILD_ID);
}



// -- Ely.by sign-in ----------------------------------------------------------
//
// The launcher never sees the Ely.by client secret or the OAuth code: the browser goes to
// Ely.by, Ely.by comes back here, and this exchanges the code. The launcher polls for the
// result with the session id it generated, so nothing has to be handed back through the
// browser and the player is never asked to open anything.
//
// Needs ELYBY_CLIENT_ID (var) and ELYBY_CLIENT_SECRET (secret). Without them the endpoints
// say so plainly rather than half-working.

const ELY_AUTHORIZE = "https://account.ely.by/oauth2/v1";
const ELY_TOKEN = "https://account.ely.by/api/oauth2/v1/token";
const ELY_INFO = "https://account.ely.by/api/account/v1/info";
const ELY_SCOPES = "account_info minecraft_server_session offline_access";

const ELY_STATE_TTL_S = 900;      // fifteen minutes to finish signing in
const ELY_TICKET_TTL_S = 120;     // the launcher redeems within two minutes

function elyConfigured(env) {
  return !!(env.ELYBY_CLIENT_ID && env.ELYBY_CLIENT_SECRET);
}

function elyRedirectUri(env) {
  return `${env.PUBLIC_URL}/v1/auth/ely/callback`;
}

/**
 * Begins a sign-in. The launcher opens this in the system browser with its own session id, so
 * two launchers signing in at once cannot be handed each other's account.
 */
async function elyStart(env, url) {
  if (!elyConfigured(env))
    return page(503, "Ely.by sign-in is not set up",
      "This ORPHIX backend has no Ely.by application configured yet. The launcher owner needs "
      + "to add ELYBY_CLIENT_ID and ELYBY_CLIENT_SECRET.");

  const session = (url.searchParams.get("session") || "").slice(0, 64);
  if (!session)
    return page(400, "Sign-in could not be started",
      "The launcher did not send a session id. Press Add Account again.");

  const state = token();
  await env.ORPHIX_KV.put(`ely:state:${state}`, JSON.stringify({ session, at: Date.now() }),
    { expirationTtl: ELY_STATE_TTL_S });

  const authorize = new URL(ELY_AUTHORIZE);
  authorize.searchParams.set("client_id", env.ELYBY_CLIENT_ID);
  authorize.searchParams.set("redirect_uri", elyRedirectUri(env));
  authorize.searchParams.set("response_type", "code");
  // account_email is deliberately not requested: ORPHIX has no use for the address.
  authorize.searchParams.set("scope", ELY_SCOPES);
  authorize.searchParams.set("state", state);
  authorize.searchParams.set("prompt", "select_account");

  return new Response(null, {
    status: 302,
    headers: { Location: authorize.toString(), "Cache-Control": "no-store" },
  });
}

/** Ely.by sends the user back here. This is where the code becomes an account. */
async function elyCallback(env, url) {
  if (!elyConfigured(env))
    return page(503, "Ely.by sign-in is not set up",
      "This ORPHIX backend has no Ely.by application configured.");

  const error = url.searchParams.get("error");
  const state = url.searchParams.get("state") || "";
  const code = url.searchParams.get("code");

  // Single use: claiming the state here is what stops a replayed callback.
  const raw = state ? await env.ORPHIX_KV.get(`ely:state:${state}`) : null;
  if (!raw)
    return page(400, "Sign-in could not be verified",
      "That link is invalid, already used or expired. Start again from ORPHIX Launcher.");
  await env.ORPHIX_KV.delete(`ely:state:${state}`);

  const pending = JSON.parse(raw);

  if (error) {
    const denied = error === "access_denied";
    return page(400, denied ? "Authorization was declined" : "Ely.by reported an error",
      denied
        ? "ORPHIX was not given access to the account. Nothing was linked."
        : `Ely.by returned "${error}". Try again from ORPHIX Launcher.`);
  }
  if (!code)
    return page(400, "Sign-in was cancelled",
      "Ely.by did not return an authorization code. Nothing was linked.");

  let tokens, info;
  try {
    tokens = await elyExchange(env, code);
    info = await elyAccountInfo(tokens.access_token);
  } catch (e) {
    return page(502, "Ely.by sign-in failed",
      e instanceof HttpError ? e.message
        : "The account could not be verified with Ely.by. Try again from ORPHIX Launcher.");
  }

  // Verified before anything is declared successful.
  if (!info || !info.uuid || !info.username)
    return page(502, "Ely.by returned an incomplete account",
      "The account has no Minecraft profile attached. Check the account on ely.by and try again.");

  // Keyed by the session the launcher is already polling, so the browser never has to hand
  // anything back. The launcher asked first, so it is the only thing that can collect it.
  await env.ORPHIX_KV.put(`ely:done:${pending.session}`, JSON.stringify({
    account: {
      id: info.id,
      uuid: info.uuid,
      username: info.username,
      profileLink: info.profileLink || `https://ely.by/u${info.id}`,
      registeredAt: info.registeredAt || null,
    },
    tokens: {
      access_token: tokens.access_token,
      refresh_token: tokens.refresh_token || null,
      expires_in: tokens.expires_in || 0,
    },
  }), { expirationTtl: ELY_TICKET_TTL_S });

  return page(200, "Ely.by is connected",
    `Signed in as ${info.username}. ORPHIX Launcher is picking the account up now.`,
    { kind: "ok" });
}

/**
 * The launcher polls this while the browser half is running, exactly as the Discord link
 * does. Nothing has to be handed back through the browser, so the player never sees a
 * "open in ORPHIX Launcher" prompt.
 *
 * <p>The session is the launcher's own secret, generated per sign-in, so only the window that
 * started this can collect the account. The result is released once and then deleted.
 */
async function elyRedeem(env, request) {
  const body = await readJson(request);
  const session = (body.session || "").toString();
  if (!session) throw new HttpError(400, "Send the session.");

  const key = `ely:done:${session}`;
  const raw = await env.ORPHIX_KV.get(key);
  if (!raw) return json(200, { status: "pending" });

  await env.ORPHIX_KV.delete(key);   // handed out once
  const held = JSON.parse(raw);
  return json(200, { status: "done", account: held.account, tokens: held.tokens });
}

/** Refreshes an Ely.by access token. The secret stays here. */
async function elyRefresh(env, request) {
  const body = await readJson(request);
  const refreshToken = (body.refresh_token || "").toString();
  if (!refreshToken) throw new HttpError(400, "No refresh token was sent.");
  if (!elyConfigured(env)) throw new HttpError(503, "Ely.by sign-in is not set up.");

  const form = new URLSearchParams({
    client_id: env.ELYBY_CLIENT_ID,
    client_secret: env.ELYBY_CLIENT_SECRET,
    grant_type: "refresh_token",
    refresh_token: refreshToken,
    scope: ELY_SCOPES,
  });
  const res = await fetch(ELY_TOKEN, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: form,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    // A revoked or expired refresh token is the user's problem to fix by signing in again.
    throw new HttpError(401, data.error_description
      || "Your Ely.by session has expired. Sign in to Ely.by again.");
  }
  return json(200, {
    access_token: data.access_token,
    refresh_token: data.refresh_token || refreshToken,
    expires_in: data.expires_in || 0,
  });
}

async function elyExchange(env, code) {
  const form = new URLSearchParams({
    client_id: env.ELYBY_CLIENT_ID,
    client_secret: env.ELYBY_CLIENT_SECRET,
    redirect_uri: elyRedirectUri(env),
    grant_type: "authorization_code",
    code,
  });
  const res = await fetch(ELY_TOKEN, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: form,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok || !data.access_token)
    throw new HttpError(502, data.error_description || "Ely.by refused the token exchange.");
  return data;
}

async function elyAccountInfo(accessToken) {
  const res = await fetch(ELY_INFO, { headers: { authorization: `Bearer ${accessToken}` } });
  if (!res.ok) throw new HttpError(502, "Ely.by did not return the account details.");
  return res.json();
}


// -- Minecraft identity -----------------------------------------------------
//
// A cape is owned by an ORPHIX account, but the game only knows a Minecraft id. These two
// keep the mapping, so the mod can ask "does this player wear a cape" without knowing
// anything about Discord.

const HEX32 = /^[0-9a-f]{32}$/;

function normaliseUuid(raw) {
  const hex = String(raw || "").replace(/-/g, "").toLowerCase();
  return HEX32.test(hex) ? hex : null;
}

/**
 * Records which Minecraft profile the signed-in account plays as.
 *
 * <p>The launcher sends this for the account it is about to launch. It is trusted only as far
 * as it needs to be: the worst a wrong id can do is show an ORPHIX cape on a player who has
 * not earned one, and a second account claiming the same id takes it over rather than sharing.
 */
async function setMinecraft(env, request, uid) {
  const body = await readJson(request);
  const hex = normaliseUuid(body.uuid);
  const name = String(body.name || "").slice(0, 32);
  if (!hex) throw new HttpError(400, "That is not a Minecraft UUID.");

  const u = await getJson(env, uid);
  if (!u) throw new HttpError(401, "Your Discord link expired. Connect Discord again.");

  // Let go of a previous id, so an account that switches profiles does not keep the old one.
  if (u.mcUuid && u.mcUuid !== hex) await env.ORPHIX_KV.delete(`mc:${u.mcUuid}`);

  u.mcUuid = hex;
  u.mcName = name || u.mcName || null;
  await env.ORPHIX_KV.put(uid, JSON.stringify(u));
  await env.ORPHIX_KV.put(`mc:${hex}`, u.discordId);

  return json(200, { ok: true, uuid: hex, name: u.mcName });
}

/** The cape a Minecraft player wears, in the shape the mod parses. */
async function capeForMinecraft(env, raw) {
  const hex = normaliseUuid(raw);
  if (!hex) return json(200, { cape: null, orphix: false });

  const discordId = await env.ORPHIX_KV.get(`mc:${hex}`);
  if (!discordId) return json(200, { cape: null, orphix: false });

  const u = await getJson(env, `u:${discordId}`);
  if (!u) return json(200, { cape: null, orphix: false });

  // Equipped is what is worn; owning a cape is not the same as wearing it.
  const equipped = u.equipped && (u.capes || []).includes(u.equipped) ? u.equipped : null;
  return json(200, { cape: equipped, orphix: true });
}

// -- friends ----------------------------------------------------------------
//
// A friendship is stored once per side, so each user's own record is enough to list their
// friends without scanning anyone else's. An invitation is "outgoing" on the sender's record
// and "incoming" on the receiver's; accepting rewrites both to "friend".

/** The shape the launcher parses: id, username, avatarUrl, online, status, activity. */
async function publicUser(env, discordId) {
  const u = await getJson(env, `u:${discordId}`);
  if (!u) return null;
  const lastSeen = u.lastSeen || 0;
  return {
    id: u.discordId,
    username: u.username,
    avatarUrl: u.avatar
      ? `https://cdn.discordapp.com/avatars/${u.discordId}/${u.avatar}.png?size=128`
      : null,
    online: Date.now() - lastSeen < 2 * 60_000,
    status: u.status || null,
    activity: u.activity || null,
  };
}

async function friends(env, uid) {
  const u = await getJson(env, uid);
  if (!u) throw new HttpError(401, "Your Discord link expired. Connect Discord again.");
  const rel = u.friends || {};

  const buckets = { friends: [], incoming: [], outgoing: [] };
  for (const [otherId, state] of Object.entries(rel)) {
    const p = await publicUser(env, otherId);
    if (!p) continue;
    if (state === "friend") buckets.friends.push(p);
    else if (state === "incoming") buckets.incoming.push(p);
    else if (state === "outgoing") buckets.outgoing.push(p);
  }
  return json(200, buckets);
}

/** Finds a user by their ORPHIX (Discord) username. */
async function findByUsername(env, username) {
  const id = await env.ORPHIX_KV.get(`name:${username.toLowerCase()}`);
  return id ? getJson(env, `u:${id}`) : null;
}

async function requestFriend(env, request, uid) {
  const body = await readJson(request);
  const username = (body.username || "").trim();
  if (!username) throw new HttpError(400, "Enter a username.");

  const me = await getJson(env, uid);
  const them = await findByUsername(env, username);
  if (!them)
    throw new HttpError(404, "No ORPHIX user with that name. They need to connect Discord first.");
  if (them.discordId === me.discordId)
    throw new HttpError(400, "You cannot add yourself.");

  const existing = (me.friends || {})[them.discordId];
  if (existing === "friend") throw new HttpError(409, "You are already friends.");
  if (existing === "outgoing") throw new HttpError(409, "You already sent them a request.");

  // They asked first: accept instead of sending a second invitation back.
  if (existing === "incoming") return acceptFriend(env, uid, them.discordId);

  await setRelation(env, me, them.discordId, "outgoing");
  await setRelation(env, them, me.discordId, "incoming");
  return json(200, { ok: true });
}

async function acceptFriend(env, uid, otherId) {
  const me = await getJson(env, uid);
  const them = await getJson(env, `u:${otherId}`);
  if (!them) throw new HttpError(404, "That user no longer exists.");
  if ((me.friends || {})[otherId] !== "incoming")
    throw new HttpError(409, "There is no request from them to accept.");

  await setRelation(env, me, otherId, "friend");
  await setRelation(env, them, me.discordId, "friend");
  return json(200, { ok: true });
}

async function rejectFriend(env, uid, otherId) {
  return dropRelation(env, uid, otherId);
}

async function removeFriend(env, uid, otherId) {
  return dropRelation(env, uid, otherId);
}

/** Removes the link from both sides, so neither is left with a half-friendship. */
async function dropRelation(env, uid, otherId) {
  const me = await getJson(env, uid);
  const them = await getJson(env, `u:${otherId}`);
  await setRelation(env, me, otherId, null);
  if (them) await setRelation(env, them, me.discordId, null);
  return json(200, { ok: true });
}

async function setRelation(env, user, otherId, state) {
  user.friends = user.friends || {};
  if (state === null) delete user.friends[otherId];
  else user.friends[otherId] = state;
  await env.ORPHIX_KV.put(`u:${user.discordId}`, JSON.stringify(user));
}

// -- messages ---------------------------------------------------------------
//
// One conversation per pair, keyed by the two ids in a fixed order so both sides read and
// write the same list. Only the last MAX_MESSAGES are kept: this is launcher chat, not an
// archive, and KV values have a size limit.

const MAX_MESSAGES = 200;
const MAX_TEXT = 1000;

function conversationKey(a, b) {
  return `dm:${[a, b].sort().join(":")}`;
}

/** Both sides must be friends before either can read or write the conversation. */
async function requireFriend(env, uid, otherId) {
  const me = await getJson(env, uid);
  if (!me) throw new HttpError(401, "Your Discord link expired. Connect Discord again.");
  if ((me.friends || {})[otherId] !== "friend")
    throw new HttpError(403, "You can only message people on your friends list.");
  return me;
}

async function readMessages(env, url, uid) {
  const other = url.searchParams.get("with") || "";
  if (!other) throw new HttpError(400, "Say which conversation to read.");
  const me = await requireFriend(env, uid, other);

  const since = Number(url.searchParams.get("since") || 0);
  const all = (await getJson(env, conversationKey(me.discordId, other))) || [];
  const messages = since > 0 ? all.filter((m) => m.at > since) : all;
  return json(200, { messages });
}

async function sendMessage(env, request, uid) {
  const body = await readJson(request);
  const other = (body.to || "").trim();
  let text = (body.text || "").toString();

  if (!other) throw new HttpError(400, "Say who the message is for.");
  text = text.replace(/\s+$/, "");
  if (!text) throw new HttpError(400, "The message is empty.");
  if (text.length > MAX_TEXT) text = text.slice(0, MAX_TEXT);

  const me = await requireFriend(env, uid, other);

  const key = conversationKey(me.discordId, other);
  const all = (await getJson(env, key)) || [];
  const message = { id: token().slice(0, 12), from: me.discordId, text, at: Date.now() };
  all.push(message);

  // Keep the tail only; an unbounded list would eventually exceed what KV stores.
  const trimmed = all.length > MAX_MESSAGES ? all.slice(all.length - MAX_MESSAGES) : all;
  await env.ORPHIX_KV.put(key, JSON.stringify(trimmed));
  return json(200, { ok: true, message });
}

// -- helpers ----------------------------------------------------------------

class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

async function requireSession(env, request) {
  const bearer = bearerToken(request);
  if (!bearer) throw new HttpError(401, "Connect Discord first.");
  const uid = await env.ORPHIX_KV.get(`s:${bearer}`);
  if (!uid) throw new HttpError(401, "Your Discord link expired. Connect Discord again.");
  return uid;
}

function bearerToken(request) {
  const h = request.headers.get("authorization") || "";
  return h.startsWith("Bearer ") ? h.slice(7) : null;
}

async function getJson(env, key) {
  const raw = await env.ORPHIX_KV.get(key);
  if (!raw) return null;
  try {
    return JSON.parse(raw);
  } catch {
    return null;
  }
}

async function readJson(request) {
  try {
    const text = await request.text();
    return text ? JSON.parse(text) : {};
  } catch {
    return {};
  }
}

function token() {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return btoa(String.fromCharCode(...bytes))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function json(status, body) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json", "cache-control": "no-store" },
  });
}

/**
 * The page the user lands on in their browser after Discord sends them back.
 *
 * <p>It is the only part of ORPHIX a player sees outside the launcher, so it borrows the
 * launcher's own modal language: a dark panel on a violet border with an accent bar across the
 * top. Everything but the logo and avatar is inline, so the page is painted on arrival rather
 * than after a round trip for a stylesheet.
 *
 * @param opts.kind   "ok" draws a check, "wait" keeps the spinner turning, else an error
 * @param opts.avatar optional avatar URL, shown on the badge so the right account is obvious
 * @param opts.action optional {href, label} for a link under the message
 */
function page(status, title, message, opts) {
  const o = typeof opts === "string" ? { kind: opts } : (opts || {});
  const esc = (t) => String(t).replace(/[&<>"]/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));

  const state = o.kind || (status === 200 ? "ok" : "error");
  const ok = state === "ok";
  const accent = ok || state === "wait" ? "#8b5cf6" : "#ef5f6b";
  const accentSoft = ok || state === "wait" ? "139,92,246" : "239,95,107";

  const glyph = ok
    ? '<path class="glyph" d="M16 27.5l7.5 7.5L37 20"/>'
    : '<path class="glyph" d="M19 19l14 14M33 19L19 33"/>';

  // The avatar sits inside the ring, so the badge says which account was linked, not just
  // that something succeeded.
  const portrait = o.avatar
    ? `<img class="avatar" src="${esc(o.avatar)}" alt="" onerror="this.remove()">`
    : "";

  const badge = state === "wait"
    ? '<div class="spinner"></div>'
    : `<svg class="mark" viewBox="0 0 52 52" aria-hidden="true">
         <circle class="track" cx="26" cy="26" r="24"/>
         <circle class="sweep" cx="26" cy="26" r="24"/>
         ${glyph}
       </svg>${portrait}`;

  const action = o.action
    ? `<a class="action" href="${esc(o.action.href)}">${esc(o.action.label)}</a>`
    : "";

  // Kept for any page that genuinely needs to send the browser on; the sign-in pages do not,
  // because the launcher collects the result itself.
  const bounce = o.redirect
    ? `<meta http-equiv="refresh" content="1;url=${esc(o.redirect)}">`
    : "";

  return new Response(
`<!DOCTYPE html>
<html lang="en"><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="dark">
<meta name="robots" content="noindex">
${bounce}
<title>${esc(title)} &middot; ORPHIX</title>
<style>
  *,*::before,*::after{box-sizing:border-box}
  :root{
    --bg:#0c0c10; --panel:#141419; --panel-2:#101015;
    --line:#242430; --violet:#56359a;
    --text:#e8e8ec; --muted:#8b8b9a; --faint:#63636f;
    --accent:${accent}; --accent-rgb:${accentSoft};
    --ease:cubic-bezier(.22,.78,.3,1);
  }
  html,body{height:100%}
  body{
    margin:0;display:grid;place-items:center;padding:clamp(1rem,5vw,2.5rem);
    background:var(--bg);color:var(--text);
    font-family:"Inter","Segoe UI",system-ui,-apple-system,sans-serif;
    font-feature-settings:"cv05","ss01";
    -webkit-font-smoothing:antialiased;text-rendering:optimizeLegibility;
    overflow:hidden;
  }

  /* Two slow violet washes and a fine grain, so the backdrop has depth without a picture. */
  .bg{position:fixed;inset:-25%;z-index:0;pointer-events:none;
      background:
        radial-gradient(38rem 30rem at 50% -8%, rgba(var(--accent-rgb),.16), transparent 60%),
        radial-gradient(30rem 26rem at 86% 104%, rgba(86,53,154,.14), transparent 58%);
      animation:drift 26s var(--ease) infinite alternate}
  .grain{position:fixed;inset:0;z-index:0;pointer-events:none;opacity:.035;
     background-image:url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='120' height='120'%3E%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='.85' numOctaves='3'/%3E%3C/filter%3E%3Crect width='120' height='120' filter='url(%23n)'/%3E%3C/svg%3E")}
  @keyframes drift{from{transform:translate3d(-1.2%,-.8%,0)}to{transform:translate3d(1.2%,1.2%,0) scale(1.05)}}

  .card{
    position:relative;z-index:1;width:min(25.5rem,100%);
    padding:2.5rem 2.25rem 2rem;text-align:center;overflow:hidden;
    background:linear-gradient(170deg,var(--panel) 0%,var(--panel-2) 100%);
    border:1px solid var(--line);border-radius:16px;
    box-shadow:
      0 1px 0 0 rgba(255,255,255,.04) inset,
      0 32px 64px -32px rgba(0,0,0,.9),
      0 0 0 1px rgba(var(--accent-rgb),.06);
    animation:rise .55s var(--ease) both;
  }
  /* The accent bar the launcher's own panels wear. */
  .card::before{content:"";position:absolute;top:0;left:50%;transform:translateX(-50%);
    width:40%;height:2px;border-radius:0 0 2px 2px;
    background:linear-gradient(90deg,transparent,var(--accent),transparent);
    animation:fade .6s .2s ease both}
  @keyframes rise{from{opacity:0;transform:translateY(16px) scale(.98)}to{opacity:1;transform:none}}
  @keyframes fade{from{opacity:0}to{opacity:1}}

  .brand{height:1.75rem;width:auto;max-width:60%;object-fit:contain;
         margin:0 auto 2.25rem;display:block;animation:fade .5s .08s ease both}
  .wordmark{margin:0 0 2.25rem;font-size:.82rem;font-weight:600;
            letter-spacing:.42em;padding-left:.42em;color:var(--muted);
            animation:fade .5s .08s ease both}

  .badge{position:relative;width:4.75rem;height:4.75rem;margin:0 auto 1.75rem}
  .badge::after{content:"";position:absolute;inset:-28%;border-radius:50%;z-index:-1;
    background:radial-gradient(circle,rgba(var(--accent-rgb),.22),transparent 68%);
    animation:fade .7s .5s ease both}

  .mark{width:100%;height:100%;overflow:visible;transform:rotate(-90deg)}
  .track{fill:none;stroke:rgba(var(--accent-rgb),.15);stroke-width:2}
  .sweep{fill:none;stroke:var(--accent);stroke-width:2;stroke-linecap:round;
    stroke-dasharray:151;stroke-dashoffset:151;
    animation:draw .8s .15s var(--ease) forwards}
  .glyph{fill:none;stroke:var(--accent);stroke-width:3.4;
    stroke-linecap:round;stroke-linejoin:round;transform-origin:center;
    transform:rotate(90deg);
    stroke-dasharray:46;stroke-dashoffset:46;
    animation:draw .45s .62s var(--ease) forwards}
  @keyframes draw{to{stroke-dashoffset:0}}

  .avatar{position:absolute;inset:18%;width:64%;height:64%;border-radius:50%;
    object-fit:cover;opacity:0;animation:pop .5s .75s var(--ease) both}
  @keyframes pop{from{opacity:0;transform:scale(.82)}to{opacity:1;transform:none}}

  .spinner{width:100%;height:100%;border-radius:50%;
    border:2.5px solid rgba(var(--accent-rgb),.14);border-top-color:var(--accent);
    animation:spin .9s linear infinite}
  @keyframes spin{to{transform:rotate(360deg)}}

  h1{margin:0 0 .55rem;font-size:1.22rem;font-weight:600;letter-spacing:-.015em;
     animation:fade .5s .3s ease both}
  .msg{margin:0;color:var(--muted);font-size:.9rem;line-height:1.68;
       max-width:21rem;margin-inline:auto;animation:fade .5s .4s ease both}

  .action{display:inline-block;margin-top:1.5rem;padding:.6rem 1.4rem;
    font-size:.85rem;font-weight:600;text-decoration:none;color:#fff;
    background:linear-gradient(180deg,var(--accent),var(--violet));
    border-radius:9px;box-shadow:0 6px 18px -8px rgba(var(--accent-rgb),.75);
    transition:transform .18s var(--ease),box-shadow .18s var(--ease);
    animation:fade .5s .5s ease both}
  .action:hover{transform:translateY(-1px);box-shadow:0 10px 24px -8px rgba(var(--accent-rgb),.9)}

  .hint{margin:1.9rem -2.25rem -2rem;padding:.95rem 2.25rem;
    border-top:1px solid var(--line);background:rgba(0,0,0,.22);
    color:var(--faint);font-size:.765rem;letter-spacing:.01em;
    animation:fade .5s .55s ease both}

  @media (max-width:26rem){
    .card{padding:2rem 1.5rem 1.6rem;border-radius:14px}
    .hint{margin:1.6rem -1.5rem -1.6rem;padding:.9rem 1.5rem}
  }
  @media (prefers-reduced-motion:reduce){
    *{animation-duration:.01ms !important;animation-iteration-count:1 !important;
      transition-duration:.01ms !important}
    .sweep,.glyph{stroke-dashoffset:0}
  }
</style></head>
<body>
  <div class="bg"></div><div class="grain"></div>
  <main class="card">
    <p class="wordmark" id="wordmark">ORPHIX</p>
    <img class="brand" src="/v1/brand/logo.png" alt="ORPHIX" hidden
         onload="this.hidden=false;var w=document.getElementById('wordmark');if(w)w.remove()">
    <div class="badge">${badge}</div>
    <h1>${esc(title)}</h1>
    <p class="msg">${esc(message)}</p>
    ${action}
    <p class="hint">You can close this tab &mdash; ORPHIX Launcher takes it from here.</p>
  </main>
</body></html>`,
    { status, headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } }
  );
}
