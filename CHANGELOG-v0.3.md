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
