package app.mibox.launcher.server;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.telemetry.PrometheusFormatter;

/**
 * Pure-JVM HTTP router handling MDC correlation, metrics, auth/Origin/CORS middleware,
 * public operational endpoints, and delegation to {@link McpHandler}, {@link ThemeApiHandler},
 * and {@link AppAndUiApiHandler}.
 */
public final class ApiRouter {

    private static final String TAG = "ApiRouter";

    private final LauncherState state;
    private final LauncherController controller;
    private final BuildMetadata build;
    private final ServerMetrics metrics;
    private final McpHandler mcp;
    private final ThemeApiHandler themeHandler;
    private final AppAndUiApiHandler appUiHandler;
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
        this.appUiHandler = new AppAndUiApiHandler(state, controller, build);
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
            if (!excludeMetrics) metrics.record(status, elapsedNs);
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
        HttpResponse appUiResp = appUiHandler.handle(req);
        if (appUiResp != null) return appUiResp;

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
}
