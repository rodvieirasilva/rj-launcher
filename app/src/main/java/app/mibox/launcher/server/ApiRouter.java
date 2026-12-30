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

/**
 * Pure-JVM REST & MCP HTTP router with declarative route metadata ({@link ApiRouteCatalog}),
 * MDC correlation, Bearer auth, Origin/CORS guards, RFC 9457 Problem Details, and metrics exposition.
 */
public final class ApiRouter {

    private static final String TAG = "ApiRouter";

    private final LauncherState state;
    private final LauncherController controller;
    private final BuildMetadata build;
    private final ServerMetrics metrics;
    private final McpHandler mcp;
    private final ThemeApiHandler themeHandler;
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
        this.themeHandler = new ThemeApiHandler(state, controller);
        this.startedAtIso = startedAtIso != null ? startedAtIso : "";
        this.endpointSpecs = Collections.unmodifiableList(ApiRouteCatalog.build());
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
        HttpResponse pub = dispatchPublic(req);
        if (pub != null) return pub;

        if (!AuthGuard.isAuthorized(req, state.getConfig())) {
            return HttpResponse.problem(401, "unauthorized", "Unauthorized", "Missing or invalid Bearer token")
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

        if ("/mcp".equals(req.path)) return mcp.handle(req);

        HttpResponse themeResp = themeHandler.handle(req);
        if (themeResp != null) return themeResp;

        HttpResponse appResp = dispatchAppsAndDevice(req);
        if (appResp != null) return appResp;

        HttpResponse uiResp = dispatchUiAndSystem(req);
        if (uiResp != null) return uiResp;

        return HttpResponse.problem(404, "not_found", "Not Found", "Unknown endpoint: " + req.method + " " + req.path);
    }

    private HttpResponse dispatchPublic(HttpRequest req) throws JSONException {
        if (!"GET".equals(req.method)) return null;
        switch (req.path) {
            case "/healthz":
                return HttpResponse.json(200, new JSONObject()
                        .put("status", "ok").put("service", "rj-super-launcher").put("version", build.versionName));
            case "/readyz":
                return HttpResponse.json(200, new JSONObject()
                        .put("status", "ready").put("activeScreen", controller.getActiveScreen())
                        .put("telemetryEnabled", state.getConfig().otlpEnabled));
            case "/version":
                return HttpResponse.json(200, build.toJson());
            case "/metrics":
                return HttpResponse.text(200, "text/plain; version=0.0.4; charset=utf-8",
                        PrometheusFormatter.formatPrometheus(
                                controller.getDeviceSnapshot(), controller.getTelemetryStatus(), metrics));
            case "/statlite/metrics":
                return HttpResponse.json(200, PrometheusFormatter.formatStatLite(
                        controller.getDeviceSnapshot(), metrics, startedAtIso));
            case "/openapi.json":
                return HttpResponse.rawJson(200, openApiJson);
            case "/llms.txt": {
                String txt = controller.readAssetText("llms.txt");
                return HttpResponse.text(200, "text/plain; charset=utf-8",
                        txt != null && !txt.isEmpty() ? txt : "RJ Super Launcher API\n");
            }
            default:
                return null;
        }
    }

    private HttpResponse dispatchAppsAndDevice(HttpRequest req) throws JSONException {
        String m = req.method;
        String p = req.path;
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
            if (!UrlValidator.isValidPackageName(pkg)) throw new IllegalArgumentException("Valid packageName is required");
            return fromAction(controller.launchApp(pkg, body.optString("activityName", "").trim()));
        }
        if ("POST".equals(m) && "/api/v1/apps/install".equals(p)) {
            JSONObject body = parseBody(req);
            String url = body.optString("url", "").trim();
            String sha256 = body.optString("sha256", "").trim();
            UrlValidator.Result valid = UrlValidator.validateApkUrl(url);
            if (!valid.valid) throw new IllegalArgumentException(valid.error);
            if (!sha256.isEmpty() && !UrlValidator.isValidSha256(sha256)) {
                throw new IllegalArgumentException("sha256 must be 64 hex characters");
            }
            return fromAction(controller.installApk(valid.normalizedUrl, sha256));
        }
        if ("POST".equals(m) && "/api/v1/apps/uninstall".equals(p)) {
            JSONObject body = parseBody(req);
            String pkg = body.optString("packageName", "").trim();
            if (!UrlValidator.isValidPackageName(pkg)) throw new IllegalArgumentException("Valid packageName is required");
            return fromAction(controller.uninstallApp(pkg));
        }
        if ("GET".equals(m) && "/api/v1/apps/updates".equals(p)) {
            return HttpResponse.json(200, controller.getManagedAppUpdates());
        }
        if ("PUT".equals(m) && "/api/v1/apps/updates/config".equals(p)) {
            JSONObject body = parseBody(req);
            if (!body.has("managedApps")) throw new IllegalArgumentException("managedApps array is required");
            state.applyConfigPatch(new JSONObject().put("managedApps", body.get("managedApps")));
            return HttpResponse.json(200, controller.getManagedAppUpdates());
        }
        if ("POST".equals(m) && "/api/v1/apps/updates/check".equals(p)) {
            String pkg = req.body.trim().isEmpty() ? "" : new JSONObject(req.body.trim()).optString("packageName", "").trim();
            return HttpResponse.json(200, controller.checkManagedAppUpdates(pkg));
        }
        if ("POST".equals(m) && "/api/v1/apps/updates/install".equals(p)) {
            JSONObject body = parseBody(req);
            String pkg = body.optString("packageName", "").trim();
            if (!UrlValidator.isValidPackageName(pkg)) throw new IllegalArgumentException("Valid packageName is required");
            return fromAction(controller.installManagedAppUpdate(pkg, body.optBoolean("force", false)));
        }
        return null;
    }

    private HttpResponse dispatchUiAndSystem(HttpRequest req) throws JSONException {
        String m = req.method;
        String p = req.path;
        if ("GET".equals(m) && "/api/v1/ui/state".equals(p)) {
            return HttpResponse.json(200, state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("GET".equals(m) && "/api/v1/ui/config".equals(p)) {
            return HttpResponse.json(200, state.getConfig().toPublicJson());
        }
        if ("GET".equals(m) && "/api/v1/ui/config/schema".equals(p)) {
            return HttpResponse.json(200, state.toConfigSchemaJson());
        }
        if ("PUT".equals(m) && "/api/v1/ui/config".equals(p)) {
            state.applyConfigPatch(parseBody(req));
            return HttpResponse.json(200, state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("PUT".equals(m) && "/api/v1/ui/pins".equals(p)) {
            JSONArray arr = parseBody(req).optJSONArray("pins");
            if (arr == null) throw new IllegalArgumentException("pins array is required");
            state.replacePins(toStringList(arr));
            return HttpResponse.json(200, state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("POST".equals(m) && "/api/v1/ui/pins/add".equals(p)) {
            JSONObject body = parseBody(req);
            state.addPin(body.optString("packageName", "").trim(), body.has("index") ? body.optInt("index") : null);
            return HttpResponse.json(200, state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("DELETE".equals(m) && p.startsWith("/api/v1/ui/pins/")) {
            state.removePin(decodeSegment(p.substring("/api/v1/ui/pins/".length())));
            return HttpResponse.json(200, state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("PUT".equals(m) && "/api/v1/ui/hidden".equals(p)) {
            JSONArray arr = parseBody(req).optJSONArray("hidden");
            if (arr == null) throw new IllegalArgumentException("hidden array is required");
            state.replaceHidden(toStringList(arr));
            return HttpResponse.json(200, state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
        }
        if ("POST".equals(m) && ("/api/v1/ui/toast".equals(p) || "/api/v1/ui/overlay".equals(p))) {
            JSONObject body = parseBody(req);
            String message = body.optString("message", "").trim();
            if (message.isEmpty()) throw new IllegalArgumentException("message is required");
            String title = body.optString("title", "RJ Super Launcher").trim();
            int durationMs = Math.max(1000, Math.min(15000, body.optInt("durationMs", 4500)));
            return fromAction(controller.showNotification(title, message, durationMs));
        }
        if ("POST".equals(m) && "/api/v1/ui/home".equals(p)) return fromAction(controller.returnHome());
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
            boolean force = !req.body.trim().isEmpty() && new JSONObject(req.body.trim()).optBoolean("force", false);
            return fromAction(controller.installUpdate(force));
        }
        return null;
    }

    private static List<String> toStringList(JSONArray arr) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) out.add(arr.optString(i, ""));
        return out;
    }

    private static String buildOpenApiSpec(List<OpenApiGenerator.EndpointSpec> specs, BuildMetadata build) {
        try {
            return OpenApiGenerator.generate(specs, build).toString();
        } catch (JSONException e) {
            return "{}";
        }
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
        if (trimmed.isEmpty()) throw new IllegalArgumentException("JSON request body is required");
        return new JSONObject(trimmed);
    }

    private static HttpResponse fromAction(LauncherController.ActionResult res) throws JSONException {
        if (!res.ok) {
            return HttpResponse.problem(res.httpStatus, "action_failed",
                    HttpResponse.reasonPhrase(res.httpStatus), res.message);
        }
        JSONObject o = new JSONObject().put("ok", true).put("message", res.message);
        if (!res.detail.isEmpty()) o.put("detail", res.detail);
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
}
