# Universal Game Runner

**v0.8.0 · Android · offline-first HTML5 game platform**

Run your own HTML and ZIP games on Android, organize them in a native library,
and play compatible multiplayer games over local Wi-Fi using QR invitations.
The project is intended for personal use with friends. There is no required
internet service, account, cloud backend or Play Store distribution.

## New in v0.8.0

[File picker, export, sharing and data packs](CHANGELOG-v0.8.md) includes
the setup and SDK contracts. Try [Photo Check](examples/photo-check.zip)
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
  and game-defined LAN messaging.
- Offline dependency warnings and copyable runtime diagnostics.

The application does not automatically convert single-player games to
multiplayer. Online-only games, cloud features, required server backends,
native executable plugins and desktop-only controller integration are out of
scope. Import trusted games only; support varies by Android WebView and engine.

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
both devices. Both players must be able to reach each other over their local
network. Open the same game on each phone, host from the native LAN menu, and
scan the host's invitation QR on the guest phone.

## Make games with AI

Give a coding AI the [AI Game Development Guide](AI_GAME_DEVELOPMENT_GUIDE.md)
before asking it to generate games. The guide covers:

- Packaging and import limits.
- Offline restrictions and mobile performance.
- Exact native SDK and LAN message contracts.
- A ready-to-copy prompt and the full SDK helper.

Optional SDK reference: [sdk/README.md](sdk/README.md). Copy
[`sdk/gamerunner-sdk.js`](sdk/gamerunner-sdk.js) into a game package when using
the SDK. Ordinary offline HTML games do not require it.

## Example games and tests

| File | Purpose |
| --- | --- |
| [zip-smoke.zip](examples/zip-smoke.zip) | Local files, persistent counter, worker and WASM |
| [lan-tic-tac-toe.zip](examples/lan-tic-tac-toe.zip) | Native secure two-phone LAN messaging |
| [sdk-lab.zip](examples/sdk-lab.zip) | Native saves, haptics, capabilities and LAN SDK |
| [compat-clean.zip](examples/compat-clean.zip) | Nested entry and sibling assets |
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
examples/                    Importable sample ZIPs and their source
sdk/                         Optional JavaScript SDK and developer reference
tests/                       Standalone core and SDK contract tests
docs/                        Build, testing and detailed runtime documentation
AI_GAME_DEVELOPMENT_GUIDE.md  Context/prompt for game-generating AI
CHANGELOG-v0.8.md             Current feature changes
```

## Additional documentation

- [Build and installation](docs/BUILD.md)
- [Test plan and reported validation](docs/TESTING.md)
- [Detailed runtime reference and restrictions](docs/RUNTIME_REFERENCE.md)
- [Upload this project to GitHub](docs/GITHUB_SETUP.md)
- [v0.7 changes](CHANGELOG-v0.7.md)
- [Third-party notices](THIRD_PARTY_NOTICES.md)

This v0.8.0 source candidate awaits Android build and device verification.

No project-wide open-source license has been selected on behalf of the owner.
Third-party components retain their own license terms. If you decide to make
the repository public, choose a project license yourself and review included
third-party notices.
