#!/usr/bin/env pwsh
<#
The frontend E2E tests' helper, run in a second terminal while scripts\run-frontend-e2e-tests.ps1
runs. It does two things for the tests on User A's emulator:

  - Runs the SQL a test asks for. The E2E tests keep their test data, and the SQL that saves
    and removes it, in each test file. A test saves its SQL in the app's files and
    logs "RUN SQL: <file>". This helper reads that file and runs it in the MySQL container,
    then tells the test whether it worked.
  - Makes a sign-in token for a test user the test saved, when a test logs
    "TOKEN FOR: <Google id>", so the test can act as that user, e.g. to send a live message.
  - Shows the manual tester what User B has to do. Each time a test needs User B, one line
    starting with "USER B:" is shown. Do that step on User B's device, then press Enter here.

Start it before the tests, from any folder, and stop it with Ctrl+C once they have finished.
Docker must be running, since the tests start the back end in it.

If User B's emulator is also connected to adb, set ANDROID_SERIAL to User A's emulator
first, as for the tests (see Testing.md, "Running the tests").

Usage: .\scripts\run-e2e-user-b.ps1
#>

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$Root = (Resolve-Path (Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) '..')).Path
$LocalProperties = Join-Path $Root 'frontend\local.properties'

# must match E2E_LOG_TAG, the done and result files, and the app's package in the E2E tests (testutil/E2eHelper.kt)
$LogTag = 'E2ETest'
$DoneFile = '/data/local/tmp/e2e-user-b-done'
$Done = 'done'
$SqlResultFile = '/data/local/tmp/e2e-sql-result'
$SqlFailed = 'failed'
$AppPackage = 'com.example.cpen321application'

function Info($msg) { Write-Host "==> $msg" -ForegroundColor Blue }
function Warn($msg) { Write-Host "WARN: $msg" -ForegroundColor Yellow }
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

<#  runs the SQL file the test saved in the app's files, in the MySQL container, and writes
    the result where the test reads it. run-as reads the app's files, which works because the
    tests use the debug build. The database login is read inside the container, so no
    password is typed
#>
function Invoke-TestSql($file) {
    # an error from adb or mysql is reported to the test, not allowed to stop the helper
    $ErrorActionPreference = 'Continue'
    $sql =(& $Adb exec-out run-as $AppPackage cat $file) -join "`n"
    if ($LASTEXITCODE -ne 0 -or -not $sql) {
        Warn "Could not read $file from the app."
        & $Adb shell "echo $SqlFailed > $SqlResultFile"
        return
    }
    Push-Location $Root
    try {
        $output = $sql | docker compose exec -T mysql-db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root "$MYSQL_DATABASE"' 2>&1
        $exitCode = $LASTEXITCODE
    }
    finally {
        Pop-Location
    }
    if ($exitCode -ne 0) {
        Warn "The test's SQL failed: $($output -join ' ')"
        & $Adb shell "echo $SqlFailed > $SqlResultFile"
        return
    }
    & $Adb shell "echo $Done > $SqlResultFile"
    Info "Ran the test's SQL ($file)."
}

<#  makes a sign-in token for a test user the test saved (Google id starting "e2e-"), inside
    the backend container, which has the key tokens are signed with, and writes it where the
    test reads it. A test uses it to act as that user, e.g. to send a live chat message
#>
function Get-TestToken($googleId) {
    # an error is reported to the test, not allowed to stop the helper
    $ErrorActionPreference = 'Continue'
    Push-Location $Root
    try {
        $output = docker compose exec -T backend npx tsx tests/e2e/makeTestToken.ts $googleId 2>&1
        $exitCode = $LASTEXITCODE
    }
    finally {
        Pop-Location
    }
    # a token is three base64url parts joined by dots, so it is safe to echo on the device
    $token = $output | ForEach-Object { "$_".Trim() } |
        Where-Object { $_ -match '^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$' } | Select-Object -Last 1
    if ($exitCode -ne 0 -or -not $token) {
        Warn "Could not make a token for ${googleId}: $($output -join ' ')"
        & $Adb shell "echo $SqlFailed > $SqlResultFile"
        return
    }
    & $Adb shell "echo $token > $SqlResultFile"
    Info "Made a token for $googleId."
}

$Adb = Find-Adb

# only requests logged from now on, not ones from an earlier run
$since = ((& $Adb shell "date '+%m-%d %H:%M:%S.000'") | Out-String).Trim()
if (-not $since) { Die 'No device found. Start User A''s emulator first.' }

Info 'Waiting for the E2E tests. Keep this open while they run, Ctrl+C to stop.'
& $Adb logcat -v raw -s "${LogTag}:I" -T $since | ForEach-Object {
    if ($_ -match '^RUN SQL: (\S+)\s*$') {
        Invoke-TestSql $Matches[1]
    }
    elseif ($_ -match '^TOKEN FOR: (e2e-[A-Za-z0-9-]+)\s*$') {
        Get-TestToken $Matches[1]
    }
    elseif ($_ -match '^USER B: (.+)$') {
        Write-Host ''
        Write-Host "USER B: $($Matches[1])" -ForegroundColor Yellow
        [void](Read-Host 'Press Enter when done')
        & $Adb shell "echo $Done > $DoneFile"
        Info 'Sent, the test carries on.'
    }
}
