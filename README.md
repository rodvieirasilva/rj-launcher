# RJ Super Launcher

> Fork of [YASSEROVIC/mibox-launcher](https://github.com/YASSEROVIC/mibox-launcher). Not affiliated with Xiaomi.

An ultra-fast, zero-bloat Android TV **super launcher** for the **Xiaomi Mi Box 4** (non-rooted Android 9 TV, 2 GB RAM) that preserves the signature RJ navy aesthetic and instant cold start while adding:

1. **Built-in OpenObserve OTLP Host Telemetry** — pushes OpenTelemetry `hostmetrics`-compatible metrics every 60s so `mibox4` appears natively in OpenObserve **Infrastructure → Hosts** and the **Homelab Hosts & Storage** dashboard.
2. **Embedded LAN REST API (`/api/v1/*`) + Streamable HTTP MCP Server (`POST /mcp`)** — inspect, launch, install, uninstall, pin, reorder, and hide apps, customize launcher UI/theme/splash/clock/watermark, display TV notification banners, and trigger telemetry pushes over LAN (default port `8788`).
3. **Prometheus & StatLite Observability** — exposes `/healthz`, `/readyz`, `/version`, `/metrics` (Prometheus text), `/statlite/metrics` (StatLite v1 JSON), `/openapi.json`, and `/llms.txt`.
4. **D-Pad Super Launcher Control Panel & Remote Quick Actions** — view LAN/MCP URLs, OpenObserve push status, toggle theme/splash/clock/telemetry, and long-press OK on any app to pin/unpin/hide/uninstall directly from the remote.

![Home screen](docs/screenshot-home.png)
![All apps](docs/screenshot-apps.png)

---

## Architecture

Pure Java 8 + Android Views with **zero third-party runtime dependencies** (`~131 KB` minified `classes.dex`; `1.5 MB` R8 release APK including the bundled Nerd Font):

- `app/src/main/java/app/mibox/launcher/`
  - `MainActivity`, `RjSplash`, `Pins`, `ui/` — TV home screen, RJ romantic splash, themes (`navy`, `midnight`, `aurora`), TV toast overlay, D-pad Super Settings modal.
  - `config/` — immutable `LauncherConfig` + atomic `ConfigStore` (app-private, excluded from backup, never exposes tokens/passwords in API responses).
  - `core/` — `BuildMetadata`, `AppLogger` (MDC + automatic secret redaction), `UrlValidator` (SSRF, scheme, traversal, package & SHA-256 guards).
  - `domain/` — plain-JVM `LauncherState`, `LauncherController`, DTOs (`AppSummary`, `DeviceSnapshot`, `TelemetryStatus`).
  - `telemetry/` — `ProcStatParser`, `OtlpPayloadBuilder`, `PrometheusFormatter`, `HostMetricsCollector`, `OtlpReporter`.
  - `server/` — `EmbeddedHttpServer` (pure `ServerSocket`, 4-worker bounded pool), `ApiRouter`, `McpHandler`, `AuthGuard` (constant-time Bearer + Origin DNS-rebinding guard), `SuperLauncherService`.
  - `installer/` — streaming `ApkDownloader` (150 MB cap, redirect re-validation, ZIP magic header, optional SHA-256) + Android `PackageInstaller` session flow (`ApkInstaller`, `InstallResultReceiver`).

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
| `PUT` | `/api/v1/ui/config` | Update theme (`navy`/`midnight`/`aurora`), splash, clock, watermark, scale, OTLP settings |
| `POST` | `/api/v1/ui/toast` / `/overlay` | Show non-intrusive TV notification banner |
| `POST` | `/api/v1/ui/home` | Return to launcher home & refresh apps |
| `POST` | `/api/v1/telemetry/push` | Trigger an immediate OpenObserve OTLP push |

> **APK Install on Non-Rooted Android 9 TV**: `POST /api/v1/apps/install` streams the APK directly into Android's `PackageInstaller` session and cleans up the cache file immediately. On non-rooted Android 9, Android shows the standard one-click system confirmation prompt on screen (if Device Owner is ever enabled via `dpm`, `PackageInstaller` commits silently with no prompt).

---

## Embedded MCP Server (`POST /mcp`)

Implements **MCP Streamable HTTP (JSON-RPC 2.0, `2025-03-26`)** backed by the same service layer as the REST API (with Origin/DNS-rebinding protection and optional Bearer auth). See [SKILL.md](SKILL.md) for agent integration instructions.

- **Tools (12)**: `list_apps`, `launch_app`, `install_apk`, `uninstall_app`, `set_pins`, `hide_apps`, `get_ui_state`, `update_ui_config`, `show_tv_notification`, `get_device_status`, `return_home`, `push_telemetry_now`.
- **Resources (3)**: `mibox://device/status`, `mibox://apps/installed`, `mibox://ui/state`.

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
