# Build and install Universal Game Runner v0.7.0

The checked-in Android source and dependencies match the working v0.7.0
application. There is no need to install Unity to create HTML games; its SDK
is just one way to build the Android app.

## Requirements

| Tool | Version |
| --- | --- |
| Java Development Kit | 17 (used by maintainer) |
| Android SDK platform | android-36 |
| Android SDK build-tools | 36.0.0 |
| Android SDK platform-tools | With adb |
| Gradle | 8.13 via included wrapper |
| Android Gradle Plugin | 8.11.1 |
| Kotlin | 2.1.21 |
| Device | Android 8.0 (API 26) or later, compatible WebView |

The first Gradle build needs access to the Gradle distribution and configured
Google/Maven Central repositories. Install Android SDK components through SDK
Manager or an existing Unity Android module. If you use Android SDK command
line tools, install the required components and accept their licenses yourself.
A Unity-managed SDK under Program Files may be read-only; use a writable SDK
location if missing components must be installed.

## Windows: existing Unity Hub Android module

Open PowerShell at the directory containing `gradlew.bat`.

```powershell
. .\setup-env.ps1
java -version
javac -version
adb version
.\gradlew.bat assembleDebug
```

The dot-source sets variables only for the current shell. The script first
uses explicit paths or an existing configured JDK/SDK; if needed it searches
installed Unity Hub modules in the usual Program Files location. When several
compatible modules exist, choose one explicitly:

```powershell
. .\setup-env.ps1 -UnityAndroid "C:\Program Files\Unity\Hub\Editor\YOUR_VERSION\Editor\Data\PlaybackEngines\AndroidPlayer"
```

Replace YOUR_VERSION with the actual installed version folder. The chosen
module should contain OpenJDK and SDK.

## Windows: separate JDK and Android SDK

Install JDK 17 and use Android Studio SDK Manager or Android command-line
tools to install platform 36, build-tools 36.0.0, and platform-tools.
Set the actual paths:

```powershell
. .\setup-env.ps1 -SdkPath "C:\path\to\Android\Sdk" -JdkPath "C:\path\to\jdk-17"
.\gradlew.bat assembleDebug
```

If local script execution is blocked, use direct environment assignments in
the terminal rather than changing the machine's security policy:

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
$env:ANDROID_HOME = "C:\path\to\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"
java -version
.\gradlew.bat assembleDebug
```

Android Gradle tooling can locate the SDK via ANDROID_HOME. If necessary, copy
`local.properties.example` to `local.properties` and replace `sdk.dir` with
the actual SDK location (forward slashes simplify Windows paths). If an existing
local.properties points at a different SDK, update it. The resulting file is
ignored by Git and should not be shared.

Android documentation: [AGP 8.11 compatibility](https://developer.android.com/build/releases/past-releases/agp-8-11-0-release-notes)
and [environment variables](https://developer.android.com/tools/variables).

## Linux/macOS or Android Studio

This is a configuration example, not a build verified in this repository
packaging session. Set the actual JDK and SDK paths, ensure SDK platform/build
tools are installed, and run:

```sh
export JAVA_HOME="/path/to/jdk-17"
export ANDROID_HOME="/path/to/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
chmod +x gradlew
./gradlew assembleDebug
```

Android Studio users can open the project folder, configure the Gradle JDK
as JDK 17, sync the project and build the debug APK. Do not accept unrelated
dependency/AGP upgrades simply to use this stable snapshot.

## Install or update on an Android phone

Enable USB debugging or wireless debugging yourself. If using wireless
debugging, use the pairing address/code shown on the phone for pairing and
the separate connection address if required. Never commit pairing codes or
private invitation strings.

```powershell
adb devices -l
$Device = "PHONE_IP:PORT"   # Replace with the current connected device serial
adb -s $Device install -r ".\app\build\outputs\apk\debug\app-debug.apk"
adb -s $Device shell am start -n com.gamerunner/.LibraryActivity
```

If installing with USB, replace PHONE_IP:PORT with the USB device serial shown
by adb devices. The debug APK resides at app/build/outputs/apk/debug/app-debug.apk.
There is no need to publish to an app store.

**Do not uninstall the working app or clear its data just to update it.**
APK updates require a compatible signing certificate. Continue using the
same local debug signing key to build updates that replace previous installs.
Never upload your private signing key. Independently built APKs normally use
different local debug keys. If Android rejects the update due to a signature
mismatch, stop and recover the original signing/build environment rather than
deleting existing game data. A game package share does not export native SDK
saves, IndexedDB or all browser state.

## Common build problems

- java/javac not found: confirm JAVA_HOME and PATH in the same terminal.
- SDK not found: verify ANDROID_HOME and optional local.properties.
- Missing platform/build-tools or license: install/accept through SDK Manager,
  using a writable SDK installation. Do not permanently weaken system security.
- Gradle dependency download fails: check the build machine's internet access.
  Runtime gameplay is offline; first-time compilation is not.
- Version/signature error when installing: use existing signing key, keep the
  app data intact, and inspect the exact adb error.
