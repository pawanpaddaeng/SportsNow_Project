#!/usr/bin/env pwsh
<#
The frontend E2E tests' helper, run in a second terminal while scripts\run-frontend-e2e-tests.ps1
runs. It shows the manual tester what User B has to do: each time a test on User A's emulator
needs User B, a line starting with "USER B:" is shown here. Do that step on User B's device.
There is nothing to press here: the test sees what User B did through User A's account and
carries on by itself.

Start it before the tests, from any folder, and stop it with Ctrl+C once they have finished.

If User B's emulator is also connected to adb, set ANDROID_SERIAL to User A's emulator
first, as for the tests (see Testing.md, "Running the tests").

Usage: .\scripts\run-e2e-user-b.ps1
#>

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$Root = (Resolve-Path (Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) '..')).Path
$LocalProperties = Join-Path $Root 'frontend\local.properties'

# must match E2E_LOG_TAG in the E2E tests (testutil/E2eHelper.kt)
$LogTag = 'E2ETest'

function Info($msg) { Write-Host "==> $msg" -ForegroundColor Blue }
function Die($msg)  { Write-Host "ERROR: $msg" -ForegroundColor Red; exit 1 }

# adb from ANDROID_HOME, sdk.dir in frontend\local.properties, or the PATH
function Find-Adb {
    $sdkDir = $env:ANDROID_HOME
    if (-not $sdkDir -and (Test-Path $LocalProperties)) {
        $line = Get-Content $LocalProperties | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
        if ($line) {
            $sdkDir = (($line -replace '^\s*sdk\.dir\s*=\s*', '').Trim(' ', '"') -replace '\\:', ':') -replace '\\\\', '\'
        }
    }
    if ($sdkDir) {
        $adb = Join-Path $sdkDir 'platform-tools\adb.exe'
        if (Test-Path $adb) { return $adb }
    }
    $command = Get-Command adb -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    Die 'adb not found. Set ANDROID_HOME or sdk.dir in frontend\local.properties.'
}

$Adb = Find-Adb

# only steps logged from now on, not ones from an earlier run
$since = ((& $Adb shell "date '+%m-%d %H:%M:%S.000'") | Out-String).Trim()
if (-not $since) { Die 'No device found. Start User A''s emulator first.' }

Info 'Waiting for the E2E tests. Keep this open while they run, Ctrl+C to stop.'
Info 'User B: screens don''t update by themselves. If a new friend or a declined join request doesn''t show, tap the tab at the bottom (e.g. Friends) to refresh.'
& $Adb logcat -v raw -s "${LogTag}:I" -T $since | ForEach-Object {
    # e.g. "USER B: [B1] Open Notifications ...", shown as "B1  USER B: Open Notifications ..."
    if ($_ -match '^USER B: \[(B\d+)\] (.+)$') {
        Write-Host ''
        Write-Host "$($Matches[1])  USER B: $($Matches[2])" -ForegroundColor Yellow
        Write-Host "`a" -NoNewline
    }
}
