package com.gamerunner.lan;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;

/** Invitation is a bearer credential. Do not log or advertise it. */
public final class RoomInvite {
    public final String address, pin, secret;
    public final int port;
    private static final SecureRandom RANDOM = new SecureRandom();
    RoomInvite(String address, int port, String pin, String secret) throws IOException {
        LanSession.privateAddress(address);
        if (port < 1 || port > 65535 || !pin.matches("[0-9a-f]{64}") ||
            !secret.matches("[0-9a-f]{32}")) throw new IOException("Invalid secure invitation");
        this.address = address; this.port = port; this.pin = pin; this.secret = secret;
    }
    public static RoomInvite parse(String raw) throws IOException {
        if (raw == null || raw.length() > 180) throw new IOException("Invalid secure invitation");
        String[] parts = raw.trim().split(":", -1);
        if (parts.length != 5 || !parts[0].equals("UGR5") || !parts[2].matches("[0-9]{1,5}"))
            throw new IOException("Paste a complete UGR5 invitation");
        return new RoomInvite(parts[1], Integer.parseInt(parts[2]), parts[3], parts[4]);
    }
    @Override public String toString() { return "UGR5:" + address + ":" + port + ":" + pin + ":" + secret; }
    static String randomToken() { byte[] b = new byte[16]; RANDOM.nextBytes(b); return hex(b); }
    static String hex(byte[] bytes) {
        char[] out = new char[bytes.length * 2], digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            out[2*i] = digits[(bytes[i] & 255) >>> 4]; out[2*i+1] = digits[bytes[i] & 15];
        }
        return new String(out);
    }
    static boolean matches(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }
}
