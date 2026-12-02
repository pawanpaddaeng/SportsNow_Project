#!/usr/bin/env bash
#
# Shared helpers for frontend instrumented test runners (E2E + NFR).
# Source after setting ROOT and FRONTEND_DIR.
#
# Expected layout:
#   frontend/app/src/androidTest/.../{e2e,nfr}/
#   frontend/app/build.gradle[.kts]

: "${ROOT:?ROOT must be set}"
: "${FRONTEND_DIR:?FRONTEND_DIR must be set}"

info() { printf '\033[34m==>\033[0m %s\n' "$*"; }
warn() { printf '\033[33mWARN:\033[0m %s\n' "$*"; }
die()  { printf '\033[31mERROR:\033[0m %s\n' "$*" >&2; exit 1; }

configure_android_home() {
  if [[ -z "${ANDROID_HOME:-}" || ! -d "$ANDROID_HOME" ]]; then
    sdk_dir="$(grep -E '^sdk\.dir=' "$FRONTEND_DIR/local.properties" 2>/dev/null \
      | head -1 | cut -d= -f2- | tr -d ' "' || true)"
    [[ -n "$sdk_dir" ]] && export ANDROID_HOME="$sdk_dir"
  fi
  export PATH="${ANDROID_HOME:-}/platform-tools:$PATH"
}

pick_gradle_build_file() {
  local dir="$1"
  if [[ -f "$dir/build.gradle.kts" ]]; then
    printf '%s\n' "$dir/build.gradle.kts"
  elif [[ -f "$dir/build.gradle" ]]; then
    printf '%s\n' "$dir/build.gradle"
  else
    die "Cannot find build.gradle.kts or build.gradle in $dir."
  fi
}

resolve_test_root() {
  TEST_ROOT="$FRONTEND_DIR/app/src/androidTest"
  [[ -d "$TEST_ROOT" ]] || die "Cannot find $TEST_ROOT."
  GRADLE_TASK=":app:connectedDebugAndroidTest"
  APP_BUILD="$(pick_gradle_build_file "$FRONTEND_DIR/app")"
}

application_id() {
  grep -E '[[:space:]]applicationId[[:space:]]*=' "$APP_BUILD" \
    | head -1 | sed -E 's/.*=[[:space:]]*["'\'']([^"'\'']+)["'\''].*/\1/'
}

kotlin_test_class() {
  local file="$1" package class_name
  package="$(grep -E '^[[:space:]]*package[[:space:]]+' "$file" | head -1 \
    | sed -E 's/^[[:space:]]*package[[:space:]]+//;s/[[:space:]]*$//')"
  class_name="$(grep -E '^[[:space:]]*(class|object)[[:space:]]+' "$file" | head -1 \
    | sed -E 's/^[[:space:]]*(class|object)[[:space:]]+([A-Za-z0-9_]+).*/\2/')"
  [[ -n "$package" && -n "$class_name" ]] || die "Could not resolve test class from $file"
  printf '%s.%s' "$package" "$class_name"
}

discover_test_files() {
  local subdir="$1"
  TEST_FILES=()
  while IFS= read -r file; do
    [[ -n "$file" ]] && TEST_FILES+=("$file")
  done < <(find "$TEST_ROOT" -path "*/${subdir}/*" -name '*.kt' 2>/dev/null | sort)
}

ensure_backend() {
  local start_script="$ROOT/scripts/run-backend.sh"
  if [[ ! -f "$start_script" ]]; then
    info "No scripts/run-backend.sh; skipping backend startup."
    return 0
  fi
  info "Starting backend (scripts/run-backend.sh) ..."
  if [[ -x "$start_script" ]]; then
    "$start_script"
  else
    bash "$start_script"
  fi
}

wait_for_app_sign_in() {
  warn "Sign in inside the app on the emulator (not just emulator Settings > Accounts)."
  warn "  If you see a sign-in button in the app, tap it and pick your Google account."
  warn "  When the main app screen is visible, press Enter here to run tests ..."
  read -r
}

# Saves the test data the game E2E tests need (backend/tests/e2e/seedGameDiscovery.ts) for
# User A, who has just signed in, and adds the test organizer's token to EXTRA_GRADLE_ARGS.
# Uses E2E_USER_A_EMAIL when set, otherwise asks for User A's email.
seed_e2e_test_data() {
  local email="${E2E_USER_A_EMAIL:-}" seed token
  if [[ -z "$email" ]]; then
    warn "User B (Bea Tester) must have signed up before this step, for GameChatTest."
    read -r -p "Email of User A's Google account (signed in on the emulator): " email
  fi
  [[ -n "$email" ]] || die "No email given for User A."

  info "Saving the E2E test data for $email ..."
  if ! seed="$(cd "$ROOT" && docker compose exec -T backend npx tsx tests/e2e/seedGameDiscovery.ts "$email")"; then
    printf '%s\n' "$seed"
    die "Saving the E2E test data failed."
  fi
  # show what was saved, without the token
  printf '%s\n' "$seed" | grep -v '^E2E_ORGANIZER_TOKEN=' || true
  token="$(printf '%s\n' "$seed" | sed -n 's/^E2E_ORGANIZER_TOKEN=//p' | tr -d '\r')"
  [[ -n "$token" ]] || die "The seed script printed no organizer token."
  EXTRA_GRADLE_ARGS+=("-Pandroid.testInstrumentationRunnerArguments.organizerToken=$token")
}

run_instrumented_tests() {
  local suite="$1"
  local subdir label
  case "$suite" in
    e2e) subdir=e2e; label=E2E ;;
    nfr) subdir=nfr; label=NFR ;;
    *) die "Unknown suite '$suite' (expected e2e or nfr)." ;;
  esac

  resolve_test_root
  discover_test_files "$subdir"

  if ((${#TEST_FILES[@]} == 0)); then
    warn "Skipping frontend ${label} tests: no *.kt files in app/src/androidTest/.../${subdir}/."
    exit 0
  fi

  local app_id classes=() class_arg
  EXTRA_GRADLE_ARGS=()
  app_id="$(application_id)"
  [[ -n "$app_id" ]] || die "Could not resolve applicationId from $APP_BUILD."

  ensure_backend
  "$ROOT/scripts/run-frontend.sh"
  configure_android_home
  command -v adb >/dev/null 2>&1 || die "adb not found."

  wait_for_app_sign_in
  if [[ "$suite" == e2e ]]; then
    seed_e2e_test_data
  fi
  adb shell am force-stop "$app_id" >/dev/null 2>&1 || true

  for file in "${TEST_FILES[@]}"; do
    classes+=("$(kotlin_test_class "$file")")
  done
  class_arg="$(IFS=,; echo "${classes[*]}")"

  info "Running frontend ${label} tests (${class_arg}) ..."
  (
    cd "$FRONTEND_DIR"
    ./gradlew "$GRADLE_TASK" \
      -Pandroid.testInstrumentationRunnerArguments.class="$class_arg" \
      ${EXTRA_GRADLE_ARGS[@]+"${EXTRA_GRADLE_ARGS[@]}"}
  )
  info "Frontend ${label} tests finished."
}
