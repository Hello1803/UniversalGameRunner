## Cloudflare signaling · v0.11.1 preview

[Deploy the included Worker](cloudflare/README.md) once for encrypted Trusted Friends signaling. The Python server remains optional. Set the Android build property `ugrSignalUrl` to prefill your HTTPS origin. No hosted endpoint or credentials are bundled.

## Trusted friends · v0.11.0 preview

Pair once and reconnect in compatible games through Rooms → Trusted friends.
Both phones approve each session. Requires a reachable HTTPS signaling service.
See [setup, privacy limits and testing](signal/README.md). The service is included
as source and has not been deployed. Manual pairing remains available.

# v0.10.1 — Gameplay safe-area hotfix

- Respect Android system-bar and display-cutout insets instead of drawing toolbar buttons behind the status bar.
- Normal gameplay displays status/navigation bars; opt-in fullscreen retains immersive mode.
- Floating Menu and FPS controls reserve stable insets even when transient bars appear.
- Account for keyboard resize and caption bars; support landscape rotation without hardcoded status-bar heights.
- Preserve existing app ID, data, SDK contract, LAN, TLS relay and WebRTC features.

---

# v0.10.0 — WebRTC peer-to-peer

- Added optional WebRTC data-only rooms, using private manual offer/answer signaling.
- No permanent UGR relay/signaling service required for direct paths. Optional STUN/TURN setup.
- Host phone forwards game-defined messages to up to seven guests, using the same native SDK and game fingerprint.
- Added a separate trusted WebView, bounded data channels and native pairing UI.
- Preserved v0.9.0 TLS relay, LAN, offline defaults, internet permission and storage.
- [WebRTC setup and limitations](docs/WEBRTC.md); see [validation](docs/TESTING.md).

---

# v0.9.0 — Online connectivity

- Added opt-in HTTPS/WSS access by installed game fingerprint; WebView remains offline by default.
- Added private online rooms using a self-hosted, certificate-pinned TLS relay.
  Relay operator can see game messages; native credentials are not exposed to game scripts.
- Existing LAN room protocol, content fingerprints, SDK methods and saved games retained.
- Updated launcher room actions, documentation and AI guide; added Online Check.
- Fixed regression test execution against the repository's ZIP-only example layout.
- See [online setup](docs/ONLINE.md) and [testing](docs/TESTING.md) for limitations and validation.

---

# v0.3.0 – Library and multiplayer upgrade

This release is based on the v0.2.0 source that passed all 14 user device tests.
The application ID remains com.gamerunner, versionCode 3. Updating in place
with the same debug signing key keeps installed games and their WebView origins.

## Build and install (Windows PowerShell)

Extract the project to a separate directory; back up your tested v0.2.0 first.
Open the new project root in VS Code.

```powershell
$UnityAndroid = "C:\Program Files\Unity\Hub\Editor\YOUR_UNITY_VERSION\Editor\Data\PlaybackEngines\AndroidPlayer"
$env:JAVA_HOME = "$UnityAndroid\OpenJDK"
$env:ANDROID_HOME = "$UnityAndroid\SDK"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"
adb devices -l
$Device = "PHONE_IP:PORT" # Replace with the current address
.\gradlew.bat assembleDebug
if ($LASTEXITCODE -eq 0) {
    adb -s $Device install -r ".\app\build\outputs\apk\debug\app-debug.apk"
    adb -s $Device shell am start -n com.gamerunner/.LibraryActivity
}
```

If wireless debugging has disconnected, enable it on the phone and run
adb connect with the current connection address. Do not uninstall the old app.
Gradle may fetch AndroidX Core if it is not already in your cache.

## Test packages

```powershell
adb -s $Device push ".\examples\zip-smoke.zip" /sdcard/Download/
adb -s $Device push ".\examples\zip-smoke-update.zip" /sdcard/Download/
adb -s $Device push ".\examples\lan-tic-tac-toe.zip" /sdcard/Download/
```

- Import zip-smoke.zip, play, tap the counter, exit.
- Search for "ZIP" and try the three sorting modes.
- Manage > Update package, select zip-smoke-update.zip. Version should become
  1.1, thumbnail should appear, saved counter should still be present.
- Attempt an invalid or different-format update. The original should remain.
- Menu > Export local save, choose a JSON filename, modify counter, then
  Menu > Import local save. Pick the JSON. The counter should be restored.
- Menu > Fullscreen: the toolbar is hidden; a small Menu button reveals it.
- Menu > Show frame rate: observe a page callback rate estimate, not engine FPS.
- Menu > Game diagnostics: warnings and errors are kept for the current session.
- Manage > Share game: choose Quick Share or another available Android sharing
  app. On the receiving device, save the package and import it normally.
  The share menu depends on installed apps; no custom direct file transfer
  protocol was added. No save data is included in shared game packages.

## Discovering multiplayer rooms

Use v0.3 on both devices with the exact same LAN Tic Tac Toe ZIP.
Ensure both are on the same trusted Wi-Fi/hotspot.

1. Host: Play, LAN > Host a room, confirm and choose local IPv4 address.
2. Guest: Play, LAN > Find nearby rooms. Wait up to six seconds.
3. Select the room and enter the six-digit code from the host.
4. Check synchronized moves and leave the room.
5. If discovery fails, use LAN > Join manually with host IP, port and code.

Android NSD advertises the game name, package fingerprint and endpoint only;
the room code remains private. Discovery only shows matches for the selected
game's exact ZIP fingerprint. It is not an app-wide lobby, and routers can
block multicast. Rooms are closed when the game activity stops.
Manual joining and the v0.2 GameRunnerLan bridge remain unchanged.
Per-address room connection attempts are now limited to 12 per minute.
Traffic is still unencrypted and room codes are not strong authentication.

## Game updates and sharing

Update must use the same type (HTML or ZIP). The new file is staged and checked;
the old directory is renamed to a backup until replacement validates.
The UUID remains unchanged, preserving origin-based storage. The new game
must still understand its previous save schema. An incompatible game can
overwrite its own saved data, so export local saves first.

For ZIP imports from v0.3 onward, the original ZIP is retained privately
alongside extracted assets. It is not served to the WebView. Sharing exports
the exact original bytes, which allows matching multiplayer fingerprints.
This increases disk usage by the ZIP's compressed size.

Old ZIP imports lack their original ZIP. Sharing repackages the installed
content and warns about the changed fingerprint. Both players should import
or update to the exported ZIP to join each other. Prefer the original ZIP
if it is still available. HTML sharing copies the entry page.

Optional thumbnail in game.json:
```json
{"name":"My Game","version":"1.1","entry":"index.html","thumbnail":"assets/thumbnail.png","orientation":"auto","multiplayer":false}
```
PNG/JPEG/WebP, local relative path, max 8 MiB. Without an image a generic game
icon is shown.

## Save scope and diagnostics

Only localStorage is exported and imported, up to 1 MiB of JSON. Backups are
matched by game ID or exact package fingerprint. IndexedDB, Cache Storage,
cookies and engine-specific saves are not exported. Restoration replaces
localStorage and reloads the page; games should explicitly save progress.
Avoid sharing backup JSON publicly; it may contain game-specific user data.
The toolbar frame-rate estimate uses requestAnimationFrame and does not measure
GPU frame time. Diagnostics are bounded to the latest 40 warnings/errors
in the current activity (not a permanent crash report).

## Remaining work

Bluetooth controller mapping, end-to-end encrypted multiplayer, connection
recovery, automatic game transfer inside the runner, and comprehensive
WebView security testing remain pending. Some controllers may work
through existing browser Gamepad API support, but this release does not
implement or validate custom controller mapping.

## Validation status

In this environment the standalone Java ZIP, package transaction/rollback and
retry limiter tests compiled and passed. The prior LAN transport compiled,
but socket testing was skipped because no private IPv4 interface was available.
XML parsing, example archive integrity, JavaScript syntax and sample WASM were
checked. Full Android build could not run because Android SDK and Gradle
distribution are unavailable and the Gradle download is blocked. The new
Android UI, NSD, sharing, save backup, and device update paths must be tested
on Android. The 14 earlier device passes refer to v0.2, not this release.

Standalone test commands on Windows from project root (after setup-env):
```powershell
New-Item -ItemType Directory -Force .\test-out
javac -d .\test-out app/src/main/java/com/gamerunner/importer/SafeZip.java app/src/main/java/com/gamerunner/importer/PackageSwap.java app/src/main/java/com/gamerunner/lan/LanSession.java app/src/main/java/com/gamerunner/lan/RoomAttemptLimiter.java tests/CoreTest.java tests/UpgradeTest.java
java -cp .\test-out com.gamerunner.importer.CoreTest
java -cp .\test-out com.gamerunner.importer.UpgradeTest
# Optional real network test:
java -cp .\test-out com.gamerunner.importer.CoreTest --lan
```
# Game Runner v0.4.0 — Launcher redesign

Built on the user-tested v0.3.0 project. Same application ID (com.gamerunner),
same Gradle, Kotlin and Android dependencies. versionCode 4.

The importer, ZIP extraction, package update transaction, LAN transport, network
discovery, asset routing, package export and game storage code are unchanged.
The launcher and game menu are now styled native Android interfaces rather than
the initial plain list of buttons.

## Build and install on Windows

Keep your working v0.3 project as a backup. Extract this ZIP to a new directory
and open its project root in VS Code. Do not uninstall the working APK.

```powershell
. .\setup-env.ps1
adb devices -l
$Device = "PHONE_IP:PORT" # replace with current device address
.\gradlew.bat assembleDebug
if ($LASTEXITCODE -eq 0) {
    adb -s $Device install -r ".\app\build\outputs\apk\debug\app-debug.apk"
    adb -s $Device shell am start -n com.gamerunner/.LibraryActivity
}
```

If PowerShell blocks the script, paste the environment assignments from
setup-env.ps1 directly into the terminal. If wireless debugging has changed IP
or port, use adb connect with the currently displayed connection address.
Installing using your existing debug signing key preserves the imported games,
game IDs, and browser saves. Do not delete or clear application data.

## Interface

- Dark graphite surfaces with a mint accent, custom launcher icon, styled
  native controls, and adaptive game-card grids (1–4 columns depending on width).
- Library shows the last-played or first installed game in a large hero card,
  plus search, all/favorites/LAN filters, and four sorting modes.
- Each imported game uses its package thumbnail, a user-selected custom cover,
  or an abstract monogram placeholder. The placeholders are illustrative, not
  actual gameplay screenshots.
- Tap Play or the cover to launch; the ellipsis opens the game management menu.
- Multiplayer tab shows installed multiplayer-enabled games and offers direct
  Host, Find rooms and Join manually actions. Each opens the selected game first.
  No room code is shared automatically and the user still confirms hosting.
- Settings includes defaults for fullscreen, frame callback rate and screen
  wakefulness, plus built-in games/benchmarks and clearing recent play history.
- In-game toolbar and bottom menu share the launcher styling, with reload,
  fullscreen, diagnostics, local save tools, LAN (supported games), and exit.
  The menu does not promise to pause arbitrary JavaScript games.

## Covers

Open Manage (ellipsis) > Set custom cover and select a PNG/JPEG/WebP image
up to 8 MiB. The image is validated and stored separately from game content.
It is kept across package updates of the same game ID. Reset custom cover
restores the original package thumbnail or placeholder. Custom covers are
not included in shared ZIP packages. Deleting a game deletes its custom cover.

The app still supports the optional game.json thumbnail field (bundled image).

## Device verification checklist

1. APK builds, updates in place, and opens the redesigned Library.
2. Existing games remain visible and playable. Verify saved counter persists.
3. Launch a game and return; the last-played hero changes appropriately.
4. Search, favorite/unfavorite, LAN filter and sorting function.
5. Set and reset a custom image. Update a game with a custom cover and check
   that the cover and storage remain.
6. Import an HTML and ZIP package. Test share, update and delete.
7. Test Multiplayer tab with two devices: Host, Find rooms, manual join,
   synchronized moves and leaving a room.
8. Settings switches apply on the next game launch. In-game Menu opens and
   all actions remain usable in portrait and landscape.
9. Fullscreen hides toolbar but leaves a menu control; exit returns to library.
10. Check localStorage backup/import and the frame callback rate overlay.
11. Built-in test games and benchmarks remain accessible under Settings.

## Scope and limitations

No new game engine or network protocol is introduced in this UI-focused release.
Encrypted multiplayer, custom controller mapping, in-app direct file transfer,
reconnection and comprehensive WebView hardening remain pending. The old
LAN traffic warning and trusted package restrictions remain relevant.

The standalone Java extractor/update/relay-support tests and archive/XML
structure checks can be run independently; Android compilation and visual
inspection on physical devices are required to validate all new native layouts.
This environment does not contain the Android SDK or Gradle distribution and
Gradle downloads are unavailable. Refer to CHANGELOG-v0.3.md for previous
runtime/API details; those results do not prove the new UI is validated.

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

# v0.7.0 — Offline compatibility and diagnostics

## Import and runtime
- ZIP packages no longer require a literal root index if an unambiguous HTML
  page can be identified. Prioritize game.json explicit entry, root index,
  a single root page, unique nested index when no root page, then a single
  HTML page. If ambiguous, ask for an explicit game.json entry, not a guessed
  page. Existing installed files are not migrated.
- A sole wrapper directory may be unwrapped; siblings are preserved instead
  of being discarded if a ZIP includes separate shared asset directories.
  Common packaging junk is ignored when identifying a sole wrapper.
- Directory URLs with trailing slash can resolve to index.html/index.htm.
  Missing local assets return 404; blocked paths/origins return 403;
  unsupported local request methods return 405.
- Added media, font, XML, CSV, manifest and other resource MIME types. This
  improves serving recognized local formats; it cannot guarantee device codec,
  WebGL/WebGPU, engine or emerging browser feature support.

## Advisory scan
- After import, check reachable statically referenced HTML, CSS and JavaScript.
  Report literal missing assets, case mismatch, external dependencies,
  possible bare module imports, precompressed builds and some restricted APIs.
- Import still succeeds when scan finds warnings. A successful scan does not
  mean a game is guaranteed to work. Game menu > Check compatibility can be
  used for older imports and rescans. Camera, service worker network, external
  URLs, non-GET server requests remain restricted; no online mode is enabled.
- Bounded scan (up to 80 reachable source files, 4 MiB source total,
  384 KiB/file, 1800 references, 40 distinct findings). Partial scans are
  labeled; no source is executed or fetched. This is a conservative static
  heuristic, not a full HTML/CSS/JavaScript parser. Imports hidden in dynamic
  variables, runtime fetches, import maps, custom bases, and engine-generated
  assets may be missed or flagged incorrectly. No asset rewriting is done.
- Runtime Menu > Game diagnostics collects missing/blocked resource status,
  subresource errors and console warnings/errors. A bounded thread-safe recent
  list is copyable. Review the log before sharing; game console output may
  contain private data.
- Existing secure LAN protocol and SDK API retained. User confirmed v0.6.1
  working. No physical control mode, URLs, cloud accounts or online feature
  added. Same package ID and install-in-place signing; versionCode 9.

## Device acceptance tests
1. Build/install v0.7.0. Verify existing game library, favorites, localStorage
   and SDK saves remain; check existing HTML/ZIP/LAN/Tic Tac Toe.
2. Push and import examples/compat-clean.zip. A nested play/index.html with
   a sibling assets directory should be auto-detected and show no obvious
   dependency issues. Launch it, verify local image, styles, tap counter,
   and directory URL button.
3. Import examples/compat-warnings.zip. Its root game.html is selected and
   warnings include missing.png, incorrect filename case, example.invalid.
   Play remains allowed. The local tap button should work. Check runtime
   Menu > Game diagnostics for missing/blocked requests and copy/clear log.
4. Library game overflow menu > Check compatibility for older game and copy
   the report. Test ZIP with multiple HTML pages and no entry file: import
   rejected with an actionable message rather than guessing.
5. Verify QR join and reconnect on two phones, same ZIP. No network policy
   relaxation.

## Verification
Pure Java entry resolver and scanner tests passed, including nested resources,
case mismatch, external URL query redaction, CSS/module traversal and scan
limits. Existing Java importer and rollback tests plus mocked SDK JS tests
passed. Existing LAN transport is byte-identical to v0.6.1.
Android APK compilation and device UI/runtime still require local verification.

## Revised roadmap
v0.7 compatibility; v0.8 performance profiles and library management; v0.9
packaging and developer documentation; v1.0 release hardening. Offline and
secure LAN only, no online mode or physical controller work.

# Universal Game Runner v0.8.0 • Files and content packs

Source candidate, version code 10. Existing game IDs, SDK v1 operations and
Android application ID are retained. Use the same signing key to update.
This workspace did not build an APK or verify Android behavior.

## Try the samples

1. Import examples/photo-check.zip from the library. Open images, choose two
   local JPEGs, tap Next, save a grayscale PNG and check it in Files. Try
   Share PNG, cancellation, reopening and airplane mode. The sample scales
   the longest side to 1600 pixels after decoding. Start with small images.
2. Import examples/pathlight.zip from the library. Follow connected tiles to
   the star on Amber. Open the runner menu, then Mods & DLC, then Install
   pack ZIP. Choose examples/lagoon.zip. Enable it to reload and play Lagoon.
   Switch to Amber, restart the app, then disable and remove Lagoon. The base
   map should still play. The expansion goes into the in-game pack manager.
3. Check an existing game and its saved score after updating. Repeat the LAN
   tests on two phones. To test pack matching use a multiplayer game with a
   gameId, compare identical enabled archives, then disable one on one phone.
   Leave the room before changes. Sharing a base game excludes its packs.

## Files and SDK

An imported page can use a standard user-triggered HTML file input.
The system document picker supports up to 32 files. MIME types are hints.
Read the selected File objects with browser APIs. Cancellation returns no
selection. No camera capture, directory grants or unrestricted storage.
Selected files are shared with the currently running web app. Use trusted
apps and select only files you intend them to read.

```html
<input type="file" accept="image/*" multiple>
```

For export, include the updated sdk/gamerunner-sdk.js. Use a button handler.
Ordinary download links and showSaveFilePicker are not redirected.
The new methods keep SDK version 1. Check capabilities on older runners.

```js
const sdk = window.GameRunnerSDK;
if (sdk?.available && (await sdk.capabilities()).fileExport) {
  const png = await new Promise(resolve => canvas.toBlob(resolve, "image/png"));
  await sdk.files.save("edit.png", png);
  // For a separate Share button, call await sdk.files.share("edit.png", png).
}
```

Handle rejected promises including cancellation. Save resolves after writing
to the chosen document. Share resolves when Android launches the chooser.
Shared copies use temporary cache storage. Export one Blob at a time up to
32 MiB. Names start with an ASCII letter or digit and may include dots,
underscores, spaces and hyphens up to 100 characters. MIME comes from the
extension. Only fileChunk has a larger request limit (180000 UTF-8 bytes).
The SDK transfers 128 KiB at a time. The final picker timeout is five minutes.
Keep the app open. Large files may take seconds.

## Data packs

Declare a stable gameId such as pathlight in the ZIP game's root game.json.
Each installation has a separate pack directory. A pack ZIP contains a root
mod.json and one or more data files. Use the following example with map.json.

```json
{"id":"lagoon","name":"Lagoon","version":"1.0","type":"dlc","targetGame":"pathlight","compatibleGameVersion":"1.0"}
```

IDs match [a-z0-9][a-z0-9_-]{0,47}. Use mod or dlc. The target and version
must match exactly. Pack names are 1–80 characters, versions 1–40. Manifest
limit is 16 KiB. Existing ZIP limits apply (100 MiB compressed, 250 MiB
expanded, 100 MiB per entry and 4096 entries). Up to 16 packs per installation.
Allowed extensions are json, txt, png, jpg, jpeg, webp, gif, ogg, wav, mp3,
glb, bin, mp4 and webm. Files are data only. Validate game-specific content,
dimensions and sizes. Never evaluate text or load scripts from packs.

```js
if (sdk?.available && (await sdk.capabilities()).contentPacks) {
  for (const pack of await sdk.packs.list()) {
    const level = await sdk.packs.json(pack.id, "map.json");
    // Validate the level before use. For binary files use
    // await sdk.packs.read(pack.id, "assets/tile.png") to get a Blob.
  }
}
```

Only enabled compatible packs appear, sorted by ID. List entries include
id, name, version and type. Read sequentially to stay within rate limits.
The game defines its data format and behavior. No automatic asset replacement,
executable scripts, dependency resolution or network transfers. Remove the
old pack before installing a replacement. A game update retains its packs,
but incompatible packs become inactive. Removing a game deletes its packs.
LAN matching includes the exact ZIP bytes of each active pack in ID order.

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

# v0.6.1 — Kotlin QR build correction

- Use the documented ZXing barcode-format collection, listOf("QR_CODE"), rather than the unavailable QR_CODE_TYPES constant.
- Configure IntentIntegrator with explicit individual calls inside runCatching<Unit> to prevent cascading Kotlin type inference failures.
- Use FrameLayout.LayoutParams for ScrollView children.
- The SDK, LAN transport, room screen design, and bundled games remain unchanged.
- Compilation on the user's Android SDK is still required. This workspace has no Gradle/Android SDK installation.

Install in place using the same signing key; versionCode 8.
