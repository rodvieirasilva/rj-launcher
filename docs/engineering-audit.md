# Engineering Guides Audit — RJ Super Launcher

Audit against `/home/rvs/.gemini/config/skills/engineering-guides/` (`mobile-app-checklist.md`, `backend-checklist.md`, `build-hygiene.md`, `bash-checklist.md`).

Legend: **DONE** = implemented & verified | **ACCEPTED** = intentional deviation documented for non-rooted Android 9 TV (Xiaomi Mi Box 4, 2 GB RAM, sideloaded homelab launcher).

---

## 1. Mobile App Checklist

### Architecture & Code Organization
- **DONE** Feature/layer separation (`config/`, `core/`, `domain/`, `telemetry/`, `server/`, `installer/`, `ui/`), pure-JVM domain rules (`LauncherState`, `UrlValidator`, `OtlpPayloadBuilder`, `ApiRouter`, `McpHandler`) with `LauncherController` interface.
- **DONE** Externalized user-facing strings (`res/values/strings.xml`), OpenAPI/LLM specs (`assets/openapi.json`, `assets/llms.txt`), and semantic theme tokens (`ui/Palette.java`).
- **DONE** Parameterized build/runtime constants via gitignored `local.properties` / env vars / `LauncherConfig`.
- **ACCEPTED** `MainActivity.java` retains Android View layout assembly in one TV home controller without Jetpack/AndroidX to preserve zero runtime dependencies and instant cold start on 2 GB RAM hardware.

### Mobile UX, Accessibility & Platform Integration
- **DONE** Android TV D-pad + hover navigation, content descriptions on rail/header interactive controls, overscan-safe margins, system back closes overlays without finishing launcher.
- **DONE** Zero Activity Context leaks (`SuperLauncherService.UiBridge` uses `WeakReference`, unregistered in `onStop`).
- **DONE** Explicit `android:exported` on all manifest components (`MainActivity`, `SuperLauncherService`, `InstallResultReceiver`), `allowBackup="false"`, scoped `network_security_config.xml`.
- **ACCEPTED** Phone/tablet/foldable/IME/Play App Links/AppFunctionService (Android 16+) items are not applicable to a dedicated landscape Android 9 TV (API 28) home launcher.
- **ACCEPTED** Foreground service (`SuperLauncherService`, `IMPORTANCE_MIN`, `specialUse`) is required so the LAN REST/MCP control plane and 60s OpenObserve telemetry stay alive while watching Stremio/SmartTube/Tiviate.

### Resilience, Logging & MDC
- **DONE** Atomic config file writes (`writeAtomicFile` temp + fsync + rename) backed by `MODE_PRIVATE` SharedPreferences.
- **DONE** Centralized `AppLogger` with configurable log levels (`silent`..`debug`), per-thread MDC (`request_id`, `method`, `route`), and automatic Bearer/Basic/password/token redaction.
- **DONE** R8 strips `Log.v` / `Log.d` in release builds (`proguard-rules.pro`).

### Testing, Build & Release
- **DONE** Pure-JVM JUnit 4 unit + live-socket E2E tests with JaCoCo >= 80% line coverage enforced in `mise run test` and CI.
- **DONE** Version catalog (`gradle/libs.versions.toml`), R8 minification & resource shrinking, build-time `VERSION_NAME`, `GIT_SHA`, `BUILD_TIME_UTC` shown in `GET /version` and the TV Super Launcher Settings overlay.
- **DONE** `README.md`, `AGENTS.md`, `RELEASE.md`, `SKILL.md`, `mise.toml`, and CI with Gitleaks + Android Lint + SHA-256 checksums.
- **ACCEPTED** Play Store listing/AAB/managed-emulator CI/screenshot farm are omitted because this is a personal sideloaded Mi Box 4 launcher signed with `app/debug.keystore` for `adb install -r` continuity.

---

## 2. Backend Checklist (Embedded LAN API & MCP Server)

### Architecture & API Contracts
- **DONE** Transport (`EmbeddedHttpServer`, `HttpRequest`, `HttpResponse`), routing (`ApiRouter`, `McpHandler`), domain (`LauncherState`, `LauncherController`), and telemetry (`OtlpPayloadBuilder`, `PrometheusFormatter`) cleanly separated.
- **DONE** Explicit `/api/v1/*` versioning, strict input validation (`UrlValidator`), RFC 9457 Problem Details (`application/problem+json`), bounded header/body caps (`16 KB` / `256 KB`), `X-Request-Id` propagation.
- **DONE** OpenAPI 3.1 spec served at `GET /openapi.json`, LLM summary at `GET /llms.txt`, runnable request collection in `docs/api.http`, and portable `SKILL.md`.
- **DONE** Dual-mode Streamable HTTP MCP Server (`POST /mcp`, JSON-RPC 2.0) with 12 annotated tools (`readOnlyHint`, `destructiveHint`, `idempotentHint`), 3 `mibox://` resources, constant-time Bearer auth (`AuthGuard`), and Origin/DNS-rebinding protection.

### Observability, Reliability & Security
- **DONE** `/healthz`, `/readyz`, `/version`, Prometheus `/metrics`, and StatLite v1 `/statlite/metrics` (metrics scrapes excluded from self request counters).
- **DONE** MDC set at request boundary and cleared in `finally`; bounded 4-thread worker pool with explicit 10s socket timeout and graceful shutdown draining.
- **DONE** Outbound OTLP & APK downloads enforce explicit connect/read timeouts, exponential backoff (OTLP), redirect re-validation, ZIP magic header check, size cap, SHA-256 verification, and atomic temp file cleanup.
- **ACCEPTED** SQL database/migrations and distributed tracing (`traceparent`) are intentionally absent — launcher state is a small JSON config document with zero DB overhead on 2 GB RAM hardware.

---

## 3. Bash & Build Hygiene Checklists
- **DONE** `scripts/deploy-adb.sh` and `scripts/smoke-api.sh` use `#!/usr/bin/env bash`, `set -euo pipefail`, `IFS=$'\n\t'`, `ERR`/`EXIT` traps, `--help`, `--dry-run`, MDC stderr logging, `mktemp` with `chmod 600` (secrets never passed as CLI args), `shellcheck -S warning`, and `shfmt -i 2 -ci`.
- **DONE** `.gitignore` excludes `build/`, `app/build/`, `.gradle/`, `.build/`, `local.properties`, `.env`, `*.apk`, `*.sha256` while preserving `app/debug.keystore`.
- **DONE** `mise.toml` pins exact versions of Java 17, Gradle 8.9, `gitleaks`, `shellcheck`, `shfmt`, and `actionlint`.
