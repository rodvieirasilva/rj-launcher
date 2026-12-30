#!/usr/bin/env bats

setup() {
  REPO_ROOT="$(cd "${BATS_TEST_DIRNAME}/../.." && pwd)"
  FAKE_BIN="$(mktemp -d)"
  SERVER_PID=""
  cat >"${FAKE_BIN}/adb" <<'EOF'
#!/usr/bin/env bash
printf 'adb %s\n' "$*" >&2
EOF
  chmod +x "${FAKE_BIN}/adb"
}

teardown() {
  if [[ -n ${SERVER_PID:-} ]]; then
    kill "${SERVER_PID}" >/dev/null 2>&1 || true
    wait "${SERVER_PID}" >/dev/null 2>&1 || true
  fi
  rm -rf "${FAKE_BIN}"
}

@test "deploy-adb.sh --help prints usage and exits 0" {
  run "${REPO_ROOT}/scripts/deploy-adb.sh" --help
  [ "$status" -eq 0 ]
  [[ "$output" == *"Usage: ./scripts/deploy-adb.sh"* ]]
}

@test "deploy-adb.sh rejects unknown flags with exit code 2" {
  run "${REPO_ROOT}/scripts/deploy-adb.sh" --unknown-flag
  [ "$status" -eq 2 ]
  [[ "$output" == *"Unknown option"* ]]
}

@test "deploy-adb.sh --dry-run does not modify device and logs MDC context" {
  PATH="${FAKE_BIN}:${PATH}" run "${REPO_ROOT}/scripts/deploy-adb.sh" --dry-run --device 192.0.2.10:5555
  [ "$status" -eq 0 ]
  [[ "$output" == *"[deploy-adb.sh run="* ]]
  [[ "$output" == *"[dry-run] adb -s 192.0.2.10:5555 install -r"* ]]
}

@test "smoke-api.sh --help prints usage and exits 0" {
  run "${REPO_ROOT}/scripts/smoke-api.sh" --help
  [ "$status" -eq 0 ]
  [[ "$output" == *"Usage: ./scripts/smoke-api.sh"* ]]
}

@test "smoke-api.sh rejects unknown flags with exit code 2" {
  run "${REPO_ROOT}/scripts/smoke-api.sh" --bad-option
  [ "$status" -eq 2 ]
  [[ "$output" == *"Unknown option"* ]]
}

@test "test-tv-remote-e2e.sh --help prints usage and exits 0" {
  run "${REPO_ROOT}/scripts/test-tv-remote-e2e.sh" --help
  [ "$status" -eq 0 ]
  [[ "$output" == *"Usage: ./scripts/test-tv-remote-e2e.sh"* ]]
}

@test "test-tv-remote-e2e.sh rejects unknown flags with exit code 2" {
  run "${REPO_ROOT}/scripts/test-tv-remote-e2e.sh" --bad-flag
  [ "$status" -eq 2 ]
  [[ "$output" == *"Unknown option"* ]]
}

@test "smoke-api.sh passes end-to-end against a live authenticated mock HTTP/MCP server" {
  command -v python3 >/dev/null || skip "python3 required for mock HTTP E2E test"
  PORT_FILE="${FAKE_BIN}/port"
  python3 - "${PORT_FILE}" <<'PY' &
import http.server, json, sys

port_file = sys.argv[1]
TOOLS = [{"name": f"tool_{i}"} for i in range(28)]
RESOURCES = [{"uri": f"mibox://res/{i}"} for i in range(8)]

class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass
    def _send(self, code, ct, body):
        data = body.encode("utf-8") if isinstance(body, str) else body
        self.send_response(code)
        self.send_header("Content-Type", ct)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)
    def do_GET(self):
        if self.path == "/healthz":
            return self._send(200, "application/json", '{"status":"ok"}')
        if self.path == "/version":
            return self._send(200, "application/json", '{"version":"2.0.0"}')
        if self.path == "/openapi.json":
            return self._send(200, "application/json", '{"openapi":"3.1.0","paths":{"/api/v1/themes":{}}}')
        if self.path == "/metrics":
            return self._send(200, "text/plain", "rj_launcher_http_requests_total 2\n")
        if self.path == "/statlite/metrics":
            return self._send(200, "application/json", '{"schema":"statlite-metrics/v1","status":"UP"}')
        if self.headers.get("Authorization") != "Bearer test-smoke-token":
            return self._send(401, "application/problem+json", '{"code":"unauthorized"}')
        if self.path == "/api/v1/device":
            return self._send(200, "application/json", '{"hostName":"mibox4","memory":{"totalBytes":2000000000}}')
        if self.path == "/api/v1/apps":
            return self._send(200, "application/json", '{"count":1,"apps":[{"packageName":"com.stremio.one"}]}')
        if self.path == "/api/v1/apps/updates":
            return self._send(200, "application/json", '{"count":0,"updatesAvailable":0,"apps":[]}')
        if self.path == "/api/v1/ui/state":
            return self._send(200, "application/json", '{"theme":"navy","pins":["com.stremio.one"]}')
        if self.path == "/api/v1/ui/config/schema":
            return self._send(200, "application/json", '{"fields":{"apkMaxBytes":{"type":"integer"}}}')
        if self.path == "/api/v1/themes":
            return self._send(200, "application/json", '{"count":8,"themes":[]}')
        if self.path == "/api/v1/themes/schema":
            return self._send(200, "application/json", '{"activeTheme":"navy","options":{"colors":{}}}')
        if self.path == "/api/v1/themes/assets":
            return self._send(200, "application/json", '{"count":0,"assets":[]}')
        if self.path == "/api/v1/update/status":
            return self._send(200, "application/json", '{"currentVersion":"2.0.0","repo":"rodvieirasilva/rj-launcher"}')
        return self._send(404, "application/problem+json", '{"code":"not_found"}')
    def do_POST(self):
        if self.headers.get("Authorization") != "Bearer test-smoke-token":
            return self._send(401, "application/problem+json", '{"code":"unauthorized"}')
        length = int(self.headers.get("Content-Length", "0"))
        req = json.loads(self.rfile.read(length).decode("utf-8"))
        m = req.get("method")
        if m == "initialize":
            res = {"protocolVersion": "2025-03-26"}
        elif m == "tools/list":
            res = {"tools": TOOLS}
        elif m == "resources/list":
            res = {"resources": RESOURCES}
        else:
            res = {}
        return self._send(200, "application/json", json.dumps({"jsonrpc": "2.0", "id": req.get("id"), "result": res}))

srv = http.server.HTTPServer(("127.0.0.1", 0), Handler)
with open(port_file, "w") as f:
    f.write(str(srv.server_address[1]))
srv.serve_forever()
PY
  SERVER_PID=$!

  for _ in $(seq 1 30); do
    [[ -s "${PORT_FILE}" ]] && break
    sleep 0.1
  done
  PORT="$(cat "${PORT_FILE}")"

  RJ_API_TOKEN="test-smoke-token" run "${REPO_ROOT}/scripts/smoke-api.sh" --url "http://127.0.0.1:${PORT}"
  [ "$status" -eq 0 ]
  [[ "$output" == *"All smoke checks passed"* ]]
}
