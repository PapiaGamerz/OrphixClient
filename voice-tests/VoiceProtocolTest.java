package com.orphix.client.voice;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Standalone checks for the voice wire protocol and ICE parsing. No test
 * framework: compile against the mod's voice sources + gson and run main().
 * See README in this folder. Exits non-zero on the first failure.
 */
public final class VoiceProtocolTest {

    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        iceParsing();
        iceFallbackAndEndpoints();
        xorAddressRoundTrip();
        messageBuildAndParse();
        messageIntegrity();
        allocateErrorParsing();
        gainAndSilence();
        System.out.println("VoiceProtocolTest: all " + checks + " checks passed");
    }

    private static void check(boolean condition, String name) {
        checks++;
        if (!condition) throw new AssertionError("FAILED: " + name);
        System.out.println("ok - " + name);
    }

    private static void iceParsing() {
        String json = """
            {"ok":true,"ttl":86400,"expiresAt":9999999999,"iceServers":[
              {"urls":["stun:stun.cloudflare.com:3478"]},
              {"urls":["turn:turn.cloudflare.com:3478?transport=udp",
                       "turn:turn.cloudflare.com:443?transport=udp",
                       "turn:turn.cloudflare.com:3478?transport=tcp",
                       "turns:turn.cloudflare.com:5349?transport=tcp"],
               "username":"user-abc","credential":"pass-xyz"}]}
            """;
        IceServers ice = IceServers.parse(json);
        check(ice.hasTurn(), "worker response parses with TURN credentials");
        check("user-abc".equals(ice.username()), "username parsed");
        check(ice.turnUrls().size() == 3, "turns: URL is not treated as turn:");
        InetSocketAddress endpoint = ice.turnEndpoint();
        check(endpoint != null && endpoint.getPort() == 3478
            && "turn.cloudflare.com".equals(endpoint.getHostString()),
            "TURN endpoint prefers UDP 3478 over 443/TCP");
        check(ice.stunEndpoint().getPort() == 3478, "STUN endpoint parsed");
        check(ice.fresh(System.currentTimeMillis()), "future expiry is fresh");

        IceServers single = IceServers.parse(
            "{\"iceServers\":{\"urls\":\"turn:turn.cloudflare.com:443?transport=udp\","
                + "\"username\":\"u\",\"credential\":\"p\"}}");
        check(single.hasTurn() && single.turnEndpoint().getPort() == 443,
            "single-object iceServers form parses, 443 UDP usable");
    }

    private static void iceFallbackAndEndpoints() {
        IceServers fallback = IceServers.stunOnly();
        check(!fallback.hasTurn(), "STUN-only fallback honestly has no TURN");
        check(fallback.turnEndpoint() == null, "STUN-only fallback has no TURN endpoint");
        check("stun.cloudflare.com".equals(fallback.stunEndpoint().getHostString()),
            "fallback STUN is stun.cloudflare.com:3478");
        check(IceServers.Endpoint.parse("turn:turn.cloudflare.com:53?transport=udp").port == 53,
            "endpoint parser reads port 53");
        check(IceServers.Endpoint.parse("nonsense") == null, "endpoint parser rejects garbage");
        check("https://x.workers.dev".equals(
            IceServers.normalizeBase("https://x.workers.dev///")), "worker URL trailing slashes trimmed");
    }

    private static void xorAddressRoundTrip() {
        byte[] txn = TurnClient.newTransactionId();
        InetSocketAddress v4 = new InetSocketAddress("203.0.113.7", 40001);
        byte[] encoded = TurnClient.encodeXorAddress(v4, txn);
        InetSocketAddress decoded = TurnClient.decodeXorAddress(encoded, txn);
        check(decoded != null && "203.0.113.7".equals(decoded.getAddress().getHostAddress())
            && decoded.getPort() == 40001, "XOR-ADDRESS IPv4 round-trips");

        InetSocketAddress v6 = new InetSocketAddress("2001:db8::1", 3478);
        byte[] encoded6 = TurnClient.encodeXorAddress(v6, txn);
        InetSocketAddress decoded6 = TurnClient.decodeXorAddress(encoded6, txn);
        check(decoded6 != null && decoded6.getPort() == 3478
            && decoded6.getAddress().equals(v6.getAddress()), "XOR-ADDRESS IPv6 round-trips");
    }

    private static void messageBuildAndParse() {
        byte[] txn = TurnClient.newTransactionId();
        List<TurnClient.Attr> attrs = List.of(
            new TurnClient.Attr(TurnClient.ATTR_USERNAME, "user-abc".getBytes(StandardCharsets.UTF_8)),
            new TurnClient.Attr(TurnClient.ATTR_LIFETIME, ByteBuffer.allocate(4).putInt(600).array()));
        byte[] packet = TurnClient.buildMessage(TurnClient.ALLOCATE_REQUEST, txn, attrs, null);
        check(TurnClient.isStun(packet, packet.length), "built message is recognised as STUN");
        TurnClient.Message msg = TurnClient.Message.parse(packet, packet.length);
        check(msg != null && msg.type == TurnClient.ALLOCATE_REQUEST, "message type round-trips");
        check("user-abc".equals(msg.stringAttr(TurnClient.ATTR_USERNAME)), "USERNAME round-trips");
        check(Integer.valueOf(600).equals(msg.intAttr(TurnClient.ATTR_LIFETIME)), "LIFETIME round-trips");
        check(!TurnClient.isStun(new byte[20], 20), "zero packet is not STUN (raw audio path)");
    }

    private static void messageIntegrity() {
        byte[] txn = TurnClient.newTransactionId();
        byte[] key = TurnClient.longTermKey("user", "example.org", "pass");
        List<TurnClient.Attr> attrs = List.of(
            new TurnClient.Attr(TurnClient.ATTR_USERNAME, "user".getBytes(StandardCharsets.UTF_8)),
            new TurnClient.Attr(TurnClient.ATTR_REALM, "example.org".getBytes(StandardCharsets.UTF_8)),
            new TurnClient.Attr(TurnClient.ATTR_NONCE, "nonce-value".getBytes(StandardCharsets.UTF_8)));
        byte[] packet = TurnClient.buildMessage(TurnClient.ALLOCATE_REQUEST, txn, attrs, key);
        TurnClient.Message msg = TurnClient.Message.parse(packet, packet.length);
        byte[] integrity = msg.attr(TurnClient.ATTR_MESSAGE_INTEGRITY);
        check(integrity != null && integrity.length == 20, "MESSAGE-INTEGRITY appended (20 bytes)");
        // Recompute the HMAC the way a TURN server does: over the header and
        // the attributes before MESSAGE-INTEGRITY, header length included.
        int covered = packet.length - 24;
        byte[] expected = TurnClient.hmacSha1(key, packet, 0, covered);
        check(java.util.Arrays.equals(expected, integrity),
            "MESSAGE-INTEGRITY HMAC covers header + preceding attributes");
        int declaredLength = ByteBuffer.wrap(packet, 2, 2).getShort() & 0xFFFF;
        check(declaredLength == packet.length - 20,
            "header length counts the integrity attribute");
    }

    private static void allocateErrorParsing() {
        // Hand-build a 401 Allocate error with REALM/NONCE, as Cloudflare sends.
        byte[] txn = TurnClient.newTransactionId();
        byte[] errorValue = ByteBuffer.allocate(4 + 12)
            .putInt((4 << 8) | 1) // class 4, number 01 -> 401, in the low bytes
            .put("Unauthorized".getBytes(StandardCharsets.UTF_8)).array();
        // ERROR-CODE layout: 21 reserved bits, 3-bit class, 8-bit number.
        errorValue[2] = 4;
        errorValue[3] = 1;
        List<TurnClient.Attr> attrs = List.of(
            new TurnClient.Attr(TurnClient.ATTR_ERROR_CODE, errorValue),
            new TurnClient.Attr(TurnClient.ATTR_REALM, "cloudflare.com".getBytes(StandardCharsets.UTF_8)),
            new TurnClient.Attr(TurnClient.ATTR_NONCE, "abc123".getBytes(StandardCharsets.UTF_8)));
        byte[] packet = TurnClient.buildMessage(TurnClient.ALLOCATE_ERROR, txn, attrs, null);
        TurnClient.Message msg = TurnClient.Message.parse(packet, packet.length);
        check(msg.errorCode() == 401, "401 error code parsed");
        check("cloudflare.com".equals(msg.stringAttr(TurnClient.ATTR_REALM)), "realm parsed from 401");
        check("abc123".equals(msg.stringAttr(TurnClient.ATTR_NONCE)), "nonce parsed from 401");
    }

    private static void gainAndSilence() {
        byte[] buf = new byte[8];
        ByteBuffer.wrap(buf).asShortBuffer().put(new short[]{1000, -1000, 30000, 0});
        // PCM is little-endian on the wire; rebuild explicitly.
        short[] samples = {1000, -1000, 30000, 0};
        for (int i = 0; i < samples.length; i++) {
            buf[i * 2] = (byte) (samples[i] & 0xFF);
            buf[i * 2 + 1] = (byte) ((samples[i] >> 8) & 0xFF);
        }
        VoiceManager.applyGain(buf, buf.length, 50);
        int first = (short) ((buf[0] & 0xFF) | (buf[1] << 8));
        check(first == 500, "input/output gain scales PCM");
        byte[] hot = new byte[2];
        hot[0] = (byte) (30000 & 0xFF);
        hot[1] = (byte) ((30000 >> 8) & 0xFF);
        VoiceManager.applyGain(hot, hot.length, 200);
        int clipped = (short) ((hot[0] & 0xFF) | (hot[1] << 8));
        check(clipped == 32767, "gain clips instead of wrapping");

        byte[] quiet = new byte[960];
        check(VoiceManager.isSilent(quiet, quiet.length, 30), "silence is below the gate");
        byte[] loud = new byte[960];
        for (int i = 0; i < loud.length; i += 2) {
            loud[i] = (byte) (5000 & 0xFF);
            loud[i + 1] = (byte) ((5000 >> 8) & 0xFF);
        }
        check(!VoiceManager.isSilent(loud, loud.length, 30), "speech-level audio passes the gate");
        byte[] medium = new byte[960];
        for (int i = 0; i < medium.length; i += 2) {
            medium[i] = (byte) (500 & 0xFF);
            medium[i + 1] = (byte) ((500 >> 8) & 0xFF);
        }
        check(!VoiceManager.isSilent(medium, medium.length, 30),
            "medium audio passes the default threshold");
        check(VoiceManager.isSilent(medium, medium.length, 100),
            "maximum threshold gates medium audio (config is honoured)");
    }
}
