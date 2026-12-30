package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;

/**
 * Pure-JVM Streamable HTTP MCP Server (JSON-RPC 2.0) backed by {@link LauncherState} and {@link LauncherController}.
 */
public final class McpHandler {

    public static final String PROTOCOL_VERSION = "2025-03-26";
    public static final String SERVER_NAME = "rj-super-launcher";

    private final LauncherState state;
    private final LauncherController controller;
    private final BuildMetadata build;

    public McpHandler(LauncherState state, LauncherController controller, BuildMetadata build) {
        this.state = state;
        this.controller = controller;
        this.build = build;
    }

    public HttpResponse handle(HttpRequest req) {
        if (!"POST".equals(req.method)) {
            return HttpResponse.problem(405, "method_not_allowed", "Method Not Allowed",
                    "MCP endpoint requires POST");
        }
        if (!AuthGuard.isAllowedOrigin(req)) {
            return HttpResponse.problem(403, "forbidden_origin", "Forbidden Origin",
                    "Origin is not permitted for LAN MCP access");
        }
        if (req.body.trim().isEmpty()) {
            return rpcError(JSONObject.NULL, -32700, "Parse error: empty request body");
        }

        JSONObject rpc;
        try {
            rpc = new JSONObject(req.body);
        } catch (JSONException e) {
            return rpcError(JSONObject.NULL, -32700, "Parse error: invalid JSON");
        }

        Object id = rpc.has("id") ? rpc.opt("id") : null;
        String method = rpc.optString("method", "");
        JSONObject params = rpc.optJSONObject("params");
        if (params == null) params = new JSONObject();

        try {
            if ("notifications/initialized".equals(method) || "notifications/cancelled".equals(method)) {
                return HttpResponse.noContent();
            }
            if (method.isEmpty()) {
                return rpcError(id != null ? id : JSONObject.NULL, -32600, "Invalid Request: missing method");
            }
            switch (method) {
                case "initialize":
                    return rpcResult(id, handleInitialize());
                case "ping":
                    return rpcResult(id, new JSONObject());
                case "tools/list":
                    return rpcResult(id, handleToolsList());
                case "tools/call":
                    return rpcResult(id, handleToolsCall(params));
                case "resources/list":
                    return rpcResult(id, handleResourcesList());
                case "resources/read":
                    return rpcResult(id, handleResourcesRead(params));
                default:
                    return rpcError(id != null ? id : JSONObject.NULL, -32601, "Method not found: " + method);
            }
        } catch (IllegalArgumentException e) {
            return rpcError(id != null ? id : JSONObject.NULL, -32602, e.getMessage());
        } catch (Exception e) {
            return rpcError(id != null ? id : JSONObject.NULL, -32603, "Internal error: " + e.getMessage());
        }
    }

    private JSONObject handleInitialize() throws JSONException {
        JSONObject result = new JSONObject();
        result.put("protocolVersion", PROTOCOL_VERSION);

        JSONObject capabilities = new JSONObject();
        capabilities.put("tools", new JSONObject().put("listChanged", false));
        capabilities.put("resources", new JSONObject().put("subscribe", false).put("listChanged", false));
        result.put("capabilities", capabilities);

        JSONObject serverInfo = new JSONObject();
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", build.versionName);
        result.put("serverInfo", serverInfo);
        result.put("instructions",
                "Control Xiaomi Mi Box 4 RJ Super Launcher: inspect/launch/install/uninstall apps, "
                        + "manage pins/hidden apps/UI settings, show TV notifications, and inspect/push OpenObserve telemetry.");
        return result;
    }

    private JSONObject handleToolsList() throws JSONException {
        JSONArray tools = new JSONArray();
        tools.put(tool("list_apps", "List launchable TV and mobile apps on Mi Box 4.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("launch_app", "Launch an installed app by Android packageName (and optional activityName).",
                objSchema(new JSONObject()
                        .put("packageName", prop("string", "Android package name, e.g. com.stremio.one"))
                        .put("activityName", prop("string", "Optional explicit activity class name")),
                        new String[]{"packageName"}), false, false, false));
        tools.put(tool("install_apk", "Download an APK from a validated LAN/HTTPS URL and trigger Android PackageInstaller.",
                objSchema(new JSONObject()
                        .put("url", prop("string", "HTTP(S) URL to the APK file"))
                        .put("sha256", prop("string", "Optional 64-char hex SHA-256 checksum")),
                        new String[]{"url"}), false, true, false));
        tools.put(tool("uninstall_app", "Request Android package uninstall for an app.",
                objSchema(new JSONObject()
                        .put("packageName", prop("string", "Android package name to uninstall")),
                        new String[]{"packageName"}), false, true, false));
        tools.put(tool("set_pins", "Replace the ordered list of pinned apps on the home Featured shelf.",
                objSchema(new JSONObject()
                        .put("pins", new JSONObject().put("type", "array")
                                .put("items", new JSONObject().put("type", "string"))
                                .put("description", "Ordered Android package names")),
                        new String[]{"pins"}), false, false, true));
        tools.put(tool("hide_apps", "Replace the list of hidden app package names excluded from the All Apps grid.",
                objSchema(new JSONObject()
                        .put("hidden", new JSONObject().put("type", "array")
                                .put("items", new JSONObject().put("type", "string"))
                                .put("description", "Android package names to hide")),
                        new String[]{"hidden"}), false, false, true));
        tools.put(tool("get_ui_state", "Get current pinned apps, hidden apps, UI theme/splash/clock config, and telemetry status.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("update_ui_config", "Update launcher UI preferences (theme, splash, clock, watermark, shelfScale) or OpenObserve OTLP settings.",
                objSchema(new JSONObject()
                        .put("theme", prop("string", "navy | midnight | aurora"))
                        .put("splashEnabled", prop("boolean", "Enable RJ startup splash"))
                        .put("splashDurationMs", prop("integer", "Splash duration in ms (0..30000)"))
                        .put("showClock", prop("boolean", "Show clock in top header"))
                        .put("watermarkText", prop("string", "Bottom-right watermark text (max 32 chars)"))
                        .put("shelfScale", prop("number", "Shelf scale factor (0.8..1.25)"))
                        .put("otlpEnabled", prop("boolean", "Enable OpenObserve OTLP hostmetrics push"))
                        .put("otlpEndpoint", prop("string", "OpenObserve OTLP HTTP metrics URL"))
                        .put("otlpHostHeader", prop("string", "Optional HTTP Host header (e.g. observe.home.arpa)"))
                        .put("otlpIntervalSec", prop("integer", "Push interval seconds (15..3600)")),
                        null), false, false, true));
        tools.put(tool("show_tv_notification", "Display a non-intrusive TV notification banner on screen.",
                objSchema(new JSONObject()
                        .put("title", prop("string", "Short notification title"))
                        .put("message", prop("string", "Notification body message"))
                        .put("durationMs", prop("integer", "Display duration in ms (1000..15000)")),
                        new String[]{"message"}), false, false, false));
        tools.put(tool("get_device_status", "Get Mi Box 4 hardware status, CPU, RAM, /data storage, network I/O, uptime, and telemetry status.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("return_home", "Return to RJ Super Launcher home screen and refresh installed apps.",
                objSchema(new JSONObject(), null), false, false, true));
        tools.put(tool("push_telemetry_now", "Trigger an immediate OpenObserve OTLP hostmetrics push and return status.",
                objSchema(new JSONObject(), null), false, false, false));

        return new JSONObject().put("tools", tools);
    }

    private JSONObject handleToolsCall(JSONObject params) throws JSONException {
        String name = params.optString("name", "");
        JSONObject args = params.optJSONObject("arguments");
        if (args == null) args = new JSONObject();

        switch (name) {
            case "list_apps": {
                List<AppSummary> apps = controller.listApps();
                JSONArray arr = new JSONArray();
                for (AppSummary a : apps) arr.put(a.toJson());
                return toolOk(new JSONObject().put("count", apps.size()).put("apps", arr));
            }
            case "launch_app": {
                String pkg = args.optString("packageName", "").trim();
                if (!UrlValidator.isValidPackageName(pkg)) {
                    return toolError("Invalid packageName: " + pkg);
                }
                LauncherController.ActionResult res =
                        controller.launchApp(pkg, args.optString("activityName", "").trim());
                return actionToolResult(res);
            }
            case "install_apk": {
                String url = args.optString("url", "").trim();
                String sha256 = args.optString("sha256", "").trim();
                UrlValidator.Result valid = UrlValidator.validateApkUrl(url);
                if (!valid.valid) return toolError(valid.error);
                if (!sha256.isEmpty() && !UrlValidator.isValidSha256(sha256)) {
                    return toolError("sha256 must be 64 hex characters");
                }
                return actionToolResult(controller.installApk(valid.normalizedUrl, sha256));
            }
            case "uninstall_app": {
                String pkg = args.optString("packageName", "").trim();
                if (!UrlValidator.isValidPackageName(pkg)) {
                    return toolError("Invalid packageName: " + pkg);
                }
                return actionToolResult(controller.uninstallApp(pkg));
            }
            case "set_pins": {
                JSONArray arr = args.optJSONArray("pins");
                if (arr == null) return toolError("pins array is required");
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) list.add(arr.optString(i, ""));
                try {
                    state.replacePins(list);
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
                return toolOk(state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
            }
            case "hide_apps": {
                JSONArray arr = args.optJSONArray("hidden");
                if (arr == null) return toolError("hidden array is required");
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) list.add(arr.optString(i, ""));
                try {
                    state.replaceHidden(list);
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
                return toolOk(state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
            }
            case "get_ui_state":
                return toolOk(state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
            case "update_ui_config":
                try {
                    state.applyConfigPatch(args);
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
                return toolOk(state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
            case "show_tv_notification": {
                String message = args.optString("message", "").trim();
                if (message.isEmpty()) return toolError("message is required");
                String title = args.optString("title", "RJ Super Launcher").trim();
                int durationMs = Math.max(1000, Math.min(15000, args.optInt("durationMs", 4500)));
                return actionToolResult(controller.showNotification(title, message, durationMs));
            }
            case "get_device_status": {
                DeviceSnapshot snap = controller.getDeviceSnapshot();
                return toolOk(snap.toJson(build.versionName, controller.getTelemetryStatus()));
            }
            case "return_home":
                return actionToolResult(controller.returnHome());
            case "push_telemetry_now": {
                TelemetryStatus ts = controller.pushTelemetryNow();
                return toolOk(ts.toJson());
            }
            default:
                throw new IllegalArgumentException("Unknown tool: " + name);
        }
    }

    private JSONObject handleResourcesList() throws JSONException {
        JSONArray resources = new JSONArray();
        resources.put(resource("mibox://device/status", "Device Status",
                "Live hardware, CPU, RAM, storage, network, and telemetry status for Mi Box 4"));
        resources.put(resource("mibox://apps/installed", "Installed Apps",
                "Launchable TV and mobile applications discovered on Mi Box 4"));
        resources.put(resource("mibox://ui/state", "Launcher UI State",
                "Pinned apps, hidden apps, theme, splash, clock, and telemetry configuration"));
        return new JSONObject().put("resources", resources);
    }

    private JSONObject handleResourcesRead(JSONObject params) throws JSONException {
        String uri = params.optString("uri", "").trim();
        String jsonText;
        switch (uri) {
            case "mibox://device/status":
                jsonText = controller.getDeviceSnapshot()
                        .toJson(build.versionName, controller.getTelemetryStatus()).toString();
                break;
            case "mibox://apps/installed": {
                List<AppSummary> apps = controller.listApps();
                JSONArray arr = new JSONArray();
                for (AppSummary a : apps) arr.put(a.toJson());
                jsonText = new JSONObject().put("count", apps.size()).put("apps", arr).toString();
                break;
            }
            case "mibox://ui/state":
                jsonText = state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()).toString();
                break;
            default:
                throw new IllegalArgumentException("Unknown resource URI: " + uri);
        }
        JSONObject item = new JSONObject();
        item.put("uri", uri);
        item.put("mimeType", "application/json");
        item.put("text", jsonText);
        return new JSONObject().put("contents", new JSONArray().put(item));
    }

    private static JSONObject actionToolResult(LauncherController.ActionResult res) throws JSONException {
        JSONObject payload = new JSONObject();
        payload.put("ok", res.ok);
        payload.put("message", res.message);
        if (!res.detail.isEmpty()) payload.put("detail", res.detail);
        return res.ok ? toolOk(payload) : toolError(res.message);
    }

    private static JSONObject toolOk(JSONObject payload) throws JSONException {
        JSONObject content = new JSONObject().put("type", "text").put("text", payload.toString());
        return new JSONObject()
                .put("content", new JSONArray().put(content))
                .put("structuredContent", payload)
                .put("isError", false);
    }

    private static JSONObject toolError(String message) throws JSONException {
        JSONObject content = new JSONObject().put("type", "text").put("text", message);
        return new JSONObject()
                .put("content", new JSONArray().put(content))
                .put("isError", true);
    }

    private static JSONObject tool(
            String name,
            String description,
            JSONObject inputSchema,
            boolean readOnly,
            boolean destructive,
            boolean idempotent) throws JSONException {
        JSONObject t = new JSONObject();
        t.put("name", name);
        t.put("description", description);
        t.put("inputSchema", inputSchema);
        JSONObject ann = new JSONObject();
        ann.put("readOnlyHint", readOnly);
        ann.put("destructiveHint", destructive);
        ann.put("idempotentHint", idempotent);
        t.put("annotations", ann);
        return t;
    }

    private static JSONObject objSchema(JSONObject properties, String[] required) throws JSONException {
        JSONObject schema = new JSONObject();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (required != null && required.length > 0) {
            JSONArray req = new JSONArray();
            for (String r : required) req.put(r);
            schema.put("required", req);
        }
        return schema;
    }

    private static JSONObject prop(String type, String desc) throws JSONException {
        return new JSONObject().put("type", type).put("description", desc);
    }

    private static JSONObject resource(String uri, String name, String desc) throws JSONException {
        return new JSONObject()
                .put("uri", uri)
                .put("name", name)
                .put("description", desc)
                .put("mimeType", "application/json");
    }

    private static HttpResponse rpcResult(Object id, JSONObject result) throws JSONException {
        JSONObject resp = new JSONObject();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id != null ? id : JSONObject.NULL);
        resp.put("result", result);
        return HttpResponse.json(200, resp);
    }

    private static HttpResponse rpcError(Object id, int code, String message) {
        JSONObject resp = new JSONObject();
        try {
            resp.put("jsonrpc", "2.0");
            resp.put("id", id != null ? id : JSONObject.NULL);
            resp.put("error", new JSONObject().put("code", code).put("message", message));
        } catch (JSONException ignored) {
            // safe
        }
        return HttpResponse.json(200, resp);
    }
}
