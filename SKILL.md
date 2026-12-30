---
name: rj-super-launcher
description: Control a Xiaomi Mi Box 4 running RJ Super Launcher over LAN via its embedded REST API or Streamable HTTP MCP server (inspect/launch/install/uninstall apps, manage pinned/hidden apps, change UI theme/config, display TV notifications, and inspect/push OpenObserve host telemetry).
---

# RJ Super Launcher Control Skill

## Connection & Auth
- Default base URL on LAN: `http://192.168.15.211:8788` (configurable port).
- If a Bearer token is configured in launcher settings, include `Authorization: Bearer <token>` on `/api/v1/*` and `/mcp`.
- Discovery endpoints (unauthenticated):
  - `GET /healthz`, `GET /readyz`, `GET /version`
  - `GET /openapi.json`, `GET /llms.txt`
  - `GET /metrics` (Prometheus), `GET /statlite/metrics` (StatLite v1 JSON)

## Preferred Mode: Streamable HTTP MCP (`POST /mcp`)
Configure your MCP client with HTTP endpoint `http://192.168.15.211:8788/mcp`.
- **Tools**: `list_apps`, `launch_app`, `install_apk`, `uninstall_app`, `set_pins`, `hide_apps`, `get_ui_state`, `update_ui_config`, `show_tv_notification`, `get_device_status`, `return_home`, `push_telemetry_now`.
- **Resources**: `mibox://device/status`, `mibox://apps/installed`, `mibox://ui/state`.

## REST API Quick Reference
- List apps: `curl -s http://192.168.15.211:8788/api/v1/apps`
- Launch app: `curl -s -X POST -H 'Content-Type: application/json' -d '{"packageName":"com.stremio.one"}' http://192.168.15.211:8788/api/v1/apps/launch`
- Install APK: `curl -s -X POST -H 'Content-Type: application/json' -d '{"url":"http://192.168.15.188/apks/app.apk","sha256":"<optional-64-hex>"}' http://192.168.15.211:8788/api/v1/apps/install`
- Pin/reorder apps: `curl -s -X PUT -H 'Content-Type: application/json' -d '{"pins":["com.stremio.one","org.smarttube.stable","app.tiviate"]}' http://192.168.15.211:8788/api/v1/ui/pins`
- Show TV alert: `curl -s -X POST -H 'Content-Type: application/json' -d '{"title":"Homelab","message":"Backup complete","durationMs":5000}' http://192.168.15.211:8788/api/v1/ui/toast`
- Update UI/OTLP config: `curl -s -X PUT -H 'Content-Type: application/json' -d '{"theme":"navy","showClock":true,"otlpEnabled":true}' http://192.168.15.211:8788/api/v1/ui/config`
- Push OpenObserve metrics now: `curl -s -X POST http://192.168.15.211:8788/api/v1/telemetry/push`

## Error Handling
REST errors return RFC 9457 Problem Details (`application/problem+json`) with `code`, `title`, `status`, and `detail`.
MCP calls follow JSON-RPC 2.0 (`result.isError: true` for domain validation errors, JSON-RPC `error` for protocol errors).
