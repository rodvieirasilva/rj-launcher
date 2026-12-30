package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Pure-JVM Streamable HTTP MCP Server (JSON-RPC 2.0) backed by {@link LauncherState} and {@link LauncherController}.
 * Tool and resource JSON Schemas live in {@link McpToolSchemas}.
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
            return HttpResponse.problem(405, "method_not_allowed", "Method Not Allowed", "MCP endpoint requires POST");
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
                    return rpcResult(id, McpToolSchemas.buildToolsList());
                case "tools/call":
                    return rpcResult(id, handleToolsCall(params));
                case "resources/list":
                    return rpcResult(id, McpToolSchemas.buildResourcesList());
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
        JSONObject capabilities = new JSONObject()
                .put("tools", new JSONObject().put("listChanged", false))
                .put("resources", new JSONObject().put("subscribe", false).put("listChanged", false));
        JSONObject serverInfo = new JSONObject().put("name", SERVER_NAME).put("version", build.versionName);
        return new JSONObject()
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("capabilities", capabilities)
                .put("serverInfo", serverInfo)
                .put("instructions",
                        "Control Xiaomi Mi Box 4 RJ Super Launcher: inspect/launch/install/uninstall apps, "
                                + "manage pins/hidden apps/themes/assets/live config, show TV notifications, and inspect/push telemetry.");
    }

    private JSONObject handleToolsCall(JSONObject params) throws JSONException {
        String name = params.optString("name", "");
        JSONObject args = params.optJSONObject("arguments");
        if (args == null) args = new JSONObject();

        JSONObject themeResult = handleThemeTool(name, args);
        if (themeResult != null) return themeResult;

        switch (name) {
            case "list_apps": {
                List<AppSummary> apps = controller.listApps();
                JSONArray arr = new JSONArray();
                for (AppSummary a : apps) arr.put(a.toJson());
                return toolOk(new JSONObject().put("count", apps.size()).put("apps", arr));
            }
            case "launch_app": {
                String pkg = args.optString("packageName", "").trim();
                if (!UrlValidator.isValidPackageName(pkg)) return toolError("Invalid packageName: " + pkg);
                return actionToolResult(controller.launchApp(pkg, args.optString("activityName", "").trim()));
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
                if (!UrlValidator.isValidPackageName(pkg)) return toolError("Invalid packageName: " + pkg);
                return actionToolResult(controller.uninstallApp(pkg));
            }
            case "set_pins": {
                JSONArray arr = args.optJSONArray("pins");
                if (arr == null) return toolError("pins array is required");
                try {
                    state.replacePins(toStringList(arr));
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
                return toolOk(state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
            }
            case "hide_apps": {
                JSONArray arr = args.optJSONArray("hidden");
                if (arr == null) return toolError("hidden array is required");
                try {
                    state.replaceHidden(toStringList(arr));
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
                return toolOk(state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
            }
            case "get_ui_state":
                return toolOk(state.toUiStateJson(controller.getActiveScreen(), controller.getTelemetryStatus()));
            case "get_config_schema":
                return toolOk(state.toConfigSchemaJson());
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
            case "push_telemetry_now":
                return toolOk(controller.pushTelemetryNow().toJson());
            case "check_for_update":
                return toolOk(controller.checkForUpdate().toJson());
            case "install_update":
                return actionToolResult(controller.installUpdate(args.optBoolean("force", false)));
            case "list_managed_app_updates":
                return toolOk(controller.getManagedAppUpdates());
            case "configure_managed_app_updates": {
                JSONArray arr = args.optJSONArray("managedApps");
                if (arr == null) return toolError("managedApps array is required");
                try {
                    state.applyConfigPatch(new JSONObject().put("managedApps", arr));
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
                return toolOk(controller.getManagedAppUpdates());
            }
            case "check_managed_app_updates":
                try {
                    return toolOk(controller.checkManagedAppUpdates(args.optString("packageName", "").trim()));
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
            case "install_managed_app_update": {
                String pkg = args.optString("packageName", "").trim();
                if (!UrlValidator.isValidPackageName(pkg)) return toolError("Invalid packageName: " + pkg);
                return actionToolResult(controller.installManagedAppUpdate(pkg, args.optBoolean("force", false)));
            }
            default:
                throw new IllegalArgumentException("Unknown tool: " + name);
        }
    }

    private JSONObject handleThemeTool(String name, JSONObject args) throws JSONException {
        switch (name) {
            case "list_themes":
                return toolOk(controller.getThemesCatalog());
            case "get_theme_schema":
                return toolOk(controller.getThemeSchema());
            case "edit_current_theme":
                try {
                    return toolOk(ThemeApiHandler.applyLiveThemeEdit(state, controller, args));
                } catch (IllegalArgumentException | IOException e) {
                    return toolError(e.getMessage());
                }
            case "set_theme": {
                JSONObject patch = new JSONObject();
                if (args.has("theme")) {
                    String themeId = args.optString("theme", "").trim();
                    if (controller.getTheme(themeId) == null) return toolError("Unknown theme: " + themeId);
                    patch.put("theme", themeId);
                }
                if (args.has("themeOverrides")) patch.put("themeOverrides", args.opt("themeOverrides"));
                if (patch.length() == 0) return toolError("Provide theme and/or themeOverrides");
                try {
                    state.applyConfigPatch(patch);
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
                return toolOk(controller.getThemesCatalog());
            }
            case "upsert_custom_theme": {
                String id = args.optString("id", "").trim();
                boolean activate = args.optBoolean("activate", true);
                try {
                    ThemeTokens saved = controller.saveCustomTheme(id, args, activate);
                    if (activate) state.applyConfigPatch(new JSONObject().put("theme", saved.id));
                    return toolOk(saved.toJson());
                } catch (IllegalArgumentException | IOException e) {
                    return toolError(e.getMessage());
                }
            }
            case "delete_custom_theme": {
                String id = args.optString("id", "").trim();
                try {
                    if (!controller.deleteCustomTheme(id)) return toolError("Custom theme not found: " + id);
                    if (id.equals(state.getConfig().theme) && controller.getTheme(id) == null) {
                        state.applyConfigPatch(new JSONObject().put("theme", "navy"));
                    }
                    return toolOk(new JSONObject().put("ok", true).put("deleted", id));
                } catch (IllegalArgumentException | IOException e) {
                    return toolError(e.getMessage());
                }
            }
            case "reload_themes": {
                int customCount = controller.reloadThemes();
                JSONObject cat = controller.getThemesCatalog();
                cat.put("reloadedCustomCount", customCount);
                return toolOk(cat);
            }
            case "list_theme_assets":
                try {
                    return toolOk(controller.listThemeAssets(args.optString("dir", "")));
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
            case "delete_theme_asset": {
                String relPath = args.optString("path", "").trim();
                try {
                    if (!controller.deleteThemeAsset(relPath)) return toolError("File not found: " + relPath);
                    return toolOk(new JSONObject().put("ok", true).put("deleted", relPath));
                } catch (IllegalArgumentException | IOException e) {
                    return toolError(e.getMessage());
                }
            }
            default:
                return null;
        }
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
            case "mibox://ui/config/schema":
                jsonText = state.toConfigSchemaJson().toString();
                break;
            case "mibox://update/status":
                jsonText = controller.getUpdateStatus().toJson().toString();
                break;
            case "mibox://themes":
                jsonText = controller.getThemesCatalog().toString();
                break;
            case "mibox://themes/schema":
                jsonText = controller.getThemeSchema().toString();
                break;
            case "mibox://apps/updates":
                jsonText = controller.getManagedAppUpdates().toString();
                break;
            default:
                throw new IllegalArgumentException("Unknown resource URI: " + uri);
        }
        JSONObject item = new JSONObject()
                .put("uri", uri).put("mimeType", "application/json").put("text", jsonText);
        return new JSONObject().put("contents", new JSONArray().put(item));
    }

    private static List<String> toStringList(JSONArray arr) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) list.add(arr.optString(i, ""));
        return list;
    }

    private static JSONObject actionToolResult(LauncherController.ActionResult res) throws JSONException {
        JSONObject payload = new JSONObject().put("ok", res.ok).put("message", res.message);
        if (!res.detail.isEmpty()) payload.put("detail", res.detail);
        return res.ok ? toolOk(payload) : toolError(res.message);
    }

    private static JSONObject toolOk(JSONObject payload) throws JSONException {
        JSONObject content = new JSONObject().put("type", "text").put("text", payload.toString());
        return new JSONObject().put("content", new JSONArray().put(content))
                .put("structuredContent", payload).put("isError", false);
    }

    private static JSONObject toolError(String message) throws JSONException {
        JSONObject content = new JSONObject().put("type", "text").put("text", message);
        return new JSONObject().put("content", new JSONArray().put(content)).put("isError", true);
    }

    private static HttpResponse rpcResult(Object id, JSONObject result) throws JSONException {
        return HttpResponse.json(200, new JSONObject()
                .put("jsonrpc", "2.0").put("id", id != null ? id : JSONObject.NULL).put("result", result));
    }

    private static HttpResponse rpcError(Object id, int code, String message) {
        JSONObject resp = new JSONObject();
        try {
            resp.put("jsonrpc", "2.0").put("id", id != null ? id : JSONObject.NULL)
                    .put("error", new JSONObject().put("code", code).put("message", message));
        } catch (JSONException ignored) {
            // safe
        }
        return HttpResponse.json(200, resp);
    }
}
