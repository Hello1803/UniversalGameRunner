package com.gamerunner.lan;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

public final class RemoteSessionTest {
    static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
    interface Condition {boolean test();}
    static void waitUntil(Condition c,String message)throws Exception{
        long stop=System.nanoTime()+15_000_000_000L;
        while(!c.test()&&System.nanoTime()<stop)Thread.sleep(25);
        check(c.test(),message);
    }
    static class Events implements LanSession.Listener {
        final List<String> states=new CopyOnWriteArrayList<>(), ids=new CopyOnWriteArrayList<>(),
            messages=new CopyOnWriteArrayList<>(), errors=new CopyOnWriteArrayList<>();
        public void state(String state,String self,boolean host,int players){
            states.add(state+":"+players);if(state.equals("connected"))ids.add(self);
        }
        public void message(String sender,String payload){messages.add(sender+":"+payload);}
        public void error(String e){errors.add(e);}
    }
    public static void main(String[] args)throws Exception{
        String setup=args[0],hash="a".repeat(64);
        RemoteInvite.Setup config=RemoteInvite.Setup.parse(setup);
        RemoteInvite sample=config.newInvite();
        check(RemoteInvite.parse(sample.toString()).toString().equals(sample.toString()),"Invite round trip");
        for(String broken:new String[]{sample.toString().replace("UGR9:","UGR5:"),sample.toString()+":x",
            sample.toString().replace(config.address,"http://bad"),sample.toString().replace(config.address,"a/b")}){
            try{RemoteInvite.parse(broken);throw new AssertionError("Invalid invite accepted");}catch(IOException ignored){}
        }
        List<RemoteSession> sessions=new ArrayList<>();
        try{
            Events badHostEvents=new Events();
            RemoteSession badHost=new RemoteSession(true,hash,badHostEvents);sessions.add(badHost);
            badHost.startHost(RemoteInvite.Setup.parse(setup.substring(0,setup.length()-32)+"0".repeat(32)));
            waitUntil(badHost::isClosed,"Wrong host key not rejected");
            check(badHostEvents.ids.isEmpty()&&!badHostEvents.errors.isEmpty(),"Wrong host key accepted");

            Events h=new Events(),g=new Events();
            RemoteSession host=new RemoteSession(true,hash,h);sessions.add(host);
            host.startHost(config);
            waitUntil(()->h.states.contains("connected:1")&&host.getInvitation()!=null,"Host start failed "+h.errors);
            RemoteInvite inv=RemoteInvite.parse(host.getInvitation());
            for(String[] attempt:new String[][]{
                {hash,inv.toString().replace(inv.pin,"0".repeat(64))},
                {hash,inv.toString().replace(inv.secret,"0".repeat(32))},
                {"b".repeat(64),inv.toString()}}){
                Events e=new Events();RemoteSession rejected=new RemoteSession(false,attempt[0],e);sessions.add(rejected);
                rejected.join(RemoteInvite.parse(attempt[1]));
                waitUntil(rejected::isClosed,"Invalid guest did not close");
                check(e.ids.isEmpty()&&!e.errors.isEmpty(),"Invalid guest admitted");
            }
            check(host.getPlayers()==1,"Invalid guests consumed seats");
            System.out.println("PASS: relay host key, TLS certificate pin, invitation secret and game/pack fingerprint rejection");

            RemoteSession guest=new RemoteSession(false,hash,g);sessions.add(guest);
            guest.join(inv);
            waitUntil(()->g.states.contains("connected:2")&&host.getPlayers()==2,"Join failed "+g.errors);
            String id=g.ids.get(0);
            guest.send("{\"move\":1}");
            waitUntil(()->h.messages.contains(id+":{\"move\":1}")&&g.messages.contains(id+":{\"move\":1}"),"Guest message relay failed");
            host.send("{\"turn\":2}");
            waitUntil(()->g.messages.contains("host:{\"turn\":2}")&&h.messages.contains("host:{\"turn\":2}"),"Host message relay failed");
            System.out.println("PASS: real TLS online room and bidirectional game-message relay");

            Field socket=RemoteSession.class.getDeclaredField("socket");socket.setAccessible(true);
            Socket old=(Socket)socket.get(guest);old.close();
            waitUntil(()->g.states.stream().anyMatch(x->x.startsWith("reconnecting:")) &&
                g.ids.size()>=2 && g.states.get(g.states.size()-1).equals("connected:2"),"Guest reconnect failed "+g.errors);
            check(g.ids.stream().allMatch(id::equals),"Guest ID changed");
            guest.send("{\"again\":true}");
            waitUntil(()->h.messages.contains(id+":{\"again\":true}"),"Relay after reconnect failed");
            System.out.println("PASS: online guest reconnect preserves player ID");
            guest.close();
            waitUntil(()->host.getPlayers()==1,"Graceful leave did not release seat");
            Events end=new Events();RemoteSession next=new RemoteSession(false,hash,end);sessions.add(next);
            next.join(inv);waitUntil(()->end.states.contains("connected:2"),"Rejoin failed");
            host.close();waitUntil(next::isClosed,"Host close did not end guest");
            check(end.errors.contains("Host closed the online room"),"Host CLOSED event not received");
            System.out.println("PASS: online guest leave and host closure");
        }finally{for(RemoteSession s:sessions)s.close();}
    }
}
