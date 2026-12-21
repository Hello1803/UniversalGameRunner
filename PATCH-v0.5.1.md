# v0.5.1 — Android TLS signing compatibility

A reported v0.5.0 error, "Secure handshake failed or host identity could not be
verified", exposed an Android-specific omission in the host Keystore setup.

- Authorize raw ECDSA signing via DIGEST_NONE, required by TLS stacks that hash
  handshake data before asking a Keystore key to sign.
- Generate the TLS-compatible key using a new alias (ugr-lan-identity-v2).
  Android Keystore authorizations on existing keys cannot be amended.
  No app data is cleared; the previous identity is not reused.
- Preserve TLS 1.2/1.3, certificate pinning, room secret, package fingerprint,
  and all existing save data. No plaintext or trust-all fallback.
- Log host/guest TLS failures using the UGR-LAN tag; no invitation, room
  secret or game message is intentionally logged.
- Version code 6, version name 0.5.1. Install with adb install -r on both
  devices using the same debug signing key.

After upgrading, close previous rooms, create a new room, and send a NEW
invitation. Old invitations refer to a prior identity/room and are invalid.

If the patch does not resolve the error:
1. Connect wireless ADB on both phones.
2. Clear logcat on each device, reproduce the failure once, then capture
   adb -s <host-address> logcat -d -s UGR-LAN:V
   adb -s <guest-address> logcat -d -s UGR-LAN:V
3. Share only relevant exception lines. Do not send the actual invitation.

The change addresses a documented Android KeyGenParameterSpec TLS requirement.
Desktop Java regression testing cannot exercise Android Keystore; actual
Android handshake and APK build still need testing on the phones.
