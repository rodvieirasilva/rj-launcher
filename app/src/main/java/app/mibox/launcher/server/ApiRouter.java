package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.telemetry.PrometheusFormatter;

/**
 * Pure-JVM REST & MCP HTTP router with MDC correlation, Bearer auth enforcement,
 * structured RFC 9457 error responses, and Prometheus/StatLite metrics exposition.
 */
public final class ApiRouter {

    private static final String TAG = "ApiRouter";

    private final LauncherState state;
    private final LauncherController controller;
    private final BuildMetadata build;
    private final ServerMetrics metrics;
    private final McpHandler mcp;
    private final String startedAtIso;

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
    }

    public HttpResponse route(HttpRequest req) {
        long startNs = System.nanoTime();
        String routeTemplate = normalizeRouteTemplate(req.path);
        AppLogger.putMdc(AppLogger.MDC_REQUEST_ID, req.requestId);
        AppLogger.putMdc(AppLogger.MDC_METHOD, req.method);
        AppLogger.putMdc(AppLogger.MDC_ROUTE, routeTemplate);

        boolean excludeMetrics = "/metrics".equals(req.path) || "/statlite/metrics".equals(req.path);
        HttpResponse resp;
        try {
            resp = dispatch(req);
        } catch (IllegalArgumentException e) {
            resp = HttpResponse.problem(400, "invalid_request", "Bad Request", e.getMessage());
        } catch (JSONException e) {
            resp = HttpResponse.problem(400, "invalid_json", "Invalid JSON", e.getMessage());
        } catch (Exception e) {
            AppLogger.error(TAG, "Unhandled error handling request", e);
            resp = HttpResponse.problem(500, "internal_error", "Internal Server Error",
                    "Unexpected error while handling request");
        } finally {
            AppLogger.clearMdc();
        }

        long elapsedNs = System.nanoTime() - startNs;
        if (!excludeMetrics) {
            metrics.record(resp.status, elapsedNs);
        }
        AppLogger.debug(TAG, req.method + " " + routeTemplate + " status=" + resp.status
                + " dur_ms=" + (elapsedNs / 1_000_000L));
        return resp.withHeader("X-Request-Id", req.requestId);
    }

    private HttpResponse dispatch(HttpRequest req) throws JSONException {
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
            String spec = controller.readAssetText("openapi.json");
            return HttpResponse.rawJson(200, spec != null && !spec.isEmpty() ? spec : "{}");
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
            String rawPkg = p.substring("/api/v1/ui/pins/".length());
            String pkg = decodeSegment(rawPkg);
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
        if ("POST".equals(m) && "/api/v1/telemetry/push".equals(p)) {
            TelemetryStatus ts = controller.pushTelemetryNow();
            return HttpResponse.json(200, ts.toJson());
        }

        return HttpResponse.problem(404, "not_found", "Not Found", "Unknown endpoint: " + m + " " + p);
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
        if (path != null && path.startsWith("/api/v1/ui/pins/") && !"/api/v1/ui/pins/add".equals(path)) {
            return "/api/v1/ui/pins/:pkg";
        }
        return path != null ? path : "/";
    }

    private static String decodeSegment(String raw) {
        try {
            return URLDecoder.decode(raw, "UTF-8");
        } catch (Exception e) {
            return raw;
        }
    }
}
