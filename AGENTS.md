# AGENTS.md — RJ Super Launcher

Conventions, layout, commands, and guardrails for coding agents working in `rj-launcher`.

## Overview
`rj-launcher` is a zero-bloat Android TV launcher for **Xiaomi Mi Box 4** (non-rooted Android 9 TV, API 28, `armeabi-v7a`, 2 GB RAM) with:
- Pure Java 8 + Android Views with only one minimal HTTP runtime library (`NanoHTTPD`, ~55 KB, zero transitive deps); tiny R8 release APK.
- Built-in **OpenObserve OTLP/JSON hostmetrics** reporter (`system.cpu.*`, `system.memory.*`, `system.filesystem.*`, `system.network.io`, `system.uptime`) plus **structured JSON logging** (`AppLogger`) with an optional bounded non-blocking OTLP/HTTP JSON log exporter to OpenObserve stream `homelab_logs` (`telemetry/OtlpLogPayloadBuilder`, `telemetry/OtlpLogExporter`).
- Built-in **LAN REST API (`/api/v1/*`) + Streamable HTTP MCP Server (`POST /mcp`)** running on port `8788` (configurable).
- Prometheus (`/metrics`) and StatLite (`/statlite/metrics`) endpoints.

## Package Layout
- `app/src/main/java/app/mibox/launcher/`
  - `MainActivity.java`, `RjSplash.java`, `Pins.java`, `AppEntry.java` — TV home screen & splash
  - `config/` — `LauncherConfig` (immutable), `LauncherConfigBuilder`, `LauncherConfigCodec`, `ManagedAppSpec`, `ConfigStore` (atomic app-private persistence)
  - `core/` — `BuildMetadata`, `AppLogger` (JSON logs + MDC + redaction), `ObservabilityResource`, `AnalyticsEvents` (stable event taxonomy), `UrlValidator` (SSRF/traversal guards)
  - `domain/` — pure-JVM DTOs (`AppSummary`, `DeviceSnapshot`, `PermissionStatus`, `TelemetryStatus`, `UpdateStatus`), `FocusGrid`, `LauncherState`, `ConfigPatchValidator`, `ConfigSchemaBuilder`, `LauncherController`
  - `telemetry/` — `ProcStatParser`, `OtlpPayloadBuilder`, `OtlpLogPayloadBuilder`, `OtlpLogExporter`, `PrometheusFormatter`, `HostMetricsCollector`, `OtlpReporter`
  - `server/` — `HttpRequest`, `HttpResponse`, `AuthGuard`, `ServerMetrics`, `BoundedHttpExecutor`, `OpenApiGenerator`, `ApiRouteCatalog`, `ThemeApiHandler`, `AppAndUiApiHandler`, `ApiRouter`, `McpToolSchemas`, `McpToolDispatcher`, `McpHandler`, `EmbeddedHttpServer` (`NanoHTTPD`), `AndroidAppBridge`, `ServiceControllerAdapter`, `SuperLauncherService`
  - `installer/` — `ApkDownloader`, `ApkInstaller`, `InstallResultReceiver`
  - `updater/` — `SemVer`, `GitHubReleaseParser`, `UpdateChecker`, `AutoUpdateManager`, `ManagedAppsUpdater`
  - `theme/` — `ThemeTokens`, `ThemeTokensBuilder`, `ThemeTokensCodec`, `ThemeTokensSerializer`, `BuiltInThemes`, `ThemeAssetValidator`, `ThemeAssetStore`, `ThemeDiskLoader`, `ThemeSchemaBuilder`, `ThemeRegistry`, `ThemeStore`
  - `splash/` — `SplashPlugin`, `SplashPluginLoader`
  - `ui/` — `Palette`, `Glyph`, `TvDrawables`, `ShelfLayout`, `AppCardView`, `AppActionsOverlay`, `AppActionsController`, `MediaDrawableLoader`, `BackdropImageLayer`, `RibbonBackdrop`, `SplashCanvasEffects`, `TvToastOverlay`, `ThemeCardGrid`, `PermissionInspector`, `PermissionsPanelView`, `SettingsUiWidgets`, `SettingsTabsController`, `SuperSettingsOverlay`, `HomeAppCatalog`, `HomeHeaderView`, `HomeRailView`, `HomeHeroView`, `HomeFocusRouter`, `ShelfBuilder`, `HomeShelvesController`, `HomeSplashHost`, `HomeSettingsCoordinator`
- `app/src/main/assets/` — `llms.txt`, `fonts/JetBrainsMonoNerdFont-Regular.ttf` (`openapi.json` is auto-generated at runtime from `ApiRouter`)
- `app/src/test/java/` — pure-JVM JUnit 4 unit & embedded-server E2E tests
- `scripts/` — `deploy-adb.sh`, `smoke-api.sh`

## Essential Commands (`mise`)
- `mise run dev` — assemble debug APK
- `mise run build` — assemble minified R8 release APK + `.sha256`
- `mise run test` — run JUnit tests and enforce >= 80% JaCoCo line coverage
- `mise run lint` — run Android Lint, `bash -n`, `shellcheck`, and `actionlint`
- `mise run format` / `mise run format:check` — `shfmt` on `scripts/`
- `mise run secrets` — `gitleaks git --no-banner --redact`
- `mise run check` — run all gates (`lint`, `format:check`, `test`, `build`, `secrets`)
- `mise run deploy-adb` — deploy release APK to Mi Box 4 over ADB
- `mise run smoke` — smoke-test a live RJ Super Launcher instance

## Guardrails
1. **Keep `applicationId 'app.mibox.launcher'`** and `app/debug.keystore` unchanged so `adb install -r` upgrades cleanly on Mi Box 4 without losing the default HOME binding.
2. **Never commit secrets** (`local.properties`, `.env`, OpenObserve passwords, Bearer tokens, `~/.credentials`). Always run `mise run secrets` before committing.
3. **Keep domain/protocol layers pure Java** (`config/LauncherConfig`, `core/`, `domain/`, `telemetry/ProcStatParser|OtlpPayloadBuilder|OtlpLogPayloadBuilder|OtlpLogExporter|PrometheusFormatter`, `server/ApiRouter|OpenApiGenerator|McpHandler|Http*|AuthGuard|EmbeddedHttpServer`, `installer/ApkDownloader`, `updater/`, `theme/ThemeTokens|BuiltInThemes|ThemeRegistry`) so they stay plain-JVM testable with >= 80% line & method coverage.
4. **Stay lean for 2 GB RAM / 700 MB free `/data`**: do not add heavy runtime libraries (no OkHttp/Ktor/Compose/AndroidX unless explicitly approved).
5. **Respect `network_security_config.xml`**: keep global cleartext disabled and scope exceptions strictly to local LAN/homelab hosts.
