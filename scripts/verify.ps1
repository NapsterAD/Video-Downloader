#requires -Version 5.1
<#
  NOVA full verification: full check profile + device instrumentation (when attached)
  + optional release signing gate. Writes a human-readable VERIFY.md and a JSON summary.

  Exit codes: 0 = all run gates passed (device absent is reported as not_run unless
  -RequireDevice); 1 = a gate failed or a required device is missing.
#>
[CmdletBinding()]
param(
    [switch]$RequireDevice,
    [switch]$Release,
    [double]$TimeoutScale = 1.0
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$isWindows = ($env:OS -eq 'Windows_NT')
$psExe = 'powershell'
if (-not $isWindows) { $psExe = 'pwsh' }
$gradlew = Join-Path $root 'gradlew.bat'
if (-not $isWindows) { $gradlew = Join-Path $root 'gradlew' }

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$evidence = Join-Path $root "build/reports/harness/verify-$stamp"
$checksDir = Join-Path $evidence 'checks'
New-Item -ItemType Directory -Force -Path $checksDir | Out-Null
$evidence = (Resolve-Path $evidence).Path
$checksDir = (Resolve-Path $checksDir).Path

$revision = (& git -C $root rev-parse HEAD 2>$null | Out-String).Trim()
$branch = (& git -C $root rev-parse --abbrev-ref HEAD 2>$null | Out-String).Trim()
$dirty = @(& git -C $root status --porcelain 2>$null).Count

function Get-AndroidSdk {
    $candidates = @()
    if ($env:ANDROID_HOME) { $candidates += $env:ANDROID_HOME }
    if ($env:ANDROID_SDK_ROOT) { $candidates += $env:ANDROID_SDK_ROOT }
    $localProps = Join-Path $root 'local.properties'
    if (Test-Path $localProps) {
        $line = Get-Content $localProps | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
        if ($line) {
            $path = ($line -split '=', 2)[1].Trim()
            $path = $path -replace '\\:', ':' -replace '\\\\', '\'
            $candidates += $path
        }
    }
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path $candidate)) { return $candidate }
    }
    return $null
}

function Get-Adb {
    $sdk = Get-AndroidSdk
    if ($sdk) {
        $candidate = Join-Path $sdk 'platform-tools/adb'
        if ($isWindows) { $candidate += '.exe' }
        if (Test-Path $candidate) { return $candidate }
    }
    $command = Get-Command adb -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    return $null
}

function Invoke-Captured {
    param(
        [string]$FilePath,
        [string[]]$Arguments,
        [string]$LogPath
    )
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $code = 127
    $output = ''
    try {
        $output = (& $FilePath @Arguments 2>&1 | Tee-Object -FilePath $LogPath | Out-String)
        $code = $LASTEXITCODE
    } catch {
        $output = ($output + "`r`n" + $_.Exception.Message)
    } finally {
        $ErrorActionPreference = $previous
    }
    return [pscustomobject]@{ Output = $output; ExitCode = $code }
}

Write-Host "NOVA verify" -ForegroundColor Cyan
Write-Host "Revision: $revision (dirty files: $dirty)"
Write-Host "Evidence: $evidence`n"

# --- Full deterministic checks ----------------------------------------------
Write-Host '== full check profile ==' -ForegroundColor Cyan
$checkScript = Join-Path $root 'scripts/check.ps1'
$checkLog = Join-Path $evidence 'check.log'
$checkResult = Invoke-Captured -FilePath $psExe -Arguments @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $checkScript, '-Profile', 'full', '-EvidenceDir', $checksDir, '-TimeoutScale', "$TimeoutScale") -LogPath $checkLog
$checkExit = $checkResult.ExitCode
$checkOutput = $checkResult.Output
Write-Host $checkOutput
Write-Host "full check exit: $checkExit" -ForegroundColor $(if ($checkExit -eq 0) { 'Green' } else { 'Red' })

$checkSummary = $null
$summaryPath = Join-Path $checksDir 'summary.json'
if (Test-Path $summaryPath) {
    try { $checkSummary = Get-Content $summaryPath -Raw | ConvertFrom-Json } catch { }
}

# --- Device ------------------------------------------------------------------
$adb = Get-Adb
$deviceSerial = $null
$deviceModel = $null
$deviceApi = $null
$deviceStatus = 'not_run'
$deviceDetail = 'no device attached'
$deviceTests = $null

if ($adb) {
    $lines = @(& $adb devices 2>$null)
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+device$') { $deviceSerial = $Matches[1]; break }
    }
}

if ($deviceSerial) {
    $deviceModel = (& $adb -s $deviceSerial shell getprop ro.product.model 2>$null | Out-String).Trim()
    $deviceApi = (& $adb -s $deviceSerial shell getprop ro.build.version.sdk 2>$null | Out-String).Trim()
    Write-Host "`n== device instrumentation: $deviceModel (API $deviceApi, $deviceSerial) ==" -ForegroundColor Cyan
    $deviceLog = Join-Path $evidence 'device-tests.log'
    $deviceResult = Invoke-Captured -FilePath $gradlew -Arguments @('--console=plain', 'connectedDebugAndroidTest') -LogPath $deviceLog
    $deviceExit = $deviceResult.ExitCode
    Write-Host $deviceResult.Output

    $resultDir = Join-Path $root 'app/build/outputs/androidTest-results/connected/debug'
    $xmlFiles = @()
    if (Test-Path $resultDir) { $xmlFiles = @(Get-ChildItem $resultDir -Recurse -Filter '*.xml' -File -ErrorAction SilentlyContinue) }
    if ($xmlFiles.Count -gt 0) {
        $tests = 0; $failures = 0; $errors = 0; $skipped = 0
        foreach ($file in $xmlFiles) {
            try { [xml]$xml = Get-Content $file.FullName -Raw } catch { continue }
            $node = $xml.testsuite
            if (-not $node) { continue }
            if ($null -ne $node.tests) { $tests += [int]$node.tests }
            if ($null -ne $node.failures) { $failures += [int]$node.failures }
            if ($null -ne $node.errors) { $errors += [int]$node.errors }
            if ($null -ne $node.skipped) { $skipped += [int]$node.skipped }
        }
        $deviceTests = [pscustomobject]@{ suites = $xmlFiles.Count; tests = $tests; failures = $failures; errors = $errors; skipped = $skipped }
        $deviceDetail = "$($xmlFiles.Count) suites / $tests tests / $failures failures / $errors errors / $skipped skipped"
        if ($deviceExit -eq 0 -and $failures -eq 0 -and $errors -eq 0) { $deviceStatus = 'passed' }
        else { $deviceStatus = 'failed' }
    } else {
        $deviceStatus = 'failed'
        $deviceDetail = "connectedDebugAndroidTest exit $deviceExit but no result XML"
    }
    Write-Host "device: $deviceStatus ($deviceDetail)" -ForegroundColor $(if ($deviceStatus -eq 'passed') { 'Green' } else { 'Red' })
} else {
    Write-Host "`n[warn] no device attached; instrumentation not_run." -ForegroundColor Yellow
}

# --- Release signing (optional) ---------------------------------------------
$signingStatus = 'not_run'
$signingDetail = 'release gate not requested'
if ($Release) {
    Write-Host "`n== release signing gate ==" -ForegroundColor Cyan
    $signLog = Join-Path $evidence 'signing.log'
    $signResult = Invoke-Captured -FilePath $psExe -Arguments @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $checkScript, '-Profile', 'signing', '-EvidenceDir', (Join-Path $evidence 'signing')) -LogPath $signLog
    $signExit = $signResult.ExitCode
    Write-Host $signResult.Output
    if ($signExit -eq 0) { $signingStatus = 'passed'; $signingDetail = 'certificate is not the Android debug key' }
    else { $signingStatus = 'failed'; $signingDetail = 'release signing check failed (see signing.log)' }
}

# --- Report ------------------------------------------------------------------
$artifacts = @()
if ($checkSummary -and $checkSummary.artifacts) { $artifacts = @($checkSummary.artifacts) }

$verifySummary = [ordered]@{
    project = 'NOVA'
    generated = (Get-Date).ToString('o')
    revision = $revision
    branch = $branch
    dirty_files = $dirty
    evidence_dir = $evidence
    full_check = [ordered]@{ exit = $checkExit; summary = $checkSummary }
    device = [ordered]@{
        status = $deviceStatus
        serial = $deviceSerial
        model = $deviceModel
        api = $deviceApi
        detail = $deviceDetail
        tests = $deviceTests
    }
    signing = [ordered]@{ status = $signingStatus; detail = $signingDetail }
    artifacts = $artifacts
}
$verifyJson = Join-Path $evidence 'verify-summary.json'
$verifySummary | ConvertTo-Json -Depth 10 | Set-Content -Path $verifyJson -Encoding UTF8

$report = New-Object System.Collections.Generic.List[string]
$report.Add('# NOVA Verification Record')
$report.Add('')
$report.Add("Generated: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz')")
$report.Add("Revision: ``$revision`` on ``$branch`` (dirty files: $dirty)")
$report.Add("Evidence directory: ``$evidence``")
$report.Add('')
$report.Add('| Gate | Status | Detail |')
$report.Add('|---|---|---|')
if ($checkSummary) {
    foreach ($result in @($checkSummary.results)) {
        $report.Add("| $($result.id) | $($result.status) | $($result.detail) |")
    }
} else {
    $report.Add("| full-check | failed | no summary.json (exit $checkExit) |")
}
$report.Add("| device | $deviceStatus | $deviceDetail |")
$report.Add("| signing | $signingStatus | $signingDetail |")
$report.Add('')
if ($artifacts.Count -gt 0) {
    $report.Add('## Artifacts')
    $report.Add('')
    $report.Add('| Variant | Size | SHA-256 |')
    $report.Add('|---|---|---|')
    foreach ($apk in $artifacts) {
        $report.Add("| $($apk.variant) | $($apk.size_mb) MB | ``$($apk.sha256)`` |")
    }
    $report.Add('')
}
$report.Add('A gate marked `not_run` is not a pass. See `summary.json` and the per-gate logs for raw output.')
$reportPath = Join-Path $evidence 'VERIFY.md'
Set-Content -Path $reportPath -Value ($report -join "`r`n") -Encoding UTF8

Write-Host "`nVerification report: $reportPath" -ForegroundColor Cyan

$failed = ($checkExit -ne 0) -or ($deviceStatus -eq 'failed') -or ($signingStatus -eq 'failed')
if ($RequireDevice -and $deviceStatus -eq 'not_run') { $failed = $true }
if ($failed) {
    Write-Host 'VERIFY FAILED.' -ForegroundColor Red
    exit 1
}
Write-Host 'VERIFY PASSED (all run gates).' -ForegroundColor Green
exit 0
