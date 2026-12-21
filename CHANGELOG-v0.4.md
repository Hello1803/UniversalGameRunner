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
