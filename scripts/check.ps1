#requires -Version 5.1
<#
  NOVA deterministic check runner.

  Profiles:
    fast     - assembleDebug, lintDebug, testDebugUnitTest, secret scan
    full     - assembleDebug + assembleRelease, lint, unit, secret scan, docs
    security - high-confidence secret scan only
    docs     - canonical docs, links and active task contracts
    signing  - release APK signing identity (release gate; expected to fail until R-001)

  Every run writes logs and summary.json under build/reports/harness/<timestamp>/.
  Exit codes: 0 = all required checks passed; 1 = a check failed; 2 = invalid setup.
#>
[CmdletBinding()]
param(
    [ValidateSet('fast', 'full', 'security', 'docs', 'signing')]
    [string]$Profile = 'fast',
    [string]$EvidenceDir,
    [switch]$SkipGradle,
    [double]$TimeoutScale = 1.0
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$isWindows = ($env:OS -eq 'Windows_NT')
$psExe = 'powershell'
if (-not $isWindows) { $psExe = 'pwsh' }
$gradlew = Join-Path $root 'gradlew.bat'
if (-not $isWindows) { $gradlew = Join-Path $root 'gradlew' }

if (-not $env:JAVA_HOME -and $isWindows) {
    $defaultJdk = 'C:\Users\AD\NovaTools\jdk-21'
    if (Test-Path (Join-Path $defaultJdk 'bin\java.exe')) { $env:JAVA_HOME = $defaultJdk }
}

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
if ([string]::IsNullOrWhiteSpace($EvidenceDir)) {
    $EvidenceDir = Join-Path $root "build/reports/harness/$stamp-$Profile"
}
New-Item -ItemType Directory -Force -Path $EvidenceDir | Out-Null
$EvidenceDir = (Resolve-Path $EvidenceDir).Path

$revision = ''
$branch = ''
$dirtyCount = 0
try {
    $revision = (& git -C $root rev-parse HEAD 2>$null | Out-String).Trim()
    $branch = (& git -C $root rev-parse --abbrev-ref HEAD 2>$null | Out-String).Trim()
    $dirtyCount = @(& git -C $root status --porcelain 2>$null).Count
} catch {
    Write-Host "[warn] git metadata unavailable: $($_.Exception.Message)" -ForegroundColor Yellow
}

$results = New-Object System.Collections.Generic.List[object]
$artifacts = New-Object System.Collections.Generic.List[object]
$testSummary = $null
$lintSummary = $null

function Add-Result {
    param([string]$Id, [string]$Status, [string]$Detail, [string]$Evidence)
    $results.Add([pscustomobject]@{ id = $Id; status = $Status; detail = $Detail; evidence = $Evidence })
}

function Get-Result {
    param([string]$Id)
    return $results | Where-Object { $_.id -eq $Id } | Select-Object -First 1
}

function Invoke-Process {
    param(
        [string]$FilePath,
        [string[]]$Arguments,
        [string]$WorkingDirectory,
        [int]$TimeoutSeconds,
        [string]$LogPath
    )

    $quoted = @()
    foreach ($a in $Arguments) {
        if ($a -match '[\s"]') { $quoted += '"' + ($a -replace '"', '\"') + '"' }
        else { $quoted += $a }
    }
    $argString = $quoted -join ' '

    $psi = New-Object System.Diagnostics.ProcessStartInfo
    if ($isWindows) {
        $psi.FileName = $env:ComSpec
        $psi.Arguments = '/d /c ""' + $FilePath + '" ' + $argString + '"'
    } else {
        $psi.FileName = $FilePath
        $psi.Arguments = $argString
    }
    $psi.WorkingDirectory = $WorkingDirectory
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.CreateNoWindow = $true

    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $psi
    [void]$process.Start()
    $stdoutTask = $process.StandardOutput.ReadToEndAsync()
    $stderrTask = $process.StandardError.ReadToEndAsync()
    $exited = $process.WaitForExit($TimeoutSeconds * 1000)
    if (-not $exited) {
        try { $process.Kill() } catch { }
        try { [void]$process.WaitForExit(10000) } catch { }
    }

    $stdout = ''
    $stderr = ''
    try { $stdout = $stdoutTask.Result } catch { }
    try { $stderr = $stderrTask.Result } catch { }
    $text = $stdout
    if ($stderr) { $text += "`r`n[stderr]`r`n" + $stderr }
    if ($text) { Set-Content -Path $LogPath -Value $text -Encoding UTF8 }

    $exitCode = 124
    if ($exited) { $exitCode = $process.ExitCode }

    return [pscustomobject]@{ ExitCode = $exitCode; TimedOut = (-not $exited); Output = $text; Log = $LogPath }
}

function Invoke-GradleGate {
    param([string]$Id, [string[]]$Tasks, [int]$TimeoutSeconds)
    if ($SkipGradle) {
        Add-Result $Id 'not_run' 'SkipGradle was set' ''
        return
    }
    $log = Join-Path $EvidenceDir "$Id.log"
    Write-Host "`n== $Id ==" -ForegroundColor Cyan
    Write-Host "   gradlew $($Tasks -join ' ')"
    $result = Invoke-Process -FilePath $gradlew -Arguments (@('--console=plain') + $Tasks) -WorkingDirectory $root -TimeoutSeconds ([int]($TimeoutSeconds * $TimeoutScale)) -LogPath $log
    if ($result.TimedOut) {
        Add-Result $Id 'failed' "timed out after $([int]($TimeoutSeconds * $TimeoutScale))s" $log
        Write-Host "   FAILED: timeout" -ForegroundColor Red
    } elseif ($result.ExitCode -ne 0) {
        Add-Result $Id 'failed' "exit $($result.ExitCode)" $log
        Write-Host "   FAILED: exit $($result.ExitCode)" -ForegroundColor Red
    } else {
        Add-Result $Id 'passed' 'exit 0' $log
        Write-Host '   passed' -ForegroundColor Green
    }
    if (Test-Path $log) {
        Get-Content $log -Tail 12 | ForEach-Object { Write-Host "   $_" -ForegroundColor DarkGray }
    }
}

function Get-TestSummary {
    $dir = Join-Path $root 'app/build/test-results/testDebugUnitTest'
    if (-not (Test-Path $dir)) { return $null }
    $files = @(Get-ChildItem $dir -Filter '*.xml' -File -ErrorAction SilentlyContinue)
    if ($files.Count -eq 0) { return $null }
    $sum = [ordered]@{ suites = $files.Count; tests = 0; failures = 0; errors = 0; skipped = 0 }
    foreach ($file in $files) {
        try { [xml]$xml = Get-Content $file.FullName -Raw } catch { continue }
        $node = $xml.testsuite
        if (-not $node) { continue }
        foreach ($key in @('tests', 'failures', 'errors', 'skipped')) {
            if ($null -ne $node.$key) { $sum[$key] += [int]$node.$key }
        }
    }
    return [pscustomobject]$sum
}

function Get-LintSummary {
    $xmlPath = Join-Path $root 'app/build/reports/lint-results-debug.xml'
    $txtPath = Join-Path $root 'app/build/reports/lint-results-debug.txt'
    if (-not (Test-Path $xmlPath)) { return $null }
    try { [xml]$xml = Get-Content $xmlPath -Raw } catch { return $null }
    $issues = @($xml.issues.issue)
    $errors = @($issues | Where-Object { $_.severity -in @('Error', 'Fatal') }).Count
    $warnings = @($issues | Where-Object { $_.severity -eq 'Warning' }).Count
    $hints = 0
    if (Test-Path $txtPath) {
        $tail = (Get-Content $txtPath -Tail 2 | Out-String)
        if ($tail -match '(\d+)\s+hints?') { $hints = [int]$Matches[1] }
    }
    return [pscustomobject]@{ errors = $errors; warnings = $warnings; hints = $hints; total = $issues.Count }
}

function Get-ApkInfo {
    $found = @()
    foreach ($relative in @('app/build/outputs/apk/debug/app-debug.apk', 'app/build/outputs/apk/release/app-release.apk')) {
        $path = Join-Path $root $relative
        if (Test-Path $path) {
            $item = Get-Item $path
            $hash = (Get-FileHash $path -Algorithm SHA256).Hash
            $variant = 'debug'
            if ($relative -match 'release') { $variant = 'release' }
            $found += [pscustomobject]@{
                variant = $variant
                path = $relative
                size_mb = [math]::Round($item.Length / 1MB, 2)
                sha256 = $hash
            }
        }
    }
    return $found
}

function Invoke-SecretScan {
    $patterns = @(
        [pscustomobject]@{ name = 'Google API key'; regex = 'AIza[0-9A-Za-z_\-]{35}' },
        [pscustomobject]@{ name = 'OpenAI-style key'; regex = 'sk-[A-Za-z0-9]{32,}' },
        [pscustomobject]@{ name = 'GitHub token'; regex = 'gh[pousr]_[A-Za-z0-9]{36,}' },
        [pscustomobject]@{ name = 'AWS access key'; regex = 'AKIA[0-9A-Z]{16}' },
        [pscustomobject]@{ name = 'Private key block'; regex = '-----BEGIN (RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----' },
        [pscustomobject]@{ name = 'Slack token'; regex = 'xox[baprs]-[0-9A-Za-z\-]{10,}' }
    )
    $extensions = @('.kt', '.kts', '.java', '.xml', '.json', '.yaml', '.yml', '.properties', '.ps1', '.toml', '.pro', '.md', '.gradle')
    $excludePattern = '(\\|/)(\.git|build|\.gradle|\.idea|node_modules|\.venv|\.venv\.old|captures)(\\|/)'

    $relativeFiles = @()
    try {
        $relativeFiles = @(& git -C $root ls-files --cached --others --exclude-standard 2>$null)
    } catch { }
    if ($relativeFiles.Count -eq 0) {
        $relativeFiles = @(Get-ChildItem -Path $root -Recurse -File -ErrorAction SilentlyContinue |
            ForEach-Object { $_.FullName.Substring($root.Length).TrimStart('\', '/') })
    }

    $hits = @()
    $scanned = 0
    foreach ($relative in $relativeFiles) {
        $normalized = $relative -replace '/', '\'
        if ($normalized -match $excludePattern) { continue }
        $ext = [System.IO.Path]::GetExtension($relative).ToLowerInvariant()
        if ($extensions -notcontains $ext) { continue }
        $full = Join-Path $root $relative
        if (-not (Test-Path $full -PathType Leaf)) { continue }
        $item = Get-Item $full
        if ($item.Length -gt 2MB) { continue }
        $text = Get-Content $full -Raw -ErrorAction SilentlyContinue
        if ([string]::IsNullOrEmpty($text)) { continue }
        $scanned++
        foreach ($pattern in $patterns) {
            if ([regex]::IsMatch($text, $pattern.regex)) {
                $hits += "$relative [$($pattern.name)]"
            }
        }
    }
    return [pscustomobject]@{ scanned = $scanned; hits = $hits }
}

function Test-CanonicalDocs {
    $required = @(
        'README.md', 'AGENTS.md', 'PROGRESS.md', 'SECURITY.md', 'CHANGELOG.md',
        'docs/product/BRIEF.md', 'docs/product/PRD.md', 'docs/product/REQUIREMENTS.md',
        'docs/product/GLOSSARY.md', 'docs/product/ACCEPTANCE_CRITERIA.md',
        'docs/design/DESIGN.md', 'docs/design/design-tokens.json',
        'docs/design/SCREEN_INVENTORY.md', 'docs/design/SCREEN_STATES.md',
        'docs/design/COMPONENTS.md', 'docs/design/INTERACTIONS.md',
        'docs/architecture/SYSTEM_DESIGN.md', 'docs/architecture/DATA_MODEL.md',
        'docs/architecture/API_CONTRACTS.md', 'docs/architecture/ERROR_HANDLING.md',
        'docs/security/THREAT_MODEL.md', 'docs/security/RISKS.md', 'docs/security/PERMISSIONS.md',
        'docs/quality/TEST_STRATEGY.md', 'docs/quality/TRACEABILITY.md', 'docs/quality/TEST_REPORT.md',
        'docs/quality/HARDENING_CHECKLIST.md',
        'docs/operations/DEPLOYMENT.md', 'docs/operations/RECOVERY.md', 'docs/operations/RUNBOOK.md',
        'harness/task-schema.json', 'harness/quality-gates.yaml',
        'tasks/backlog.json', 'tasks/active/README.md'
    )
    $missing = @()
    foreach ($relative in $required) {
        $path = Join-Path $root $relative
        if (-not (Test-Path $path -PathType Leaf)) { $missing += $relative; continue }
        if ((Get-Item $path).Length -lt 100) { $missing += "$relative (too small)" }
    }

    $jsonErrors = @()
    foreach ($relative in @('harness/task-schema.json', 'tasks/backlog.json')) {
        $path = Join-Path $root $relative
        if (Test-Path $path) {
            try { $null = Get-Content $path -Raw | ConvertFrom-Json }
            catch { $jsonErrors += "$relative : $($_.Exception.Message)" }
        }
    }

    $canonicalDocs = @()
    foreach ($relative in @('README.md', 'AGENTS.md', 'PROGRESS.md', 'SECURITY.md', 'CHANGELOG.md', 'TEST_PLAN.md')) {
        $path = Join-Path $root $relative
        if (Test-Path $path) { $canonicalDocs += Get-Item $path }
    }
    foreach ($dir in @('docs/product', 'docs/design', 'docs/architecture', 'docs/architecture/adr', 'docs/security', 'docs/quality', 'docs/operations')) {
        $path = Join-Path $root $dir
        if (Test-Path $path) { $canonicalDocs += @(Get-ChildItem $path -Filter '*.md' -File) }
    }
    $activeReadme = Join-Path $root 'tasks/active/README.md'
    if (Test-Path $activeReadme) { $canonicalDocs += Get-Item $activeReadme }

    $broken = @()
    foreach ($doc in $canonicalDocs) {
        $lines = @(Get-Content $doc.FullName -ErrorAction SilentlyContinue)
        $inFence = $false
        for ($i = 0; $i -lt $lines.Count; $i++) {
            $line = $lines[$i]
            if ($line -match '^\s*```') { $inFence = -not $inFence; continue }
            if ($inFence) { continue }
            foreach ($match in [regex]::Matches($line, '\[[^\]]*\]\(([^)]+)\)')) {
                $target = $match.Groups[1].Value.Trim()
                if ($target -match '^(https?:|mailto:|tel:|#)') { continue }
                $target = ($target -split '\s+')[0]
                $target = ($target -split '#')[0]
                if ([string]::IsNullOrWhiteSpace($target)) { continue }
                if ($target -match '^<.*>$') { continue }
                $target = [uri]::UnescapeDataString($target)
                if ($target.StartsWith('/')) {
                    $resolved = Join-Path $root $target.TrimStart('/')
                } else {
                    $resolved = Join-Path $doc.DirectoryName $target
                }
                if (-not (Test-Path $resolved)) {
                    $relativeDoc = $doc.FullName.Substring($root.Length).TrimStart('\', '/')
                    $broken += "$relativeDoc -> $target"
                }
            }
        }
    }

    return [pscustomobject]@{ missing = $missing; jsonErrors = $jsonErrors; brokenLinks = $broken }
}

function Invoke-DocsGate {
    $docs = Test-CanonicalDocs
    $details = @()
    if ($docs.missing.Count -gt 0) { $details += "missing/empty: $($docs.missing -join ', ')" }
    if ($docs.jsonErrors.Count -gt 0) { $details += "invalid JSON: $($docs.jsonErrors -join '; ')" }
    if ($docs.brokenLinks.Count -gt 0) { $details += "broken links: $($docs.brokenLinks -join '; ')" }

    $validator = Join-Path $root 'harness/validators/validate-task.ps1'
    if (Test-Path $validator) {
        $validatorLog = Join-Path $EvidenceDir 'task-validation.log'
        $v = Invoke-Process -FilePath $psExe -Arguments @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $validator) -WorkingDirectory $root -TimeoutSeconds 120 -LogPath $validatorLog
        if ($v.ExitCode -ne 0) { $details += "task validation failed (see $validatorLog)" }
    } else {
        $details += 'task validator missing'
    }

    if ($details.Count -eq 0) {
        Add-Result 'docs' 'passed' 'canonical docs, links and task contracts valid' $EvidenceDir
    } else {
        Add-Result 'docs' 'failed' ($details -join ' | ') $EvidenceDir
    }
}

function Invoke-SecurityGate {
    $scan = Invoke-SecretScan
    $scanLog = Join-Path $EvidenceDir 'secret-scan.txt'
    if ($scan.hits.Count -eq 0) {
        $line = "scanned=$($scan.scanned) hits=0"
        Set-Content -Path $scanLog -Value $line -Encoding UTF8
        Add-Result 'security' 'passed' $line $scanLog
    } else {
        Set-Content -Path $scanLog -Value ($scan.hits -join "`r`n") -Encoding UTF8
        Add-Result 'security' 'failed' "$($scan.hits.Count) high-confidence secret hit(s)" $scanLog
    }
}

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

function Invoke-SigningGate {
    $apk = Join-Path $root 'app/build/outputs/apk/release/app-release.apk'
    if (-not (Test-Path $apk)) {
        Add-Result 'signing' 'failed' 'release APK missing; run the build gate first' ''
        return
    }
    $sdk = Get-AndroidSdk
    if (-not $sdk) {
        Add-Result 'signing' 'failed' 'Android SDK not found' ''
        return
    }
    $buildTools = Join-Path $sdk 'build-tools'
    $apksigner = $null
    if (Test-Path $buildTools) {
        $toolDirs = @(Get-ChildItem $buildTools -Directory | Sort-Object Name -Descending)
        foreach ($dir in $toolDirs) {
            $candidate = Join-Path $dir.FullName 'apksigner.bat'
            if (-not $isWindows) { $candidate = Join-Path $dir.FullName 'apksigner' }
            if (Test-Path $candidate) { $apksigner = $candidate; break }
        }
    }
    if (-not $apksigner) {
        Add-Result 'signing' 'failed' 'apksigner not found in Android build-tools' ''
        return
    }

    $log = Join-Path $EvidenceDir 'signing.txt'
    $previousPolicy = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = (& $apksigner verify --print-certs $apk 2>&1 | Out-String)
        $signExit = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousPolicy
    }
    Set-Content -Path $log -Value $output -Encoding UTF8
    if ($output -match 'CN=Android Debug') {
        Add-Result 'signing' 'failed' 'release APK is signed with the public Android debug key (R-001)' $log
    } elseif ($signExit -ne 0) {
        Add-Result 'signing' 'failed' "apksigner verify failed (exit $signExit)" $log
    } else {
        Add-Result 'signing' 'passed' 'release certificate is not the Android debug key' $log
    }
}

# --- Run the selected profile -------------------------------------------------
Write-Host "NOVA check - profile $Profile" -ForegroundColor Cyan
Write-Host "Revision: $revision (dirty files: $dirtyCount)"
Write-Host "Evidence: $EvidenceDir`n"

switch ($Profile) {
    'fast' {
        Invoke-GradleGate -Id 'build-debug' -Tasks @('assembleDebug') -TimeoutSeconds 900
        Invoke-GradleGate -Id 'static' -Tasks @('lintDebug') -TimeoutSeconds 900
        Invoke-GradleGate -Id 'unit' -Tasks @('testDebugUnitTest') -TimeoutSeconds 1200
        Invoke-SecurityGate
    }
    'full' {
        Invoke-GradleGate -Id 'build' -Tasks @('assembleDebug', 'assembleRelease') -TimeoutSeconds 1200
        Invoke-GradleGate -Id 'static' -Tasks @('lintDebug') -TimeoutSeconds 900
        Invoke-GradleGate -Id 'unit' -Tasks @('testDebugUnitTest') -TimeoutSeconds 1200
        Invoke-SecurityGate
        Invoke-DocsGate
    }
    'security' { Invoke-SecurityGate }
    'docs' { Invoke-DocsGate }
    'signing' { Invoke-SigningGate }
}

# --- Enrich and validate recorded evidence -----------------------------------
if (-not $SkipGradle) {
    $testSummary = Get-TestSummary
    $unitResult = Get-Result 'unit'
    if ($unitResult -and $unitResult.status -eq 'passed') {
        if (-not $testSummary -or $testSummary.tests -eq 0) {
            $unitResult.status = 'failed'
            $unitResult.detail = 'no test results found'
        } else {
            $unitResult.detail = "$($testSummary.suites) suites / $($testSummary.tests) tests / $($testSummary.failures) failures / $($testSummary.errors) errors / $($testSummary.skipped) skipped"
            if ($testSummary.failures -gt 0 -or $testSummary.errors -gt 0 -or $testSummary.skipped -gt 0) {
                $unitResult.status = 'failed'
            }
        }
    }

    $lintSummary = Get-LintSummary
    $staticResult = Get-Result 'static'
    if ($staticResult -and $staticResult.status -eq 'passed') {
        if (-not $lintSummary) {
            $staticResult.status = 'failed'
            $staticResult.detail = 'lint XML report missing'
        } else {
            $staticResult.detail = "$($lintSummary.errors) errors / $($lintSummary.warnings) warnings / $($lintSummary.hints) hints"
            if ($lintSummary.errors -gt 0) { $staticResult.status = 'failed' }
        }
    }
}

foreach ($apk in Get-ApkInfo) { $artifacts.Add($apk) }

# --- Summary -----------------------------------------------------------------
$summary = [ordered]@{
    project = 'NOVA'
    profile = $Profile
    generated = (Get-Date).ToString('o')
    revision = $revision
    branch = $branch
    dirty_files = $dirtyCount
    evidence_dir = $EvidenceDir
    test_summary = $testSummary
    lint_summary = $lintSummary
    results = $results
    artifacts = $artifacts
}
$summaryPath = Join-Path $EvidenceDir 'summary.json'
$summary | ConvertTo-Json -Depth 8 | Set-Content -Path $summaryPath -Encoding UTF8

Write-Host "`nGate summary ($Profile)" -ForegroundColor Cyan
foreach ($result in $results) {
    $color = 'Green'
    if ($result.status -eq 'failed') { $color = 'Red' }
    elseif ($result.status -eq 'not_run') { $color = 'Yellow' }
    Write-Host ("  {0,-12} {1,-8} {2}" -f $result.id, $result.status, $result.detail) -ForegroundColor $color
}
if ($artifacts.Count -gt 0) {
    Write-Host "`nArtifacts" -ForegroundColor Cyan
    foreach ($apk in $artifacts) {
        Write-Host ("  {0,-8} {1,7:N2} MB  {2}" -f $apk.variant, $apk.size_mb, $apk.sha256)
    }
}
Write-Host "`nSummary: $summaryPath"

$failed = @($results | Where-Object { $_.status -eq 'failed' })
$notRun = @($results | Where-Object { $_.status -eq 'not_run' })
if ($failed.Count -gt 0) {
    Write-Host "`nFAILED: $($failed.Count) gate(s) failed." -ForegroundColor Red
    exit 1
}
if ($notRun.Count -gt 0) {
    Write-Host "`nWARNING: $($notRun.Count) gate(s) were not run (not passed)." -ForegroundColor Yellow
}
Write-Host "`nPASSED: all selected gates passed." -ForegroundColor Green
exit 0
