#!/usr/bin/env bash
set -euo pipefail

# Real Android TV remote D-pad E2E test suite for RJ Super Launcher.
# Verifies Home/Rail/Gear navigation, themed long-press App Actions modal,
# Super Settings 5-tab traversal, and focus preservation after live theme changes.

SCRIPT_NAME="$(basename "$0")"
RUN_ID="$(date -u +%Y%m%dT%H%M%SZ)-$$"
DEVICE="${ADB_SERIAL:-mibox4.home.arpa:5555}"
BASE_URL="${RJ_LAUNCHER_URL:-http://mibox4.home.arpa:8788}"
TOKEN="${RJ_API_TOKEN:-}"
INITIAL_THEME=""

log() { printf '[%s run=%s] %s\n' "${SCRIPT_NAME}" "${RUN_ID}" "$*"; }
fail() {
  printf '[%s run=%s] FAIL: %s\n' "${SCRIPT_NAME}" "${RUN_ID}" "$*" >&2
  exit 1
}

usage() {
  cat <<'EOF'
Usage: ./scripts/test-tv-remote-e2e.sh [OPTIONS]

Runs an end-to-end Android TV D-pad remote control test against a live RJ Super Launcher
device over ADB + LAN REST API, verifying focus never gets lost across every screen/modal.

Options:
  --device <serial>   ADB device serial (default: $ADB_SERIAL or mibox4.home.arpa:5555)
  --url <base-url>    Launcher REST API base URL (default: $RJ_LAUNCHER_URL or http://mibox4.home.arpa:8788)
  --token <token>     Optional Bearer token (default: $RJ_API_TOKEN)
  -h, --help          Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device)
      [[ $# -ge 2 ]] || fail "--device requires an argument"
      DEVICE="$2"
      shift 2
      ;;
    --url)
      [[ $# -ge 2 ]] || fail "--url requires an argument"
      BASE_URL="$2"
      shift 2
      ;;
    --token)
      [[ $# -ge 2 ]] || fail "--token requires an argument"
      TOKEN="$2"
      shift 2
      ;;
    -h | --help)
      usage
      exit 0
      ;;
    *)
      printf 'Unknown option: %s\n' "$1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

api_get() {
  local path="$1"
  if [[ -n ${TOKEN} ]]; then
    curl -fsS -H "Authorization: Bearer ${TOKEN}" "${BASE_URL}${path}"
  else
    curl -fsS "${BASE_URL}${path}"
  fi
}

api_post() {
  local path="$1"
  local body="$2"
  if [[ -n ${TOKEN} ]]; then
    curl -fsS -X POST -H "Authorization: Bearer ${TOKEN}" -H 'Content-Type: application/json' -d "${body}" "${BASE_URL}${path}"
  else
    curl -fsS -X POST -H 'Content-Type: application/json' -d "${body}" "${BASE_URL}${path}"
  fi
}

api_put() {
  local path="$1"
  local body="$2"
  if [[ -n ${TOKEN} ]]; then
    curl -fsS -X PUT -H "Authorization: Bearer ${TOKEN}" -H 'Content-Type: application/json' -d "${body}" "${BASE_URL}${path}"
  else
    curl -fsS -X PUT -H 'Content-Type: application/json' -d "${body}" "${BASE_URL}${path}"
  fi
}

key() {
  adb -s "${DEVICE}" shell input keyevent "$1"
  sleep "${2:-0.45}"
}

long_ok() {
  adb -s "${DEVICE}" shell input keyevent --longpress KEYCODE_DPAD_CENTER
  sleep 1.0
}

# Reads live focusedControl directly from MainActivity via GET /api/v1/ui/state
# (deterministic, thread-safe, zero uiautomator Android 9 flakiness).
focused_node() {
  api_get /api/v1/ui/state | python3 -c 'import sys,json; print(json.load(sys.stdin).get("focusedControl",""))'
}

assert_focused() {
  local label="$1"
  local expected_substr="${2:-}"
  local f
  f="$(focused_node)"
  [[ -n ${f} ]] || fail "${label}: NO view has focus (focus lost!)"
  if [[ -n ${expected_substr} && ${f} != *"${expected_substr}"* ]]; then
    fail "${label}: expected focus containing '${expected_substr}', got '${f}'"
  fi
  log "PASS [${label}] focus -> ${f}"
}

assert_screen() {
  local expected="$1"
  local actual
  actual="$(api_get /api/v1/ui/state | python3 -c 'import sys,json; print(json.load(sys.stdin).get("activeScreen",""))')"
  [[ ${actual} == "${expected}" ]] || fail "Expected activeScreen='${expected}', got '${actual}'"
}

cleanup() {
  if [[ -n ${INITIAL_THEME} ]]; then
    api_put /api/v1/ui/config "{\"theme\":\"${INITIAL_THEME}\"}" >/dev/null 2>&1 || true
  fi
  api_post /api/v1/ui/home '{}' >/dev/null 2>&1 || true
}
trap cleanup EXIT

log "Checking live REST API and saving initial theme..."
INITIAL_THEME="$(api_get /api/v1/themes/current | python3 -c 'import sys,json; print(json.load(sys.stdin).get("activeTheme","navy"))')"
log "Initial theme: ${INITIAL_THEME}"

# Reset to home & dismiss startup splash if active
api_post /api/v1/ui/home '{}' >/dev/null
sleep 1.2
key KEYCODE_BACK 0.6
assert_screen "home"
assert_focused "Home initial focus"

# 1. Home D-pad: Featured shelf -> All Apps -> Back up -> Rail -> Gear -> Back to Featured
key KEYCODE_DPAD_RIGHT
assert_focused "Home featured RIGHT"
key KEYCODE_DPAD_LEFT
assert_focused "Home featured LEFT"
key KEYCODE_DPAD_DOWN 0.8
assert_screen "apps"
assert_focused "All Apps shelf DOWN"
key KEYCODE_DPAD_UP 0.8
assert_screen "home"
assert_focused "Return to Featured UP"
key KEYCODE_DPAD_LEFT 0.5
assert_focused "Left Rail Home" "Home"
key KEYCODE_DPAD_DOWN 0.6
assert_focused "Left Rail Apps" "Apps"
key KEYCODE_DPAD_DOWN 0.6
assert_focused "Left Rail Super Launcher" "Super Launcher"
key KEYCODE_DPAD_UP 0.5
key KEYCODE_DPAD_UP 0.5
key KEYCODE_DPAD_UP 0.6
assert_focused "Header Gear UP" "System Settings"
key KEYCODE_DPAD_DOWN 0.6
assert_focused "Gear DOWN back to Featured"

# 2. Themed Long-Press App Actions modal
log "Testing themed long-press App Actions modal..."
long_ok
assert_screen "app_actions"
assert_focused "App Actions initial focus" "Launch"
key KEYCODE_DPAD_DOWN
assert_focused "App Actions DOWN -> Favorites" "Favorites"
key KEYCODE_DPAD_DOWN
assert_focused "App Actions DOWN -> App Settings" "App Settings"
key KEYCODE_DPAD_DOWN
assert_focused "App Actions DOWN -> Force Stop" "Force Stop"
key KEYCODE_DPAD_DOWN
assert_focused "App Actions DOWN -> Hide" "Hide"
key KEYCODE_DPAD_UP
assert_focused "App Actions UP -> Force Stop" "Force Stop"
key KEYCODE_BACK 0.7
assert_screen "home"
assert_focused "App Actions BACK restored Home focus"

# 3. Super Settings modal + Theme switch focus preservation!
log "Testing Super Settings & Theme hot-reload focus preservation..."
key KEYCODE_MENU 0.9
assert_screen "super_settings"
assert_focused "Super Settings opened on Themes tab" "Themes"

# Step DOWN into ThemeCardGrid -> RIGHT to Midnight Slate -> OK!
key KEYCODE_DPAD_DOWN 0.6
assert_focused "ThemeCardGrid card 0" "RJ Navy"
key KEYCODE_DPAD_RIGHT 0.5
assert_focused "ThemeCardGrid card 1" "Midnight Slate"
key KEYCODE_DPAD_CENTER 1.2
NEW_THEME="$(api_get /api/v1/themes/current | python3 -c 'import sys,json; print(json.load(sys.stdin).get("activeTheme",""))')"
[[ ${NEW_THEME} == "midnight" ]] || fail "Expected activeTheme=midnight after pressing OK, got '${NEW_THEME}'"
assert_focused "Focus PRESERVED on Midnight Slate after theme switch!" "Midnight Slate"

# Step LEFT back to RJ Navy -> OK -> verify focus STILL preserved!
key KEYCODE_DPAD_LEFT 0.5
assert_focused "ThemeCardGrid LEFT to RJ Navy" "RJ Navy"
key KEYCODE_DPAD_CENTER 1.2
RESTORED_THEME="$(api_get /api/v1/themes/current | python3 -c 'import sys,json; print(json.load(sys.stdin).get("activeTheme",""))')"
[[ ${RESTORED_THEME} == "navy" ]] || fail "Expected activeTheme=navy after switching back, got '${RESTORED_THEME}'"
assert_focused "Focus PRESERVED on RJ Navy after switching back!" "RJ Navy"

# Navigate DOWN through grid to bottom Theme actions row and UP back to Themes tab
key KEYCODE_DPAD_UP 0.5
assert_focused "ThemeCardGrid UP back to Themes tab" "Themes"

# 4. Walk ALL 5 Super Settings tabs and verify DOWN/UP focus inside every single tab!
key KEYCODE_DPAD_RIGHT 0.5
assert_focused "Tab 1: Network & API" "Network"
key KEYCODE_DPAD_DOWN 0.5
assert_focused "Tab 1 content focus" "Push Telemetry"
key KEYCODE_DPAD_UP 0.5
assert_focused "Tab 1 UP back to tab bar" "Network"

key KEYCODE_DPAD_RIGHT 0.5
assert_focused "Tab 2: Favorites" "Favorites"
key KEYCODE_DPAD_DOWN 0.5
assert_focused "Tab 2 content focus" "Reset Favorites"
key KEYCODE_DPAD_UP 0.5
assert_focused "Tab 2 UP back to tab bar" "Favorites"

key KEYCODE_DPAD_RIGHT 0.5
assert_focused "Tab 3: Permissions" "Permissions"
key KEYCODE_DPAD_DOWN 0.5
assert_focused "Tab 3 permission row 0" "Install Unknown Apps"
# Verify clicking a permission actually opens Android TV Settings (not a no-op stub!)
key KEYCODE_DPAD_CENTER 1.2
TOP_WIN="$(adb -s "${DEVICE}" shell dumpsys window windows | awk '/mCurrentFocus=/{print; exit}' || true)"
[[ ${TOP_WIN} == *"settings"* ]] || fail "Clicking Install Unknown Apps did not open Settings (top window: ${TOP_WIN})"
log "PASS [Tab 3 click Install Unknown Apps] opened Settings -> ${TOP_WIN}"
key KEYCODE_BACK 1.0
assert_screen "super_settings"
assert_focused "Tab 3 BACK preserved focus on Install Unknown Apps" "Install Unknown Apps"
key KEYCODE_DPAD_DOWN 0.5
assert_focused "Tab 3 permission row 1" "Default Home Launcher"
key KEYCODE_DPAD_UP 0.5
key KEYCODE_DPAD_UP 0.5
assert_focused "Tab 3 UP back to tab bar" "Permissions"

key KEYCODE_DPAD_RIGHT 0.5
assert_focused "Tab 4: System & Updates" "System"
key KEYCODE_DPAD_DOWN 0.5
assert_focused "Tab 4 content focus" "Check Update"
key KEYCODE_DPAD_DOWN 0.5
assert_focused "Tab 4 bottom button" "Open Android Settings"
key KEYCODE_DPAD_UP 0.5
key KEYCODE_DPAD_UP 0.5
assert_focused "Tab 4 UP back to tab bar" "System"

# 5. UP to Close button -> OK -> verify clean return to Home with live focus
key KEYCODE_DPAD_UP 0.5
assert_focused "Header Close button" "Close"
key KEYCODE_DPAD_CENTER 0.8
assert_screen "home"
assert_focused "Close button restored Home focus"

log "ALL TV REMOTE D-PAD E2E CHECKS PASSED!"
