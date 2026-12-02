#!/usr/bin/env bash
#
# Run frontend E2E tests (app/src/androidTest/.../e2e/*.kt).
#
# Prerequisites: sign in inside the app on the emulator, then press Enter when prompted.
# It then saves the game tests' data for User A, asking for their email unless
# E2E_USER_A_EMAIL is set (see Testing.md section 4.2).
# Usage: ./scripts/run-frontend-e2e-tests.sh

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export FRONTEND_DIR="${FRONTEND_DIR:-$ROOT/frontend}"

source "$ROOT/scripts/lib/frontend-instrumented-test-common.sh"
run_instrumented_tests e2e
