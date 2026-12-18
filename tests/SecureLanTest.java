package com.gamerunner.lan;

import java.io.*;
import java.net.Socket;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.lang.reflect.Field;

public final class SecureLanTest {
    static void check(boolean ok, String m) { if (!ok) throw new AssertionError(m); }
    static class Events implements LanSession.Listener {
        final List<String> states = new CopyOnWriteArrayList<>(), ids = new CopyOnWriteArrayList<>();
        final List<String> messages = new CopyOnWriteArrayList<>(), errors = new CopyOnWriteArrayList<>();
        @Override public void state(String state, String self, boolean host, int players) {
            states.add(state+":"+players); if (state.equals("connected")) ids.add(self);
        }
        @Override public void message(String sender, String payload) { messages.add(sender+":"+payload); }
        @Override public void error(String e) { errors.add(e); }
    }
    interface Condition { boolean test(); }
    static void waitUntil(Condition test,String msg) throws Exception {
        long until = System.nanoTime() + 12_000_000_000L;
        while (!test.test() && System.nanoTime()<until) Thread.sleep(25);
        check(test.test(),msg);
    }
    static void reject(String s) throws Exception {
        try { RoomInvite.parse(s); } catch (IOException e) { return; }
        throw new AssertionError("Accepted invalid invitation");
    }
    public static void main(String[] args) throws Exception {
        String prefix = "UGR5:192.168.1.2:23456:", good = prefix+"a".repeat(64)+":"+"b".repeat(32);
        check(RoomInvite.parse(good).toString().equals(good),"Invite round trip");
        reject(good.replace("192.168.1.2","8.8.8.8"));
        reject(good.replace("23456","65536"));
        reject(good.replace("UGR5","UGR4"));
        reject(good.substring(0,good.length()-1));
        check(!RoomInvite.randomToken().equals(RoomInvite.randomToken()),"Room randomness");
        System.out.println("PASS: invitation parsing, private endpoint restrictions and random credentials");

        KeyStore ks = KeyStore.getInstance("PKCS12");
        char[] password = "testpass".toCharArray();
        try (InputStream in = Files.newInputStream(Path.of(args[0]))) { ks.load(in,password); }
        X509Certificate cert = (X509Certificate)ks.getCertificate("host");
        LanTls.Identity identity = LanTls.identity((PrivateKey)ks.getKey("host",password),cert);
        LanTls.pinnedTrust(identity.pin).checkServerTrusted(new X509Certificate[]{cert},"EC");
        try {
            LanTls.pinnedTrust("0".repeat(64)).checkServerTrusted(new X509Certificate[]{cert},"EC");
            throw new AssertionError("Wrong certificate pin accepted");
        } catch (java.security.cert.CertificateException expected) {}
        System.out.println("PASS: exact certificate pin accepted; incorrect pin rejected");

        String[] addresses = LanSession.localAddresses();
        if (addresses.length==0) { System.out.println("SKIP: no private LAN interface"); return; }
        String hash="a".repeat(64);
        Events he = new Events(), ce = new Events();
        LanSession host = new LanSession(true,hash,he), client=new LanSession(false,hash,ce);
        List<LanSession> extras=new ArrayList<>();
        try {
            host.startHost(addresses[0],identity);
            RoomInvite inv = RoomInvite.parse(host.getInvitation());
            for (String[] bad : new String[][]{
                {hash,new RoomInvite(inv.address,inv.port,"0".repeat(64),inv.secret).toString()},
                {hash,new RoomInvite(inv.address,inv.port,inv.pin,"0".repeat(32)).toString()},
                {"b".repeat(64),inv.toString()}}) {
                Events err = new Events();
                LanSession rejected = new LanSession(false,bad[0],err); extras.add(rejected);
                rejected.join(bad[1]);
                waitUntil(rejected::isClosed,"Invalid join did not end");
                check(err.ids.isEmpty() && !err.errors.isEmpty(),"Invalid join accepted");
            }
            check(host.getPlayers()==1,"Rejected peers gained seats");
            System.out.println("PASS: live TLS rejects wrong host pin, room secret and game fingerprint");
            client.join(inv.toString());
            waitUntil(() -> ce.states.contains("connected:2") && host.getPlayers()==2,"TLS join failed: "+ce.errors);
            String id = ce.ids.get(0);
            client.send("hello");
            waitUntil(() -> he.messages.contains(id+":hello") && ce.messages.contains(id+":hello"),"Relay failed");
            host.send("world");
            waitUntil(() -> ce.messages.contains("host:world"),"Host relay failed");
            System.out.println("PASS: TLS join and two-way message relay");

            Field up=LanSession.class.getDeclaredField("upstream"); up.setAccessible(true);
            Object old = up.get(client);
            Field sock=old.getClass().getDeclaredField("socket"); sock.setAccessible(true);
            ((Socket)sock.get(old)).close();
            waitUntil(() -> ce.states.stream().anyMatch(x->x.startsWith("reconnecting:")) && upSafe(up,client)!=null && upSafe(up,client)!=old,"Reconnect failed: "+ce.errors);
            waitUntil(() -> ce.ids.size()>=2 && ce.states.get(ce.states.size()-1).equals("connected:2"),"Reconnect state missing");
            check(ce.ids.stream().allMatch(id::equals),"Player ID changed");
            check(host.getPlayers()==2,"Seat lost");
            client.send("after");
            waitUntil(() -> he.messages.contains(id+":after"),"Relay did not recover");
            System.out.println("PASS: forced disconnect reconnects with same player ID and resumes relay");
            client.close();
            waitUntil(() -> host.getPlayers()==1,"Graceful leave did not release seat");
            System.out.println("PASS: guest leave releases seat");
            Events end = new Events(); LanSession next = new LanSession(false,hash,end); extras.add(next);
            next.join(inv.toString()); waitUntil(() -> end.states.contains("connected:2"),"Second connection failed");
            host.close(); waitUntil(next::isClosed,"Host close not received");
            check(end.errors.contains("Host closed the room"),"Closure frame did not reach guest");
            System.out.println("PASS: host closure ends guest session");
        } finally { client.close(); host.close(); for (LanSession extra:extras) extra.close(); }
    }
    static Object upSafe(Field f,Object instance) { try { return f.get(instance); } catch (Exception e) { return null; } }
}
