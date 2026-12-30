---
name: rj-super-launcher
description: Control a Xiaomi Mi Box 4 running RJ Super Launcher over LAN via its embedded REST API or Streamable HTTP MCP server (inspect/launch/install/uninstall apps, manage pins/hidden apps, switch/create/hot-reload Design System & device-folder themes, display TV notifications, push OpenObserve telemetry, and check/install GitHub Releases self-updates).
---

# RJ Super Launcher Control Skill

Use this skill to inspect, customize, and control an Android TV running **RJ Super Launcher** over your local network via its embedded NanoHTTPD REST API (`:8788`).

## Connection & Auth

Export the launcher URL (and optional Bearer token if enabled in launcher config):

```bash
export RJ_LAUNCHER_URL="http://mibox4.home.arpa:8788"
export RJ_API_TOKEN="" # optional: send Authorization: Bearer $RJ_API_TOKEN when set
```

Discovery endpoints (unauthenticated):
- `GET /openapi.json` — live auto-generated OpenAPI 3.1 specification (always matches every route)
- `GET /llms.txt` — concise API summary
- `GET /healthz`, `GET /readyz`, `GET /version`
- `GET /metrics` (Prometheus text), `GET /statlite/metrics` (StatLite v1 JSON)

## REST API Quick Reference

```bash
AUTH_HDR=()
[[ -n "${RJ_API_TOKEN:-}" ]] && AUTH_HDR=(-H "Authorization: Bearer $RJ_API_TOKEN")

# Device health, CPU, RAM, /data storage, uptime & telemetry
curl -fsS "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/device"

# List installed TV & mobile apps
curl -fsS "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/apps"

# Launch an app
curl -fsS -X POST "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"packageName":"com.stremio.one"}' \
  "$RJ_LAUNCHER_URL/api/v1/apps/launch"

# Pin & reorder home shelf apps (updates TV live)
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"pins":["com.stremio.one","org.smarttube.stable","app.tiviate"]}' \
  "$RJ_LAUNCHER_URL/api/v1/ui/pins"

# Display a non-intrusive TV notification banner
curl -fsS -X POST "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"title":"Homelab","message":"Backup completed","durationMs":5000}' \
  "$RJ_LAUNCHER_URL/api/v1/ui/toast"

# Inspect current active theme + all editable colors/layout/backdrop options (AI theme handbook)
curl -fsS "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/themes/schema"

# Live-edit current theme (deep-merges colors/layout/backdrop/branding/splash & hot-reloads TV; add "saveAs":"my-theme" to persist to folder)
curl -fsS -X PATCH "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"colors":{"accent":"#FF7A59","ring":"#FFD166"},"backdrop":{"style":"aurora","showHearts":false},"branding":{"headerTitle":"Living Room","appsTitle":"Apps","badgeIcon":"home"},"splash":{"style":"glow","title":"Living Room","subtitle":"Android TV"}}' \
  "$RJ_LAUNCHER_URL/api/v1/themes/current"

# List all built-in + custom device-folder themes & Design System tokens
curl -fsS "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/themes"

# Switch theme & apply live token overrides (hot-reloads TV immediately)
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"theme":"tokyo-night","themeOverrides":{"colors":{"accent":"#FF79C6"},"backdrop":{"style":"aurora","showHearts":false}}}' \
  "$RJ_LAUNCHER_URL/api/v1/ui/config"

# Create or update a custom theme JSON in the device themes/ folder & hot-reload live
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"name":"Sunset Glow","extends":"navy","colors":{"bg":"#1A0B14","accent":"#FF7A59","ring":"#FFD166"},"layout":{"cardRadiusDp":16,"cardColumns":6},"backdrop":{"style":"aurora","showHearts":false},"activate":true}' \
  "$RJ_LAUNCHER_URL/api/v1/themes/sunset-glow"

# Rescan device themes/ folder (/sdcard/Android/data/app.mibox.launcher/files/themes/) & hot-reload
curl -fsS -X POST "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/themes/reload"

# Browse themes/ root or any subfolder (wallpapers, splash, plugins) over HTTP
curl -fsS "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/themes/assets"
curl -fsS "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/themes/assets?dir=wallpapers"

# Upload wallpaper, animated GIF splash, or custom JSON theme over HTTP (no USB/ADB needed)
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: image/jpeg' --data-binary @wallpaper.jpg \
  "$RJ_LAUNCHER_URL/api/v1/themes/assets/wallpapers/cinema.jpg"
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: image/gif' --data-binary @intro.gif \
  "$RJ_LAUNCHER_URL/api/v1/themes/assets/splash/intro.gif"

# Download/retrieve any file back from the TV over HTTP
curl -fsS "${AUTH_HDR[@]}" -o downloaded-cinema.jpg \
  "$RJ_LAUNCHER_URL/api/v1/themes/assets/wallpapers/cinema.jpg"

# Activate custom wallpaper + GIF splash live
curl -fsS -X PATCH "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"backdrop":{"image":"wallpapers/cinema.jpg","imageOpacity":0.35,"imageScaleType":"crop"},"splash":{"enabled":true,"style":"media","media":"splash/intro.gif","mediaScaleType":"fit","title":"Cinema","subtitle":"Android TV"}}' \
  "$RJ_LAUNCHER_URL/api/v1/themes/current"

# Opt-in custom .dex/.jar SplashPlugin upload over HTTP (returns sha256 for pinning!)
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"allowLocalDexPlugins":true}' "$RJ_LAUNCHER_URL/api/v1/ui/config"
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: application/octet-stream' --data-binary @starfield.dex \
  "$RJ_LAUNCHER_URL/api/v1/themes/assets/plugins/starfield.dex"

# Delete a file from the device themes/ folder
curl -fsS -X DELETE "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/themes/assets/wallpapers/cinema.jpg"

# Check & install SHA-256 verified GitHub Releases self-update
curl -fsS -X POST "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/update/check"
curl -fsS -X POST "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"force":false}' \
  "$RJ_LAUNCHER_URL/api/v1/update/install"

# Configure, check & install GitHub Releases updates for tracked apps (e.g. rj-files, SmartTube)
curl -fsS -X PUT "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"managedApps":[{"packageName":"app.rjfiles","repo":"rodvieirasilva/rj-files","assetPattern":"rj-files.apk","checksumAsset":"SHA256SUMS.txt","autoCheck":true,"autoInstall":false}]}' \
  "$RJ_LAUNCHER_URL/api/v1/apps/updates/config"
curl -fsS -X POST "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/apps/updates/check"
curl -fsS -X POST "${AUTH_HDR[@]}" -H 'Content-Type: application/json' \
  -d '{"packageName":"app.rjfiles","force":false}' \
  "$RJ_LAUNCHER_URL/api/v1/apps/updates/install"

# Push OpenObserve OTLP hostmetrics now
curl -fsS -X POST "${AUTH_HDR[@]}" "$RJ_LAUNCHER_URL/api/v1/telemetry/push"
```

## Optional MCP Mode (`POST /mcp`)

If an MCP client is configured directly against `$RJ_LAUNCHER_URL/mcp` (Streamable HTTP JSON-RPC 2.0):
- **Tools (28)**: `list_apps`, `launch_app`, `install_apk`, `uninstall_app`, `set_pins`, `hide_apps`, `get_ui_state`, `get_config_schema`, `update_ui_config`, `show_tv_notification`, `get_device_status`, `return_home`, `push_telemetry_now`, `check_for_update`, `install_update`, `list_managed_app_updates`, `configure_managed_app_updates`, `check_managed_app_updates`, `install_managed_app_update`, `list_themes`, `get_theme_schema`, `edit_current_theme`, `set_theme`, `upsert_custom_theme`, `delete_custom_theme`, `reload_themes`, `list_theme_assets`, `delete_theme_asset`.
- **Resources (8)**: `mibox://device/status`, `mibox://apps/installed`, `mibox://ui/state`, `mibox://ui/config/schema`, `mibox://update/status`, `mibox://themes`, `mibox://themes/schema`, `mibox://apps/updates`.

## Error Handling & Security
- REST errors return RFC 9457 Problem Details (`application/problem+json`) with `code`, `title`, `status`, and `detail`.
- Always pass `Content-Type: application/json` on mutating `POST`/`PUT` requests (CORS `text/plain` requests are rejected with `415`).
- Changing `otlpEndpoint` clears stored OTLP Basic credentials unless `otlpUser`/`otlpPassword` are provided in the same patch.
- Never print, echo, or commit `RJ_API_TOKEN` or OTLP passwords.
