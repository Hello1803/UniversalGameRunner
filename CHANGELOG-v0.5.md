# v0.5.0 — Secure LAN and short reconnect

## Changes

- Existing v0.4 launcher, game imports, isolated saves, package updates/exports,
  built-in games and examples retained. Application ID com.gamerunner;
  versionCode 5. Install in place using the same debug signing key.
- Native LAN now uses standard TLS 1.2/1.3. Android Keystore holds the host EC
  identity key. Guests verify the exact host certificate fingerprint from a
  privately shared invitation. Each room generates a fresh 128-bit secret.
- The full UGR5 invitation includes the endpoint, certificate pin and room
  secret; copy/share it privately. Discovery now uses a separate secure service
  type and does not advertise credentials. Older plaintext rooms are incompatible.
- Guest heartbeat and short retry window; host reserves disconnected seats for
  30 seconds so a returning guest can keep its ID. A graceful leave releases a
  seat immediately if delivered; host closure terminates guests if delivered.
- Native session temporarily survives up to 60 seconds in the background to
  share an invitation or adjust network settings, subject to Android lifecycle.
- Existing JavaScript message format is retained with a new "reconnecting" state.
  Games implement their own resync; the relay does not replay lost actions.

## Verification completed in the development workspace

- Java core compiled successfully; existing ZIP extraction, package replacement,
  rollback and rate-limit tests passed.
- Invitation parsing, private address restrictions, random tokens and certificate
  pinning passed on unmodified production Java code.
- TLS transport tests passed on a temporary desktop loopback test copy (only its
  address policy allowed loopback; no relaxation is shipped): invalid pin, secret
  and game hash rejected; two-way relay; forced transport loss with same ID and
  recovered relay; guest leave; host close.
- No Android APK build, Android Keystore handshake, real Wi-Fi/discovery, visual
  UI or two-phone test was performed in this workspace. The Android SDK and
  required Gradle distribution are not installed here.

## Device acceptance tests

1. Build/install on both phones without uninstalling and verify imported games,
   favorites and saved progress are retained.
2. Confirm built-in game, HTML game and ZIP game still run.
3. Import the same LAN Tic Tac Toe ZIP (unchanged from v0.4), host, copy/share
   invitation, and join. Check moves and reset synchronize.
4. Confirm nearby-room discovery and manual join both work.
5. Modify one hex digit of the invitation's pin; connection must fail. Restore
   pin and modify one secret digit; join must fail. Use a different game ZIP;
   joining must fail. Do not expose valid invitations in screenshots or logs.
6. During an active match, turn guest Wi-Fi off for a few seconds and back on
   (host stays in the game; host IP must stay unchanged). Confirm guest
   reconnects and sees the existing board; check moves again.
7. Leave on the guest and confirm host shows one player. Rejoin in a new game.
8. Close the host room and confirm the guest disconnects. Test leaving the
   network longer than the reconnect window, then starting a fresh room.
9. Verify room closes on exiting the game and after remaining backgrounded for
   about 60 seconds, insofar as Android keeps the process alive.

## Limitations

Invitations are bearer credentials; share securely and restart the room to
invalidate a leaked invitation. No online matchmaking, account authentication,
QR scanner, host failover or persistent background room hosting. Reconnect
depends on IP reachability, the host remaining alive, and Android lifecycle.
Flow control and message size/rate limits restrict abuse; this is not an audited
security product. Network failures or overload can still terminate a room.
