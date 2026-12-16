#requires -Version 5.1
<#
  NOVA bootstrap: verify the local toolchain without downloading or mutating anything.
  Exit code 0 = ready to build; 1 = a required tool is missing or too old.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$isWindows = ($env:OS -eq 'Windows_NT')
$failures = New-Object System.Collections.Generic.List[string]

function Write-Ok([string]$Message) { Write-Host "[ok]   $Message" -ForegroundColor Green }
function Write-Warn([string]$Message) { Write-Host "[warn] $Message" -ForegroundColor Yellow }
function Write-Fail([string]$Message) {
    Write-Host "[fail] $Message" -ForegroundColor Red
    $script:failures.Add($Message)
}

Write-Host "NOVA bootstrap" -ForegroundColor Cyan
Write-Host "Repository: $root"
Write-Host ""

# --- Java -------------------------------------------------------------------
$javaHome = $env:JAVA_HOME
$javaCandidates = @()
if ($javaHome) { $javaCandidates += $javaHome }
if ($isWindows) { $javaCandidates += 'C:\Users\AD\NovaTools\jdk-21' }
$javaCandidates += (Join-Path $root '.jdk')

$selectedJava = $null
foreach ($candidate in $javaCandidates) {
    if ([string]::IsNullOrWhiteSpace($candidate)) { continue }
    $javaExe = Join-Path (Join-Path $candidate 'bin') 'java'
    if ($isWindows) { $javaExe += '.exe' }
    if (Test-Path $javaExe) { $selectedJava = $candidate; break }
}

if (-not $selectedJava) {
    Write-Fail 'JDK not found. Set JAVA_HOME to a JDK 17+ (JDK 21 recommended).'
} else {
    if ($env:JAVA_HOME -ne $selectedJava) {
        $env:JAVA_HOME = $selectedJava
        Write-Warn "JAVA_HOME was not set to a valid JDK; using $selectedJava for this session."
    }
    $javaExe = Join-Path (Join-Path $selectedJava 'bin') 'java'
    if ($isWindows) { $javaExe += '.exe' }
    $previousPolicy = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $versionText = (& $javaExe -version 2>&1 | Out-String) }
    finally { $ErrorActionPreference = $previousPolicy }
    $major = 0
    if ($versionText -match 'version "(\d+)') { $major = [int]$Matches[1] }
    if ($major -lt 17) {
        Write-Fail "JDK $major is too old; AGP 8.13 requires JDK 17+ (JDK 21 used by this project)."
    } else {
        Write-Ok "JDK $major at $selectedJava"
    }
}

# --- Android SDK ------------------------------------------------------------
$sdkCandidates = @()
if ($env:ANDROID_HOME) { $sdkCandidates += $env:ANDROID_HOME }
if ($env:ANDROID_SDK_ROOT) { $sdkCandidates += $env:ANDROID_SDK_ROOT }
$localProps = Join-Path $root 'local.properties'
if (Test-Path $localProps) {
    $sdkLine = Get-Content $localProps | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
    if ($sdkLine) {
        $sdkPath = ($sdkLine -split '=', 2)[1].Trim()
        $sdkPath = $sdkPath -replace '\\:', ':' -replace '\\\\', '\'
        $sdkCandidates += $sdkPath
    }
}

$selectedSdk = $null
foreach ($candidate in $sdkCandidates) {
    if ([string]::IsNullOrWhiteSpace($candidate)) { continue }
    if (Test-Path $candidate) { $selectedSdk = $candidate; break }
}

if (-not $selectedSdk) {
    Write-Fail 'Android SDK not found. Set ANDROID_HOME or sdk.dir in local.properties.'
} else {
    $env:ANDROID_HOME = $selectedSdk
    $platform = Join-Path $selectedSdk 'platforms/android-36'
    $buildTools = Join-Path $selectedSdk 'build-tools'
    $adb = Join-Path $selectedSdk 'platform-tools/adb'
    if ($isWindows) { $adb += '.exe' }

    if (Test-Path $platform) { Write-Ok "Android platform 36 at $platform" }
    else { Write-Fail "Android platform 36 missing under $selectedSdk\platforms." }

    if (Test-Path $buildTools) {
        $latestTools = Get-ChildItem $buildTools -Directory | Sort-Object Name -Descending | Select-Object -First 1
        if ($latestTools) { Write-Ok "Build tools $($latestTools.Name)" }
    } else {
        Write-Fail "Android build-tools missing under $selectedSdk."
    }

    if (Test-Path $adb) { Write-Ok "adb at $adb" }
    else { Write-Warn 'adb not found; device instrumentation will be unavailable.' }
}

# --- Gradle wrapper ---------------------------------------------------------
$gradlew = Join-Path $root 'gradlew.bat'
if (-not $isWindows) { $gradlew = Join-Path $root 'gradlew' }
if (-not (Test-Path $gradlew)) {
    Write-Fail "Gradle wrapper not found at $gradlew"
} else {
    $wrapperProps = Join-Path $root 'gradle/wrapper/gradle-wrapper.properties'
    if (Test-Path $wrapperProps) {
        $urlLine = Get-Content $wrapperProps | Where-Object { $_ -match '^distributionUrl=' } | Select-Object -First 1
        if ($urlLine -match 'gradle-([0-9.]+)-') { Write-Ok "Gradle wrapper $($Matches[1])" }
    }
}

# --- Project files ----------------------------------------------------------
foreach ($required in @('settings.gradle.kts', 'app/build.gradle.kts', 'gradlew', 'gradle/libs.versions.toml')) {
    $path = Join-Path $root $required
    if (Test-Path $path) { Write-Ok "found $required" }
    else { Write-Fail "missing $required" }
}

# --- Device (informational) -------------------------------------------------
if ($selectedSdk) {
    $adb = Join-Path $selectedSdk 'platform-tools/adb'
    if ($isWindows) { $adb += '.exe' }
    if (Test-Path $adb) {
        $devices = @(& $adb devices 2>$null | Select-Object -Skip 1 | Where-Object { $_ -match '\sdevice$' })
        if ($devices.Count -gt 0) { Write-Ok "device(s) attached: $($devices.Count)" }
        else { Write-Warn 'no device attached; instrumentation will be reported as not_run.' }
    }
}

Write-Host ""
if ($failures.Count -gt 0) {
    Write-Host "Bootstrap failed: $($failures.Count) problem(s)." -ForegroundColor Red
    exit 1
}
Write-Host 'Bootstrap passed. Run: powershell -NoProfile -File .\scripts\check.ps1 -Profile fast' -ForegroundColor Green
exit 0
