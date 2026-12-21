# Validation and tests

## v0.8.0 verification

See [the v0.8 checklist](../CHANGELOG-v0.8.md). Run the commands below plus
the additional PackTest and Node scripts included in the command block.
The Java tests and Node simulations passed here. The APK build stopped at
the Gradle distribution download. Android file callbacks, storage, camera,
LAN behavior and the original photo editor remain unverified on device.

## Reported Android baseline

Maintainer testing of the running v0.7.0 application confirmed the existing
import/runtime/secure LAN stack, QR multiplayer, compatibility improvements,
and independent games:

| Check | Result |
| --- | --- |
| v0.6.1 QR update | Working on maintainer device(s) |
| v0.7.0 compatibility update | Working on maintainer device(s) |
| External 2048 | Import, graphics, fonts, swipe, high score, airplane mode and performance passed |
| External Floating-Thumb Dungeon | Import, Canvas rendering, touch joystick, simultaneous actions, offline and smooth gameplay passed |
| Extended Canvas session | No crash in 10–15 minutes reported |

Earlier development tested the original Neon games, performance benchmarks,
ZIP assets, native secure LAN and messaging, SDK examples, and Java core
regression tests. This is a practical personal-use baseline rather than a
claim of exhaustive device/engine coverage or a security audit.
The independent third-party games are not redistributed in this repository.

## Core tests (no Android SDK needed)

Run in the repository root with JDK 17 configured. The Java tests compile
only standalone Java classes, not Android Kotlin code. Node.js is required
only for the SDK JavaScript test.

PowerShell:

```powershell
New-Item -ItemType Directory -Force .\test-out | Out-Null
$sources = @(
    Get-ChildItem .\app\src\main\java\com\gamerunner\lan -Filter *.java
    Get-ChildItem .\app\src\main\java\com\gamerunner\importer -Filter *.java
    Get-ChildItem .\app\src\main\java\com\gamerunner\compat -Filter *.java
    Get-ChildItem .\tests -Filter *.java
) | ForEach-Object { $_.FullName }
javac -d .\test-out $sources
if ($LASTEXITCODE -ne 0) { throw "Java test compilation failed" }
java -cp .\test-out com.gamerunner.importer.CoreTest
java -cp .\test-out com.gamerunner.importer.UpgradeTest
java -cp .\test-out com.gamerunner.compat.CompatibilityTest
java -cp .\test-out com.gamerunner.importer.PackTest
node tests/sdk-test.js
node tests/files-test.js
node tests/pathlight-test.js
node tests/photo-test.js
```

Optional TLS transport test (creates a disposable test identity only,
in ignored test-out; never use this test key for APK signing):

```powershell
$TestKey = ".\test-out\tls-" + [guid]::NewGuid().ToString("N") + ".p12"
keytool -genkeypair -alias host -keyalg EC -groupname secp256r1 -dname "CN=UGR Test" -validity 3 -storetype PKCS12 -keystore $TestKey -storepass testpass -keypass testpass -noprompt
java -cp .\test-out com.gamerunner.lan.SecureLanTest $TestKey
```

The LAN test may skip real socket exchange if the computer lacks an
appropriate private IPv4 address. The TLS certificate and invitation checks
still run. A desktop JVM does not exercise Android Keystore or camera APIs.
The JS SDK test uses mocked native bridges; phone testing remains necessary.

## Historical v0.7.0 repository packaging checks

The GitHub-ready snapshot was checked against the original v0.7.0 source:
the Android app, example games, SDK JavaScript and Gradle build configuration
were unchanged. Standalone importer, package upgrade, compatibility scan and
JavaScript SDK tests passed in the packaging workspace (Java 21 and Node.js).
TLS invitation parsing and certificate pinning passed; live LAN socket testing
was skipped because no suitable private network interface was available.
Windows PowerShell setup and the Android APK build were not executed in that
workspace; verify them locally with JDK 17 and the configured Android SDK.

## Android smoke tests after changes

1. Build and install using the same signing identity; existing imported games,
   favorite status and progress still exist.
2. Import and launch examples/zip-smoke.zip; check local asset loading,
   WASM result, worker, persistence and offline behavior.
3. Import examples/compat-clean.zip; entry and local resources work.
4. Import examples/compat-warnings.zip; intentional warning categories appear
   and gameplay can continue. Runtime diagnostics can be copied.
5. Import examples/sdk-lab.zip; test native save/load/remove, haptic conditions,
   duplicate-game storage isolation and LAN capability.
6. Import exactly the same examples/lan-tic-tac-toe.zip on two phones; host
   and QR join, play moves, check reconnect and leaving. Try manual invite
   fallback and decline camera permission.
7. Test offline play, minimize/resume, reload, saved progress and extended
   gameplay stability on actual devices.

Performance depends on the game and device. Do not advertise universal engine
or network compatibility. The compatibility scan is bounded/advisory, not
a substitute for real testing.
