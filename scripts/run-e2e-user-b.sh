#!/usr/bin/env bash
#
# The frontend E2E tests' helper, run in a second terminal while
# scripts/run-frontend-e2e-tests.sh runs. It does two things for the tests on User A's emulator:
#
#   - Runs the SQL a test asks for. The E2E tests keep their test data, and the SQL that saves
#     and removes it, in each test file. A test saves its SQL in the app's files and
#     logs "RUN SQL: <file>". This helper reads that file and runs it in the MySQL container,
#     then tells the test whether it worked.
#   - Makes a sign-in token for a test user the test saved, when a test logs
#     "TOKEN FOR: <Google id>", so the test can act as that user, e.g. to send a live message.
#   - Shows the manual tester what User B has to do. Each time a test needs User B, one line
#     starting with "USER B:" is shown. Do that step on User B's device, then press Enter here.
#
# Start it before the tests, from any folder, and stop it with Ctrl+C once they have finished.
# Docker must be running, since the tests start the back end in it.
#
# If User B's emulator is also connected to adb, set ANDROID_SERIAL to User A's emulator
# first, as for the tests (see Testing.md, "Running the tests").
#
# Usage: ./scripts/run-e2e-user-b.sh

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOCAL_PROPERTIES="$ROOT/frontend/local.properties"

# must match E2E_LOG_TAG, the done and result files, and the app's package in the E2E tests (testutil/E2eHelper.kt)
LOG_TAG="E2ETest"
DONE_FILE="/data/local/tmp/e2e-user-b-done"
DONE="done"
SQL_RESULT_FILE="/data/local/tmp/e2e-sql-result"
SQL_FAILED="failed"
APP_PACKAGE="com.example.cpen321application"

info() { printf '\033[34m==> %s\033[0m\n' "$1"; }
warn() { printf '\033[33mWARN: %s\033[0m\n' "$1"; }
die()  { printf '\033[31mERROR: %s\033[0m\n' "$1"; exit 1; }

# adb from ANDROID_HOME, sdk.dir in frontend/local.properties, or the PATH
find_adb() {
  local sdk_dir="${ANDROID_HOME:-}"
  if [ -z "$sdk_dir" ] && [ -f "$LOCAL_PROPERTIES" ]; then
    sdk_dir="$(grep -E '^\s*sdk\.dir\s*=' "$LOCAL_PROPERTIES" | head -n 1 | sed -E 's/^\s*sdk\.dir\s*=\s*//; s/"//g; s/\\:/:/g' || true)"
  fi
  if [ -n "$sdk_dir" ] && [ -x "$sdk_dir/platform-tools/adb" ]; then
    echo "$sdk_dir/platform-tools/adb"
  elif command -v adb >/dev/null 2>&1; then
    command -v adb
  else
    die "adb not found. Set ANDROID_HOME or sdk.dir in frontend/local.properties."
  fi
}

# runs the SQL file the test saved in the app's files, in the MySQL container, and writes the
# result where the test reads it. run-as reads the app's files, which works because the tests
# use the debug build. The database login is read inside the container, so no password is typed
run_test_sql() {
  local file="$1" sql output
  if ! sql="$("$ADB" exec-out run-as "$APP_PACKAGE" cat "$file" </dev/null)" || [ -z "$sql" ]; then
    warn "Could not read $file from the app."
    "$ADB" shell "echo $SQL_FAILED > $SQL_RESULT_FILE" </dev/null
    return
  fi
  if ! output="$(cd "$ROOT" && printf '%s\n' "$sql" | docker compose exec -T mysql-db \
      sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root "$MYSQL_DATABASE"' 2>&1)"; then
    warn "The test's SQL failed: $output"
    "$ADB" shell "echo $SQL_FAILED > $SQL_RESULT_FILE" </dev/null
    return
  fi
  "$ADB" shell "echo $DONE > $SQL_RESULT_FILE" </dev/null
  info "Ran the test's SQL ($file)."
}

# makes a sign-in token for a test user the test saved (Google id starting "e2e-"), inside the
# backend container, which has the key tokens are signed with, and writes it where the test
# reads it. A test uses it to act as that user, e.g. to send a live chat message
make_test_token() {
  local google_id="$1" output token
  if ! output="$(cd "$ROOT" && docker compose exec -T backend npx tsx tests/e2e/makeTestToken.ts "$google_id" </dev/null 2>&1)"; then
    warn "Could not make a token for $google_id: $output"
    "$ADB" shell "echo $SQL_FAILED > $SQL_RESULT_FILE" </dev/null
    return
  fi
  # a token is three base64url parts joined by dots, so it is safe to echo on the device
  token="$(printf '%s\n' "$output" | tr -d '\r' | grep -E '^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$' | tail -n 1 || true)"
  if [ -z "$token" ]; then
    warn "Could not make a token for $google_id: $output"
    "$ADB" shell "echo $SQL_FAILED > $SQL_RESULT_FILE" </dev/null
    return
  fi
  "$ADB" shell "echo $token > $SQL_RESULT_FILE" </dev/null
  info "Made a token for $google_id."
}

ADB="$(find_adb)"

# only requests logged from now on, not ones from an earlier run
SINCE="$("$ADB" shell "date '+%m-%d %H:%M:%S.000'" </dev/null | tr -d '\r')"
[ -n "$SINCE" ] || die "No device found. Start User A's emulator first."

info "Waiting for the E2E tests. Keep this open while they run, Ctrl+C to stop."
"$ADB" logcat -v raw -s "$LOG_TAG:I" -T "$SINCE" | while IFS= read -r line; do
  line="${line%$'\r'}"
  case "$line" in
    "RUN SQL: "*)
      run_test_sql "${line#RUN SQL: }"
      ;;
    "TOKEN FOR: e2e-"*)
      make_test_token "${line#TOKEN FOR: }"
      ;;
    "USER B: "*)
      printf '\n\033[33m%s\033[0m\n' "$line"
      # the pipe is this loop's input, so Enter is read from the terminal
      read -r -p "Press Enter when done" _ </dev/tty
      "$ADB" shell "echo $DONE > $DONE_FILE" </dev/null
      info "Sent, the test carries on."
      ;;
  esac
done
