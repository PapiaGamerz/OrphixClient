package com.orphix.backend;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** SQLite storage. One connection, all methods synchronized; every query is parameterized. */
public final class Db implements AutoCloseable {

    public record User(long id, String discordId, String username, String avatar, boolean member,
                       String discordTokens, String mcUuid, String mcName, boolean showOnline,
                       long lastSeen, String activity, String equipped) {}

    public record Link(String linkId, String state, long created, Long userId, String sessionToken, String status) {}

    public record FriendRow(User other, String status, boolean incoming) {}

    private final Connection c;

    public Db(String path) throws SQLException {
        // SQLite will not create the directory it is asked to put the file in, and a fresh
        // host has no /var/lib/orphix yet, so the first start would die on a path that the
        // operator did create in the config. Make it rather than fail on it.
        try {
            java.nio.file.Path parent = java.nio.file.Path.of(path).toAbsolutePath().getParent();
            if (parent != null) java.nio.file.Files.createDirectories(parent);
        } catch (Exception e) {
            throw new SQLException("Could not create the directory for the database at " + path
                + ": " + e.getMessage(), e);
        }
        c = DriverManager.getConnection("jdbc:sqlite:" + path);
        try (Statement s = c.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA foreign_keys=ON");
            s.execute("""
                CREATE TABLE IF NOT EXISTS users(
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  discord_id TEXT NOT NULL UNIQUE,
                  username TEXT NOT NULL,
                  username_lc TEXT NOT NULL,
                  avatar TEXT,
                  member INTEGER NOT NULL DEFAULT 0,
                  discord_tokens TEXT,
                  mc_uuid TEXT UNIQUE,
                  mc_name TEXT,
                  show_online INTEGER NOT NULL DEFAULT 1,
                  last_seen INTEGER NOT NULL DEFAULT 0,
                  activity TEXT,
                  equipped TEXT,
                  created INTEGER NOT NULL)""");
            s.execute("CREATE INDEX IF NOT EXISTS users_name ON users(username_lc)");
            s.execute("""
                CREATE TABLE IF NOT EXISTS sessions(
                  token_hash TEXT PRIMARY KEY,
                  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                  created INTEGER NOT NULL)""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS links(
                  link_id TEXT PRIMARY KEY,
                  state TEXT NOT NULL UNIQUE,
                  created INTEGER NOT NULL,
                  user_id INTEGER,
                  session_token TEXT,
                  status TEXT NOT NULL)""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS capes_owned(
                  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                  cape_id TEXT NOT NULL,
                  granted INTEGER NOT NULL,
                  PRIMARY KEY(user_id, cape_id))""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS friends(
                  a INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                  b INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                  requester INTEGER NOT NULL,
                  status TEXT NOT NULL,
                  created INTEGER NOT NULL,
                  PRIMARY KEY(a, b), CHECK(a < b))""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS mc_challenges(
                  server_id TEXT PRIMARY KEY,
                  user_id INTEGER NOT NULL,
                  created INTEGER NOT NULL)""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS nova_skins(
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                  slot INTEGER NOT NULL DEFAULT 0,
                  skin_data BLOB NOT NULL,
                  premium INTEGER NOT NULL DEFAULT 0,
                  created INTEGER NOT NULL,
                  UNIQUE(user_id, slot))""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS redeem_codes(
                  code TEXT PRIMARY KEY,
                  type TEXT NOT NULL,
                  created_by TEXT,
                  redeemed_by INTEGER REFERENCES users(id),
                  redeemed_at INTEGER,
                  created INTEGER NOT NULL)""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS admins(
                  username TEXT PRIMARY KEY,
                  password_hash TEXT NOT NULL,
                  created INTEGER NOT NULL)""");
        }
    }

    @Override public synchronized void close() throws SQLException { c.close(); }

    // ── users ─────────────────────────────────────────────────────────────

    public synchronized long upsertDiscordUser(String discordId, String username, String avatar,
                                               String encTokens, boolean member) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("""
                INSERT INTO users(discord_id, username, username_lc, avatar, discord_tokens, member, created)
                VALUES(?,?,?,?,?,?,?)
                ON CONFLICT(discord_id) DO UPDATE SET username=excluded.username, username_lc=excluded.username_lc,
                  avatar=excluded.avatar, discord_tokens=excluded.discord_tokens, member=excluded.member""")) {
            p.setString(1, discordId);
            p.setString(2, username);
            p.setString(3, username.toLowerCase());
            p.setString(4, avatar);
            p.setString(5, encTokens);
            p.setInt(6, member ? 1 : 0);
            p.setLong(7, System.currentTimeMillis());
            p.executeUpdate();
        }
        try (PreparedStatement p = c.prepareStatement("SELECT id FROM users WHERE discord_id=?")) {
            p.setString(1, discordId);
            try (ResultSet r = p.executeQuery()) { r.next(); return r.getLong(1); }
        }
    }

    public synchronized User user(long id) throws SQLException {
        return one("SELECT * FROM users WHERE id=?", id);
    }

    public synchronized User userByName(String username) throws SQLException {
        return one("SELECT * FROM users WHERE username_lc=?", username.toLowerCase());
    }

    public synchronized User userByMcUuid(String uuid) throws SQLException {
        return one("SELECT * FROM users WHERE mc_uuid=?", uuid);
    }

    public synchronized void setMember(long id, boolean member, String encTokens) throws SQLException {
        exec("UPDATE users SET member=?, discord_tokens=COALESCE(?, discord_tokens) WHERE id=?", member ? 1 : 0, encTokens, id);
    }

    public synchronized void setEquipped(long id, String cape) throws SQLException {
        exec("UPDATE users SET equipped=? WHERE id=?", cape, id);
    }

    /** Links a verified Minecraft UUID; it is removed from any other ORPHIX account first. */
    public synchronized void linkMinecraft(long id, String uuid, String name) throws SQLException {
        exec("UPDATE users SET mc_uuid=NULL, mc_name=NULL WHERE mc_uuid=? AND id<>?", uuid, id);
        exec("UPDATE users SET mc_uuid=?, mc_name=? WHERE id=?", uuid, name, id);
    }

    public synchronized void presence(long id, boolean visible, String activity) throws SQLException {
        exec("UPDATE users SET last_seen=?, show_online=?, activity=? WHERE id=?",
            System.currentTimeMillis(), visible ? 1 : 0, activity, id);
    }

    // ── sessions ──────────────────────────────────────────────────────────

    public synchronized void createSession(String tokenHash, long userId) throws SQLException {
        exec("INSERT INTO sessions(token_hash, user_id, created) VALUES(?,?,?)", tokenHash, userId, System.currentTimeMillis());
    }

    public synchronized Long sessionUser(String tokenHash) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT user_id FROM sessions WHERE token_hash=?")) {
            p.setString(1, tokenHash);
            try (ResultSet r = p.executeQuery()) { return r.next() ? r.getLong(1) : null; }
        }
    }

    public synchronized void deleteSession(String tokenHash) throws SQLException {
        exec("DELETE FROM sessions WHERE token_hash=?", tokenHash);
    }

    // ── OAuth links ───────────────────────────────────────────────────────

    public synchronized void createLink(String linkId, String state) throws SQLException {
        exec("INSERT INTO links(link_id, state, created, status) VALUES(?,?,?, 'pending')", linkId, state, System.currentTimeMillis());
    }

    public synchronized Link linkById(String linkId) throws SQLException {
        return link("SELECT * FROM links WHERE link_id=?", linkId);
    }

    /** Atomically claims a pending link by its OAuth state; null if unknown, used or expired. */
    public synchronized Link claimState(String state, long maxAgeMs) throws SQLException {
        Link l = link("SELECT * FROM links WHERE state=?", state);
        if (l == null || !"pending".equals(l.status()) || System.currentTimeMillis() - l.created() > maxAgeMs) return null;
        exec("UPDATE links SET status='authorizing' WHERE link_id=? AND status='pending'", l.linkId());
        return l;
    }

    public synchronized void completeLink(String linkId, long userId, String encSessionToken) throws SQLException {
        exec("UPDATE links SET status='done', user_id=?, session_token=? WHERE link_id=?", userId, encSessionToken, linkId);
    }

    public synchronized void finishLink(String linkId, String status) throws SQLException {
        exec("UPDATE links SET status=?, session_token=NULL WHERE link_id=?", status, linkId);
    }

    public synchronized void purgeLinks(long olderThanMs) throws SQLException {
        exec("DELETE FROM links WHERE created < ?", System.currentTimeMillis() - olderThanMs);
        exec("DELETE FROM mc_challenges WHERE created < ?", System.currentTimeMillis() - olderThanMs);
    }

    // ── capes ─────────────────────────────────────────────────────────────

    public synchronized void grantCape(long userId, String capeId) throws SQLException {
        exec("INSERT OR IGNORE INTO capes_owned(user_id, cape_id, granted) VALUES(?,?,?)", userId, capeId, System.currentTimeMillis());
    }

    public synchronized boolean ownsCape(long userId, String capeId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT 1 FROM capes_owned WHERE user_id=? AND cape_id=?")) {
            p.setLong(1, userId);
            p.setString(2, capeId);
            try (ResultSet r = p.executeQuery()) { return r.next(); }
        }
    }

    // ── Minecraft challenges ──────────────────────────────────────────────

    public synchronized void createChallenge(String serverId, long userId) throws SQLException {
        exec("INSERT INTO mc_challenges(server_id, user_id, created) VALUES(?,?,?)", serverId, userId, System.currentTimeMillis());
    }

    /** One-time: returns true and deletes it when the challenge belongs to the user and is fresh. */
    public synchronized boolean consumeChallenge(String serverId, long userId, long maxAgeMs) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT user_id, created FROM mc_challenges WHERE server_id=?")) {
            p.setString(1, serverId);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return false;
                boolean ok = r.getLong(1) == userId && System.currentTimeMillis() - r.getLong(2) <= maxAgeMs;
                exec("DELETE FROM mc_challenges WHERE server_id=?", serverId);
                return ok;
            }
        }
    }

    // ── friends ───────────────────────────────────────────────────────────

    /** Returns "pending", "accepted" or null for the pair. */
    public synchronized String friendStatus(long x, long y) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT status FROM friends WHERE a=? AND b=?")) {
            p.setLong(1, Math.min(x, y));
            p.setLong(2, Math.max(x, y));
            try (ResultSet r = p.executeQuery()) { return r.next() ? r.getString(1) : null; }
        }
    }

    public synchronized long friendRequester(long x, long y) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT requester FROM friends WHERE a=? AND b=?")) {
            p.setLong(1, Math.min(x, y));
            p.setLong(2, Math.max(x, y));
            try (ResultSet r = p.executeQuery()) { return r.next() ? r.getLong(1) : -1; }
        }
    }

    public synchronized void requestFriend(long from, long to) throws SQLException {
        exec("INSERT INTO friends(a, b, requester, status, created) VALUES(?,?,?, 'pending', ?)",
            Math.min(from, to), Math.max(from, to), from, System.currentTimeMillis());
    }

    public synchronized void acceptFriend(long x, long y) throws SQLException {
        exec("UPDATE friends SET status='accepted' WHERE a=? AND b=?", Math.min(x, y), Math.max(x, y));
    }

    public synchronized void deleteFriend(long x, long y) throws SQLException {
        exec("DELETE FROM friends WHERE a=? AND b=?", Math.min(x, y), Math.max(x, y));
    }

    public synchronized List<FriendRow> friendsOf(long me) throws SQLException {
        List<FriendRow> out = new ArrayList<>();
        try (PreparedStatement p = c.prepareStatement("""
                SELECT u.*, f.status AS fstatus, f.requester AS freq FROM friends f
                JOIN users u ON u.id = CASE WHEN f.a = ? THEN f.b ELSE f.a END
                WHERE f.a = ? OR f.b = ? ORDER BY u.username_lc""")) {
            p.setLong(1, me);
            p.setLong(2, me);
            p.setLong(3, me);
            try (ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(new FriendRow(read(r), r.getString("fstatus"), r.getLong("freq") != me));
            }
        }
        return out;
    }

    // ── nova skins ────────────────────────────────────────────────────────

    public synchronized void saveNovaSkin(long userId, int slot, byte[] data, boolean premium) throws SQLException {
        exec("INSERT INTO nova_skins(user_id, slot, skin_data, premium, created) VALUES(?,?,?,?,?) " +
             "ON CONFLICT(user_id, slot) DO UPDATE SET skin_data=excluded.skin_data, premium=excluded.premium",
            userId, slot, data, premium ? 1 : 0, System.currentTimeMillis());
    }

    public synchronized byte[] getNovaSkin(long userId, int slot) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT skin_data FROM nova_skins WHERE user_id=? AND slot=?")) {
            p.setLong(1, userId);
            p.setInt(2, slot);
            try (ResultSet r = p.executeQuery()) { return r.next() ? r.getBytes(1) : null; }
        }
    }

    public synchronized byte[] getNovaSkinByMcUuid(String uuid, int slot) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "SELECT ns.skin_data FROM nova_skins ns JOIN users u ON u.id=ns.user_id WHERE u.mc_uuid=? AND ns.slot=?")) {
            p.setString(1, uuid);
            p.setInt(2, slot);
            try (ResultSet r = p.executeQuery()) { return r.next() ? r.getBytes(1) : null; }
        }
    }

    public synchronized boolean hasPremium(long userId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "SELECT 1 FROM redeem_codes WHERE redeemed_by=? AND type='premium'")) {
            p.setLong(1, userId);
            try (ResultSet r = p.executeQuery()) { return r.next(); }
        }
    }

    // ── redeem codes ─────────────────────────────────────────────────────

    public synchronized void createRedeemCode(String code, String type, String createdBy) throws SQLException {
        exec("INSERT INTO redeem_codes(code, type, created_by, created) VALUES(?,?,?,?)",
            code, type, createdBy, System.currentTimeMillis());
    }

    public synchronized String redeemCode(String code, long userId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT type, redeemed_by FROM redeem_codes WHERE code=?")) {
            p.setString(1, code);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return null;
                if (r.getLong("redeemed_by") != 0) return "already_used";
                String type = r.getString("type");
                exec("UPDATE redeem_codes SET redeemed_by=?, redeemed_at=? WHERE code=?",
                    userId, System.currentTimeMillis(), code);
                return type;
            }
        }
    }

    // ── admin ────────────────────────────────────────────────────────────

    public synchronized boolean adminExists(String username) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT 1 FROM admins WHERE username=?")) {
            p.setString(1, username);
            try (ResultSet r = p.executeQuery()) { return r.next(); }
        }
    }

    public synchronized String adminPasswordHash(String username) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT password_hash FROM admins WHERE username=?")) {
            p.setString(1, username);
            try (ResultSet r = p.executeQuery()) { return r.next() ? r.getString(1) : null; }
        }
    }

    public synchronized void createAdmin(String username, String passwordHash) throws SQLException {
        exec("INSERT OR IGNORE INTO admins(username, password_hash, created) VALUES(?,?,?)",
            username, passwordHash, System.currentTimeMillis());
    }

    public synchronized int userCount() throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM users")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    public synchronized int activeSessionCount() throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM sessions")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    public synchronized int redeemCodeCount() throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM redeem_codes WHERE redeemed_by IS NULL")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    public synchronized int redeemCodeTotal() throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM redeem_codes")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    public synchronized int redeemCodeUsed() throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM redeem_codes WHERE redeemed_by IS NOT NULL")) {
            return r.next() ? r.getInt(1) : 0;
        }
    }

    public record RedeemCodeRow(String code, String type, String createdBy, Long redeemedBy,
                                String redeemedByName, long created, Long redeemedAt) {}

    public synchronized List<RedeemCodeRow> allRedeemCodes() throws SQLException {
        List<RedeemCodeRow> out = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                "SELECT rc.*, u.username AS redeemed_name FROM redeem_codes rc " +
                "LEFT JOIN users u ON u.id = rc.redeemed_by ORDER BY rc.created DESC")) {
            while (r.next()) {
                long rb = r.getLong("redeemed_by");
                long ra = r.getLong("redeemed_at");
                out.add(new RedeemCodeRow(r.getString("code"), r.getString("type"),
                    r.getString("created_by"), r.wasNull() ? null : rb,
                    r.getString("redeemed_name"), r.getLong("created"),
                    ra == 0 ? null : ra));
            }
        }
        return out;
    }

    public record UserRow(long id, String discordId, String username, String avatar,
                          boolean member, String mcUuid, String mcName, boolean premium,
                          long lastSeen, String equipped) {}

    public synchronized List<UserRow> allUsers() throws SQLException {
        List<UserRow> out = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery(
                "SELECT u.*, (SELECT 1 FROM redeem_codes WHERE redeemed_by=u.id AND type='premium') AS is_premium " +
                "FROM users u ORDER BY u.id DESC")) {
            while (r.next()) {
                out.add(new UserRow(r.getLong("id"), r.getString("discord_id"), r.getString("username"),
                    r.getString("avatar"), r.getInt("member") == 1, r.getString("mc_uuid"),
                    r.getString("mc_name"), r.getObject("is_premium") != null,
                    r.getLong("last_seen"), r.getString("equipped")));
            }
        }
        return out;
    }

    public synchronized void updateAdminPassword(String username, String newHash) throws SQLException {
        exec("UPDATE admins SET password_hash=? WHERE username=?", newHash, username);
    }

    public synchronized void updateAdminUsername(String oldUsername, String newUsername) throws SQLException {
        exec("UPDATE admins SET username=? WHERE username=?", newUsername, oldUsername);
    }

    // ── internals ─────────────────────────────────────────────────────────

    private User one(String sql, Object arg) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(sql)) {
            bind(p, arg);
            try (ResultSet r = p.executeQuery()) { return r.next() ? read(r) : null; }
        }
    }

    private Link link(String sql, String arg) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, arg);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return null;
                long uid = r.getLong("user_id");
                return new Link(r.getString("link_id"), r.getString("state"), r.getLong("created"),
                    r.wasNull() ? null : uid, r.getString("session_token"), r.getString("status"));
            }
        }
    }

    private static User read(ResultSet r) throws SQLException {
        return new User(r.getLong("id"), r.getString("discord_id"), r.getString("username"), r.getString("avatar"),
            r.getInt("member") == 1, r.getString("discord_tokens"), r.getString("mc_uuid"), r.getString("mc_name"),
            r.getInt("show_online") == 1, r.getLong("last_seen"), r.getString("activity"), r.getString("equipped"));
    }

    private void exec(String sql, Object... args) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) bindAt(p, i + 1, args[i]);
            p.executeUpdate();
        }
    }

    private static void bind(PreparedStatement p, Object arg) throws SQLException { bindAt(p, 1, arg); }

    private static void bindAt(PreparedStatement p, int i, Object v) throws SQLException {
        if (v == null) p.setNull(i, Types.NULL);
        else if (v instanceof Long l) p.setLong(i, l);
        else if (v instanceof Integer n) p.setInt(i, n);
        else if (v instanceof byte[] b) p.setBytes(i, b);
        else p.setString(i, v.toString());
    }
}
