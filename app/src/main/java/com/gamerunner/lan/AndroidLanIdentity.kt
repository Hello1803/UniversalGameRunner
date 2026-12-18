package com.gamerunner.lan

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.security.auth.x500.X500Principal

object AndroidLanIdentity {
    // Keystore authorizations cannot be changed on an existing key.
    // Use a new alias so upgrading creates a TLS-compatible identity automatically.
    private const val ALIAS = "ugr-lan-identity-v2"

    @Synchronized
    fun load(): LanTls.Identity {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keys.containsAlias(ALIAS)) {
            val now = System.currentTimeMillis()
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            generator.initialize(KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            ).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                // Android TLS may pre-hash the handshake and request raw ECDSA.
                // DIGEST_NONE authorizes that operation; TLS still hashes its transcript.
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setCertificateSubject(X500Principal("CN=Game Runner LAN"))
                .setCertificateSerialNumber(BigInteger.ONE)
                .setCertificateNotBefore(Date(now - 86400000L))
                .setCertificateNotAfter(Date(now + 315360000000L))
                .setUserAuthenticationRequired(false)
                .build())
            generator.generateKeyPair()
        }
        val key = keys.getKey(ALIAS, null) as PrivateKey
        val cert = keys.getCertificate(ALIAS) as X509Certificate
        return LanTls.identity(key, cert)
    }
}
