#requires -Version 5.1
<#
  Validates active task contracts against harness/task-schema.json.
  Dependency-free on purpose: PowerShell 5.1 has no built-in JSON Schema engine,
  so this checks the same required fields, patterns and enums explicitly.
#>
[CmdletBinding()]
param(
    [string[]]$Path
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not (Test-Path (Join-Path $root 'harness\task-schema.json'))) {
    $root = Split-Path -Parent $PSScriptRoot
}

$schemaPath = Join-Path $root 'harness\task-schema.json'
if (-not (Test-Path $schemaPath)) {
    Write-Host "[fail] schema not found: $schemaPath" -ForegroundColor Red
    exit 1
}

try {
    $schema = Get-Content $schemaPath -Raw | ConvertFrom-Json
} catch {
    Write-Host "[fail] schema is not valid JSON: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}

$statusValues = @('proposed', 'approved', 'in_progress', 'verifying', 'reviewing', 'ready_to_merge', 'blocked', 'cancelled', 'done')
$riskValues = @('low', 'moderate', 'high', 'critical')
$checkValues = @('build', 'static', 'unit', 'security', 'docs', 'device', 'signing')
$allowedKeys = @('id', 'title', 'status', 'risk', 'base_commit', 'requirements', 'dependencies', 'allowed_paths', 'protected_paths', 'acceptance', 'constraints', 'required_checks', 'max_attempts', 'owner', 'notes')
$requiredKeys = @('id', 'title', 'status', 'risk', 'base_commit', 'requirements', 'allowed_paths', 'protected_paths', 'acceptance', 'constraints', 'required_checks', 'max_attempts')

$files = @()
if ($Path -and $Path.Count -gt 0) {
    foreach ($item in $Path) {
        $resolved = $item
        if (-not [System.IO.Path]::IsPathRooted($resolved)) {
            $resolved = Join-Path $root $resolved
        }
        if (Test-Path $resolved -PathType Container) {
            $files += Get-ChildItem -Path $resolved -Filter '*.json' -File
        } elseif (Test-Path $resolved -PathType Leaf) {
            $files += Get-Item $resolved
        } else {
            Write-Host "[fail] path not found: $resolved" -ForegroundColor Red
            exit 1
        }
    }
} else {
    $activeDir = Join-Path $root 'tasks\active'
    if (Test-Path $activeDir) {
        $files = @(Get-ChildItem -Path $activeDir -Filter '*.json' -File)
    }
}

$files = @($files | Where-Object { $_.Name -notlike '_*' } | Sort-Object FullName)
if ($files.Count -eq 0) {
    Write-Host "[warn] no active task contracts found" -ForegroundColor Yellow
    exit 0
}

$totalErrors = 0

function Add-Error {
    param([System.Collections.Generic.List[string]]$Errors, [string]$Message)
    $Errors.Add($Message)
}

foreach ($file in $files) {
    $errors = New-Object System.Collections.Generic.List[string]
    $relative = $file.FullName.Substring($root.Length).TrimStart('\', '/')

    try {
        $task = Get-Content $file.FullName -Raw | ConvertFrom-Json
    } catch {
        Write-Host "[fail] $relative - invalid JSON: $($_.Exception.Message)" -ForegroundColor Red
        $totalErrors++
        continue
    }

    $present = @($task.PSObject.Properties.Name)
    foreach ($key in $requiredKeys) {
        if ($present -notcontains $key) { Add-Error $errors "missing required field '$key'" }
    }
    foreach ($key in $present) {
        if ($allowedKeys -notcontains $key) { Add-Error $errors "unknown field '$key'" }
    }

    if ($present -contains 'id' -and $task.id -notmatch '^[A-Z][A-Z0-9]*-[0-9]{3,4}$') {
        Add-Error $errors "id '$($task.id)' must match ^[A-Z][A-Z0-9]*-[0-9]{3,4}$"
    }
    if ($present -contains 'title' -and ($task.title.Length -lt 8 -or $task.title.Length -gt 120)) {
        Add-Error $errors 'title must be 8-120 characters'
    }
    if ($present -contains 'status' -and $statusValues -notcontains $task.status) {
        Add-Error $errors "status '$($task.status)' is not in the lifecycle"
    }
    if ($present -contains 'risk' -and $riskValues -notcontains $task.risk) {
        Add-Error $errors "risk '$($task.risk)' is not low|moderate|high|critical"
    }
    if ($present -contains 'base_commit') {
        if ($null -ne $task.base_commit -and $task.base_commit -notmatch '^[0-9a-f]{40}$') {
            Add-Error $errors 'base_commit must be null or a 40-character lowercase git SHA'
        }
        if ($null -eq $task.base_commit -and $task.status -notin @('proposed', 'cancelled')) {
            Add-Error $errors "base_commit is required once status is '$($task.status)'"
        }
    }

    if ($present -contains 'requirements') {
        if ($task.requirements.Count -lt 1) {
            Add-Error $errors 'requirements must contain at least one ID'
        }
        foreach ($req in @($task.requirements)) {
            if ($req -notmatch '^(FR|NFR|INV)-[A-Z]+-[0-9]{3}$') {
                Add-Error $errors "requirement '$req' is not a valid FR/NFR/INV ID"
            }
        }
        $dupes = @($task.requirements | Group-Object | Where-Object { $_.Count -gt 1 })
        if ($dupes.Count -gt 0) { Add-Error $errors 'requirements contain duplicates' }
    }

    if ($present -contains 'allowed_paths') {
        if ($task.allowed_paths.Count -lt 1) {
            Add-Error $errors 'allowed_paths must not be empty'
        }
        foreach ($p in @($task.allowed_paths)) {
            if ([string]::IsNullOrWhiteSpace($p)) { Add-Error $errors 'allowed_paths contains an empty entry' }
            if ($p -match '(^|[\\/])\.\.([\\/]|$)') { Add-Error $errors "allowed path '$p' escapes the repository" }
            if ([System.IO.Path]::IsPathRooted($p)) { Add-Error $errors "allowed path '$p' must be repository-relative" }
        }
    }

    if ($present -contains 'acceptance') {
        if ($task.acceptance.Count -lt 1) {
            Add-Error $errors 'acceptance must contain at least one criterion'
        }
        $ids = @()
        foreach ($ac in @($task.acceptance)) {
            $acProps = @($ac.PSObject.Properties.Name)
            foreach ($k in @('id', 'behavior', 'verification')) {
                if ($acProps -notcontains $k) { Add-Error $errors "acceptance entry missing '$k'" }
            }
            if ($acProps -contains 'id') {
                if ($ac.id -notmatch '^AC-[A-Z]+-[0-9]{3}[A-Z]?$') {
                    Add-Error $errors "acceptance id '$($ac.id)' is not a valid AC ID"
                }
                if ($ids -contains $ac.id) { Add-Error $errors "duplicate acceptance id '$($ac.id)'" }
                $ids += $ac.id
            }
            if ($acProps -contains 'behavior' -and $ac.behavior.Length -lt 8) {
                Add-Error $errors "acceptance '$($ac.id)' behavior is too short"
            }
            if ($acProps -contains 'verification' -and $ac.verification.Length -lt 8) {
                Add-Error $errors "acceptance '$($ac.id)' verification is too short"
            }
        }
    }

    if ($present -contains 'constraints' -and $task.constraints.Count -lt 1) {
        Add-Error $errors 'constraints must contain at least one entry'
    }

    if ($present -contains 'required_checks') {
        if ($task.required_checks.Count -lt 1) {
            Add-Error $errors 'required_checks must contain at least one gate'
        }
        foreach ($check in @($task.required_checks)) {
            if ($checkValues -notcontains $check) {
                Add-Error $errors "required check '$check' is not defined in quality-gates.yaml"
            }
        }
    }

    if ($present -contains 'max_attempts' -and ($task.max_attempts -lt 1 -or $task.max_attempts -gt 5)) {
        Add-Error $errors 'max_attempts must be between 1 and 5'
    }

    if ($errors.Count -eq 0) {
        Write-Host "[ok] $relative ($($task.id), $($task.status))" -ForegroundColor Green
    } else {
        Write-Host "[fail] $relative" -ForegroundColor Red
        foreach ($e in $errors) { Write-Host "       - $e" -ForegroundColor Red }
        $totalErrors += $errors.Count
    }
}

if ($totalErrors -gt 0) {
    Write-Host "Task contract validation failed: $totalErrors error(s)." -ForegroundColor Red
    exit 1
}

Write-Host "Task contract validation passed: $($files.Count) contract(s)." -ForegroundColor Green
exit 0
