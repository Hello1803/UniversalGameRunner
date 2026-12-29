package com.gamerunner.lan;

import java.io.IOException;
import java.util.Locale;

/** Remote invitation pins the relay certificate. The relay may read game messages. */
public final class RemoteInvite {
    public final String address, pin, room, secret;
    public final int port;
    private RemoteInvite(String address, int port, String pin, String room, String secret) throws IOException {
        this.address = endpoint(address); this.port = port; this.pin = pin; this.room = room; this.secret = secret;
        if (port < 1 || port > 65535 || !hash(pin,64) || !hash(room,32) || !hash(secret,32))
            throw new IOException("Invalid online invitation");
    }
    private static boolean hash(String s, int n) { return s != null && s.matches("[0-9a-f]{"+n+"}"); }
    static String endpoint(String s) throws IOException {
        if (s == null || s.length() > 253 || !s.matches("[A-Za-z0-9.-]+")) throw new IOException("Invalid relay address");
        for (String label:s.split("\\.",-1))
            if (!label.matches("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")) throw new IOException("Invalid relay address");
        return s.toLowerCase(Locale.ROOT);
    }
    private static int port(String s) throws IOException {
        if (!s.matches("[0-9]{1,5}")) throw new IOException("Invalid relay port");
        int n=Integer.parseInt(s); if(n<1 || n>65535) throw new IOException("Invalid relay port");
        return n;
    }
    public static RemoteInvite parse(String raw) throws IOException {
        if (raw == null || raw.length()>512) throw new IOException("Invalid online invitation");
        String[] a=raw.trim().split(":",-1);
        if (a.length!=6 || !a[0].equals("UGR9")) throw new IOException("Paste a UGR9 online invitation");
        return new RemoteInvite(a[1],port(a[2]),a[3],a[4],a[5]);
    }
    @Override public String toString() { return "UGR9:"+address+":"+port+":"+pin+":"+room+":"+secret; }
    public static final class Setup {
        public final String address, pin;
        public final int port;
        final String hostKey;
        private Setup(String address,int port,String pin,String hostKey) throws IOException {
            this.address=endpoint(address); this.port=port; this.pin=pin; this.hostKey=hostKey;
            if(!hash(pin,64)||!hash(hostKey,32)) throw new IOException("Invalid relay setup code");
        }
        public static Setup parse(String raw) throws IOException {
            if(raw==null||raw.length()>512) throw new IOException("Invalid relay setup code");
            String[] a=raw.trim().split(":",-1);
            if(a.length!=5||!a[0].equals("UGR9R")) throw new IOException("Paste the private UGR9R relay setup code");
            return new Setup(a[1],RemoteInvite.port(a[2]),a[3],a[4]);
        }
        RemoteInvite newInvite() throws IOException {
            return new RemoteInvite(address,port,pin,RoomInvite.randomToken(),RoomInvite.randomToken());
        }
    }
}
