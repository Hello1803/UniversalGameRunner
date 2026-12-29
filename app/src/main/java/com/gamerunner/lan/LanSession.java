package com.gamerunner.lan;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.*;
import java.util.logging.Logger;
import java.util.logging.Level;

/** Bounded, authenticated TLS relay. Invitations and resume tokens stay native. */
public final class LanSession implements RoomSession {
    public interface Listener {
        void state(String state, String self, boolean host, int players);
        void message(String sender, String payload);
        void error(String description);
    }
    private static final Logger LOG = Logger.getLogger("UGR-LAN");
    public static final int MAX_MESSAGE = 16384;
    private static final int MAGIC = 0x55475235;
    private static final int MSG = 1, COUNT = 2, PING = 3, LEAVE = 4, CLOSED = 5;
    private static final int MAX_CLIENTS = 7;
    private static final long RESERVE_MS = 30000, RECONNECT_MS = 20000;
    private final Listener listener;
    private final String fingerprint;
    private final boolean host;
    private final String resumeToken = RoomInvite.randomToken();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicBoolean joining = new AtomicBoolean(false);
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final Map<String, Seat> seats = new HashMap<>();
    private final Semaphore slots = new Semaphore(14);
    private final RoomAttemptLimiter attempts = new RoomAttemptLimiter();
    private final ScheduledExecutorService pulse = Executors.newSingleThreadScheduledExecutor(r -> daemon("lan-pulse", r));
    private final ThreadPoolExecutor relay = new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(128), r -> daemon("lan-relay", r));
    private volatile SSLServerSocket server;
    private volatile Peer upstream;
    private volatile RoomInvite invite;
    private volatile String self;
    private volatile int players;

    private static class Rejected extends IOException { Rejected(String message) { super(message); } }
    private static final class Seat {
        final String id = UUID.randomUUID().toString();
        Peer active;
        long until;
    }
    private interface Frame { void write(DataOutputStream out) throws IOException; }
    private static final class Peer {
        final SSLSocket socket;
        final DataInputStream in;
        final DataOutputStream out;
        final BlockingQueue<Frame> queue = new ArrayBlockingQueue<>(128);
        Peer(SSLSocket socket) throws IOException {
            this.socket = socket;
            in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        }
        void startWriter() {
            thread("lan-writer", () -> {
                try {
                    while (!socket.isClosed()) {
                        Frame frame = queue.poll(1, TimeUnit.SECONDS);
                        if (frame != null) { frame.write(out); out.flush(); }
                    }
                } catch (IOException | InterruptedException e) { closeSocket(socket); }
            });
        }
        void offer(Frame frame) { if (!socket.isClosed() && !queue.offer(frame)) closeSocket(socket); }
        void ping() { offer(out -> out.writeByte(PING)); }
        void count(int count) { offer(out -> { out.writeByte(COUNT); out.writeInt(count); }); }
        void message(String sender, String data) {
            offer(out -> { out.writeByte(MSG); out.writeUTF(sender); writeText(out, data); });
        }
        void finish(int frame) {
            queue.clear();
            offer(out -> { out.writeByte(frame); out.flush(); closeSocket(socket); });
            thread("lan-close-timeout", () -> { sleep(350); closeSocket(socket); });
        }
    }
    public LanSession(boolean host, String fingerprint, Listener listener) {
        if (!fingerprint.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Missing package fingerprint");
        this.host = host; this.fingerprint = fingerprint; this.listener = listener;
        self = host ? "host" : "";
    }
    public static String[] localAddresses() throws SocketException {
        ArrayList<String> result = new ArrayList<>();
        Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface nif = interfaces.nextElement();
            if (!nif.isUp() || nif.isLoopback()) continue;
            Enumeration<InetAddress> addresses = nif.getInetAddresses();
            while (addresses.hasMoreElements()) {
                InetAddress addr = addresses.nextElement();
                if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) result.add(addr.getHostAddress());
            }
        }
        return result.toArray(new String[0]);
    }
    static InetAddress privateAddress(String value) throws IOException {
        if (!value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) throw new IOException("Enter a private IPv4 address");
        String[] parts = value.split("\\.");
        byte[] raw = new byte[4];
        for (int i = 0; i < 4; i++) {
            int n = Integer.parseInt(parts[i]);
            if (n > 255) throw new IOException("Invalid IPv4 address");
            raw[i] = (byte)n;
        }
        InetAddress addr = InetAddress.getByAddress(raw);
        if (!addr.isSiteLocalAddress()) throw new IOException("Only private LAN addresses are supported");
        return addr;
    }
    public String getAddress() { return invite == null ? null : invite.address; }
    public int getPort() { return invite == null ? 0 : invite.port; }
    public String getInvitation() { return invite == null ? null : invite.toString(); }
    public boolean isHost() { return host; }
    public int getPlayers() { return players; }
    public boolean isClosed() { return closed.get(); }

    public void startHost(String ip, LanTls.Identity identity) throws IOException {
        if (!host || closed.get() || server != null) throw new IOException("Invalid session state");
        SSLServerSocket created = (SSLServerSocket) identity.context.getServerSocketFactory().createServerSocket();
        try {
            created.setEnabledProtocols(LanTls.protocols(created.getSupportedProtocols()));
            created.setNeedClientAuth(false);
            created.bind(new InetSocketAddress(privateAddress(ip), 0), 8);
            invite = new RoomInvite(ip, created.getLocalPort(), identity.pin, RoomInvite.randomToken());
            server = created;
            if (closed.get()) throw new IOException("Room closed");
            players = 1;
            pulse.scheduleAtFixedRate(this::tick, 2, 2, TimeUnit.SECONDS);
            listener.state("connected", self, true, players);
            thread("lan-accept", this::accept);
        } catch (IOException | RuntimeException e) {
            try { created.close(); } catch (IOException ignored) {}
            throw e;
        }
    }
    private void accept() {
        try {
            while (!closed.get()) {
                SSLSocket socket = (SSLSocket) server.accept();
                if (!socket.getInetAddress().isSiteLocalAddress() ||
                    !attempts.allow(socket.getInetAddress().getHostAddress(), now()) || !slots.tryAcquire()) {
                    closeSocket(socket); continue;
                }
                sockets.add(socket);
                if (closed.get()) { closeSocket(socket); sockets.remove(socket); slots.release(); break; }
                thread("lan-peer", () -> acceptPeer(socket));
            }
        } catch (IOException e) {
            if (!closed.get()) { listener.error("Room stopped"); close(); }
        }
    }
    private void acceptPeer(SSLSocket socket) {
        Peer peer = null;
        String token = null;
        Seat seat = null;
        boolean graceful = false;
        try {
            socket.setSoTimeout(6000); socket.setTcpNoDelay(true);
            socket.startHandshake();
            peer = new Peer(socket);
            if (peer.in.readInt() != MAGIC) throw new Rejected("Invalid protocol");
            String game = peer.in.readUTF(), secret = peer.in.readUTF(), providedToken = peer.in.readUTF();
            if (!fingerprint.equals(game) || !RoomInvite.matches(invite.secret, secret) ||
                !providedToken.matches("[0-9a-f]{32}")) {
                peer.out.writeBoolean(false); peer.out.flush(); return;
            }
            token = providedToken;
            synchronized (seats) {
                if (closed.get()) return;
                prune();
                seat = seats.get(token);
                if (seat == null) {
                    if (seats.size() >= MAX_CLIENTS) {
                        peer.out.writeBoolean(false); peer.out.flush(); return;
                    }
                    seat = new Seat(); seats.put(token, seat);
                }
                if (seat.active != null) closeSocket(seat.active.socket);
                seat.active = peer; seat.until = 0;
            }
            peer.out.writeBoolean(true); peer.out.writeUTF(seat.id);
            synchronized (seats) { peer.out.writeInt(seats.size()+1); }
            peer.out.flush();
            socket.setSoTimeout(8500);
            peer.startWriter();
            announce();
            long start = now(); int count = 0;
            while (!closed.get()) {
                int type = peer.in.readUnsignedByte();
                if (now()-start >= 1000) { start = now(); count = 0; }
                if (++count > 121) throw new IOException("Message rate exceeded");
                if (type == PING) continue;
                if (type == LEAVE) { graceful = true; break; }
                if (type != MSG) throw new IOException("Invalid frame");
                String data = readText(peer.in);
                final String id = seat.id; final Peer source = peer; final Seat current = seat;
                enqueue(() -> {
                    synchronized (seats) { if (current.active != source) return; }
                    broadcast(id, data);
                });
            }
        } catch (IOException | RuntimeException e) {
            if (!closed.get() && peer == null) LOG.log(Level.WARNING, "Host TLS handshake failed", e);
        } finally {
            closeSocket(socket); sockets.remove(socket); slots.release();
            if (seat != null) {
                synchronized (seats) {
                    if (seat.active == peer) {
                        seat.active = null;
                        if (graceful) seats.remove(token); else seat.until = now()+RESERVE_MS;
                    }
                }
                if (!closed.get()) announce();
            }
        }
    }
    public void join(String invitation) {
        if (host || closed.get() || !joining.compareAndSet(false,true)) throw new IllegalStateException("Invalid session state");
        thread("lan-join", () -> {
            try {
                invite = RoomInvite.parse(invitation);
                SSLContext context = LanTls.client(invite.pin);
                pulse.scheduleAtFixedRate(this::tick, 2, 2, TimeUnit.SECONDS);
                long deadline = 0;
                boolean everConnected = false;
                while (!closed.get()) {
                    SSLSocket socket = null;
                    Peer peer = null;
                    try {
                        socket = (SSLSocket) context.getSocketFactory().createSocket();
                        sockets.add(socket);
                        if (closed.get()) break;
                        socket.setEnabledProtocols(LanTls.protocols(socket.getSupportedProtocols()));
                        socket.connect(new InetSocketAddress(privateAddress(invite.address), invite.port), 4000);
                        socket.setTcpNoDelay(true); socket.setSoTimeout(6000);
                        socket.startHandshake();
                        peer = new Peer(socket);
                        peer.out.writeInt(MAGIC); peer.out.writeUTF(fingerprint); peer.out.writeUTF(invite.secret);
                        peer.out.writeUTF(resumeToken); peer.out.flush();
                        if (!peer.in.readBoolean()) throw new Rejected("Invite rejected: wrong game, invalid invitation or room full");
                        String id = peer.in.readUTF();
                        int count = peer.in.readInt();
                        if (count < 1 || count > 8) throw new IOException("Invalid room size");
                        if (closed.get()) break;
                        self = id; players = count;
                        socket.setSoTimeout(8500);
                        peer.startWriter(); upstream = peer;
                        deadline = 0; everConnected = true;
                        listener.state("connected", self, false, players);
                        while (!closed.get()) {
                            int type = peer.in.readUnsignedByte();
                            if (type == MSG) listener.message(peer.in.readUTF(), readText(peer.in));
                            else if (type == COUNT) {
                                int n = peer.in.readInt();
                                if (n < 1 || n > 8) throw new IOException("Invalid room size");
                                players = n; listener.state("connected", self, false, players);
                            } else if (type == CLOSED) throw new Rejected("Host closed the room");
                            else if (type != PING) throw new IOException("Invalid room message");
                        }
                    } catch (SSLHandshakeException | Rejected e) {
                        if (!closed.get()) {
                            if (e instanceof SSLHandshakeException) LOG.log(Level.WARNING, "Guest TLS handshake failed", e);
                            listener.error(e instanceof Rejected ? e.getMessage() : "Secure handshake failed. Check the new invitation; see UGR-LAN log.");
                        }
                        break;
                    } catch (IOException e) {
                        if (closed.get()) break;
                        if (peer == null) LOG.log(Level.WARNING, "Guest transport/TLS setup failed", e);
                        if (upstream == peer) upstream = null;
                        if (!everConnected) { listener.error("Could not connect to the room. Check invitation and Wi-Fi."); break; }
                        if (deadline == 0) {
                            deadline = now()+RECONNECT_MS;
                            listener.state("reconnecting", self, false, players);
                        }
                    } finally {
                        boolean active = peer != null && upstream == peer;
                        if (active) upstream = null;
                        if (socket != null) {
                            // A local close gives an active writer a short chance to send LEAVE.
                            if (!closed.get() || !active) closeSocket(socket);
                            sockets.remove(socket);
                        }
                    }
                    if (closed.get()) break;
                    if (deadline != 0 && now() >= deadline) { listener.error("Reconnect window expired"); break; }
                    sleep(800);
                }
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                if (!closed.get()) {
                    // Do not log raw invitations or game payloads.
                    LOG.log(Level.WARNING, "Guest connection initialization failed: " + e.getClass().getSimpleName());
                    listener.error("Could not start secure connection");
                }
            } finally { close(); }
        });
    }
    private void tick() {
        if (closed.get()) return;
        if (host) {
            boolean changed;
            synchronized (seats) { changed = prune(); for (Seat s : seats.values()) if (s.active != null) s.active.ping(); }
            if (changed) announce();
        } else { Peer p = upstream; if (p != null) p.ping(); }
    }
    // Caller holds seats lock.
    private boolean prune() {
        return seats.values().removeIf(s -> s.active == null && now() >= s.until);
    }
    private void announce() {
        enqueue(() -> {
            synchronized (seats) {
                if (closed.get()) return;
                players = seats.size()+1;
                for (Seat s : seats.values()) if (s.active != null) s.active.count(players);
                listener.state("connected", self, true, players);
            }
        });
    }
    private void broadcast(String sender, String payload) {
        if (closed.get()) return;
        listener.message(sender, payload);
        synchronized (seats) {
            for (Seat s : seats.values()) if (s.active != null) s.active.message(sender,payload);
        }
    }
    public void send(String payload) {
        if (closed.get() || payload.getBytes(StandardCharsets.UTF_8).length > MAX_MESSAGE) return;
        if (host) enqueue(() -> broadcast(self, payload));
        else {
            Peer p = upstream;
            if (p != null) p.offer(out -> { out.writeByte(MSG); writeText(out,payload); });
        }
    }
    private void enqueue(Runnable task) {
        if (closed.get()) return;
        try { relay.execute(task); }
        catch (RejectedExecutionException e) { if (!closed.get()) { listener.error("Room overloaded"); close(); } }
    }
    private static void writeText(DataOutputStream out, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        if (b.length > MAX_MESSAGE) throw new IOException("Message too large");
        out.writeInt(b.length); out.write(b);
    }
    private static String readText(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MAX_MESSAGE) throw new IOException("Invalid message size");
        byte[] b = new byte[n]; in.readFully(b); return new String(b, StandardCharsets.UTF_8);
    }
    private static long now() { return System.nanoTime()/1_000_000L; }
    private static Thread daemon(String name, Runnable r) { Thread t = new Thread(r,name); t.setDaemon(true); return t; }
    private static void thread(String name, Runnable r) { daemon(name,r).start(); }
    private static void sleep(int ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    private static void closeSocket(Socket s) { try { s.close(); } catch (IOException ignored) {} }
    @Override public void close() {
        if (!closed.compareAndSet(false,true)) return;
        pulse.shutdownNow(); relay.shutdownNow();
        try { if (server != null) server.close(); } catch (IOException ignored) {}
        Set<Socket> finishing = new HashSet<>();
        if (host) synchronized (seats) {
            for (Seat s : seats.values()) if (s.active != null) {
                finishing.add(s.active.socket); s.active.finish(CLOSED);
            }
            seats.clear();
        } else {
            Peer p = upstream;
            if (p != null) { finishing.add(p.socket); p.finish(LEAVE); }
        }
        for (Socket socket : sockets) if (!finishing.contains(socket)) closeSocket(socket);
        sockets.clear();
        players = 0; listener.state("disconnected",self,host,0);
    }
}
