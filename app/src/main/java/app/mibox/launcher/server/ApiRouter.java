package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.telemetry.PrometheusFormatter;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Pure-JVM REST & MCP HTTP router with declarative route metadata (driving auto-generated
 * OpenAPI 3.1 on {@code GET /openapi.json}), MDC correlation, Bearer auth, Origin/CORS guards,
 * RFC 9457 Problem Details, and Prometheus/StatLite metrics exposition.
 */
public final class ApiRouter {

    private static final String TAG = "ApiRouter";

    private final LauncherState state;
    private final LauncherController controller;
    private final BuildMetadata build;
    private final ServerMetrics metrics;
    private final McpHandler mcp;
    private final String startedAtIso;
    private final List<OpenApiGenerator.EndpointSpec> endpointSpecs;
    private final String openApiJson;

    public ApiRouter(
            LauncherState state,
            LauncherController controller,
            BuildMetadata build,
            ServerMetrics metrics,
            String startedAtIso) {
        this.state = state;
        this.controller = controller;
        this.build = build;
        this.metrics = metrics != null ? metrics : new ServerMetrics();
        this.mcp = new McpHandler(state, controller, build);
        this.startedAtIso = startedAtIso != null ? startedAtIso : "";
        this.endpointSpecs = Collections.unmodifiableList(buildEndpointSpecs());
        this.openApiJson = buildOpenApiSpec(this.endpointSpecs, build);
    }

    public List<OpenApiGenerator.EndpointSpec> getEndpointSpecs() {
        return endpointSpecs;
    }

    public HttpResponse route(HttpRequest req) {
        long startNs = System.nanoTime();
        String routeTemplate = normalizeRouteTemplate(req.path);
        AppLogger.putMdc(AppLogger.MDC_REQUEST_ID, req.requestId);
        AppLogger.putMdc(AppLogger.MDC_METHOD, req.method);
        AppLogger.putMdc(AppLogger.MDC_ROUTE, routeTemplate);

        boolean excludeMetrics = "/metrics".equals(req.path) || "/statlite/metrics".equals(req.path);
        HttpResponse resp = null;
        try {
            resp = dispatch(req);
        } catch (SecurityException e) {
            resp = HttpResponse.problem(403, "forbidden", "Forbidden", e.getMessage());
        } catch (IllegalArgumentException e) {
            resp = HttpResponse.problem(400, "invalid_request", "Bad Request", e.getMessage());
        } catch (JSONException e) {
            resp = HttpResponse.problem(400, "invalid_json", "Invalid JSON", e.getMessage());
        } catch (IOException e) {
            resp = HttpResponse.problem(500, "io_error", "Storage Error", e.getMessage());
        } catch (Exception e) {
            AppLogger.error(TAG, "Unhandled error handling request", e);
            resp = HttpResponse.problem(500, "internal_error", "Internal Server Error",
                    "Unexpected error while handling request");
        } finally {
            long elapsedNs = System.nanoTime() - startNs;
            int status = resp != null ? resp.status : 500;
            if (!excludeMetrics) {
                metrics.record(status, elapsedNs);
            }
            AppLogger.debug(TAG, req.method + " " + routeTemplate + " status=" + status
                    + " dur_ms=" + (elapsedNs / 1_000_000L));
            AppLogger.clearMdc();
        }
        return resp.withHeader("X-Request-Id", req.requestId);
    }

    private HttpResponse dispatch(HttpRequest req) throws JSONException, IOException {
        String p = req.path;
        String m = req.method;

        // Public operational & discovery endpoints
        if ("GET".equals(m) && "/healthz".equals(p)) {
            JSONObject o = new JSONObject();
            o.put("status", "ok");
            o.put("service", "rj-super-launcher");
            o.put("version", build.versionName);
            return HttpResponse.json(200, o);
        }
        if ("GET".equals(m) && "/readyz".equals(p)) {
            JSONObject o = new JSONObject();
            o.put("status", "ready");
            o.put("activeScreen", controller.getActiveScreen());
            o.put("telemetryEnabled", state.getConfig().otlpEnabled);
            return HttpResponse.json(200, o);
        }
        if ("GET".equals(m) && "/version".equals(p)) {
            return HttpResponse.json(200, build.toJson());
        }
        if ("GET".equals(m) && "/metrics".equals(p)) {
            String text = PrometheusFormatter.formatPrometheus(
                    controller.getDeviceSnapshot(), controller.getTelemetryStatus(), metrics);
            return HttpResponse.text(200, "text/plain; version=0.0.4; charset=utf-8", text);
        }
        if ("GET".equals(m) && "/statlite/metrics".equals(p)) {
            JSONObject json = PrometheusFormatter.formatStatLite(
                    controller.getDeviceSnapshot(), metrics, startedAtIso);
            return HttpResponse.json(200, json);
        }
        if ("GET".equals(m) && "/openapi.json".equals(p)) {
            return HttpResponse.rawJson(200, openApiJson);
        }
        if ("GET".equals(m) && "/llms.txt".equals(p)) {
            String txt = controller.readAssetText("llms.txt");
            return HttpResponse.text(200, "text/plain; charset=utf-8",
                    txt != null && !txt.isEmpty() ? txt : "RJ Super Launcher API\n");
        }

        // Protected API & MCP endpoints
        if (!AuthGuard.isAuthorized(req, state.getConfig())) {
            return HttpResponse.problem(401, "unauthorized", "Unauthorized",
                    "Missing or invalid Bearer token")
                    .withHeader("WWW-Authenticate", "Bearer");
        }
        if (!AuthGuard.isAllowedOrigin(req)) {
            return HttpResponse.problem(403, "forbidden_origin", "Forbidden Origin",
                    "Origin is not permitted for LAN control plane access");
        }
        if (isDisallowedCorsSimpleContentType(req)) {
            return HttpResponse.problem(415, "unsupported_media_type", "Unsupported Media Type",
                    "Use Content-Type: application/json for mutating API requests");
        }

        if ("/mcp".equals(p)) {
            return mcp.handle(req);
        }

        if ("GET".equals(m) && "/api/v1/device".equals(p)) {
            DeviceSnapshot snap = controller.getDeviceSnapshot();
            return HttpResponse.json(200, snap.toJson(build.versionName, controller.getTelemetryStatus()));
        }
        if ("GET".equals(m) && "/api/v1/apps".equals(p)) {
            List<AppSummary> apps = controller.listApps();
            JSONArray arr = new JSONArray();
            for (AppSummary a : apps) arr.put(a.toJson());
            return HttpResponse.json(200, new JSONObject().put("count", apps.size()).put("apps", arr));
        }
        if ("POST".equals(m) && "/api/v1/apps/launch".equals(p)) {
            JSONObject body = parseBody(req);
            String pkg = body.optString("packageName", "").trim();
            if (!UrlValidator.isValidPackageName(pkg)) {
                throw new IllegalArgumentException("Valid packageName is required");
            }
            return fromAction(controller.launchApp(pkg, body.optString("activityName", "").trim()));
        }
        if ("POST".equals(m) && "/api/v1/apps/install".equals(p)) {
            JSONObject body = parseBody(req);
            String url = body.optString("url", "").trim();
            String sha256 = body.optString("sha256", "").trim();
            UrlValidator.Result valid = UrlValidator.validateApkUrl(url);
            if (!valid.valid) {
                throw new IllegalArgumentException(valid.error);
            }
            if (!sha256.isEmpty() && !UrlValidator.isValidSha256(sha256)) {
                throw new IllegalArgumentException("sha256 must be 64 hex characters");
            }
            return fromAction(controller.installApk(valid.normalizedUrl, sha256));
        }
        if ("POST".equals(m) && "/api/v1/apps/uninstall".equals(p)) {
            JSONObject body = parseBody(req);
            String pkg = body.optString("packageName", "").trim();
            if (!UrlValidator.isValidPackageName(pkg)) {
                throw new IllegalArgumentException("Valid packageName is required");
            }
            return fromAction(controller.uninstallApp(pkg));
        }
        if ("GET".equals(m) && "/api/v1/apps/updates".equals(p)) {
            return HttpResponse.json(200, controller.getManagedAppUpdates());
        }
        if ("PUT".equals(m) && "/api/v1/apps/updates/config".equals(p)) {
            JSONObject body = parseBody(req);
            if (!body.has("managedApps")) {
                throw new IllegalArgumentException("managedApps array is required");
            }
            state.applyConfigPatch(new JSONObject().put("managedApps", body.get("managedApps")));
            return HttpResponse.json(200, controller.getManagedAppUpdates());
        }
        if ("POST".equals(m) && "/api/v1/apps/updates/check".equals(p)) {
            String pkg = "";
            if (!req.body.trim().isEmpty()) {
                pkg = new JSONObject(req.body.trim()).optString("packageName", "").trim();
            }
            return HttpResponse.json(200, controller.checkManagedAppUpdates(pkg));
        }
        if ("POST".equals(m) && "/api/v1/apps/updates/install".equals(p)) {
            JSONObject body = parseBody(req);
            String pkg = body.optString("packageName", "").trim();
            if (!UrlValidator.isValidPackageName(pkg)) {
                throw new IllegalArgumentException("Valid packageName is required");
            }
            boolean force = body.optBoolean("force", false);
            return fromAction(controller.installManagedAppUpdate(pkg, force));
        }

        if ("GET".equals(m) && "/api/v1/ui/state".equals(p)) {
            return HttpResponse.json(200,
                    state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("PUT".equals(m) && "/api/v1/ui/pins".equals(p)) {
            JSONObject body = parseBody(req);
            JSONArray arr = body.optJSONArray("pins");
            if (arr == null) throw new IllegalArgumentException("pins array is required");
            List<String> pins = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) pins.add(arr.optString(i, ""));
            state.replacePins(pins);
            return HttpResponse.json(200,
                    state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("POST".equals(m) && "/api/v1/ui/pins/add".equals(p)) {
            JSONObject body = parseBody(req);
            String pkg = body.optString("packageName", "").trim();
            Integer index = body.has("index") ? body.optInt("index") : null;
            state.addPin(pkg, index);
            return HttpResponse.json(200,
                    state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("DELETE".equals(m) && p.startsWith("/api/v1/ui/pins/")) {
            String pkg = decodeSegment(p.substring("/api/v1/ui/pins/".length()));
            state.removePin(pkg);
            return HttpResponse.json(200,
                    state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("PUT".equals(m) && "/api/v1/ui/hidden".equals(p)) {
            JSONObject body = parseBody(req);
            JSONArray arr = body.optJSONArray("hidden");
            if (arr == null) throw new IllegalArgumentException("hidden array is required");
            List<String> hidden = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) hidden.add(arr.optString(i, ""));
            state.replaceHidden(hidden);
            return HttpResponse.json(200,
                    state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("GET".equals(m) && "/api/v1/ui/config".equals(p)) {
            return HttpResponse.json(200, state.getConfig().toPublicJson());
        }
        if ("GET".equals(m) && "/api/v1/ui/config/schema".equals(p)) {
            return HttpResponse.json(200, state.toConfigSchemaJson());
        }
        if ("PUT".equals(m) && "/api/v1/ui/config".equals(p)) {
            JSONObject body = parseBody(req);
            state.applyConfigPatch(body);
            return HttpResponse.json(200,
                    state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("POST".equals(m) && ("/api/v1/ui/toast".equals(p) || "/api/v1/ui/overlay".equals(p))) {
            JSONObject body = parseBody(req);
            String message = body.optString("message", "").trim();
            if (message.isEmpty()) throw new IllegalArgumentException("message is required");
            String title = body.optString("title", "RJ Super Launcher").trim();
            int durationMs = Math.max(1000, Math.min(15000, body.optInt("durationMs", 4500)));
            return fromAction(controller.showNotification(title, message, durationMs));
        }
        if ("POST".equals(m) && "/api/v1/ui/home".equals(p)) {
            return fromAction(controller.returnHome());
        }

        // Theme Engine & Hot Reload endpoints
        if ("GET".equals(m) && "/api/v1/themes".equals(p)) {
            return HttpResponse.json(200, controller.getThemesCatalog());
        }
        if ("GET".equals(m) && "/api/v1/themes/schema".equals(p)) {
            return HttpResponse.json(200, controller.getThemeSchema());
        }
        if ("GET".equals(m) && "/api/v1/themes/current".equals(p)) {
            return HttpResponse.json(200, controller.getCurrentTheme());
        }
        if (("PATCH".equals(m) && "/api/v1/themes/current".equals(p))
                || ("POST".equals(m) && "/api/v1/themes/current/edit".equals(p))) {
            JSONObject body = parseBody(req);
            return HttpResponse.json(200, applyLiveThemeEdit(body));
        }
        if ("POST".equals(m) && "/api/v1/themes/reload".equals(p)) {
            int customCount = controller.reloadThemes();
            JSONObject catalog = controller.getThemesCatalog();
            catalog.put("reloadedCustomCount", customCount);
            return HttpResponse.json(200, catalog);
        }
        if ("GET".equals(m) && "/api/v1/themes/assets".equals(p)) {
            String dir = req.query.containsKey("dir") ? req.query.get("dir") : req.query.get("path");
            return HttpResponse.json(200, controller.listThemeAssets(dir));
        }
        if (p.startsWith("/api/v1/themes/assets/")) {
            String relPath = decodeAssetPath(p.substring("/api/v1/themes/assets/".length()));
            if ("GET".equals(m)) {
                ThemeRegistry.AssetFile asset = controller.readThemeAsset(relPath);
                if (asset != null) {
                    String fileName = relPath.contains("/")
                            ? relPath.substring(relPath.lastIndexOf('/') + 1)
                            : relPath;
                    return HttpResponse.bytes(200, asset.contentType, asset.bytes)
                            .withHeader("Content-Disposition", "inline; filename=\"" + fileName + "\"");
                }
                if (controller.isThemeAssetDir(relPath)) {
                    return HttpResponse.json(200, controller.listThemeAssets(relPath));
                }
                return HttpResponse.problem(404, "asset_not_found", "Asset Not Found",
                        "No file or folder found at: " + relPath);
            }
            if ("PUT".equals(m)) {
                return HttpResponse.json(200, controller.saveThemeAsset(
                        relPath, req.rawBody, state.getConfig().allowLocalDexPlugins));
            }
            if ("DELETE".equals(m)) {
                boolean deleted = controller.deleteThemeAsset(relPath);
                if (!deleted) {
                    return HttpResponse.problem(404, "asset_not_found", "Asset Not Found",
                            "No file found at: " + relPath);
                }
                return HttpResponse.json(200, new JSONObject().put("ok", true).put("deleted", relPath));
            }
            return HttpResponse.problem(405, "method_not_allowed", "Method Not Allowed",
                    "Use GET, PUT, or DELETE on /api/v1/themes/assets/{path}");
        }
        if (p.startsWith("/api/v1/themes/")) {
            String id = decodeSegment(p.substring("/api/v1/themes/".length()));
            if ("GET".equals(m)) {
                ThemeTokens tokens = controller.getTheme(id);
                if (tokens == null) {
                    return HttpResponse.problem(404, "theme_not_found", "Theme Not Found", "Unknown theme: " + id);
                }
                return HttpResponse.json(200, tokens.toJson());
            }
            if ("PUT".equals(m)) {
                JSONObject body = parseBody(req);
                boolean activate = body.optBoolean("activate", false);
                ThemeTokens saved = controller.saveCustomTheme(id, body, activate);
                if (activate) {
                    state.applyConfigPatch(new JSONObject().put("theme", saved.id));
                }
                return HttpResponse.json(200, saved.toJson());
            }
            if ("DELETE".equals(m)) {
                boolean deleted = controller.deleteCustomTheme(id);
                if (!deleted) {
                    return HttpResponse.problem(404, "theme_not_found", "Theme Not Found", "No custom theme: " + id);
                }
                if (id.equals(state.getConfig().theme) && controller.getTheme(id) == null) {
                    state.applyConfigPatch(new JSONObject().put("theme", "navy"));
                }
                return HttpResponse.json(200, new JSONObject().put("ok", true).put("deleted", id));
            }
        }

        if ("POST".equals(m) && "/api/v1/telemetry/push".equals(p)) {
            TelemetryStatus ts = controller.pushTelemetryNow();
            return HttpResponse.json(200, ts.toJson());
        }
        if ("GET".equals(m) && "/api/v1/update/status".equals(p)) {
            UpdateStatus us = controller.getUpdateStatus();
            return HttpResponse.json(200, us.toJson());
        }
        if ("POST".equals(m) && "/api/v1/update/check".equals(p)) {
            UpdateStatus us = controller.checkForUpdate();
            return HttpResponse.json(200, us.toJson());
        }
        if ("POST".equals(m) && "/api/v1/update/install".equals(p)) {
            boolean force = false;
            if (!req.body.trim().isEmpty()) {
                JSONObject body = new JSONObject(req.body.trim());
                force = body.optBoolean("force", false);
            }
            return fromAction(controller.installUpdate(force));
        }

        return HttpResponse.problem(404, "not_found", "Not Found", "Unknown endpoint: " + m + " " + p);
    }

    private static List<OpenApiGenerator.EndpointSpec> buildEndpointSpecs() {
        List<OpenApiGenerator.EndpointSpec> list = new ArrayList<>();
        try {
            list.add(pub("GET", "/healthz", "healthz", "Health", "Liveness probe", "application/json"));
            list.add(pub("GET", "/readyz", "readyz", "Health", "Readiness probe", "application/json"));
            list.add(pub("GET", "/version", "version", "Health", "Build version, Git SHA, and UTC timestamp", "application/json"));
            list.add(pub("GET", "/metrics", "prometheusMetrics", "Observability", "Prometheus text format metrics", "text/plain"));
            list.add(pub("GET", "/statlite/metrics", "statliteMetrics", "Observability", "StatLite v1 JSON metrics", "application/json"));
            list.add(pub("GET", "/openapi.json", "openApiSpec", "Discovery", "Auto-generated OpenAPI 3.1 specification", "application/json"));
            list.add(pub("GET", "/llms.txt", "llmsSummary", "Discovery", "LLM API discovery summary", "text/plain"));

            list.add(authed("POST", "/mcp", "mcpJsonRpc", "MCP", "Streamable HTTP MCP JSON-RPC 2.0 endpoint", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("jsonrpc", OpenApiGenerator.prop("string", "2.0"))
                            .put("id", OpenApiGenerator.prop("string", "Request ID"))
                            .put("method", OpenApiGenerator.prop("string", "MCP method name"))
                            .put("params", OpenApiGenerator.prop("object", "Method parameters")), "jsonrpc", "method"),
                    null));

            list.add(authed("GET", "/api/v1/device", "getDevice", "Device", "Device hardware, CPU, RAM, storage, network, and telemetry snapshot", 200, null, null));
            list.add(authed("GET", "/api/v1/apps", "listApps", "Apps", "List launchable TV and mobile apps", 200, null, null));
            list.add(authed("POST", "/api/v1/apps/launch", "launchApp", "Apps", "Launch an installed app by packageName", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("packageName", OpenApiGenerator.prop("string", "Android package name"))
                            .put("activityName", OpenApiGenerator.prop("string", "Optional activity class")), "packageName"),
                    null));
            list.add(authed("POST", "/api/v1/apps/install", "installApk", "Apps", "Download and install an APK from a validated LAN/HTTPS URL", 202,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("url", OpenApiGenerator.prop("string", "HTTP(S) APK URL"))
                            .put("sha256", OpenApiGenerator.prop("string", "Optional 64-hex SHA-256 digest")), "url"),
                    null));
            list.add(authed("POST", "/api/v1/apps/uninstall", "uninstallApp", "Apps", "Request Android package uninstall", 202,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("packageName", OpenApiGenerator.prop("string", "Android package name")), "packageName"),
                    null));
            list.add(authed("GET", "/api/v1/apps/updates", "listManagedAppUpdates", "Apps", "List configured GitHub-tracked apps and cached release update status", 200, null, null));
            list.add(authed("PUT", "/api/v1/apps/updates/config", "configureManagedAppUpdates", "Apps", "Configure GitHub Releases auto-check/auto-install rules for tracked apps", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("managedApps", OpenApiGenerator.prop("array", "List of {packageName, repo, assetPattern?, checksumAsset?, autoCheck?, autoInstall?}")), "managedApps"),
                    null));
            list.add(authed("POST", "/api/v1/apps/updates/check", "checkManagedAppUpdates", "Apps", "Check GitHub Releases now for all configured apps (or a single packageName)", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("packageName", OpenApiGenerator.prop("string", "Optional single packageName to check"))),
                    null));
            list.add(authed("POST", "/api/v1/apps/updates/install", "installManagedAppUpdate", "Apps", "Download verified GitHub Release APK and install update for a configured managed app", 202,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("packageName", OpenApiGenerator.prop("string", "Configured Android packageName"))
                            .put("force", OpenApiGenerator.prop("boolean", "Reinstall even if already up to date")), "packageName"),
                    null));

            list.add(authed("GET", "/api/v1/ui/state", "getUiState", "UI", "Get pins, hidden apps, theme, config, and telemetry status", 200, null, null));
            list.add(authed("PUT", "/api/v1/ui/pins", "replacePins", "UI", "Replace ordered featured shelf pins", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("pins", OpenApiGenerator.prop("array", "Ordered Android package names")), "pins"),
                    null));
            list.add(authed("POST", "/api/v1/ui/pins/add", "addPin", "UI", "Pin a package at an optional index", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("packageName", OpenApiGenerator.prop("string", "Android package name"))
                            .put("index", OpenApiGenerator.prop("integer", "Optional 0-based position")), "packageName"),
                    null));
            list.add(authed("DELETE", "/api/v1/ui/pins/{pkg}", "removePin", "UI", "Unpin a package from the home shelf", 200, null, "pkg"));
            list.add(authed("PUT", "/api/v1/ui/hidden", "replaceHidden", "UI", "Replace hidden apps list", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("hidden", OpenApiGenerator.prop("array", "Package names to hide")), "hidden"),
                    null));
            list.add(authed("GET", "/api/v1/ui/config", "getConfig", "UI", "Get current redacted runtime configuration (UI, server, downloader, updater, OTLP, and file limits)", 200, null, null));
            list.add(authed("GET", "/api/v1/ui/config/schema", "getConfigSchema", "UI", "Discover all live-configurable settings with types, min/max bounds, defaults, current values, and descriptions", 200, null, null));
            list.add(authed("PUT", "/api/v1/ui/config", "updateConfig", "UI", "Patch any UI, theme, splash, HTTP server, APK downloader, updater, OTLP, or asset limit setting (live-reloads immediately)", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("theme", OpenApiGenerator.prop("string", "Built-in or custom folder theme ID"))
                            .put("themeOverrides", OpenApiGenerator.prop("object", "Live partial token overrides (colors/layout/backdrop/branding/splash)"))
                            .put("headerTitle", OpenApiGenerator.prop("string", "Optional header title override (empty uses active theme)"))
                            .put("appsTitle", OpenApiGenerator.prop("string", "Optional All Apps heading override"))
                            .put("settingsTitle", OpenApiGenerator.prop("string", "Optional Settings modal title override"))
                            .put("splashEnabled", OpenApiGenerator.prop("boolean", "Enable startup splash screen"))
                            .put("splashTitle", OpenApiGenerator.prop("string", "Optional splash screen title override"))
                            .put("splashSubtitle", OpenApiGenerator.prop("string", "Optional splash screen subtitle override"))
                            .put("showClock", OpenApiGenerator.prop("boolean", "Show top-right clock"))
                            .put("watermarkText", OpenApiGenerator.prop("string", "Optional watermark override (empty uses active theme)"))
                            .put("shelfScale", OpenApiGenerator.prop("number", "Shelf scale 0.8..1.25"))
                            .put("otlpEnabled", OpenApiGenerator.prop("boolean", "Enable OTLP telemetry"))
                            .put("autoUpdateEnabled", OpenApiGenerator.prop("boolean", "Enable periodic GitHub Releases check"))
                            .put("allowLocalDexPlugins", OpenApiGenerator.prop("boolean", "Opt-in flag to allow .dex/.jar SplashPlugin upload & execution (default false)"))
                            .put("apkMaxBytes", OpenApiGenerator.prop("integer", "Max APK download bytes (1 MB..500 MB)"))
                            .put("apkConnectTimeoutMs", OpenApiGenerator.prop("integer", "APK download connect timeout ms (1000..60000)"))
                            .put("apkReadTimeoutMs", OpenApiGenerator.prop("integer", "APK download read timeout ms (2000..300000)"))
                            .put("apkMaxRedirects", OpenApiGenerator.prop("integer", "Max HTTP redirects for APK download (0..15)"))
                            .put("httpSocketTimeoutMs", OpenApiGenerator.prop("integer", "HTTP server socket timeout ms (1000..120000)"))
                            .put("httpWorkerThreads", OpenApiGenerator.prop("integer", "HTTP server worker threads (1..16)"))
                            .put("httpMaxBodyBytes", OpenApiGenerator.prop("integer", "Max JSON request body bytes (16 KB..4 MB)"))
                            .put("maxAssetUploadBytes", OpenApiGenerator.prop("integer", "Max theme media upload/download bytes (64 KB..32 MB)"))
                            .put("maxPluginUploadBytes", OpenApiGenerator.prop("integer", "Max .dex/.jar plugin bytes (32 KB..8 MB)"))),
                    null));
            list.add(authed("POST", "/api/v1/ui/toast", "showToast", "UI", "Display a non-intrusive TV toast banner", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("title", OpenApiGenerator.prop("string", "Notification title"))
                            .put("message", OpenApiGenerator.prop("string", "Notification body"))
                            .put("durationMs", OpenApiGenerator.prop("integer", "Duration 1000..15000 ms")), "message"),
                    null));
            list.add(authed("POST", "/api/v1/ui/overlay", "showOverlay", "UI", "Alias for /api/v1/ui/toast", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("title", OpenApiGenerator.prop("string", "Notification title"))
                            .put("message", OpenApiGenerator.prop("string", "Notification body"))
                            .put("durationMs", OpenApiGenerator.prop("integer", "Duration 1000..15000 ms")), "message"),
                    null));
            list.add(authed("POST", "/api/v1/ui/home", "returnHome", "UI", "Return to RJ Super Launcher home and refresh apps", 200, null, null));

            list.add(authed("GET", "/api/v1/themes", "listThemes", "Themes", "List all built-in and device-folder themes, resolved active tokens, and folder paths", 200, null, null));
            list.add(authed("GET", "/api/v1/themes/schema", "getThemeSchema", "Themes", "AI-friendly theme handbook: current active tokens, all editable color/layout/backdrop options with ranges/enums, and edit examples", 200, null, null));
            list.add(authed("GET", "/api/v1/themes/current", "getCurrentTheme", "Themes", "Get current active theme ID, live overrides, and resolved Design System tokens", 200, null, null));
            list.add(authed("PATCH", "/api/v1/themes/current", "editCurrentTheme", "Themes", "Live-edit current theme tokens (deep-merges colors/layout/backdrop/branding/splash with instant TV hot-reload; supports saveAs and resetOverrides)", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("theme", OpenApiGenerator.prop("string", "Optional theme ID to switch base theme before merging edits"))
                            .put("colors", OpenApiGenerator.prop("object", "Partial hex color token overrides to merge live"))
                            .put("layout", OpenApiGenerator.prop("object", "Partial layout token overrides (cardRadiusDp, focusScale, cardColumns)"))
                            .put("backdrop", OpenApiGenerator.prop("object", "Partial backdrop overrides (style, showHearts, ribbonIntensity, watermarkAlpha, image, imageOpacity, imageScaleType)"))
                            .put("branding", OpenApiGenerator.prop("object", "Partial titles/branding overrides (headerTitle, appsTitle, settingsTitle, watermarkText, badgeIcon)"))
                            .put("splash", OpenApiGenerator.prop("object", "Partial splash overrides (enabled, style: hearts|glow|minimal|particles|media|plugin|none, title, subtitle, showDemoTile, media, mediaScaleType, pluginDex, pluginClass, pluginSha256)"))
                            .put("resetOverrides", OpenApiGenerator.prop("boolean", "Clear live overrides before applying edits"))
                            .put("saveAs", OpenApiGenerator.prop("string", "Optional new slug ID to persist merged theme into device themes/ folder and activate"))
                            .put("name", OpenApiGenerator.prop("string", "Display name when saveAs is set"))
                            .put("description", OpenApiGenerator.prop("string", "Description when saveAs is set"))),
                    null));
            list.add(authed("POST", "/api/v1/themes/current/edit", "editCurrentThemePost", "Themes", "POST alias for PATCH /api/v1/themes/current", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("colors", OpenApiGenerator.prop("object", "Partial hex color overrides"))
                            .put("layout", OpenApiGenerator.prop("object", "Partial layout overrides"))
                            .put("backdrop", OpenApiGenerator.prop("object", "Partial backdrop overrides"))
                            .put("saveAs", OpenApiGenerator.prop("string", "Optional new slug ID to save in device folder"))),
                    null));
            list.add(authed("POST", "/api/v1/themes/reload", "reloadThemes", "Themes", "Rescan device themes/ folders and hot-reload the TV UI", 200, null, null));
            list.add(authed("GET", "/api/v1/themes/assets", "listThemeAssets", "Themes", "List files and subfolders in device themes/ folder (supports optional ?dir=subfolder)", 200, null, null));
            list.add(authed("GET", "/api/v1/themes/assets/{path}", "getThemeAssetOrFolder", "Themes", "Download a raw file (PNG/JPG/WebP/GIF/JSON/DEX/JAR) or list a subfolder inside device themes/", 200, null, "path"));
            list.add(authed("PUT", "/api/v1/themes/assets/{path}", "uploadThemeAsset", "Themes", "Save a wallpaper/GIF/JSON file (max 8 MB) or opt-in .dex/.jar SplashPlugin (when allowLocalDexPlugins=true, max 2 MB) over HTTP & hot-reload TV", 200, null, "path"));
            list.add(authed("DELETE", "/api/v1/themes/assets/{path}", "deleteThemeAsset", "Themes", "Delete a file from the device themes/ folder & hot-reload TV", 200, null, "path"));
            list.add(authed("GET", "/api/v1/themes/{id}", "getTheme", "Themes", "Get full design tokens for a theme", 200, null, "id"));
            list.add(authed("PUT", "/api/v1/themes/{id}", "upsertCustomTheme", "Themes", "Create or update a custom JSON theme in the device folder (with optional hot-reload activate)", 200,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("name", OpenApiGenerator.prop("string", "Display name"))
                            .put("description", OpenApiGenerator.prop("string", "Theme description"))
                            .put("extends", OpenApiGenerator.prop("string", "Parent theme ID to inherit from"))
                            .put("colors", OpenApiGenerator.prop("object", "Semantic hex color tokens (#RRGGBB or #AARRGGBB)"))
                            .put("layout", OpenApiGenerator.prop("object", "Shape & layout tokens (cardRadiusDp, focusScale, cardColumns)"))
                            .put("backdrop", OpenApiGenerator.prop("object", "Backdrop tokens (style, showHearts, ribbonIntensity, watermarkAlpha)"))
                            .put("activate", OpenApiGenerator.prop("boolean", "Switch to and hot-reload this theme immediately"))),
                    "id"));
            list.add(authed("DELETE", "/api/v1/themes/{id}", "deleteCustomTheme", "Themes", "Delete a custom theme JSON from the device folder", 200, null, "id"));

            list.add(authed("POST", "/api/v1/telemetry/push", "pushTelemetry", "Telemetry", "Trigger an immediate OpenObserve OTLP hostmetrics push", 200, null, null));
            list.add(authed("GET", "/api/v1/update/status", "getUpdateStatus", "Updates", "Get current GitHub Releases self-update status and SHA-256 metadata", 200, null, null));
            list.add(authed("POST", "/api/v1/update/check", "checkForUpdate", "Updates", "Check GitHub Releases immediately for a newer signed APK", 200, null, null));
            list.add(authed("POST", "/api/v1/update/install", "installUpdate", "Updates", "Download SHA-256 verified latest GitHub Release APK and start self-update", 202,
                    OpenApiGenerator.objectSchema(new JSONObject()
                            .put("force", OpenApiGenerator.prop("boolean", "Reinstall even if already up to date"))),
                    null));
        } catch (JSONException ignored) {
            // static schema definitions cannot fail
        }
        return list;
    }

    private static OpenApiGenerator.EndpointSpec pub(
            String method, String path, String opId, String tag, String summary, String ct) {
        return new OpenApiGenerator.EndpointSpec(method, path, opId, tag, summary, false, 200, ct, null, null);
    }

    private static OpenApiGenerator.EndpointSpec authed(
            String method, String path, String opId, String tag, String summary,
            int status, JSONObject reqSchema, String pathParam) {
        return new OpenApiGenerator.EndpointSpec(
                method, path, opId, tag, summary, true, status, "application/json", reqSchema, pathParam);
    }

    private static String buildOpenApiSpec(List<OpenApiGenerator.EndpointSpec> specs, BuildMetadata build) {
        try {
            return OpenApiGenerator.generate(specs, build).toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    private JSONObject applyLiveThemeEdit(JSONObject body) throws JSONException, IOException {
        boolean reset = body.optBoolean("resetOverrides", false);
        String baseThemeId = body.has("theme")
                ? body.optString("theme", "").trim().toLowerCase(Locale.US)
                : state.getConfig().theme;
        if (controller.getTheme(baseThemeId) == null) {
            throw new IllegalArgumentException("Unknown theme: " + baseThemeId);
        }
        JSONObject baseOverrides = reset ? new JSONObject() : state.getConfig().parsedThemeOverrides();
        JSONObject merged = ThemeRegistry.mergeOverrides(baseOverrides, body);

        String saveAs = body.optString("saveAs", "").trim().toLowerCase(Locale.US);
        if (!saveAs.isEmpty()) {
            JSONObject def = new JSONObject();
            def.put("id", saveAs);
            def.put("extends", baseThemeId);
            if (body.has("name")) def.put("name", body.optString("name", saveAs));
            if (body.has("description")) def.put("description", body.optString("description", ""));
            if (merged.has("colors")) def.put("colors", merged.getJSONObject("colors"));
            if (merged.has("layout")) def.put("layout", merged.getJSONObject("layout"));
            if (merged.has("backdrop")) def.put("backdrop", merged.getJSONObject("backdrop"));
            if (merged.has("branding")) def.put("branding", merged.getJSONObject("branding"));
            if (merged.has("splash")) def.put("splash", merged.getJSONObject("splash"));
            ThemeTokens saved = controller.saveCustomTheme(saveAs, def, true);
            state.applyConfigPatch(new JSONObject()
                    .put("theme", saved.id)
                    .put("themeOverrides", JSONObject.NULL));
        } else {
            JSONObject patch = new JSONObject();
            patch.put("theme", baseThemeId);
            patch.put("themeOverrides", merged.length() == 0 ? JSONObject.NULL : merged);
            state.applyConfigPatch(patch);
        }
        return controller.getCurrentTheme();
    }

    private static boolean isDisallowedCorsSimpleContentType(HttpRequest req) {
        if (!"POST".equals(req.method) && !"PUT".equals(req.method)
                && !"PATCH".equals(req.method) && !"DELETE".equals(req.method)) {
            return false;
        }
        String ct = req.header("content-type");
        if (ct == null || ct.isEmpty()) return false;
        String lower = ct.toLowerCase(Locale.US);
        return lower.startsWith("text/plain")
                || lower.startsWith("application/x-www-form-urlencoded")
                || lower.startsWith("multipart/form-data");
    }

    private static JSONObject parseBody(HttpRequest req) throws JSONException {
        String trimmed = req.body.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("JSON request body is required");
        }
        return new JSONObject(trimmed);
    }

    private static HttpResponse fromAction(LauncherController.ActionResult res) throws JSONException {
        if (!res.ok) {
            return HttpResponse.problem(res.httpStatus, "action_failed",
                    HttpResponse.reasonPhrase(res.httpStatus), res.message);
        }
        JSONObject o = new JSONObject();
        o.put("ok", true);
        o.put("message", res.message);
        if (!res.detail.isEmpty()) {
            o.put("detail", res.detail);
        }
        return HttpResponse.json(res.httpStatus, o);
    }

    private static String normalizeRouteTemplate(String path) {
        if (path == null) return "/";
        if (path.startsWith("/api/v1/ui/pins/") && !"/api/v1/ui/pins/add".equals(path)) {
            return "/api/v1/ui/pins/:pkg";
        }
        if (path.startsWith("/api/v1/themes/assets/")) {
            return "/api/v1/themes/assets/:path";
        }
        if (path.startsWith("/api/v1/themes/")
                && !"/api/v1/themes/reload".equals(path)
                && !"/api/v1/themes/schema".equals(path)
                && !"/api/v1/themes/current".equals(path)
                && !"/api/v1/themes/current/edit".equals(path)
                && !"/api/v1/themes/assets".equals(path)) {
            return "/api/v1/themes/:id";
        }
        return path;
    }

    private static String decodeSegment(String raw) {
        try {
            return URLDecoder.decode(raw, "UTF-8");
        } catch (Exception e) {
            return raw;
        }
    }

    private static String decodeAssetPath(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String[] parts = raw.split("/", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(decodeSegment(parts[i]));
        }
        return sb.toString();
    }
}
