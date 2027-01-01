#!/usr/bin/env bash
# Deploy RJ Super Launcher to a Xiaomi Mi Box 4 over ADB.
# Usage: ./scripts/deploy-adb.sh [--dry-run] [--apk PATH] [--device HOST:PORT] [--configure-otlp]
# Dependencies: adb, curl (only with --configure-otlp), gradle or prebuilt APK
# Exit codes: 0 ok, 1 error, 2 invalid usage

set -euo pipefail
IFS=$'\n\t'

SCRIPT="deploy-adb.sh"
RUN_ID="$(date +%s)-$$"
CTX="[${SCRIPT} run=${RUN_ID} host=$(hostname -s) user=${USER:-unknown}]"

log() { printf '%s %s\n' "$CTX" "$*" >&2; }
warn() { printf '%s WARN: %s\n' "$CTX" "$*" >&2; }
die() {
  printf '%s ERROR: %s\n' "$CTX" "$*" >&2
  exit 1
}

TMP_CFG=""
cleanup() {
  if [[ -n $TMP_CFG && -f $TMP_CFG ]]; then
    rm -f "$TMP_CFG"
  fi
}

trap cleanup EXIT
trap 'cleanup; exit 130' INT
trap 'cleanup; exit 143' TERM
trap 'printf "%s ERROR: %s:%s: %s failed\n" "$CTX" "${BASH_SOURCE[0]}" "$LINENO" "$BASH_COMMAND" >&2' ERR

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

DEVICE="${ADB_SERIAL:-${MIBOX_DEVICE:-mibox4.home.arpa:5555}}"
APK_PATH="${RJ_APK_PATH:-${REPO_ROOT}/app/build/outputs/apk/release/app-release.apk}"
API_PORT="${RJ_API_PORT:-8788}"
DRY_RUN=0
BUILD_APK=0
CONFIGURE_OTLP=0

usage() {
  cat <<'EOF'
Usage: ./scripts/deploy-adb.sh [OPTIONS]

Build (optional) and install RJ Super Launcher on Xiaomi Mi Box 4 via ADB.

Options:
  --device HOST:PORT   ADB target (default: $ADB_SERIAL or mibox4.home.arpa:5555)
  --apk PATH           Path to APK (default: app/build/outputs/apk/release/app-release.apk)
  --build              Run `mise run build` before installing
  --configure-otlp     Push runtime OpenObserve OTLP settings via LAN REST API using env vars
                       (RJ_OTLP_ENDPOINT, RJ_OTLP_HOST_HEADER, RJ_OTLP_USER, RJ_OTLP_PASSWORD,
                        OBSERVABILITY_ENABLED, RJ_OTLP_LOGS_ENABLED, OBSERVABILITY_OTLP_ENDPOINT /
                        RJ_OTLP_LOGS_ENDPOINT, OBSERVABILITY_STREAM / RJ_OTLP_LOGS_STREAM,
                        OBSERVABILITY_ENV)
  --dry-run            Show actions without changing device state
  -h, --help           Show this help text
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device)
      [[ $# -ge 2 ]] || {
        usage >&2
        exit 2
      }
      DEVICE="$2"
      shift 2
      ;;
    --apk)
      [[ $# -ge 2 ]] || {
        usage >&2
        exit 2
      }
      APK_PATH="$2"
      shift 2
      ;;
    --build)
      BUILD_APK=1
      shift
      ;;
    --configure-otlp)
      CONFIGURE_OTLP=1
      shift
      ;;
    --dry-run)
      DRY_RUN=1
      shift
      ;;
    -h | --help)
      usage
      exit 0
      ;;
    --)
      shift
      break
      ;;
    *)
      printf 'Unknown option: %s\n' "$1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

command -v adb >/dev/null || die "missing required tool: adb"

if [[ $BUILD_APK -eq 1 ]]; then
  log "Building minified release APK"
  if [[ $DRY_RUN -eq 0 ]]; then
    (cd "$REPO_ROOT" && mise run build)
  else
    log "[dry-run] would run: mise run build"
  fi
fi

if [[ $DRY_RUN -eq 0 && ! -f $APK_PATH ]]; then
  die "APK not found at ${APK_PATH} (pass --build or --apk PATH)"
fi

log "Connecting to ADB target ${DEVICE}"
if [[ $DRY_RUN -eq 1 ]]; then
  log "[dry-run] adb connect ${DEVICE}"
  log "[dry-run] adb -s ${DEVICE} install -r ${APK_PATH}"
  log "[dry-run] adb -s ${DEVICE} shell am start -n app.mibox.launcher/.MainActivity"
else
  adb connect "$DEVICE" >&2
  adb -s "$DEVICE" install -r "$APK_PATH" >&2
  adb -s "$DEVICE" shell am start -n app.mibox.launcher/.MainActivity >&2
fi

if [[ $CONFIGURE_OTLP -eq 1 ]]; then
  command -v curl >/dev/null || die "missing required tool: curl"
  command -v jq >/dev/null || die "missing required tool: jq"
  : "${RJ_OTLP_ENDPOINT:?RJ_OTLP_ENDPOINT must be set for --configure-otlp}"
  host_ip="${DEVICE%%:*}"
  api_url="http://${host_ip}:${API_PORT}/api/v1/ui/config"
  log "Configuring OpenObserve OTLP settings on ${api_url}"
  if [[ $DRY_RUN -eq 1 ]]; then
    log "[dry-run] would PUT redacted OTLP config to ${api_url}"
  else
    obs_enabled="${OBSERVABILITY_ENABLED:-false}"
    logs_enabled="${RJ_OTLP_LOGS_ENABLED:-$obs_enabled}"
    payload="$(jq -cn \
      --arg ep "$RJ_OTLP_ENDPOINT" \
      --arg hh "${RJ_OTLP_HOST_HEADER:-observe.home.arpa}" \
      --arg user "${RJ_OTLP_USER:-}" \
      --arg pass "${RJ_OTLP_PASSWORD:-}" \
      --arg hn "${RJ_OTLP_HOST_NAME:-mibox4}" \
      --arg env "${OBSERVABILITY_ENV:-homelab}" \
      --arg obs_enabled "$obs_enabled" \
      --arg logs_enabled "$logs_enabled" \
      --arg log_ep "${RJ_OTLP_LOGS_ENDPOINT:-${OBSERVABILITY_OTLP_ENDPOINT:-http://observe.home.arpa/api/default/v1/logs}}" \
      --arg log_stream "${RJ_OTLP_LOGS_STREAM:-${OBSERVABILITY_STREAM:-homelab_logs}}" \
      '{otlpEnabled:true, otlpEndpoint:$ep, otlpHostHeader:$hh, otlpUser:$user, otlpPassword:$pass, hostName:$hn,
        environment:$env,
        observabilityEnabled:(($obs_enabled | ascii_downcase) == "true"),
        otlpLogsEnabled:(($logs_enabled | ascii_downcase) == "true"),
        otlpLogsEndpoint:$log_ep, otlpLogsStream:$log_stream}')"
    TMP_CFG="$(mktemp)"
    chmod 600 "$TMP_CFG"
    if [[ -n ${RJ_API_TOKEN:-} ]]; then
      printf 'header = "Authorization: Bearer %s"\n' "$RJ_API_TOKEN" >"$TMP_CFG"
    fi
    printf '%s' "$payload" | curl -fsS -X PUT \
      -K "$TMP_CFG" \
      -H "Content-Type: application/json" \
      -H "X-Request-Id: ${RUN_ID}" \
      --data-binary @- \
      "$api_url" >/dev/null
    log "OpenObserve OTLP configuration applied"
  fi
fi

log "Deployment complete"
