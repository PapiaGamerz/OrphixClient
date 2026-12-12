package com.papia.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Hashtable;

/** Minecraft Java "Server List Ping" (1.7+ status protocol), with _minecraft._tcp SRV lookup. */
public final class ServerPinger {

    private ServerPinger() {}

    public record Status(String motd, int online, int max, String version, long pingMs, byte[] favicon) {}

    public record Address(String host, int port) {
        @Override public String toString() { return port == 25565 ? host : host + ":" + port; }
    }

    /** Parses "host", "host:port" or "[v6]:port". */
    public static Address parse(String input) {
        String s = input.trim();
        if (s.startsWith("[")) {
            int end = s.indexOf(']');
            String host = s.substring(1, end);
            int port = s.length() > end + 2 ? Integer.parseInt(s.substring(end + 2)) : 25565;
            return new Address(host, port);
        }
        int c = s.lastIndexOf(':');
        if (c > 0 && s.indexOf(':') == c) return new Address(s.substring(0, c), Integer.parseInt(s.substring(c + 1)));
        return new Address(s, 25565);
    }

    public static Status ping(String input, int timeoutMs) throws IOException {
        Address a = resolveSrv(parse(input));
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(a.host(), a.port()), timeoutMs);
            socket.setSoTimeout(timeoutMs);
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));

            // handshake (next state = status) + status request
            ByteArrayOutputStream hs = new ByteArrayOutputStream();
            DataOutputStream h = new DataOutputStream(hs);
            writeVarInt(h, 0x00);
            writeVarInt(h, -1);
            writeString(h, a.host());
            h.writeShort(a.port());
            writeVarInt(h, 1);
            writePacket(out, hs.toByteArray());
            writePacket(out, new byte[]{0x00});
            out.flush();

            readVarInt(in);                       // packet length
            if (readVarInt(in) != 0x00) throw new IOException("Unexpected status response");
            int len = readVarInt(in);
            if (len <= 0 || len > 2_000_000) throw new IOException("Invalid status response");
            byte[] json = in.readNBytes(len);
            JsonObject o = JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();

            // ping / pong for latency
            long t0 = System.nanoTime();
            ByteArrayOutputStream pp = new ByteArrayOutputStream();
            DataOutputStream p = new DataOutputStream(pp);
            writeVarInt(p, 0x01);
            p.writeLong(t0);
            writePacket(out, pp.toByteArray());
            out.flush();
            long ping;
            try {
                readVarInt(in);
                readVarInt(in);
                in.readLong();
                ping = (System.nanoTime() - t0) / 1_000_000;
            } catch (IOException noPong) {
                ping = -1;
            }

            JsonObject players = o.has("players") ? o.getAsJsonObject("players") : new JsonObject();
            String version = o.has("version") && o.getAsJsonObject("version").has("name")
                ? o.getAsJsonObject("version").get("name").getAsString() : "";
            byte[] icon = null;
            if (o.has("favicon")) {
                String f = o.get("favicon").getAsString();
                int comma = f.indexOf(',');
                try { icon = Base64.getMimeDecoder().decode(f.substring(comma + 1)); } catch (Exception ignored) {}
            }
            return new Status(stripFormatting(textOf(o.get("description"))),
                players.has("online") ? players.get("online").getAsInt() : 0,
                players.has("max") ? players.get("max").getAsInt() : 0,
                stripFormatting(version), ping, icon);
        }
    }

    /** Follows the _minecraft._tcp SRV record when the address has no explicit port. */
    static Address resolveSrv(Address a) {
        if (a.port() != 25565 || a.host().matches("[\\d.]+") || a.host().contains(":")) return a;
        try {
            Hashtable<String, String> env = new Hashtable<>();
            env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
            var ctx = new javax.naming.directory.InitialDirContext(env);
            var attr = ctx.getAttributes("_minecraft._tcp." + a.host(), new String[]{"SRV"}).get("SRV");
            if (attr != null) {
                String[] parts = attr.get().toString().split(" ");   // priority weight port target
                String target = parts[3].endsWith(".") ? parts[3].substring(0, parts[3].length() - 1) : parts[3];
                return new Address(target, Integer.parseInt(parts[2]));
            }
        } catch (Exception ignored) {}
        return a;
    }

    /** Flattens a chat component (string or JSON object with "text"/"extra") to plain text. */
    static String textOf(JsonElement e) {
        if (e == null || e.isJsonNull()) return "";
        if (e.isJsonPrimitive()) return e.getAsString();
        StringBuilder sb = new StringBuilder();
        if (e.isJsonArray()) {
            for (JsonElement c : e.getAsJsonArray()) sb.append(textOf(c));
            return sb.toString();
        }
        JsonObject o = e.getAsJsonObject();
        if (o.has("text")) sb.append(o.get("text").getAsString());
        if (o.has("extra")) for (JsonElement c : o.getAsJsonArray("extra")) sb.append(textOf(c));
        return sb.toString();
    }

    static String stripFormatting(String s) {
        return s == null ? "" : s.replaceAll("§.", "").trim();
    }

    private static void writePacket(DataOutputStream out, byte[] data) throws IOException {
        writeVarInt(out, data.length);
        out.write(data);
    }

    private static void writeString(DataOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, b.length);
        out.write(b);
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0, pos = 0;
        while (true) {
            byte b = in.readByte();
            value |= (b & 0x7F) << pos;
            if ((b & 0x80) == 0) return value;
            pos += 7;
            if (pos >= 32) throw new IOException("VarInt too big");
        }
    }
}
