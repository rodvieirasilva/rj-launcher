#!/usr/bin/env bash
# Smoke-test a running RJ Super Launcher LAN REST API and MCP Server.
# Usage: ./scripts/smoke-api.sh [--url http://mibox4.home.arpa:8788]
# Dependencies: curl, jq
# Exit codes: 0 ok, 1 assertion failed, 2 invalid usage

set -euo pipefail
IFS=$'\n\t'

SCRIPT="smoke-api.sh"
RUN_ID="$(date +%s)-$$"
CTX="[${SCRIPT} run=${RUN_ID} host=$(hostname -s) user=${USER:-unknown}]"

log() { printf '%s %s\n' "$CTX" "$*" >&2; }
die() {
  printf '%s ERROR: %s\n' "$CTX" "$*" >&2
  exit 1
}

TMP_CURL_CFG=""
cleanup() {
  if [[ -n $TMP_CURL_CFG && -f $TMP_CURL_CFG ]]; then
    rm -f "$TMP_CURL_CFG"
  fi
}

trap cleanup EXIT
trap 'cleanup; exit 130' INT
trap 'cleanup; exit 143' TERM
trap 'printf "%s ERROR: %s:%s: %s failed\n" "$CTX" "${BASH_SOURCE[0]}" "$LINENO" "$BASH_COMMAND" >&2' ERR

BASE_URL="${RJ_API_URL:-http://mibox4.home.arpa:8788}"

usage() {
  cat <<'EOF'
Usage: ./scripts/smoke-api.sh [--url http://HOST:PORT]

Smoke-tests health, metrics, REST API, and MCP endpoints on RJ Super Launcher.
Set RJ_API_TOKEN in the environment if Bearer auth is enabled.
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --url)
      [[ $# -ge 2 ]] || {
        usage >&2
        exit 2
      }
      BASE_URL="${2%/}"
      shift 2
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

command -v curl >/dev/null || die "missing required tool: curl"
command -v jq >/dev/null || die "missing required tool: jq"

TMP_CURL_CFG="$(mktemp)"
chmod 600 "$TMP_CURL_CFG"
if [[ -n ${RJ_API_TOKEN:-} ]]; then
  printf 'header = "Authorization: Bearer %s"\n' "$RJ_API_TOKEN" >"$TMP_CURL_CFG"
fi

get_json() {
  local path="$1"
  curl -fsS --max-time 5 -K "$TMP_CURL_CFG" -H "X-Request-Id: ${RUN_ID}" "${BASE_URL}${path}"
}

log "Checking /healthz, /version, and auto-generated /openapi.json on ${BASE_URL}"
get_json "/healthz" | jq -e '.status == "ok"' >/dev/null || die "/healthz check failed"
get_json "/version" | jq -e '.version != ""' >/dev/null || die "/version check failed"
get_json "/openapi.json" | jq -e '.openapi == "3.1.0" and (.paths | has("/api/v1/themes"))' >/dev/null || die "/openapi.json failed"

log "Checking /metrics and /statlite/metrics"
metrics_body="$(curl -fsS --max-time 5 "${BASE_URL}/metrics")"
grep -q 'rj_launcher_http_requests_total' <<<"$metrics_body" || die "/metrics missing counter"
get_json "/statlite/metrics" | jq -e '.schema == "statlite-metrics/v1" and .status == "UP"' >/dev/null || die "/statlite/metrics failed"

log "Checking /api/v1/device, /api/v1/apps, /api/v1/ui/state, /api/v1/themes, /api/v1/update/status"
get_json "/api/v1/device" | jq -e '.hostName != "" and .memory.totalBytes > 0' >/dev/null || die "/api/v1/device failed"
get_json "/api/v1/apps" | jq -e '.count >= 0 and (.apps | type == "array")' >/dev/null || die "/api/v1/apps failed"
get_json "/api/v1/apps/updates" | jq -e '.count >= 0 and (.apps | type == "array")' >/dev/null || die "/api/v1/apps/updates failed"
get_json "/api/v1/ui/state" | jq -e '.theme != "" and (.pins | type == "array")' >/dev/null || die "/api/v1/ui/state failed"
get_json "/api/v1/ui/config/schema" | jq -e '(.fields | has("apkMaxBytes"))' >/dev/null || die "/api/v1/ui/config/schema failed"
get_json "/api/v1/themes" | jq -e '.count >= 8 and (.themes | type == "array")' >/dev/null || die "/api/v1/themes failed"
get_json "/api/v1/themes/schema" | jq -e '.activeTheme != "" and (.options.colors | type == "object")' >/dev/null || die "/api/v1/themes/schema failed"
get_json "/api/v1/themes/assets" | jq -e '.count >= 0 and (.assets | type == "array")' >/dev/null || die "/api/v1/themes/assets failed"
get_json "/api/v1/update/status" | jq -e '.currentVersion != "" and .repo != ""' >/dev/null || die "/api/v1/update/status failed"

log "Checking MCP initialize, tools/list, and resources/list"
curl -fsS --max-time 5 -K "$TMP_CURL_CFG" \
  -H "Content-Type: application/json" \
  -H "X-Request-Id: ${RUN_ID}" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}' \
  "${BASE_URL}/mcp" | jq -e '.result.protocolVersion != ""' >/dev/null || die "MCP initialize failed"

curl -fsS --max-time 5 -K "$TMP_CURL_CFG" \
  -H "Content-Type: application/json" \
  -H "X-Request-Id: ${RUN_ID}" \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}' \
  "${BASE_URL}/mcp" | jq -e '(.result.tools | length) >= 28' >/dev/null || die "MCP tools/list failed"

curl -fsS --max-time 5 -K "$TMP_CURL_CFG" \
  -H "Content-Type: application/json" \
  -H "X-Request-Id: ${RUN_ID}" \
  -d '{"jsonrpc":"2.0","id":3,"method":"resources/list","params":{}}' \
  "${BASE_URL}/mcp" | jq -e '(.result.resources | length) >= 8' >/dev/null || die "MCP resources/list failed"

log "All smoke checks passed for ${BASE_URL}"
