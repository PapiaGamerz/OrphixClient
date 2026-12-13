package com.orphix.backend;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * ORPHIX Voice Relay: receives Opus-encoded audio packets from clients over UDP
 * and forwards them to other clients in the same voice room.
 *
 * Packet format (client -> relay):
 *   [4 bytes: session token hash prefix] [2 bytes: room id] [2 bytes: sequence] [N bytes: Opus frame]
 *
 * Packet format (relay -> client):
 *   [4 bytes: speaker UUID hash prefix] [2 bytes: sequence] [N bytes: Opus frame]
 */
public final class VoiceRelay {

    private static final int HEADER_SIZE = 8;
    private static final int MAX_PACKET = 1024;

    private final int port;
    private final Map<Short, Set<Participant>> rooms = new ConcurrentHashMap<>();
    private final Map<Integer, Participant> tokenIndex = new ConcurrentHashMap<>();
    private volatile DatagramSocket socket;
    private volatile boolean running;

    public record Participant(long userId, int tokenHash, String uuid,
                              InetSocketAddress address, short roomId,
                              long joinedAt, volatile long lastPacket) {
        Participant withAddress(InetSocketAddress addr) {
            return new Participant(userId, tokenHash, uuid, addr, roomId, joinedAt, System.currentTimeMillis());
        }
    }

    public VoiceRelay(int port) {
        this.port = port;
    }

    public void start() throws IOException {
        socket = new DatagramSocket(port);
        socket.setReceiveBufferSize(256 * 1024);
        socket.setSendBufferSize(256 * 1024);
        running = true;
        Thread t = new Thread(this::receiveLoop, "orphix-voice-relay");
        t.setDaemon(true);
        t.start();
        Thread cleanup = new Thread(this::cleanupLoop, "orphix-voice-cleanup");
        cleanup.setDaemon(true);
        cleanup.start();
        System.out.println("ORPHIX Voice Relay listening on UDP port " + port);
    }

    public void stop() {
        running = false;
        if (socket != null) socket.close();
    }

    public int join(long userId, String uuid, String tokenHash, short roomId) {
        int hash = tokenHash.hashCode();
        Participant p = new Participant(userId, hash, uuid, null, roomId,
            System.currentTimeMillis(), System.currentTimeMillis());
        rooms.computeIfAbsent(roomId, k -> new CopyOnWriteArraySet<>()).add(p);
        tokenIndex.put(hash, p);
        return hash;
    }

    public void leave(long userId, short roomId) {
        Set<Participant> room = rooms.get(roomId);
        if (room == null) return;
        room.removeIf(p -> {
            if (p.userId == userId) {
                tokenIndex.remove(p.tokenHash);
                return true;
            }
            return false;
        });
    }

    public Set<Participant> roomMembers(short roomId) {
        return rooms.getOrDefault(roomId, Set.of());
    }

    private void receiveLoop() {
        byte[] buf = new byte[MAX_PACKET];
        while (running) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                socket.receive(pkt);
                if (pkt.getLength() < HEADER_SIZE) continue;

                ByteBuffer bb = ByteBuffer.wrap(buf, 0, pkt.getLength());
                int tokenHash = bb.getInt();
                short roomId = bb.getShort();
                short seq = bb.getShort();

                Participant sender = tokenIndex.get(tokenHash);
                if (sender == null || sender.roomId != roomId) continue;

                InetSocketAddress addr = new InetSocketAddress(pkt.getAddress(), pkt.getPort());
                if (!addr.equals(sender.address)) {
                    Participant updated = sender.withAddress(addr);
                    tokenIndex.put(tokenHash, updated);
                    Set<Participant> room = rooms.get(roomId);
                    if (room != null) {
                        room.remove(sender);
                        room.add(updated);
                    }
                    sender = updated;
                }

                // forward to all other participants in the room
                int uuidHash = sender.uuid.hashCode();
                byte[] audioData = new byte[pkt.getLength() - HEADER_SIZE];
                System.arraycopy(buf, HEADER_SIZE, audioData, 0, audioData.length);

                ByteBuffer out = ByteBuffer.allocate(6 + audioData.length);
                out.putInt(uuidHash);
                out.putShort(seq);
                out.put(audioData);
                byte[] outBytes = out.array();

                Set<Participant> room = rooms.get(roomId);
                if (room == null) continue;
                for (Participant p : room) {
                    if (p.userId == sender.userId || p.address == null) continue;
                    DatagramPacket fwd = new DatagramPacket(outBytes, outBytes.length, p.address);
                    try { socket.send(fwd); } catch (IOException ignored) {}
                }
            } catch (IOException e) {
                if (running) System.err.println("[VoiceRelay] " + e.getMessage());
            }
        }
    }

    private void cleanupLoop() {
        while (running) {
            try { Thread.sleep(30_000); } catch (InterruptedException e) { return; }
            long now = System.currentTimeMillis();
            for (var entry : rooms.entrySet()) {
                entry.getValue().removeIf(p -> {
                    if (now - p.lastPacket > 120_000) {
                        tokenIndex.remove(p.tokenHash);
                        return true;
                    }
                    return false;
                });
                if (entry.getValue().isEmpty()) rooms.remove(entry.getKey());
            }
        }
    }
}
