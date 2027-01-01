package com.gamerunner.lan;

import java.security.GeneralSecurityException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class SignalEnvelope {
    private SignalEnvelope() {}
    public static byte[] seal(SecretKey key, byte[] context, byte[] plain) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key);
        cipher.updateAAD(context);
        byte[] nonce = cipher.getIV();
        if (nonce.length != 12) throw new GeneralSecurityException("Unexpected nonce size");
        byte[] encrypted = cipher.doFinal(plain);
        byte[] packet = new byte[12 + encrypted.length];
        System.arraycopy(nonce,0,packet,0,12);
        System.arraycopy(encrypted,0,packet,12,encrypted.length);
        return packet;
    }
    public static byte[] open(SecretKey key, byte[] context, byte[] packet) throws GeneralSecurityException {
        if (packet.length < 28 || packet.length > 40000) throw new GeneralSecurityException("Invalid envelope size");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,packet,0,12));
        cipher.updateAAD(context);
        return cipher.doFinal(packet,12,packet.length-12);
    }
}
