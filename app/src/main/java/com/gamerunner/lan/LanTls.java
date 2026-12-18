package com.gamerunner.lan;

import javax.net.ssl.*;
import java.net.Socket;
import java.security.*;
import java.security.cert.*;
import java.util.Arrays;

/** Standard TLS, with the host certificate explicitly pinned by the invitation. */
public final class LanTls {
    private LanTls() {}
    public static final class Identity {
        final SSLContext context;
        final String pin;
        Identity(SSLContext context, String pin) { this.context = context; this.pin = pin; }
    }
    static String pin(X509Certificate cert) throws GeneralSecurityException {
        return RoomInvite.hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
    }
    public static Identity identity(PrivateKey key, X509Certificate cert) throws GeneralSecurityException {
        cert.checkValidity();
        X509KeyManager manager = new X509KeyManager() {
            @Override public String[] getClientAliases(String type, Principal[] issuers) { return null; }
            @Override public String chooseClientAlias(String[] types, Principal[] issuers, Socket socket) { return null; }
            @Override public String[] getServerAliases(String type, Principal[] issuers) {
                return ("EC".equalsIgnoreCase(type) || "ECDSA".equalsIgnoreCase(type)) ? new String[]{"host"} : null;
            }
            @Override public String chooseServerAlias(String type, Principal[] issuers, Socket socket) {
                return getServerAliases(type, issuers) == null ? null : "host";
            }
            @Override public X509Certificate[] getCertificateChain(String alias) {
                return "host".equals(alias) ? new X509Certificate[]{cert} : null;
            }
            @Override public PrivateKey getPrivateKey(String alias) { return "host".equals(alias) ? key : null; }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(new KeyManager[]{manager}, null, new SecureRandom());
        return new Identity(context, pin(cert));
    }
    static X509TrustManager pinnedTrust(String expected) {
        if (!expected.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid pin");
        return new X509TrustManager() {
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            @Override public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
                throw new CertificateException("Client certificates not supported");
            }
            @Override public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                if (chain == null || chain.length == 0) throw new CertificateException("Missing host certificate");
                chain[0].checkValidity();
                try {
                    if (!RoomInvite.matches(expected, pin(chain[0]))) throw new CertificateException("Host identity mismatch");
                } catch (GeneralSecurityException e) { throw new CertificateException("Host identity verification failed", e); }
            }
        };
    }
    static SSLContext client(String pin) throws GeneralSecurityException {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[]{pinnedTrust(pin)}, new SecureRandom());
        return context;
    }
    static String[] protocols(String[] supported) {
        return Arrays.stream(supported).filter(p -> p.equals("TLSv1.2") || p.equals("TLSv1.3")).toArray(String[]::new);
    }
}
