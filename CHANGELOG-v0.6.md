# v0.6.0 — Native game SDK and multiplayer QoL

## Room interface
- Native dark room panels match the launcher design: game title, actions, live
  player count, room status and dedicated host/join/discovery screens.
- Host displays a QR encoding the existing full UGR5 invitation. Guest scans
  it using the in-app camera scanner; no clipboard relay is necessary. Camera
  permission is requested by native scanning; WebView permissions remain denied.
- Host QR and scanning screen are protected from screenshots; private text
  copy/share remains a fallback. Nearby rooms remain discovery-only and cannot
  grant admission without the invitation.
- The v0.5.1 TLS protocol, Android Keystore fix, certificate pin and 128-bit
  room secret are unchanged. No six-digit-code downgrade or plaintext fallback.
- New dependency: com.journeyapps:zxing-android-embedded:4.3.0, from Maven
  Central. First Gradle build needs internet to download it and related libraries.
  Scanning and game play work without internet after installation.
- Android package ID unchanged; upgrade in place with existing signing key.

## SDK
- Native, origin-scoped capabilities, haptic feedback, bounded atomic JSON save
  store per game UUID, with a Promise-based JavaScript helper.
- LAN helper exposes the existing native state and message events, does not
  allow game scripts to host/join directly or obtain credentials.
- Developer reference in sdk/README.md; example in examples/sdk-lab.zip.
- Native saves persist through same-ID package updates, are removed when a game
  is deleted, and are not yet included in the existing localStorage backup.
- No native camera access, arbitrary file access, online multiplayer or cloud
  features are exposed to games.

## Validation
- Existing Java TLS protocol and old sample ZIP preserved verbatim.
- Java importer/update tests; invite and certificate tests; JavaScript
  SDK mock-bridge tests in Node.js.
- Android-specific Kotlin/Gradle APK build, actual camera scan, native storage,
  haptics and UI device tests require the user's Android environment. Desktop
  mock tests do not prove Android functionality.

## Phone acceptance tests
1. Build/install on existing phones (do not uninstall), confirm old games,
   saves, covers, and favorites remain.
2. Open the same Tic Tac Toe ZIP on both phones. Host, scan its QR on the guest,
   verify moves, player count, leave and reconnect. Try an unrelated QR,
   cancel camera scanning, deny camera permission, and confirm paste fallback.
3. Test nearby room listing (only discovery, still requires an invitation).
   Verify copy/share and paste fallback with the full invitation.
4. Import examples/sdk-lab.zip and run native capability, save/load/delete,
   haptic tests; close/reopen and verify native save survives.
5. Import the identical SDK Lab ZIP separately: verify its native save begins
   empty. Package-update the first import with same ZIP and verify its own save
   remains. Delete the second import; verify first import still works.
6. Import SDK Lab ZIP on another phone; QR join, test LAN message button.
7. Test landscape and portrait room UI, scanner orientation, permission denial,
   and resume/room exit on actual phones.
