package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;

/**
 * Pure-JVM REST handler for {@code /api/v1/device}, {@code /api/v1/apps/*},
 * {@code /api/v1/ui/*}, {@code /api/v1/telemetry/*}, and {@code /api/v1/update/*}.
 */
final class AppAndUiApiHandler {

    private final LauncherState state;
    private final LauncherController controller;
    private final BuildMetadata build;

    AppAndUiApiHandler(LauncherState state, LauncherController controller, BuildMetadata build) {
        this.state = state;
        this.controller = controller;
        this.build = build;
    }

    HttpResponse handle(HttpRequest req) throws JSONException {
        HttpResponse r = dispatchAppsAndDevice(req);
        if (r != null) return r;
        return dispatchUiAndSystem(req);
    }

    private HttpResponse dispatchAppsAndDevice(HttpRequest req) throws JSONException {
        String m = req.method;
        String p = req.path;
        if ("GET".equals(m) && "/api/v1/device".equals(p)) {
            DeviceSnapshot snap = controller.getDeviceSnapshot();
            return HttpResponse.json(200, snap.toJson(build.versionName, controller.getTelemetryStatus()));
        }
        if ("GET".equals(m) && "/api/v1/device/permissions".equals(p)) {
            return HttpResponse.json(200, controller.getPermissionStatus().toJson());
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
            return HttpResponse.json(200, state.toUiStateJson(
                    controller.getActiveScreen(), controller.getFocusedControl(), controller.getTelemetryStatus()));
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

    private static String decodeSegment(String raw) {
        try {
            return URLDecoder.decode(raw, "UTF-8");
        } catch (Exception e) {
            return raw;
        }
    }
}
