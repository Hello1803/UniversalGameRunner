package com.gamerunner.lan;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.*;

/** Native TLS client to a trusted, explicitly configured relay. No WebView credentials. */
public final class RemoteSession implements RoomSession {
    private static final int MAGIC=0x55475239, MSG=1, COUNT=2, PING=3, LEAVE=4, CLOSED=5;
    private static final int MAX=LanSession.MAX_MESSAGE;
    private final boolean host;
    private final String fingerprint, resume=RoomInvite.randomToken();
    private final LanSession.Listener listener;
    private final AtomicBoolean closed=new AtomicBoolean(), started=new AtomicBoolean();
    private final ScheduledExecutorService pulse=Executors.newSingleThreadScheduledExecutor(r->daemon("online-pulse",r));
    private volatile RemoteInvite invite;
    private volatile SSLSocket socket;
    private volatile Peer peer;
    private volatile String self="";
    private volatile int players;
    private volatile boolean authenticated;
    private interface Frame { void write(DataOutputStream out) throws IOException; }
    private static final class Rejected extends IOException { Rejected(String m){super(m);} }
    private static final class Peer {
        final SSLSocket socket;
        final DataInputStream in;
        final DataOutputStream out;
        final BlockingQueue<Frame> queue=new ArrayBlockingQueue<>(128);
        Peer(SSLSocket s) throws IOException {
            socket=s; in=new DataInputStream(new BufferedInputStream(s.getInputStream()));
            out=new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
        }
        void start(){ daemon("online-writer",()->{
            try {
                while(!socket.isClosed()){
                    Frame f=queue.poll(1,TimeUnit.SECONDS);
                    if(f!=null){ f.write(out); out.flush(); }
                }
            } catch(IOException|InterruptedException e){closeSocket(socket);}
        }).start(); }
        void offer(Frame f){if(!socket.isClosed()&&!queue.offer(f))closeSocket(socket);}
        void finish(){
            queue.clear(); offer(out->{out.writeByte(LEAVE);out.flush();closeSocket(socket);});
            daemon("online-close",()->{sleep(350);closeSocket(socket);}).start();
        }
    }
    public RemoteSession(boolean host,String fingerprint,LanSession.Listener listener) {
        if(!fingerprint.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Missing game fingerprint");
        this.host=host;this.fingerprint=fingerprint;this.listener=listener;
    }
    public void startHost(RemoteInvite.Setup setup) throws IOException {
        if(!host||closed.get()||!started.compareAndSet(false,true))throw new IOException("Invalid session state");
        invite=setup.newInvite(); launch(setup.hostKey);
    }
    public void join(RemoteInvite invitation) {
        if(host||closed.get()||!started.compareAndSet(false,true))throw new IllegalStateException("Invalid session state");
        invite=invitation; launch("");
    }
    private void launch(String hostKey) {
        daemon("online-connect",()->connect(hostKey)).start();
    }
    private void connect(String hostKey) {
        boolean ever=false; long deadline=0;
        try {
            SSLContext context=LanTls.client(invite.pin);
            pulse.scheduleAtFixedRate(()->{Peer p=peer;if(p!=null)p.offer(out->out.writeByte(PING));},2,2,TimeUnit.SECONDS);
            while(!closed.get()){
                SSLSocket s=null; Peer p=null;
                try {
                    s=(SSLSocket)context.getSocketFactory().createSocket();
                    socket=s;
                    if(closed.get())break;
                    s.setEnabledProtocols(LanTls.protocols(s.getSupportedProtocols()));
                    s.connect(new InetSocketAddress(invite.address,invite.port),5000);
                    s.setSoTimeout(7000);s.setTcpNoDelay(true);s.startHandshake();
                    p=new Peer(s);
                    p.out.writeInt(MAGIC);p.out.writeByte(host?1:2);
                    p.out.writeUTF(fingerprint);p.out.writeUTF(invite.room);p.out.writeUTF(invite.secret);
                    p.out.writeUTF(resume);p.out.writeUTF(hostKey);p.out.flush();
                    if(!p.in.readBoolean())throw new Rejected("Relay rejected room: check setup, invitation, matching game and available seats.");
                    String id=p.in.readUTF();int n=p.in.readInt();
                    if((host&&!id.equals("host"))||(!host&&!id.matches("[0-9a-f-]{36}"))||n<1||n>8)
                        throw new IOException("Invalid relay response");
                    if(closed.get())break;
                    self=id;players=n;authenticated=true;
                    s.setSoTimeout(8500);p.start();peer=p;
                    if(closed.get())break;
                    ever=true;deadline=0;
                    listener.state("connected",self,host,players);
                    while(!closed.get()){
                        int type=p.in.readUnsignedByte();
                        if(type==MSG){
                            String sender=p.in.readUTF();
                            if(!sender.equals("host")&&!sender.matches("[0-9a-f-]{36}"))throw new IOException("Invalid sender");
                            listener.message(sender,readText(p.in));
                        } else if(type==COUNT){
                            n=p.in.readInt();if(n<1||n>8)throw new IOException("Invalid player count");
                            players=n;listener.state("connected",self,host,players);
                        } else if(type==CLOSED)throw new Rejected("Host closed the online room");
                        else if(type!=PING)throw new IOException("Invalid relay frame");
                    }
                } catch(SSLHandshakeException e){
                    if(!closed.get())listener.error("Online TLS verification failed. Check the relay certificate and setup code.");
                    break;
                } catch(Rejected e){
                    if(!closed.get())listener.error(e.getMessage());break;
                } catch(IOException e){
                    if(closed.get())break;
                    if(host||!ever){listener.error(host&&ever?"Host connection lost; online room ended.":"Could not reach the online relay.");break;}
                    if(deadline==0){deadline=now()+20000;listener.state("reconnecting",self,false,players);}
                } finally {
                    // A graceful close owns the writer/socket until its LEAVE frame or timeout.
                    boolean graceful=closed.get()&&p!=null&&p==peer;
                    if(peer==p)peer=null;
                    if(socket==s)socket=null;
                    if(s!=null&&!graceful)closeSocket(s);
                }
                if(deadline!=0&&now()>=deadline){listener.error("Online reconnect window expired");break;}
                if(!closed.get())sleep(800);
            }
        } catch(GeneralSecurityException|RuntimeException e){
            if(!closed.get())listener.error("Unable to initialize the online connection.");
        } finally {close();}
    }
    @Override public String getInvitation(){return authenticated&&invite!=null?invite.toString():null;}
    @Override public boolean isHost(){return host;}
    @Override public int getPlayers(){return players;}
    @Override public boolean isClosed(){return closed.get();}
    @Override public void send(String payload){
        if(closed.get()||payload==null)return;
        byte[] bytes=payload.getBytes(StandardCharsets.UTF_8);if(bytes.length>MAX)return;
        Peer p=peer;if(p!=null)p.offer(out->{out.writeByte(MSG);out.writeInt(bytes.length);out.write(bytes);});
    }
    private static String readText(DataInputStream in)throws IOException{
        int n=in.readInt();if(n<0||n>MAX)throw new IOException("Invalid message size");
        byte[] b=new byte[n];in.readFully(b);return new String(b,StandardCharsets.UTF_8);
    }
    @Override public void close(){
        if(!closed.compareAndSet(false,true))return;
        pulse.shutdownNow();
        Peer p=peer;SSLSocket s=socket;
        if(p!=null)p.finish();else if(s!=null)closeSocket(s);
        players=0;listener.state("disconnected",self,host,0);
    }
    private static long now(){return System.nanoTime()/1_000_000L;}
    private static void sleep(int ms){try{Thread.sleep(ms);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    private static Thread daemon(String n,Runnable r){Thread t=new Thread(r,n);t.setDaemon(true);return t;}
    private static void closeSocket(Socket s){try{s.close();}catch(IOException ignored){}}
}
