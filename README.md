# RJ Super Launcher

> Fork of [YASSEROVIC/mibox-launcher](https://github.com/YASSEROVIC/mibox-launcher). Not affiliated with Xiaomi.

An ultra-fast, zero-bloat Android TV **super launcher** for the **Xiaomi Mi Box 4** (non-rooted Android 9 TV, 2 GB RAM) that preserves the signature RJ navy aesthetic and instant cold start while adding:

1. **Built-in OpenObserve OTLP Host Telemetry** — pushes OpenTelemetry `hostmetrics`-compatible metrics every 60s so `mibox4` appears natively in OpenObserve **Infrastructure → Hosts** and the **Homelab Hosts & Storage** dashboard.
2. **Embedded LAN REST API (`/api/v1/*`) + Streamable HTTP MCP Server (`POST /mcp`)** — inspect, launch, install, uninstall, pin, reorder, and hide apps, customize launcher UI/theme/splash/clock/watermark, display TV notification banners, and trigger telemetry pushes over LAN (default port `8788`).
3. **Prometheus & StatLite Observability** — exposes `/healthz`, `/readyz`, `/version`, `/metrics` (Prometheus text), `/statlite/metrics` (StatLite v1 JSON), `/openapi.json`, and `/llms.txt`.
4. **D-Pad Super Launcher Control Panel & Remote Quick Actions** — view LAN/MCP URLs, OpenObserve push status, switch/reload themes, toggle splash/clock/telemetry, check/install GitHub Release self-updates, and long-press OK on any app to pin/unpin/hide/uninstall directly from the remote.
5. **Built-in GitHub Releases Auto-Updater** — periodically checks `rodvieirasilva/rj-launcher` GitHub Releases over HTTPS, verifies the `.sha256` checksum asset, shows a non-intrusive TV update toast (foreground only), and upgrades in place via Android `PackageInstaller` while preserving the default HOME binding.
6. **Extensible Design System, Custom Media & Hot-Reload Theme Engine** — 8 curated TV themes (`navy`, `midnight`, `aurora`, `tokyo-night`, `catppuccin`, `emerald`, `crimson`, `oled`), configurable titles/watermarks/badges (no forced RJ branding on non-RJ themes), custom JSON themes in `/sdcard/Android/data/app.mibox.launcher/files/themes/`, custom wallpaper images (`PNG`/`JPG`/`WebP`), custom animated GIF/WebP or `particles` splash screens, and an opt-in local `.dex`/`.jar` `SplashPlugin` loader (`DexClassLoader`, see [docs/plugins/README.md](docs/plugins/README.md)).

![Home screen (RJ Navy)](docs/screenshot-home.png)
![Super Settings — Themes & Design System](docs/screenshot-themes.png)
![AI Hot-Reloaded Aurora Theme & TV Toast](docs/screenshot-ai-theme.png)
![Super Settings — LAN REST/MCP & OpenObserve](docs/screenshot-network-api.png)
![All apps grid](docs/screenshot-apps.png)

---

## Architecture

Pure Java 8 + Android Views with only one tiny runtime library (`NanoHTTPD`, ~55 KB, zero transitive deps):

- `app/src/main/java/app/mibox/launcher/`
  - `MainActivity`, `RjSplash`, `Pins`, `ui/` — TV home screen, RJ romantic splash, multi-style `RibbonBackdrop`, TV toast overlay, D-pad Super Settings modal.
  - `theme/` — Design System `ThemeTokens`, `BuiltInThemes` (8 themes), `ThemeRegistry` (device folder loader + atomic JSON/media asset CRUD + hot-reload), `ThemeStore`.
  - `splash/` — public `SplashPlugin` interface and opt-in `SplashPluginLoader` (`DexClassLoader`, SHA-256 pinning, read-only codeCache copy).
  - `config/` — immutable `LauncherConfig` + atomic `ConfigStore` (app-private, excluded from backup, never exposes tokens/passwords in API responses or `BuildConfig`).
  - `core/` — `BuildMetadata`, `AppLogger` (MDC + automatic secret redaction), `UrlValidator` (SSRF, DNS-resolution, scheme, traversal, package & SHA-256 guards).
  - `domain/` — plain-JVM `LauncherState`, `LauncherController`, DTOs (`AppSummary`, `DeviceSnapshot`, `TelemetryStatus`, `UpdateStatus`).
  - `telemetry/` — `ProcStatParser`, `OtlpPayloadBuilder`, `PrometheusFormatter`, `HostMetricsCollector`, `OtlpReporter`.
  - `server/` — `EmbeddedHttpServer` (`NanoHTTPD` with bounded 4-worker pool), `ApiRouter`, `OpenApiGenerator` (auto-generates OpenAPI 3.1 directly from registered routes), `McpHandler`, `AuthGuard`, `SuperLauncherService`.
  - `installer/` — streaming `ApkDownloader` (150 MB cap, redirect & DNS SSRF re-validation, HTTPS mode, ZIP magic header, SHA-256 verification) + Android `PackageInstaller` session flow (`ApkInstaller`, `InstallResultReceiver`).
  - `updater/` — pure-JVM `SemVer`, `GitHubReleaseParser`, `UpdateChecker` (HTTPS GitHub Releases API + `.sha256` asset), and `AutoUpdateManager` background scheduler.

---

## OpenObserve OTLP Host Telemetry

Emits OTLP/JSON v1 metrics (`resourceMetrics`) with resource attributes `host.name` (`mibox4`), `host.id`, `host.arch`, `os.type=linux`, `os.description`, and `deployment.environment=homelab`:

| Metric | Source | Purpose |
| :--- | :--- | :--- |
| `system.cpu.time` (per-core `cpu0..cpuN`, `state`) | `/proc/stat` | CPU active time & host core detection |
| `system.cpu.utilization` (per-core delta) | `/proc/stat` | Infrastructure → Hosts CPU % |
| `system.cpu.logical.count` | CPU cores | Total Homelab Cores |
| `system.cpu.load_average.{1m,5m,15m}` | `/proc/loadavg` | Hosts Reporting & Load panels |
| `system.memory.usage` & `system.memory.utilization` | `/proc/meminfo` / `ActivityManager` | RAM usage & Highest Host RAM % |
| `system.filesystem.usage` (`mountpoint="/data"`) | `StatFs("/data")` | Disk Usage % & Free Space panels |
| `system.network.io` (`receive`/`transmit`) | `TrafficStats` | Network I/O throughput |
| `system.uptime` | `SystemClock.elapsedRealtime()` | Host uptime |

---

## Structured JSON Logs & OTLP Log Export (`homelab_logs`)

`AppLogger` emits **one JSON object per log event** (Logcat on Android; the JSON line is the
`body.stringValue` of every exported OTLP log record). Each record carries the resource identity,
MDC/request correlation fields, and the stable message:

| Field | Source | Example |
| :--- | :--- | :--- |
| `timestamp` | UTC ISO-8601 at emit time | `2027-01-01T22:02:22.123Z` |
| `level` | `error` / `warn` / `info` / `debug` | `info` |
| `service` | `OBSERVABILITY_SERVICE` | `rj-super-launcher` |
| `env` | `OBSERVABILITY_ENV` / config `environment` | `homelab` |
| `host` | `OBSERVABILITY_HOST` / config `hostName` | `mibox4` |
| `version` | `OBSERVABILITY_VERSION` (Gradle `versionName`) | `2.1.0` |
| `git_sha` | `OBSERVABILITY_GIT_SHA` (git short SHA) | `d06d38e` |
| `release_datetime` | `OBSERVABILITY_RELEASE_DATETIME` (UTC build time) | `2027-01-01T22:02:22Z` |
| `logger` | logger tag | `ApiRouter` |
| `message` | stable human text, CR/LF stripped, secret values redacted | `HTTP request completed` |
| `event` | stable interaction/event taxonomy name | `api.request` |
| `request_id`, `trace_id`, `span_id` | request boundary MDC (`traceparent` honored if valid) | `trace-99`, 32-hex, 16-hex |
| `session_id`, `user_id` | interaction session / optional `X-Session-Id` / `X-User-Id` headers | pseudonymous |
| `endpoint`, `http_method`, `http_status`, `duration_ms` | API request boundary (`endpoint` is the route template) | `/api/v1/ui/config`, `PUT`, `200`, `4` |
| `exception.type`, `exception.message`, `exception.stacktrace` | nested `exception` object on errors (one record, escaped stack trace) | `java.lang.RuntimeException` |

Every record is built from resource + MDC (flattened, never nested) by `AppLogger`. Secrets
(`Bearer`/`Basic` values and `password`/`token`/`secret`/`authorization`/`api_key` keys or key=value
text) are redacted centrally; fields are capped (message 4096, field 1024, stack trace 8192 chars)
and newlines are escaped so one event is always one line.

### Event taxonomy

| Event | When | Key context fields |
| :--- | :--- | :--- |
| `api.request` | Every embedded REST/MCP request (excluding `/metrics` and `/statlite/metrics`) | `endpoint`, `http_method`, `http_status`, `duration_ms`, `request_id`, `trace_id`, `span_id` |
| `app.launch` | App launched from TV UI (`source=ui`) or REST/MCP (`source=api`) | `package_name`, `source`, `success`, `http_status` |
| `theme.change` | Active theme changed | `theme`, `previous_theme`, `source` |
| `favorite.pin` / `favorite.unpin` / `favorite.reorder` | Home shelf favorites changed | `package_name`, `total_pins`, `source` |
| `settings.change` | Any runtime config patch persisted | `changed_keys` (key names only, never values), `source` |

### Non-blocking OTLP log exporter

When enabled, `telemetry/OtlpLogExporter` offers each JSON record to a bounded
`ArrayBlockingQueue` (`offer`, never blocks the UI or request thread) and a single daemon thread
(`rj-otlp-logs`) batches and POSTs OTLP/JSON v1 `resourceLogs`/`scopeLogs`/`logRecords` to the
configured endpoint with `Content-Type: application/json`, `stream-name: homelab_logs`, optional
`Host` header and HTTP Basic auth (reusing the existing `otlpUser`/`otlpPassword`). The resource
sets `service.name`, `service.version`, `vcs.revision`, `host.name`,
`deployment.environment.name` and `release_datetime`; each log record has attribute
`process=rj-super-launcher`. Full queues drop records and emit a throttled warning directly to
Logcat (never recursively through the JSON exporter); failures retry with a bounded count and are
counted, never thrown.

Direct log shipping is only active when **both** `observabilityEnabled` (`OBSERVABILITY_ENABLED`)
and `otlpLogsEnabled` (`RJ_OTLP_LOGS_ENABLED`) are true and the resolved endpoint is non-empty.
If `otlpLogsEndpoint` is empty it is derived from `otlpEndpoint` by replacing `/v1/metrics` with
`/v1/logs`, otherwise the default is used.

| Env / build default | Runtime config key | Default |
| :--- | :--- | :--- |
| `OBSERVABILITY_ENABLED` | `observabilityEnabled` | `false` (master switch; `false` = no OTLP log network calls) |
| `RJ_OTLP_LOGS_ENABLED` | `otlpLogsEnabled` | falls back to `OBSERVABILITY_ENABLED` |
| `OBSERVABILITY_SERVICE` | (build metadata) | `rj-super-launcher` |
| `OBSERVABILITY_ENV` | `environment` | `homelab` |
| `OBSERVABILITY_HOST` | `hostName` | `mibox4` |
| `OBSERVABILITY_VERSION` | (build metadata) | Gradle `versionName` (`2.1.0`) |
| `OBSERVABILITY_GIT_SHA` | (build metadata) | git short SHA |
| `OBSERVABILITY_RELEASE_DATETIME` | (build metadata) | UTC build time |
| `OBSERVABILITY_OTLP_ENDPOINT` / `RJ_OTLP_LOGS_ENDPOINT` | `otlpLogsEndpoint` | `http://observe.home.arpa/api/default/v1/logs` |
| `OBSERVABILITY_STREAM` / `RJ_OTLP_LOGS_STREAM` | `otlpLogsStream` | `homelab_logs` |
| `OPENOBSERVE_USER` / `OPENOBSERVE_PASSWORD` | `otlpUser` / `otlpPassword` | empty (provisioned at runtime, never committed) |
| `LOG_LEVEL` / runtime `logLevel` | `logLevel` | `info` |
| — | `otlpLogsQueueCapacity` | `512` (16..4096) |
| — | `otlpLogsBatchSize` | `20` (1..200) |
| — | `otlpLogsFlushIntervalMs` | `2000` (100..60000) |
| — | `otlpLogsMaxRetries` | `2` (0..5) |

All runtime keys are live-editable via `PUT /api/v1/ui/config`, MCP `update_ui_config`, or
`./scripts/deploy-adb.sh --configure-otlp`, and inspectable via `GET /api/v1/ui/config/schema`.
To disable, set `observabilityEnabled=false` (or `OBSERVABILITY_ENABLED=false`) and/or
`otlpLogsEnabled=false`; the existing hostmetrics reporter remains controlled by `otlpEnabled`.

### Live validation against OpenObserve

The live JUnit test is skipped unless `OPENOBSERVE_USER`/`OPENOBSERVE_PASSWORD` are exported; it
ships one real record through `OtlpLogExporter`, then queries OpenObserve `homelab_logs` for
`process = 'rj-super-launcher'`:

```bash
set -a; source /home/rvs/.credentials; set +a
gradle --no-daemon testDebugUnitTest \
  --tests "app.mibox.launcher.telemetry.OtlpLogsLiveIntegrationTest"
```

Raw search query (trimmed output from a verified run):

```bash
S=$(( ($(date +%s) - 900) * 1000000 )); E=$(( ($(date +%s) + 60) * 1000000 ))
curl -s -u "$OPENOBSERVE_USER:$OPENOBSERVE_PASSWORD" -H 'Content-Type: application/json' \
  -d "{\"query\":{\"sql\":\"SELECT process, service_name, level, message, request_id, endpoint, http_method, http_status, duration_ms, env, host, version, git_sha, release_datetime, event FROM \\\"homelab_logs\\\" WHERE process = 'rj-super-launcher' ORDER BY _timestamp DESC\",\"start_time\":$S,\"end_time\":$E,\"from\":0,\"size\":1}}" \
  'http://observe.home.arpa/api/default/_search?type=logs'
```

Observed row: `{"process":"rj-super-launcher","service_name":"rj-super-launcher","level":"info","message":"Live OTLP log validation it-4b505667d6","request_id":"it-4b505667d6","endpoint":"/api/v1/device","http_method":"GET","http_status":200,"duration_ms":1.0,"env":"homelab","host":"mibox4","version":"2.1.0","git_sha":"d06d38e","release_datetime":"2027-01-01T22:02:22Z","event":"api.request"}`.

### Configuring Credentials Safely (Never Commit Secrets)
Provide defaults at build time via gitignored `local.properties` or environment variables (see `.env.example`):

```properties
# local.properties (gitignored)
rj.otlp.endpoint=http://192.168.15.188/api/default/v1/metrics
rj.otlp.hostHeader=observe.home.arpa
rj.otlp.user=<your-user>
rj.otlp.password=<your-password>
rj.otlp.hostName=mibox4
rj.api.port=8788
rj.api.token=<optional-bearer-token>
```

Or provision at runtime after installing:

```bash
RJ_OTLP_ENDPOINT="http://192.168.15.188/api/default/v1/metrics" \
RJ_OTLP_HOST_HEADER="observe.home.arpa" \
RJ_OTLP_USER="..." \
RJ_OTLP_PASSWORD="..." \
  ./scripts/deploy-adb.sh --configure-otlp
```

---

## Embedded LAN REST API (`:8788`)

Runnable examples live in [docs/api.http](docs/api.http). Machine-readable OpenAPI 3.1 is served at `GET /openapi.json` and LLM discovery at `GET /llms.txt`.

| Method | Path | Description |
| :--- | :--- | :--- |
| `GET` | `/healthz` | Liveness JSON |
| `GET` | `/readyz` | Readiness JSON |
| `GET` | `/version` | Semantic version, short Git SHA, UTC build time, commit URL |
| `GET` | `/metrics` | Prometheus text exposition metrics |
| `GET` | `/statlite/metrics` | StatLite v1 JSON metrics |
| `GET` | `/openapi.json` | OpenAPI 3.1 specification |
| `GET` | `/llms.txt` | Concise API summary for LLM clients |
| `GET` | `/api/v1/device` | Model, OS, IP, uptime, CPU, RAM, `/data` storage, network, telemetry |
| `GET` | `/api/v1/apps` | List launchable TV & mobile apps (`pinned`, `hidden`, `leanback`, version) |
| `POST` | `/api/v1/apps/launch` | Launch app by `packageName` (and optional `activityName`) |
| `POST` | `/api/v1/apps/install` | Download APK from validated LAN/HTTPS URL (optional `sha256`) & invoke `PackageInstaller` |
| `POST` | `/api/v1/apps/uninstall` | Request package uninstall |
| `GET` | `/api/v1/ui/state` | Current pins, hidden apps, UI config, active screen, telemetry |
| `PUT` | `/api/v1/ui/pins` | Replace ordered featured shelf pins (refreshes TV live) |
| `POST` | `/api/v1/ui/pins/add` | Pin package at optional `index` |
| `DELETE` | `/api/v1/ui/pins/{pkg}` | Unpin package |
| `PUT` | `/api/v1/ui/hidden` | Replace hidden apps list |
| `GET` | `/api/v1/ui/config` | Current redacted runtime config (UI, HTTP server, APK downloader, updater, OTLP, asset limits) |
| `GET` | `/api/v1/ui/config/schema` | Discover all live-configurable settings with types, min/max bounds, defaults, and current values |
| `PUT` | `/api/v1/ui/config` | Update any UI, theme, splash, HTTP server, APK downloader, updater, OTLP, or asset limit setting (live-reloads immediately) |
| `POST` | `/api/v1/ui/toast` / `/overlay` | Show non-intrusive TV notification banner |
| `POST` | `/api/v1/ui/home` | Return to launcher home & refresh apps |
| `GET` | `/api/v1/themes` | List all built-in + custom device-folder themes, resolved tokens, and folder paths |
| `GET` | `/api/v1/themes/schema` | AI-friendly theme handbook: active tokens + all editable colors/layout/backdrop options & examples |
| `GET` | `/api/v1/themes/current` | Active theme ID, live overrides, and resolved Design System tokens |
| `PATCH` | `/api/v1/themes/current` | Live-edit current theme (deep-merges edits + hot-reloads TV; supports `saveAs` and `resetOverrides`) |
| `GET` | `/api/v1/themes/assets` | List files and subfolders in device `themes/` folder (supports `?dir=wallpapers\|splash\|plugins`) |
| `GET` | `/api/v1/themes/assets/{path}` | Download a raw file (`PNG`/`JPG`/`WebP`/`GIF`/`JSON`/`DEX`/`JAR`) or list a subfolder from the TV |
| `PUT` | `/api/v1/themes/assets/{path}` | Upload/save a file over HTTP (`PNG`/`JPG`/`WebP`/`GIF`/`JSON` max 8 MB; opt-in `.dex`/`.jar` max 2 MB when `allowLocalDexPlugins=true`) & hot-reload TV |
| `DELETE` | `/api/v1/themes/assets/{path}` | Delete a file from the device `themes/` folder & hot-reload TV |
| `GET` | `/api/v1/themes/{id}` | Get full Design System JSON tokens for a theme |
| `PUT` | `/api/v1/themes/{id}` | Create/update custom JSON theme in device `themes/` folder (`activate: true` hot-reloads TV live) |
| `DELETE` | `/api/v1/themes/{id}` | Delete a custom folder theme |
| `POST` | `/api/v1/themes/reload` | Rescan device `themes/` folder and hot-reload TV UI immediately |
| `GET` | `/api/v1/apps/updates` | List configured GitHub-tracked apps and cached release update status |
| `PUT` | `/api/v1/apps/updates/config` | Configure GitHub Releases auto-check/auto-install rules for tracked apps (`managedApps`) |
| `POST` | `/api/v1/apps/updates/check` | Check GitHub Releases now for all configured apps (or a single `packageName`) |
| `POST` | `/api/v1/apps/updates/install` | Download SHA-256 verified GitHub Release APK and install update for a managed app |
| `POST` | `/api/v1/telemetry/push` | Trigger an immediate OpenObserve OTLP push |
| `GET` | `/api/v1/update/status` | Cached GitHub Releases update status, latest version, and SHA-256 |
| `POST` | `/api/v1/update/check` | Check GitHub Releases now for a newer signed launcher APK |
| `POST` | `/api/v1/update/install` | Download SHA-256 verified latest release APK and start in-place upgrade |

> **APK Install on Non-Rooted Android 9 TV**: `POST /api/v1/apps/install` streams the APK directly into Android's `PackageInstaller` session and cleans up the cache file immediately. On non-rooted Android 9, Android shows the standard one-click system confirmation prompt on screen (if Device Owner is ever enabled via `dpm`, `PackageInstaller` commits silently with no prompt).

---

## Embedded MCP Server (`POST /mcp`)

Implements **MCP Streamable HTTP (JSON-RPC 2.0, `2025-03-26`)** backed by the same service layer as the REST API (with Origin/DNS-rebinding protection and optional Bearer auth). See [SKILL.md](SKILL.md) for agent integration instructions.

- **Tools (28)**: `list_apps`, `launch_app`, `install_apk`, `uninstall_app`, `set_pins`, `hide_apps`, `get_ui_state`, `get_config_schema`, `update_ui_config`, `show_tv_notification`, `get_device_status`, `return_home`, `push_telemetry_now`, `check_for_update`, `install_update`, `list_managed_app_updates`, `configure_managed_app_updates`, `check_managed_app_updates`, `install_managed_app_update`, `list_themes`, `get_theme_schema`, `edit_current_theme`, `set_theme`, `upsert_custom_theme`, `delete_custom_theme`, `reload_themes`, `list_theme_assets`, `delete_theme_asset`.
- **Resources (8)**: `mibox://device/status`, `mibox://apps/installed`, `mibox://ui/state`, `mibox://ui/config/schema`, `mibox://update/status`, `mibox://themes`, `mibox://themes/schema`, `mibox://apps/updates`.

---

## Build, Test & Deploy (`mise`)

```bash
mise run test        # JUnit unit + embedded-server E2E tests + JaCoCo >= 80% coverage gate
mise run lint        # Android Lint + bash -n + shellcheck + actionlint
mise run build       # Minified R8 release APK + SHA-256 checksum
mise run secrets     # Gitleaks git history scan
mise run check       # Run all verification gates together
mise run deploy-adb  # Install on Mi Box 4 over ADB
mise run smoke       # Live REST + MCP smoke test
```

See [AGENTS.md](AGENTS.md), [RELEASE.md](RELEASE.md), and [docs/engineering-audit.md](docs/engineering-audit.md) for engineering standards and the full checklist audit.

## License

Released under the [MIT License](LICENSE).
