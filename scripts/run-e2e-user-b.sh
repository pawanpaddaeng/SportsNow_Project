#!/usr/bin/env bash
#
# The frontend E2E tests' helper, run in a second terminal while
# scripts/run-frontend-e2e-tests.sh runs. It shows the manual tester what User B has to do:
# each time a test on User A's emulator needs User B, a line starting with "USER B:" is shown
# here. Do that step on User B's device. There is nothing to press here: the test sees what
# User B did through User A's account and carries on by itself.
#
# Start it before the tests, from any folder, and stop it with Ctrl+C once they have finished.
#
# If User B's emulator is also connected to adb, set ANDROID_SERIAL to User A's emulator
# first, as for the tests (see Testing.md, "Running the tests").
#
# Usage: ./scripts/run-e2e-user-b.sh

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOCAL_PROPERTIES="$ROOT/frontend/local.properties"

# must match E2E_LOG_TAG in the E2E tests (testutil/E2eHelper.kt)
LOG_TAG="E2ETest"

info() { printf '\033[34m==> %s\033[0m\n' "$1"; }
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

ADB="$(find_adb)"

# only steps logged from now on, not ones from an earlier run
SINCE="$("$ADB" shell "date '+%m-%d %H:%M:%S.000'" </dev/null | tr -d '\r')"
[ -n "$SINCE" ] || die "No device found. Start User A's emulator first."

info "Waiting for the E2E tests. Keep this open while they run, Ctrl+C to stop."
info "User B: screens don't update by themselves. If a new friend or a declined join request doesn't show, tap the tab at the bottom (e.g. Friends) to refresh."
"$ADB" logcat -v raw -s "$LOG_TAG:I" -T "$SINCE" | while IFS= read -r line; do
  line="${line%$'\r'}"
  # e.g. "USER B: [B1] Open Notifications ...", shown as "B1  USER B: Open Notifications ..."
  if [[ "$line" =~ ^USER\ B:\ \[(B[0-9]+)\]\ (.+)$ ]]; then
    printf '\n\033[33m%s  USER B: %s\033[0m\a\n' "${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}"
  fi
done
