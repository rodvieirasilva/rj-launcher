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
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;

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
        tools.put(tool("get_ui_state", "Get current pinned apps, hidden apps, full live runtime/UI/server/downloader/updater/telemetry config, and telemetry status.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("get_config_schema", "Inspect every live-configurable setting (HTTP server, APK downloader, GitHub updater, OTLP telemetry, asset limits, UI/shelves, titles, splash) with types, min/max bounds, defaults, and current values.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("update_ui_config", "Update any launcher config setting (UI/theme/titles/splash, HTTP server pool/timeouts/body cap, APK downloader size/timeouts/redirects, updater timeouts/API base, OTLP timeouts/backoff, asset limits, maxApps/maxPins/maxHidden, mediaMaxWidth/Height) with immediate live reload. Call get_config_schema first to see all options and bounds.",
                objSchema(new JSONObject()
                        .put("theme", prop("string", "Any built-in or device-folder theme ID (see list_themes)"))
                        .put("themeOverrides", prop("object", "Live partial Design System token overrides ({colors, layout, backdrop, branding, splash}) or null to reset"))
                        .put("headerTitle", prop("string", "Optional header title override (empty uses active theme)"))
                        .put("appsTitle", prop("string", "Optional All Apps shelf heading override"))
                        .put("settingsTitle", prop("string", "Optional Settings panel title override"))
                        .put("splashEnabled", prop("boolean", "Enable startup splash screen"))
                        .put("splashDurationMs", prop("integer", "Splash duration in ms (0..30000)"))
                        .put("splashTitle", prop("string", "Optional splash screen title override"))
                        .put("splashSubtitle", prop("string", "Optional splash screen subtitle override"))
                        .put("showClock", prop("boolean", "Show clock in top header"))
                        .put("watermarkText", prop("string", "Optional watermark override (empty uses active theme)"))
                        .put("shelfScale", prop("number", "Shelf scale factor (0.8..1.25)"))
                        .put("logLevel", prop("string", "Log level: silent|error|warn|info|debug|trace"))
                        .put("apiPort", prop("integer", "Embedded HTTP/MCP port (1024..65535)"))
                        .put("httpSocketTimeoutMs", prop("integer", "HTTP server socket timeout ms (1000..120000)"))
                        .put("httpWorkerThreads", prop("integer", "HTTP server worker threads (1..16)"))
                        .put("httpMaxQueue", prop("integer", "HTTP server queue capacity (4..128)"))
                        .put("httpMaxBodyBytes", prop("integer", "Max JSON request body bytes (16384..4194304)"))
                        .put("apkMaxBytes", prop("integer", "Max APK download bytes (1048576..524288000)"))
                        .put("apkConnectTimeoutMs", prop("integer", "APK download connect timeout ms (1000..60000)"))
                        .put("apkReadTimeoutMs", prop("integer", "APK download read timeout ms (2000..300000)"))
                        .put("apkMaxRedirects", prop("integer", "Max APK download redirects (0..15)"))
                        .put("otlpEnabled", prop("boolean", "Enable OpenObserve OTLP hostmetrics push"))
                        .put("otlpEndpoint", prop("string", "OpenObserve OTLP HTTP metrics URL"))
                        .put("otlpHostHeader", prop("string", "Optional HTTP Host header (e.g. observe.home.arpa)"))
                        .put("otlpIntervalSec", prop("integer", "Push interval seconds (15..3600)"))
                        .put("otlpConnectTimeoutMs", prop("integer", "OTLP HTTP connect timeout ms (1000..60000)"))
                        .put("otlpReadTimeoutMs", prop("integer", "OTLP HTTP read timeout ms (2000..120000)"))
                        .put("otlpMaxBackoffSec", prop("integer", "OTLP max exponential backoff seconds (30..3600)"))
                        .put("autoUpdateEnabled", prop("boolean", "Enable periodic GitHub Releases update checks"))
                        .put("autoUpdateAutoInstall", prop("boolean", "Automatically trigger install prompt when foregrounded"))
                        .put("autoUpdateCheckIntervalHours", prop("integer", "Update check interval in hours (1..168)"))
                        .put("autoUpdateRepo", prop("string", "GitHub owner/repo slug for self-updates"))
                        .put("updateApiBaseUrl", prop("string", "HTTPS GitHub Releases API base URL"))
                        .put("updateConnectTimeoutMs", prop("integer", "Update checker connect timeout ms (1000..60000)"))
                        .put("updateReadTimeoutMs", prop("integer", "Update checker read timeout ms (2000..120000)"))
                        .put("updateMaxRedirects", prop("integer", "Max update checker redirects (0..15)"))
                        .put("maxAssetUploadBytes", prop("integer", "Max media/asset upload & download bytes (65536..33554432)"))
                        .put("maxPluginUploadBytes", prop("integer", "Max .dex/.jar plugin bytes (32768..8388608)"))
                        .put("maxApps", prop("integer", "Max non-pinned apps shown in All Apps grid (12..500)"))
                        .put("maxPins", prop("integer", "Max pinned apps on Home shelf (1..20)"))
                        .put("maxHidden", prop("integer", "Max hidden apps list size (10..500)"))
                        .put("mediaMaxWidth", prop("integer", "Max decoded wallpaper/splash width px (320..3840)"))
                        .put("mediaMaxHeight", prop("integer", "Max decoded wallpaper/splash height px (180..2160)"))
                        .put("allowLocalDexPlugins", prop("boolean", "Opt-in flag to upload & run .dex/.jar SplashPlugin files (default false)")),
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
        tools.put(tool("check_for_update", "Check GitHub Releases for a newer signed RJ Super Launcher APK and return update status.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("install_update", "Download the SHA-256 verified latest GitHub Release APK and start Android self-update installation.",
                objSchema(new JSONObject()
                        .put("force", prop("boolean", "Reinstall latest release even if already on the same version")),
                        null), false, true, false));
        tools.put(tool("list_managed_app_updates", "List apps configured for GitHub Releases auto-check/auto-install and their latest version status.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("configure_managed_app_updates", "Set the list of Android apps tracked for GitHub Releases updates ({packageName, repo, assetPattern?, checksumAsset?, autoCheck?, autoInstall?}).",
                objSchema(new JSONObject()
                        .put("managedApps", new JSONObject().put("type", "array")
                                .put("items", new JSONObject().put("type", "object"))
                                .put("description", "Array of managed GitHub app specs")),
                        new String[]{"managedApps"}), false, false, true));
        tools.put(tool("check_managed_app_updates", "Check GitHub Releases immediately for all configured apps (or a single packageName).",
                objSchema(new JSONObject()
                        .put("packageName", prop("string", "Optional single packageName to check")),
                        null), true, false, true));
        tools.put(tool("install_managed_app_update", "Download and install the SHA-256 verified latest GitHub Release APK for a configured managed app.",
                objSchema(new JSONObject()
                        .put("packageName", prop("string", "Configured Android packageName"))
                        .put("force", prop("boolean", "Reinstall even if already on the same version")),
                        new String[]{"packageName"}), false, true, false));
        tools.put(tool("list_themes", "List all built-in and custom device-folder themes, active theme tokens, and theme folder paths.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("get_theme_schema", "Inspect current active theme tokens plus every editable color, layout, and backdrop option (with types, ranges, enums, current values, and examples) before editing themes.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("edit_current_theme", "Live-edit the current theme (deep-merges colors/layout/backdrop/branding/splash with instant TV hot-reload). Optionally set saveAs to persist as a new custom folder theme or resetOverrides to revert.",
                objSchema(new JSONObject()
                        .put("theme", prop("string", "Optional base theme ID to switch to first"))
                        .put("colors", prop("object", "Partial hex color token edits (e.g. {\"accent\":\"#FF7A59\",\"ring\":\"#FFD166\"})"))
                        .put("layout", prop("object", "Partial layout edits (cardRadiusDp, heroRadiusDp, panelRadiusDp, focusScale, cardColumns)"))
                        .put("backdrop", prop("object", "Partial backdrop edits (style: ribbon|aurora|minimal|solid, showHearts, ribbonIntensity, watermarkAlpha, image, imageOpacity, imageScaleType)"))
                        .put("branding", prop("object", "Partial titles/branding edits (headerTitle, appsTitle, settingsTitle, watermarkText, badgeIcon)"))
                        .put("splash", prop("object", "Partial splash edits (enabled, style: hearts|glow|minimal|particles|media|plugin|none, title, subtitle, showDemoTile, media, mediaScaleType, pluginDex, pluginClass, pluginSha256)"))
                        .put("resetOverrides", prop("boolean", "Clear existing live overrides before applying edits"))
                        .put("saveAs", prop("string", "Optional slug ID to save the edited theme into device themes/ folder and activate"))
                        .put("name", prop("string", "Display name when saveAs is set"))
                        .put("description", prop("string", "Description when saveAs is set")),
                        null), false, false, true));
        tools.put(tool("set_theme", "Switch active theme by ID and/or apply live Design System token overrides (hot-reloads TV immediately).",
                objSchema(new JSONObject()
                        .put("theme", prop("string", "Theme ID (e.g. navy, tokyo-night, catppuccin, oled, or custom folder theme)"))
                        .put("themeOverrides", prop("object", "Optional partial {colors, layout, backdrop} overrides (or empty object to clear)")),
                        null), false, false, true));
        tools.put(tool("upsert_custom_theme", "Create or update a custom JSON theme in the device themes/ folder with optional extends inheritance and live hot-reload.",
                objSchema(new JSONObject()
                        .put("id", prop("string", "Lowercase slug theme ID (e.g. sunset-glow)"))
                        .put("name", prop("string", "Display name"))
                        .put("description", prop("string", "Short description"))
                        .put("extends", prop("string", "Parent theme ID to inherit from (default: navy)"))
                        .put("colors", prop("object", "Hex color token overrides (#RRGGBB or #AARRGGBB)"))
                        .put("layout", prop("object", "Shape/layout tokens (cardRadiusDp, heroRadiusDp, panelRadiusDp, focusScale, cardColumns)"))
                        .put("backdrop", prop("object", "Backdrop tokens (style: ribbon|aurora|minimal|solid, showHearts, ribbonIntensity, watermarkAlpha)"))
                        .put("activate", prop("boolean", "Immediately switch to and hot-reload this theme on TV (default: true)")),
                        new String[]{"id"}), false, false, true));
        tools.put(tool("delete_custom_theme", "Delete a custom theme JSON file from the device themes/ folder.",
                objSchema(new JSONObject()
                        .put("id", prop("string", "Custom theme ID to delete")),
                        new String[]{"id"}), false, true, false));
        tools.put(tool("reload_themes", "Rescan the device themes/ folder and hot-reload the active theme on TV.",
                objSchema(new JSONObject(), null), false, false, true));
        tools.put(tool("list_theme_assets", "List files and subfolders inside the device themes/ folder (optional dir parameter such as wallpapers, splash, or plugins) with sizes, timestamps, content types, and HTTP download URLs.",
                objSchema(new JSONObject()
                        .put("dir", prop("string", "Optional relative subfolder inside themes/ (e.g. wallpapers, splash, plugins)")),
                        null), true, false, true));
        tools.put(tool("delete_theme_asset", "Delete a wallpaper, GIF, JSON, or plugin file from the device themes/ folder.",
                objSchema(new JSONObject()
                        .put("path", prop("string", "Relative file path inside themes/ (e.g. wallpapers/cinema.jpg)")),
                        new String[]{"path"}), false, true, false));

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
            case "push_telemetry_now": {
                TelemetryStatus ts = controller.pushTelemetryNow();
                return toolOk(ts.toJson());
            }
            case "check_for_update": {
                UpdateStatus us = controller.checkForUpdate();
                return toolOk(us.toJson());
            }
            case "install_update": {
                boolean force = args.optBoolean("force", false);
                return actionToolResult(controller.installUpdate(force));
            }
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
            case "check_managed_app_updates": {
                String pkg = args.optString("packageName", "").trim();
                try {
                    return toolOk(controller.checkManagedAppUpdates(pkg));
                } catch (IllegalArgumentException e) {
                    return toolError(e.getMessage());
                }
            }
            case "install_managed_app_update": {
                String pkg = args.optString("packageName", "").trim();
                if (!UrlValidator.isValidPackageName(pkg)) {
                    return toolError("Invalid packageName: " + pkg);
                }
                return actionToolResult(controller.installManagedAppUpdate(pkg, args.optBoolean("force", false)));
            }
            case "list_themes":
                return toolOk(controller.getThemesCatalog());
            case "get_theme_schema":
                return toolOk(controller.getThemeSchema());
            case "edit_current_theme": {
                try {
                    boolean reset = args.optBoolean("resetOverrides", false);
                    String baseThemeId = args.has("theme")
                            ? args.optString("theme", "").trim().toLowerCase(java.util.Locale.US)
                            : state.getConfig().theme;
                    if (controller.getTheme(baseThemeId) == null) {
                        return toolError("Unknown theme: " + baseThemeId);
                    }
                    JSONObject baseOv = reset ? new JSONObject() : state.getConfig().parsedThemeOverrides();
                    JSONObject merged = ThemeRegistry.mergeOverrides(baseOv, args);
                    String saveAs = args.optString("saveAs", "").trim().toLowerCase(java.util.Locale.US);
                    if (!saveAs.isEmpty()) {
                        JSONObject def = new JSONObject();
                        def.put("id", saveAs);
                        def.put("extends", baseThemeId);
                        if (args.has("name")) def.put("name", args.optString("name", saveAs));
                        if (args.has("description")) def.put("description", args.optString("description", ""));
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
                        state.applyConfigPatch(new JSONObject()
                                .put("theme", baseThemeId)
                                .put("themeOverrides", merged.length() == 0 ? JSONObject.NULL : merged));
                    }
                    return toolOk(controller.getCurrentTheme());
                } catch (IllegalArgumentException | IOException e) {
                    return toolError(e.getMessage());
                }
            }
            case "set_theme": {
                JSONObject patch = new JSONObject();
                if (args.has("theme")) {
                    String themeId = args.optString("theme", "").trim();
                    if (controller.getTheme(themeId) == null) {
                        return toolError("Unknown theme: " + themeId);
                    }
                    patch.put("theme", themeId);
                }
                if (args.has("themeOverrides")) {
                    patch.put("themeOverrides", args.opt("themeOverrides"));
                }
                if (patch.length() == 0) {
                    return toolError("Provide theme and/or themeOverrides");
                }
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
                    if (activate) {
                        state.applyConfigPatch(new JSONObject().put("theme", saved.id));
                    }
                    return toolOk(saved.toJson());
                } catch (IllegalArgumentException | IOException e) {
                    return toolError(e.getMessage());
                }
            }
            case "delete_custom_theme": {
                String id = args.optString("id", "").trim();
                try {
                    boolean deleted = controller.deleteCustomTheme(id);
                    if (!deleted) return toolError("Custom theme not found: " + id);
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
                    boolean deleted = controller.deleteThemeAsset(relPath);
                    if (!deleted) return toolError("File not found: " + relPath);
                    return toolOk(new JSONObject().put("ok", true).put("deleted", relPath));
                } catch (IllegalArgumentException | IOException e) {
                    return toolError(e.getMessage());
                }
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
                "Pinned apps, hidden apps, theme, splash, clock, runtime limits, and telemetry configuration"));
        resources.put(resource("mibox://ui/config/schema", "Live Runtime Configuration Schema",
                "Every live-configurable setting (HTTP server, APK downloader, updater, OTLP, asset limits, UI) with bounds and current values"));
        resources.put(resource("mibox://update/status", "Launcher Update Status",
                "Current vs latest GitHub Release version, SHA-256 checksum, and self-update availability"));
        resources.put(resource("mibox://themes", "Launcher Themes & Design Tokens",
                "All built-in and device-folder themes, active resolved design tokens, and theme folder paths"));
        resources.put(resource("mibox://themes/schema", "AI Theme Customization Schema & Current Options",
                "Current active theme tokens plus every editable color, layout, and backdrop option with types, ranges, enums, and examples"));
        resources.put(resource("mibox://apps/updates", "Managed GitHub App Updates",
                "Configured GitHub-tracked apps with installed vs latest version and verified APK URLs"));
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
