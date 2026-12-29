package com.orphix.client.voice;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minimal STUN (RFC 5389) + TURN (RFC 8656) client over UDP, pure Java.
 *
 * <p>ORPHIX voice is a custom PCM-over-UDP transport, not WebRTC, so there is
 * no RTCPeerConnection to hand ICE servers to. Instead the client speaks
 * TURN itself: it allocates a relayed address on Cloudflare's TURN service
 * with the short-lived credentials minted by cloudflare-turn-worker, tells
 * the room signaling endpoint that address, creates a permission for each
 * peer's relayed address, and exchanges voice packets as TURN Send/Data
 * indications. That gives the same NAT traversal WebRTC would get from TURN,
 * without bundling a native WebRTC stack into the mod.
 *
 * <p>The same socket also carries plain (non-STUN) datagrams, which is how
 * direct STUN mode and the legacy backend relay mode reuse this class: any
 * packet that is not a STUN message is delivered to the listener as raw data
 * from its source address.
 */
public final class TurnClient implements AutoCloseable {

    public interface Listener {
        /** Voice payload from a peer (TURN Data indication or raw datagram). */
        void onData(InetSocketAddress from, byte[] data, int length);
    }

    // STUN message types (method | class)
    static final int BINDING_REQUEST = 0x0001;
    static final int BINDING_SUCCESS = 0x0101;
    static final int ALLOCATE_REQUEST = 0x0003;
    static final int ALLOCATE_SUCCESS = 0x0103;
    static final int ALLOCATE_ERROR = 0x0113;
    static final int REFRESH_REQUEST = 0x0004;
    static final int REFRESH_SUCCESS = 0x0104;
    static final int CREATE_PERMISSION_REQUEST = 0x0008;
    static final int CREATE_PERMISSION_SUCCESS = 0x0108;
    static final int SEND_INDICATION = 0x0016;
    static final int DATA_INDICATION = 0x0017;

    // Attribute types
    static final int ATTR_USERNAME = 0x0006;
    static final int ATTR_MESSAGE_INTEGRITY = 0x0008;
    static final int ATTR_ERROR_CODE = 0x0009;
    static final int ATTR_LIFETIME = 0x000D;
    static final int ATTR_XOR_PEER_ADDRESS = 0x0012;
    static final int ATTR_DATA = 0x0013;
    static final int ATTR_REALM = 0x0014;
    static final int ATTR_NONCE = 0x0015;
    static final int ATTR_XOR_RELAYED_ADDRESS = 0x0016;
    static final int ATTR_REQUESTED_TRANSPORT = 0x0019;
    static final int ATTR_XOR_MAPPED_ADDRESS = 0x0020;

    static final int MAGIC_COOKIE = 0x2112A442;
    private static final int HEADER = 20;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DatagramSocket socket;
    private final Listener listener;
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final AtomicBoolean open = new AtomicBoolean(true);
    private final Thread receiveThread;

    private volatile InetSocketAddress turnServer;
    private volatile String username;
    private volatile String password;
    private volatile String realm;
    private volatile String nonce;
    private volatile InetSocketAddress relayedAddress;
    private volatile InetSocketAddress mappedAddress;
    private volatile int allocationLifetimeSeconds;

    private static final class Pending {
        volatile Message response;
    }

    public TurnClient(Listener listener) throws IOException {
        this.listener = listener;
        this.socket = new DatagramSocket();
        this.socket.setSoTimeout(500);
        try {
            this.socket.setReceiveBufferSize(256 * 1024);
            this.socket.setSendBufferSize(256 * 1024);
        } catch (Exception ignored) { }
        this.receiveThread = new Thread(this::receiveLoop, "orphix-voice-udp");
        this.receiveThread.setDaemon(true);
        this.receiveThread.start();
    }

    public boolean isOpen() { return open.get() && !socket.isClosed(); }
    public InetSocketAddress relayedAddress() { return relayedAddress; }
    public InetSocketAddress mappedAddress() { return mappedAddress; }
    public int allocationLifetimeSeconds() { return allocationLifetimeSeconds; }

    // ------------------------------------------------------------------ STUN

    /** Binding request: returns our server-reflexive address, or null. */
    public InetSocketAddress stunBinding(InetSocketAddress stunServer) {
        try {
            Message resp = request(stunServer, BINDING_REQUEST, List.of(), false);
            if (resp == null || resp.type != BINDING_SUCCESS) return null;
            InetSocketAddress mapped = resp.xorAddress(ATTR_XOR_MAPPED_ADDRESS);
            if (mapped != null) mappedAddress = mapped;
            return mapped;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ TURN

    /**
     * Allocates a relayed address. Handles the 401 long-term-credential
     * challenge (realm/nonce) and one 438 stale-nonce retry.
     *
     * @return the relayed address peers should send audio to
     */
    public InetSocketAddress allocate(InetSocketAddress server, String user, String pass)
            throws IOException {
        this.turnServer = server;
        this.username = user;
        this.password = pass;
        Message resp = allocateOnce();
        if (resp == null) throw new IOException("TURN allocate timed out (" + server + ")");
        if (resp.type == ALLOCATE_ERROR) {
            int code = resp.errorCode();
            if (code == 401 || code == 438) {
                realm = resp.stringAttr(ATTR_REALM);
                nonce = resp.stringAttr(ATTR_NONCE);
                if (realm == null || nonce == null)
                    throw new IOException("TURN server sent " + code + " without realm/nonce");
                resp = allocateOnce();
                if (resp != null && resp.type == ALLOCATE_ERROR && resp.errorCode() == 438) {
                    realm = resp.stringAttr(ATTR_REALM);
                    nonce = resp.stringAttr(ATTR_NONCE);
                    resp = allocateOnce();
                }
            }
        }
        if (resp == null) throw new IOException("TURN allocate timed out (" + server + ")");
        if (resp.type != ALLOCATE_SUCCESS) {
            throw new IOException("TURN allocate failed: " + resp.errorCode() + " " + resp.errorReason());
        }
        relayedAddress = resp.xorAddress(ATTR_XOR_RELAYED_ADDRESS);
        mappedAddress = resp.xorAddress(ATTR_XOR_MAPPED_ADDRESS);
        Integer lifetime = resp.intAttr(ATTR_LIFETIME);
        allocationLifetimeSeconds = lifetime != null ? lifetime : 600;
        if (relayedAddress == null) throw new IOException("TURN allocate returned no relayed address");
        return relayedAddress;
    }

    private Message allocateOnce() throws IOException {
        List<Attr> attrs = new ArrayList<>();
        attrs.add(new Attr(ATTR_REQUESTED_TRANSPORT, ByteBuffer.allocate(4).put((byte) 17).array()));
        attrs.add(new Attr(ATTR_LIFETIME, ByteBuffer.allocate(4).putInt(600).array()));
        return request(turnServer, ALLOCATE_REQUEST, attrs, realm != null);
    }

    /** Refreshes (or with lifetime 0, deletes) the allocation. */
    public boolean refresh(int lifetimeSeconds) {
        if (turnServer == null) return false;
        try {
            List<Attr> attrs = List.of(
                new Attr(ATTR_LIFETIME, ByteBuffer.allocate(4).putInt(lifetimeSeconds).array()));
            Message resp = request(turnServer, REFRESH_REQUEST, attrs, true);
            if (resp != null && resp.type == REFRESH_SUCCESS) {
                Integer lifetime = resp.intAttr(ATTR_LIFETIME);
                if (lifetime != null) allocationLifetimeSeconds = lifetime;
                return true;
            }
            if (resp != null && resp.errorCode() == 438) {
                realm = resp.stringAttr(ATTR_REALM);
                nonce = resp.stringAttr(ATTR_NONCE);
                resp = request(turnServer, REFRESH_REQUEST, attrs, true);
                return resp != null && resp.type == REFRESH_SUCCESS;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Installs a permission for a peer's relayed IP. Without this the TURN
     * server drops everything that peer sends to our relayed address, which
     * is why a listener who never transmitted heard nothing in the old relay
     * design. Permissions live 300 s and must be refreshed.
     */
    public boolean createPermission(InetSocketAddress peerRelay) {
        if (turnServer == null || peerRelay == null) return false;
        try {
            // The XOR encoding needs the transaction id, so this request is
            // built by hand instead of through the generic attr list.
            byte[] txn = newTransactionId();
            List<Attr> attrs = List.of(
                new Attr(ATTR_XOR_PEER_ADDRESS, encodeXorAddress(peerRelay, txn)));
            Message resp = request(turnServer, CREATE_PERMISSION_REQUEST, attrs, true, txn);
            if (resp != null && resp.errorCode() == 438) {
                realm = resp.stringAttr(ATTR_REALM);
                nonce = resp.stringAttr(ATTR_NONCE);
                txn = newTransactionId();
                attrs = List.of(new Attr(ATTR_XOR_PEER_ADDRESS, encodeXorAddress(peerRelay, txn)));
                resp = request(turnServer, CREATE_PERMISSION_REQUEST, attrs, true, txn);
            }
            return resp != null && resp.type == CREATE_PERMISSION_SUCCESS;
        } catch (Exception e) {
            return false;
        }
    }

    /** Sends a voice payload to a peer's relayed address via Send indication. */
    public void sendViaTurn(InetSocketAddress peerRelay, byte[] data, int length) throws IOException {
        byte[] txn = newTransactionId();
        List<Attr> attrs = List.of(
            new Attr(ATTR_XOR_PEER_ADDRESS, encodeXorAddress(peerRelay, txn)),
            new Attr(ATTR_DATA, Arrays.copyOf(data, length)));
        byte[] packet = buildMessage(SEND_INDICATION, txn, attrs, null);
        socket.send(new DatagramPacket(packet, packet.length, turnServer));
    }

    /** Sends a raw datagram (direct STUN mode / legacy relay mode). */
    public void sendRaw(InetSocketAddress dest, byte[] data, int length) throws IOException {
        socket.send(new DatagramPacket(data, length, dest));
    }

    @Override
    public void close() {
        if (!open.compareAndSet(true, false)) return;
        // Best-effort allocation delete; callers run this off the render thread.
        if (turnServer != null && relayedAddress != null) {
            try { refresh(0); } catch (Exception ignored) { }
        }
        socket.close();
    }

    // ------------------------------------------------------------- transport

    private Message request(InetSocketAddress server, int type, List<Attr> attrs, boolean auth)
            throws IOException {
        return request(server, type, attrs, auth, newTransactionId());
    }

    private Message request(InetSocketAddress server, int type, List<Attr> attrs,
                            boolean auth, byte[] txn) throws IOException {
        List<Attr> all = new ArrayList<>(attrs);
        byte[] key = null;
        if (auth && username != null && realm != null) {
            all.add(new Attr(ATTR_USERNAME, username.getBytes(StandardCharsets.UTF_8)));
            all.add(new Attr(ATTR_REALM, realm.getBytes(StandardCharsets.UTF_8)));
            if (nonce != null) all.add(new Attr(ATTR_NONCE, nonce.getBytes(StandardCharsets.UTF_8)));
            key = longTermKey(username, realm, password);
        }
        byte[] packet = buildMessage(type, txn, all, key);
        String id = hex(txn);
        Pending slot = new Pending();
        pending.put(id, slot);
        try {
            // RFC 5389 retransmission, shortened: voice setup should fail
            // honestly within a few seconds, not hang the join.
            long[] waitsMs = {600, 1200, 2400};
            for (long wait : waitsMs) {
                socket.send(new DatagramPacket(packet, packet.length, server));
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(wait);
                while (System.nanoTime() < deadline) {
                    if (slot.response != null) return slot.response;
                    if (!isOpen()) return null;
                    Thread.sleep(10);
                }
            }
            return slot.response;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            pending.remove(id);
        }
    }

    private void receiveLoop() {
        byte[] buf = new byte[2048];
        while (open.get()) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                socket.receive(pkt);
                handlePacket(pkt);
            } catch (SocketTimeoutException ignored) {
            } catch (IOException e) {
                if (open.get()) {
                    // A closed socket ends the loop; transient errors do not.
                    if (socket.isClosed()) return;
                }
            } catch (Exception ignored) {
                // One malformed packet must never kill voice receive.
            }
        }
    }

    private void handlePacket(DatagramPacket pkt) {
        byte[] data = pkt.getData();
        int len = pkt.getLength();
        InetSocketAddress from = new InetSocketAddress(pkt.getAddress(), pkt.getPort());
        if (isStun(data, len)) {
            Message msg = Message.parse(data, len);
            if (msg == null) return;
            if (msg.type == DATA_INDICATION) {
                InetSocketAddress peer = msg.xorAddress(ATTR_XOR_PEER_ADDRESS);
                byte[] payload = msg.attr(ATTR_DATA);
                if (payload != null && listener != null)
                    listener.onData(peer != null ? peer : from, payload, payload.length);
                return;
            }
            Pending slot = pending.get(hex(msg.transactionId));
            if (slot != null) slot.response = msg;
            return;
        }
        if (listener != null) {
            byte[] copy = Arrays.copyOf(data, len);
            listener.onData(from, copy, copy.length);
        }
    }

    // ------------------------------------------------------------ wire codec

    static boolean isStun(byte[] data, int len) {
        return len >= HEADER
            && (data[0] & 0xC0) == 0
            && ByteBuffer.wrap(data, 4, 4).getInt() == MAGIC_COOKIE;
    }

    static byte[] newTransactionId() {
        byte[] txn = new byte[12];
        RANDOM.nextBytes(txn);
        return txn;
    }

    static final class Attr {
        final int type;
        final byte[] value;
        Attr(int type, byte[] value) { this.type = type; this.value = value; }
    }

    /**
     * Builds a STUN message. When {@code integrityKey} is non-null a
     * MESSAGE-INTEGRITY attribute is appended; per RFC 5389 the HMAC covers
     * the header (with the length already counting the integrity attribute)
     * and every attribute before it.
     */
    static byte[] buildMessage(int type, byte[] txn, List<Attr> attrs, byte[] integrityKey) {
        int attrsLength = 0;
        for (Attr a : attrs) attrsLength += 4 + padded(a.value.length);
        int totalLength = attrsLength + (integrityKey != null ? 24 : 0);
        ByteBuffer out = ByteBuffer.allocate(HEADER + totalLength);
        out.putShort((short) type);
        out.putShort((short) totalLength);
        out.putInt(MAGIC_COOKIE);
        out.put(txn);
        for (Attr a : attrs) {
            out.putShort((short) a.type);
            out.putShort((short) a.value.length);
            out.put(a.value);
            for (int i = a.value.length; i < padded(a.value.length); i++) out.put((byte) 0);
        }
        if (integrityKey != null) {
            byte[] mac = hmacSha1(integrityKey, out.array(), 0, HEADER + attrsLength);
            out.putShort((short) ATTR_MESSAGE_INTEGRITY);
            out.putShort((short) 20);
            out.put(mac);
        }
        return out.array();
    }

    static int padded(int length) { return (length + 3) & ~3; }

    static byte[] longTermKey(String username, String realm, String password) {
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            return md5.digest((username + ":" + realm + ":" + password)
                .getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("MD5 unavailable", e);
        }
    }

    static byte[] hmacSha1(byte[] key, byte[] data, int offset, int length) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            mac.update(data, offset, length);
            return mac.doFinal();
        } catch (Exception e) {
            throw new IllegalStateException("HmacSHA1 unavailable", e);
        }
    }

    /** XOR-ADDRESS encoding (IPv4 and IPv6), RFC 5389 section 15.2. */
    static byte[] encodeXorAddress(InetSocketAddress addr, byte[] txn) {
        byte[] ip = addr.getAddress().getAddress();
        int port = addr.getPort() ^ (MAGIC_COOKIE >>> 16);
        ByteBuffer out = ByteBuffer.allocate(4 + ip.length);
        out.put((byte) 0);
        out.put((byte) (ip.length == 4 ? 0x01 : 0x02));
        out.putShort((short) port);
        if (ip.length == 4) {
            int xored = ByteBuffer.wrap(ip).getInt() ^ MAGIC_COOKIE;
            out.putInt(xored);
        } else {
            byte[] mask = new byte[16];
            ByteBuffer.wrap(mask).putInt(MAGIC_COOKIE).put(txn);
            for (int i = 0; i < 16; i++) out.put((byte) (ip[i] ^ mask[i]));
        }
        return out.array();
    }

    static InetSocketAddress decodeXorAddress(byte[] value, byte[] txn) {
        if (value == null || value.length < 8) return null;
        int family = value[1] & 0xFF;
        int port = (ByteBuffer.wrap(value, 2, 2).getShort() & 0xFFFF) ^ (MAGIC_COOKIE >>> 16);
        try {
            if (family == 0x01 && value.length >= 8) {
                int xored = ByteBuffer.wrap(value, 4, 4).getInt() ^ MAGIC_COOKIE;
                byte[] ip = ByteBuffer.allocate(4).putInt(xored).array();
                return new InetSocketAddress(InetAddress.getByAddress(ip), port);
            }
            if (family == 0x02 && value.length >= 20) {
                byte[] mask = new byte[16];
                ByteBuffer.wrap(mask).putInt(MAGIC_COOKIE).put(txn);
                byte[] ip = new byte[16];
                for (int i = 0; i < 16; i++) ip[i] = (byte) (value[4 + i] ^ mask[i]);
                return new InetSocketAddress(InetAddress.getByAddress(ip), port);
            }
        } catch (Exception ignored) { }
        return null;
    }

    static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(Character.forDigit((b >> 4) & 0xF, 16))
                                 .append(Character.forDigit(b & 0xF, 16));
        return sb.toString();
    }

    /** Parsed STUN message. */
    static final class Message {
        final int type;
        final byte[] transactionId;
        final Map<Integer, byte[]> attrs = new ConcurrentHashMap<>();

        private Message(int type, byte[] txn) {
            this.type = type;
            this.transactionId = txn;
        }

        static Message parse(byte[] data, int len) {
            if (!isStun(data, len)) return null;
            ByteBuffer in = ByteBuffer.wrap(data, 0, len);
            int type = in.getShort() & 0xFFFF;
            int length = in.getShort() & 0xFFFF;
            in.getInt(); // cookie, checked by isStun
            byte[] txn = new byte[12];
            in.get(txn);
            Message msg = new Message(type, txn);
            int end = Math.min(len, HEADER + length);
            while (in.position() + 4 <= end) {
                int attrType = in.getShort() & 0xFFFF;
                int attrLength = in.getShort() & 0xFFFF;
                if (in.position() + attrLength > end) break;
                byte[] value = new byte[attrLength];
                in.get(value);
                msg.attrs.putIfAbsent(attrType, value);
                int skip = padded(attrLength) - attrLength;
                if (in.position() + skip > end) break;
                in.position(in.position() + skip);
            }
            return msg;
        }

        byte[] attr(int type) { return attrs.get(type); }

        String stringAttr(int type) {
            byte[] v = attrs.get(type);
            return v == null ? null : new String(v, StandardCharsets.UTF_8);
        }

        Integer intAttr(int type) {
            byte[] v = attrs.get(type);
            return v == null || v.length < 4 ? null : ByteBuffer.wrap(v).getInt();
        }

        InetSocketAddress xorAddress(int type) {
            return decodeXorAddress(attrs.get(type), transactionId);
        }

        int errorCode() {
            byte[] v = attrs.get(ATTR_ERROR_CODE);
            if (v == null || v.length < 4) return 0;
            return (v[2] & 0x07) * 100 + (v[3] & 0xFF);
        }

        String errorReason() {
            byte[] v = attrs.get(ATTR_ERROR_CODE);
            if (v == null || v.length <= 4) return "";
            return new String(v, 4, v.length - 4, StandardCharsets.UTF_8);
        }
    }
}
