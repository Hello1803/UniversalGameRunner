# Historical baseline for Universal Game Runner v0.7.0 — detailed runtime reference

**Read CHANGELOG-v0.7.md for compatibility and diagnostics.** Read CHANGELOG-v0.6.md and sdk/README.md for QR room UI and the game developer SDK. Read PATCH-v0.5.1.md for the Android TLS fix. Read CHANGELOG-v0.5.md for secure rooms, reconnection and validation. Read CHANGELOG-v0.4.md for the redesigned launcher and CHANGELOG-v0.3.md for previous runtime upgrades. The remaining sections retain v0.2 context and the stable game/JavaScript API reference.

Android Kotlin/Java game runner. Import self-contained HTML/HTM or ZIP web games,
play with an offline WebView, and optionally use a native LAN room for compatible games.
Folder import is deliberately not supported.

## Upgrade on the existing Windows setup

1. Keep the old project as a backup. Extract this archive so that the new
   UniversalGameRunner directory contains gradlew.bat, app, and setup-env.ps1. The local SDK file is intentionally excluded from Git.
2. Open the new directory in VS Code. The portable environment setup and Gradle wrapper are included. See BUILD.md in this directory.
3. Connect wireless ADB as before. In a PowerShell session at the project root:

```powershell
$Device = "PHONE_IP:PORT" # replace with the current phone address
. .\setup-env.ps1
adb devices -l
.\gradlew.bat assembleDebug
if ($LASTEXITCODE -eq 0) {
    adb -s $Device install -r ".\app\build\outputs\apk\debug\app-debug.apk"
    adb -s $Device shell am start -n com.gamerunner/.LibraryActivity
}
```

If PowerShell blocks script execution, use the manual environment setup in BUILD.md. Do not disable a system security policy for this project.

Install as an update using your existing debug signing key. Do not uninstall the
previous app unless you accept losing its saved games and progress. The package ID
is unchanged, versionCode is 9. The library detects old HTML imports in the previous
directory format and new imports in the new format. Existing app-private data is not
included in this source archive.

## Quick application tests

No rebuilding is required between importing different examples.

```powershell
adb -s $Device push ".\examples\zip-smoke.zip" /sdcard/Download/
adb -s $Device push ".\examples\lan-tic-tac-toe.zip" /sdcard/Download/
adb -s $Device push ".\test-game.html" /sdcard/Download/
```

- Import test-game.html, launch and tap.
- Import zip-smoke.zip, launch. Check CSS, SVG, JS, persistent counter, local
  worker and WASM (42), plus blocked external fetch. The sample deliberately
  displays failures if the device does not support a capability.
- Close, reopen and check the counter.
- Open a separate identical import and verify its count starts at zero.
- Test the built-in Neon Dodge, Neon Strike and benchmarks from Built-in tests.
- Import a malformed ZIP or random file; expect a readable error and no library entry.
- Delete an imported test game; confirm it disappears.
- Play in airplane mode (LAN requires Wi-Fi).

## ZIP packages

Example:

```text
my-game.zip
  game.json       (optional)
  index.html
  scripts/game.js
  assets/model.glb
  assets/sound.ogg
```

You may also wrap these files in one top-level directory. A root index.html/index.htm or game.json with an explicit HTML entry is preferred.
A unique root HTML file, unique nested index or unique HTML page can also be selected
automatically. Ambiguous packages require game.json. Relative references and root-
relative URLs work for ZIP games. Bundle all dependencies; CDN URLs do not work in
offline mode. No APKs, folders, native executable plugins, or server-side code.

Optional game.json:

```json
{
  "name": "My Game",
  "version": "1.0",
  "entry": "index.html",
  "orientation": "auto",
  "multiplayer": false
}
```

Orientation may be auto, portrait, or landscape. The entry must be within the
package and end in .html or .htm. Limits: 20 MiB HTML, 100 MiB ZIP, 250 MiB total
uncompressed, 100 MiB per entry, 4096 entries. Files are copied to a staging
directory, verified, then committed. Invalid paths, conflicting entries, damaged
ZIPs and excess sizes are rejected. Implicit and explicit directories are supported.
No extraction of OS-level symbolic links. Imported ZIP contents are not trusted
just because extraction succeeds.

## Secure LAN multiplayer (QR invitations)

Install this version on both phones, connect them to the same trusted Wi-Fi or
hotspot, and import the EXACT SAME `examples/lan-tic-tac-toe.zip` on both. A
package SHA-256 fingerprint is checked when joining. Open the game on each
device. The native toolbar exposes LAN for packages declaring multiplayer:true.

1. Host: tap LAN > Host room; select your Wi-Fi IPv4 address if asked.
2. Your room displays a private invitation QR code. Keep it open while the
   guest scans. Copy and share remain available when scanning is inconvenient.
3. Guest: tap LAN > Join room > Scan QR code and point the camera at the host
   screen. Alternatively use Paste invitation or Nearby rooms. Camera permission
   is requested only for native scanning; games cannot access the camera.
4. Play Tic Tac Toe. A host plays X and the first guest plays O. Toggle the
   guest's Wi-Fi off briefly and on again, keeping the host game open; check the
   guest returns to its seat and sees the current board.
5. Tap LAN > Leave room, or exit the game to close the connection.

Standard TLS 1.2/1.3 encrypts transport. The guest verifies an exact SHA-256
certificate fingerprint delivered inside the invitation before sending the
128-bit room secret, game fingerprint and separate per-client resume token.
Host identity uses an Android Keystore EC key. No public CA or internet server
is required. Discovery advertises endpoint and game metadata, not credentials.
Anyone who receives a valid invitation can join while its room is open; this is
not a user-account identity system. Use only trusted games, peers and networks.

The guest retries for approximately 20 seconds after an established connection
fails, retaining its player ID if the host still reserves the seat (30 seconds
after the host detects a lost connection). Heartbeats help detect dead sockets.
Messages sent while the guest is disconnected are not replayed. Games must
resynchronize their own state when they receive a new connected event. The Tic Tac Toe sample has a host state exchange; the maintainer validated native LAN gameplay and reconnection in the development process.
Opening the share sheet or network settings allows up to 60 seconds temporarily
in the background, but there is no background service and Android may stop the
activity/process. Exiting the activity closes the room. A changed host IP, process
death or expired reservation may require a new invitation or room.

Only private IPv4 endpoints are accepted. Router client isolation may block
connections. The relay supports up to seven guests; the included demo is for two
players. v0.5 secure rooms are NOT wire-compatible with older versions. Install
the update on both devices before testing. There is no plaintext fallback.
Internet multiplayer is not supported.

### Optional JavaScript LAN API v0.2

There is no generic automatic conversion of single-player games to multiplayer.
A multiplayer game must use the runner's messaging API and handle its own game rules.
Native host/join/leave actions are always user-controlled through the toolbar.

In the main frame of a multiplayer-enabled ZIP game:

```javascript
const lan = window.GameRunnerLan;
if (lan) {
    lan.onmessage = event => {
        const e = JSON.parse(event.data);
        if (e.type === "state") {
            // e.state: connected/reconnecting/disconnected
            // e.self: player identifier ("host" or UUID)
            // e.host: boolean; e.players: player count
        }
        if (e.type === "message") {
            // e.sender: player identifier supplied by host relay
            // e.data: JSON payload
        }
        if (e.type === "error") console.warn(e.message);
    };
    lan.postMessage(JSON.stringify({op: "ready"}));
}
function send(data) {
    lan?.postMessage(JSON.stringify({op: "send", data}));
}
```

Use small JSON objects (maximum serialized payload 16 KiB); rate limit ~120
messages/sec per client. Messages are relayed to all players including sender.
Use host-authoritative game rules and validate commands. The bridge is exposed
only to the current game's exact origin and only processes main-frame messages.
No arbitrary file, socket, address, or permission APIs are exposed to game JS.

## Security and known limitations

- New ZIP games have unique virtual HTTPS origins and only their content directory
  is served; legacy HTML saves retain their old origins.
- Network access is restricted in WebView, file/content access and arbitrary
  navigation are disabled, and no broad native JavaScript interface is exposed.
  Android INTERNET permission is now present for native LAN sockets. WebView
  interception and CSP are defense-in-depth, not proof against every browser
  networking feature (including WebRTC). Import only trusted games until the
  runtime receives detailed security testing.
- Service workers are deliberately blocked; dedicated workers and local WASM are
  included in the sample for device testing. Some engines that depend on service
  workers, remote assets, shared-memory isolation, advanced audio or browser APIs
  may need changes. HTTPS asset routing does not make arbitrary code harmless.
- Delete removes the installed files but does not guarantee erasure of every
  browser-storage type. See CHANGELOG-v0.3.md for package replacement, limited localStorage backup and room discovery.
- All included original games/benchmarks are preserved as tests; the application
  is framework-independent.

## Validation status

See TESTING.md in this directory for actual reported v0.7 results, current
standalone Java/JavaScript test commands and remaining limitations. Earlier
changelogs describe historical behavior, not current setup requirements.
