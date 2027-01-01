# Validation and tests

## v0.10.1 safe-area hotfix

Android debug APK (Gradle 8.13, platform/build-tools 36, Java 21 compiler modules) built successfully.
Standalone regression suite passed, including the new GameSafeArea test for
visible/transient bars, landscape cutouts, caption bars, IME and fullscreen
overlay placement. The TLS relay and simulated WebRTC regression tests passed
again; live LAN socket exchange was skipped because no private interface
was available.

Device checklist (not performed in the build environment):

1. Open a multiplayer game/app in normal toolbar mode. Verify the native
   Menu, Rooms and Exit buttons are below the visible status bar and remain
   clickable while an ongoing-call indicator is displayed.
2. Open a text input; ensure the on-screen keyboard resizes the game area.
3. Enter fullscreen; swipe down to reveal the transient status bar.
   Verify the floating Menu button and optional FPS display stay accessible.
4. Restore toolbar mode; rotate in an auto-orientation game with a cutout,
   return from a room/share dialog, and check the safe area is recalculated
   without accumulated padding.
5. Confirm gameplay, storage and native room functionality remain unchanged.

## v0.10.0 verification

- Android debug APK compilation and packaging passed with Gradle 8.13,
  Android SDK platform/build-tools 36, and Java 21 compiler modules.
- All standalone v0.9 regression tests passed again, including real TLS
  relay messaging/reconnect. Live LAN socket exchange skipped (no private IPv4).
- Simulated WebRTC protocol tests passed: manual offer/answer, wrong game
  and ticket rejection, two guests, host-assigned sender, bidirectional
  echo/broadcast, size limit, guest leave and host closure.
- Real Chromium tested WebRTC candidate gathering and confirmed the
  no-candidate error path; successful real ICE/data-channel exchange was
  **not** verified because the build workspace has only a loopback interface.
- No Android device install, direct WAN connection, STUN or TURN session
  was tested. Run the two-phone checklist in [WEBRTC.md](WEBRTC.md).
  Keep the existing signing key when updating installed apps.

## v0.9.0 verification

The standalone tests exercise importer/upgrade/compatibility and content packs,
the unchanged JS SDK with mocked bridges, TLS pinning, the internet policy,
and the real Python relay with Java host and guest clients on loopback.
All of the standalone tests passed; live LAN socket exchange was skipped because the build environment had no private IPv4 interface. Gradle 8.13 `assembleDebug` also completed successfully with Android platform/build-tools 36.0.0 and the available Java 21 compiler modules. The APK was not installed on an Android device; WebView behavior and two-phone WAN tests remain necessary. Build your own APK with the same signing key as the installed version.
See [ONLINE.md](ONLINE.md) for the device checklist.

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

From the repository root, with JDK 17+, Node.js, Python 3.10+, OpenSSL and
keytool available:

```powershell
python tests/run-tests.py
```

The runner unpacks existing fixture ZIPs in a temporary directory, builds the
standalone Java code, runs JS bridge tests and starts an ephemeral TLS relay.
It uses temporary TLS certificates and owner keys, not production identities.
Live LAN exchange may skip if the machine has no private IPv4 address.
This does not compile Android Kotlin or exercise Android Keystore/camera APIs.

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
8. Import Online Check. With access off HTTPS/WSS must fail; grant web access,
   test a CORS-enabled HTTPS endpoint and your WSS echo service; revoke and
   verify access stops. A different import defaults to off. After package
   update verify the grant resets. Check file input, export and save/pack
   behavior in both modes. Test the regular trusted app workflow, not just
   the diagnostic.
9. Start your relay as described in ONLINE.md. Test two phones on distinct
   networks (e.g. Wi-Fi and mobile data) with identical Tic Tac Toe ZIPs and
   game internet access still off. Confirm moves both ways, guest reconnect
   and resync, wrong invite/pin rejection, mismatched game/pack rejection,
   guest leave and host closure. Repeat local LAN without the relay.
10. Recheck the historical WebGPU diagnostic, photo editor, offline ZIP,
    native SDK file picker/export, content packs and game storage.

Performance depends on the game and device. Do not advertise universal engine
or network compatibility. The compatibility scan is bounded/advisory, not
a substitute for real testing.
