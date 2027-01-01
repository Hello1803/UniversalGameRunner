# Universal Game Runner

**v0.11.1 · Android · offline-first HTML5 game platform**

Run your own HTML and ZIP games on Android, organize them in a native library,
and play compatible multiplayer games over local Wi-Fi, a trusted online relay, or WebRTC peer-to-peer.
The project is intended for personal use with friends. Offline and LAN play require no internet service, account, cloud backend or Play Store distribution.

## Cloudflare signaling · v0.11.1 preview

[Deploy the included Worker](cloudflare/README.md) once for encrypted Trusted Friends signaling. The Python server remains optional. Set the Android build property `ugrSignalUrl` to prefill your HTTPS origin. No hosted endpoint or credentials are bundled.

## Trusted friends · v0.11.0 preview

Pair once and reconnect in compatible games through Rooms → Trusted friends.
Both phones approve each session. Requires a reachable HTTPS signaling service.
See [setup, privacy limits and testing](signal/README.md). The service is included
as source and has not been deployed. Manual pairing remains available.

## From v0.10.1

- Fix gameplay controls overlapping Android's status/navigation bars, including ongoing-call indicators and display cutouts.
- Toolbar mode now shows system bars and reserves their safe area; fullscreen still hides them and safely positions floating Menu/FPS controls.
- No changes to imported game files, SDK methods, storage or multiplayer protocols.

## From v0.10.0

- WebRTC peer-to-peer rooms with manual offer/answer exchange, no permanent UGR signaling or gameplay server.
- Optional STUN and TURN settings; up to seven guests connect to the host phone.
- Existing LAN, online relay, offline gameplay and per-game internet access remain available.
- [WebRTC instructions](docs/WEBRTC.md) cover joining, privacy and network limitations.

## From v0.9.0

- Per-import opt-in internet access for HTTPS/WSS assets and APIs.
- Native online rooms across networks using a self-hostable, certificate-pinned TLS relay.
- Existing LAN and offline games keep their original behavior; multiplayer ZIPs keep the same API.
- [Online instructions](docs/ONLINE.md) cover the relay, browser limitations and security model.

## From v0.8.0

See [the changelog](CHANGELOG.md) for file picker, export, sharing and data packs. Try [Photo Check](examples/photo-check.zip)
and [Pathlight](examples/pathlight.zip). Install [Lagoon](examples/lagoon.zip)
inside Pathlight using Mods & DLC. Matching LAN peers need identical active packs.

## Features

- Import standalone HTML/HTM or self-contained ZIP games, with safe ZIP extraction
  and automatic entry-page detection.
- Play local DOM, Canvas 2D and compatible WebGL, ES module, worker and WASM games.
- Native library: search, favorites, covers, game updates and package sharing.
- Persistent per-game WebView storage and separate native SDK save data.
- Secure LAN rooms with TLS certificate pinning, QR joining, nearby discovery,
  manual invitation fallback and short reconnection support.
- Optional JavaScript developer SDK for capability queries, haptics, native saves
  and game-defined LAN/online/WebRTC messaging.
- Offline dependency warnings and copyable runtime diagnostics.
- File picker/export, sharing and per-game data-only mods/DLC.
- Optional HTTPS/WSS network access and online multiplayer through a trusted relay or WebRTC.

The application does not automatically convert single-player games to
multiplayer. Online-only games may run if compatible and their services are available; cloud saves,
public matchmaking, native executable plugins and desktop-only controller integration
remain out of scope. Import trusted games only; support varies by Android WebView and engine.

## Get started

### Build from source

Install or configure **JDK 17**, Android SDK **platform 36**, **build-tools
36.0.0** and platform-tools. Unity Hub's installed Android build module can
be used instead of Android Studio's SDK. The Gradle wrapper (8.13) is included.
Kotlin 2.1.21 and Android Gradle Plugin 8.11.1 are pinned. The first build
requires network access to obtain build dependencies; installed games can run
offline. The minimum Android version is Android 8.0 (API 26).

On Windows, open PowerShell in the project root:

```powershell
. .\setup-env.ps1
java -version
.\gradlew.bat assembleDebug
```

The setup script uses your existing environment or finds a compatible Unity
installation. For custom locations and Android Studio/Linux/macOS setup, see
[Build and installation](docs/BUILD.md). No SDK path, private key, APK, build
cache or personal save data is committed.

The generated APK is:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Share that APK with friends by your normal trusted transfer method. To update
an existing installation, use the same signing key and install over it rather
than uninstalling. A build produced using a different signing key cannot
replace the previous installation without a migration plan.

### Import a game

1. Copy a self-contained HTML file or ZIP to the phone.
2. Tap Import in the app, select the file and open the game.
3. If the ZIP has an advisory compatibility warning, review it or play anyway.
4. Use the game menu's diagnostics to investigate resource or script errors.

For a ZIP, prefer this structure:

```text
game.json
index.html
game.js
style.css
assets/
```

```json
{
  "name": "My Original Game",
  "version": "1.0",
  "entry": "index.html",
  "orientation": "auto",
  "multiplayer": false
}
```

Bundle all dependencies locally. For multiplayer, set `multiplayer` to true,
implement the runner's LAN API, and distribute the **exact same ZIP file** to
both devices along with identical active content packs. Open the native Rooms
menu: use Host on Wi-Fi for local play, Host online (relay) for a trusted relay, or Host peer-to-peer for WebRTC.
Online relay play requires a running, reachable relay; follow [relay setup](docs/ONLINE.md). Choose Host peer-to-peer for [WebRTC pairing](docs/WEBRTC.md) without a UGR server; direct ICE may require TURN.
Web access remains off unless explicitly enabled from the game/library menu.

## Make games with AI

Give a coding AI the [AI Game Development Guide](docs/AI_GAME_DEVELOPMENT_GUIDE.md)
before asking it to generate games. The guide covers:

- Packaging and import limits.
- Offline restrictions and mobile performance.
- Exact native SDK and LAN/online message contracts.
- A ready-to-copy prompt and the full SDK helper.

Optional SDK reference: [sdk/README.md](sdk/README.md). Copy
[`sdk/gamerunner-sdk.js`](sdk/gamerunner-sdk.js) into a game package when using
the SDK. Ordinary offline HTML games do not require it.

## Example games and tests

| File | Purpose |
| --- | --- |
| [zip-smoke.zip](examples/zip-smoke.zip) | Local files, persistent counter, worker and WASM |
| [lan-tic-tac-toe.zip](examples/lan-tic-tac-toe.zip) | Native secure two-phone LAN or online messaging |
| [sdk-lab.zip](examples/sdk-lab.zip) | Native saves, haptics, capabilities and LAN SDK |
| [compat-clean.zip](examples/compat-clean.zip) | Nested entry and sibling assets |
| [online-check.zip](examples/online-check.zip) | HTTPS/WSS permission diagnostic |
| [compat-warnings.zip](examples/compat-warnings.zip) | Deliberate missing assets, case errors and CDN dependencies |

The original built-in 2D/3D games and benchmarks remain accessible in the app.
The maintainer verified v0.7.0 on Android and successfully imported and played
two independent games (2048 and Floating-Thumb Dungeon), including about
10–15 minutes of Canvas gameplay without a crash. These observations do not
guarantee compatibility with every game or device. The independent third-party
games are not bundled with this repository.

See [testing](docs/TESTING.md) for commands and device acceptance criteria.

## Project layout

```text
app/                         Android app and built-in games
gradle/wrapper/               Versioned Gradle wrapper
examples/                    Importable sample ZIPs
relay/                       Self-hostable Python TLS relay
sdk/                         Optional JavaScript SDK and developer reference
tests/                       Standalone core and SDK contract tests
docs/                        Build, testing and detailed runtime documentation
docs/AI_GAME_DEVELOPMENT_GUIDE.md  Context/prompt for game-generating AI
CHANGELOG.md                 Consolidated version history
```

## Additional documentation

- [Build and installation](docs/BUILD.md)
- [Test plan and reported validation](docs/TESTING.md)
- [Detailed runtime reference and restrictions](docs/RUNTIME_REFERENCE.md)
- [Upload this project to GitHub](docs/GITHUB_SETUP.md)
- [Changelog](CHANGELOG.md)
- [Online connectivity and relay setup](docs/ONLINE.md)
- [WebRTC peer-to-peer](docs/WEBRTC.md)
- [Third-party notices](licenses/THIRD_PARTY_NOTICES.md)

See [testing](docs/TESTING.md) for validation of this source update. Android phone and WAN testing remain necessary.

No project-wide open-source license has been selected on behalf of the owner.
Third-party components retain their own license terms. If you decide to make
the repository public, choose a project license yourself and review included
third-party notices.
