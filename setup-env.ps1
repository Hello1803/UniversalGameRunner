# Dot-source from PowerShell to configure only this shell:
#   . .\setup-env.ps1
#   . .\setup-env.ps1 -UnityAndroid "C:\Program Files\Unity\Hub\Editor\YOUR_VERSION\Editor\Data\PlaybackEngines\AndroidPlayer"
#   . .\setup-env.ps1 -SdkPath "C:\path\to\Sdk" -JdkPath "C:\path\to\jdk-17"
param(
    [string]$UnityAndroid,
    [string]$SdkPath,
    [string]$JdkPath
)

function Test-UgrSdk([string]$Path) {
    if (-not $Path) { return $false }
    return (
        (Test-Path -LiteralPath (Join-Path $Path "platforms\android-36\android.jar")) -and
        (Test-Path -LiteralPath (Join-Path $Path "build-tools\36.0.0\aapt2.exe")) -and
        (Test-Path -LiteralPath (Join-Path $Path "platform-tools\adb.exe"))
    )
}
function Test-UgrJdk([string]$Path) {
    if (-not $Path) { return $false }
    return (
        (Test-Path -LiteralPath (Join-Path $Path "bin\java.exe")) -and
        (Test-Path -LiteralPath (Join-Path $Path "bin\javac.exe"))
    )
}

# Explicit parameters take priority; then use an existing configured environment.
if ($UnityAndroid) {
    if (-not $SdkPath) { $SdkPath = Join-Path $UnityAndroid "SDK" }
    if (-not $JdkPath) { $JdkPath = Join-Path $UnityAndroid "OpenJDK" }
}
if ($SdkPath -and -not (Test-UgrSdk $SdkPath)) {
    throw "Specified Android SDK does not contain platform 36, build-tools 36.0.0 and platform-tools: $SdkPath"
}
if ($JdkPath -and -not (Test-UgrJdk $JdkPath)) {
    throw "Specified Java path is not a JDK: $JdkPath"
}
if (-not $SdkPath) {
    foreach ($candidate in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)) {
        if (Test-UgrSdk $candidate) { $SdkPath = $candidate; break }
    }
}
if (-not $JdkPath -and (Test-UgrJdk $env:JAVA_HOME)) { $JdkPath = $env:JAVA_HOME }

# If SDK or JDK is missing, find an installed Unity Hub Android module.
if ((-not $SdkPath -or -not $JdkPath) -and $env:ProgramFiles) {
    $hub = Join-Path $env:ProgramFiles "Unity\Hub\Editor"
    $modules = @(
        Get-ChildItem -LiteralPath $hub -Directory -ErrorAction SilentlyContinue |
        ForEach-Object { Join-Path $_.FullName "Editor\Data\PlaybackEngines\AndroidPlayer" } |
        Where-Object {
            ($SdkPath -or (Test-UgrSdk (Join-Path $_ "SDK"))) -and
            ($JdkPath -or (Test-UgrJdk (Join-Path $_ "OpenJDK")))
        }
    )
    if ($modules.Count -eq 1) {
        if (-not $SdkPath) { $SdkPath = Join-Path $modules[0] "SDK" }
        if (-not $JdkPath) { $JdkPath = Join-Path $modules[0] "OpenJDK" }
    } elseif ($modules.Count -gt 1) {
        Write-Host "Multiple Unity Android modules detected:"
        $modules | ForEach-Object { Write-Host "  $_" }
        throw "Run this script again with -UnityAndroid and the desired module path."
    }
}

# Standard Android Studio SDK location as an optional fallback.
if (-not $SdkPath -and $env:LOCALAPPDATA) {
    $candidate = Join-Path $env:LOCALAPPDATA "Android\Sdk"
    if (Test-UgrSdk $candidate) { $SdkPath = $candidate }
}

if (-not (Test-UgrSdk $SdkPath)) {
    throw "Android SDK 36, build-tools 36.0.0 and platform-tools required. Supply -SdkPath or -UnityAndroid."
}
if (-not (Test-UgrJdk $JdkPath)) {
    throw "JDK 17 required. Supply -JdkPath or -UnityAndroid."
}

$env:JAVA_HOME = (Get-Item -LiteralPath $JdkPath).FullName
$env:ANDROID_HOME = (Get-Item -LiteralPath $SdkPath).FullName
# Kept consistent for older tools; ANDROID_HOME is preferred.
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$prefix = @((Join-Path $env:JAVA_HOME "bin"), (Join-Path $env:ANDROID_HOME "platform-tools"))
$remaining = @($env:Path -split ";" | Where-Object { $_ -and ($prefix -notcontains $_) })
$env:Path = ($prefix + $remaining) -join ";"
Write-Host "JAVA_HOME: $env:JAVA_HOME"
Write-Host "ANDROID_HOME: $env:ANDROID_HOME"
Write-Host "Run java -version to check JDK 17, then .\gradlew.bat assembleDebug."
