package com.gamerunner.lan;
import java.util.Arrays;
import java.security.GeneralSecurityException;
import javax.crypto.KeyGenerator;
public class SignalEnvelopeTest {
    public static void main(String[] args) throws Exception {
        KeyGenerator generator=KeyGenerator.getInstance("AES");
        generator.init(256);
        var key=generator.generateKey();
        byte[] context="pair/game/offer/random".getBytes(), data=new byte[34000];
        byte[] packet=SignalEnvelope.seal(key,context,data);
        if (!Arrays.equals(data,SignalEnvelope.open(key,context,packet))) throw new AssertionError();
        for(int i=0;i<3;i++){
            if(i==2)packet[30]^=1;
            try {
                SignalEnvelope.open(i==0?generator.generateKey():key,i==1?"other".getBytes():context,packet);
                throw new AssertionError();
            } catch(GeneralSecurityException expected) {}
        }
        System.out.println("PASS: signaling envelope roundtrip and rejection of wrong key, context and edited packet");
    }
}
