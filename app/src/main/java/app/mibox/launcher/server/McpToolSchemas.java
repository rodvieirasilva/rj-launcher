package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Pure-JVM MCP tool & resource JSON Schema catalog for {@link McpHandler}.
 */
final class McpToolSchemas {

    private McpToolSchemas() {}

    static JSONObject buildToolsList() throws JSONException {
        JSONArray tools = new JSONArray();
        addAppTools(tools);
        addUiAndConfigTools(tools);
        addUpdateAndTelemetryTools(tools);
        addThemeAndAssetTools(tools);
        return new JSONObject().put("tools", tools);
    }

    static JSONObject buildResourcesList() throws JSONException {
        JSONArray resources = new JSONArray();
        resources.put(resource("mibox://device/status", "Device Status",
                "Live hardware, CPU, RAM, storage, network, and telemetry status for Mi Box 4"));
        resources.put(resource("mibox://device/permissions", "Device Permissions & Capabilities",
                "Live audit of granted vs. missing Android TV permissions (install unknown apps, default home, battery optimization, notifications, themes storage, network)"));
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
                "Current active theme tokens plus every editable color, layout, backdrop, branding, and splash option"));
        resources.put(resource("mibox://apps/updates", "Managed GitHub App Updates",
                "Configured GitHub-tracked apps with installed vs latest version and verified APK URLs"));
        return new JSONObject().put("resources", resources);
    }

    private static void addAppTools(JSONArray tools) throws JSONException {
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
                        .put("pins", arrayProp("Ordered Android package names", "string")),
                        new String[]{"pins"}), false, false, true));
        tools.put(tool("hide_apps", "Replace the list of hidden app package names excluded from the All Apps grid.",
                objSchema(new JSONObject()
                        .put("hidden", arrayProp("Android package names to hide", "string")),
                        new String[]{"hidden"}), false, false, true));
    }

    private static void addUiAndConfigTools(JSONArray tools) throws JSONException {
        tools.put(tool("get_ui_state", "Get current pinned apps, hidden apps, full live runtime/UI/server/downloader/updater/telemetry config, and telemetry status.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("get_config_schema", "Inspect every live-configurable setting (HTTP server, APK downloader, GitHub updater, OTLP telemetry, asset limits, UI/shelves, titles, splash) with types, min/max bounds, defaults, and current values.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("update_ui_config", "Update any launcher config setting with immediate live reload. Call get_config_schema first to see all options and bounds.",
                objSchema(new JSONObject()
                        .put("theme", prop("string", "Built-in or custom folder theme ID"))
                        .put("themeOverrides", prop("object", "Live partial token overrides ({colors, layout, backdrop, branding, splash}) or null"))
                        .put("headerTitle", prop("string", "Optional header title override"))
                        .put("appsTitle", prop("string", "Optional All Apps heading override"))
                        .put("settingsTitle", prop("string", "Optional Settings panel title override"))
                        .put("splashEnabled", prop("boolean", "Enable startup splash screen"))
                        .put("splashDurationMs", prop("integer", "Splash duration in ms (0..30000)"))
                        .put("splashTitle", prop("string", "Optional splash title override"))
                        .put("splashSubtitle", prop("string", "Optional splash subtitle override"))
                        .put("showClock", prop("boolean", "Show clock in top header"))
                        .put("watermarkText", prop("string", "Optional watermark override"))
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
                        .put("otlpHostHeader", prop("string", "Optional HTTP Host header"))
                        .put("otlpIntervalSec", prop("integer", "Push interval seconds (15..3600)"))
                        .put("otlpConnectTimeoutMs", prop("integer", "OTLP HTTP connect timeout ms (1000..60000)"))
                        .put("otlpReadTimeoutMs", prop("integer", "OTLP HTTP read timeout ms (2000..120000)"))
                        .put("otlpMaxBackoffSec", prop("integer", "OTLP max backoff seconds (30..3600)"))
                        .put("observabilityEnabled", prop("boolean", "Master switch for direct OTLP log export"))
                        .put("otlpLogsEnabled", prop("boolean", "Enable direct OTLP/HTTP JSON log export"))
                        .put("otlpLogsEndpoint", prop("string", "OTLP/HTTP JSON logs endpoint"))
                        .put("otlpLogsStream", prop("string", "OpenObserve stream-name header for logs"))
                        .put("otlpLogsQueueCapacity", prop("integer", "Log export queue capacity (16..4096)"))
                        .put("otlpLogsBatchSize", prop("integer", "Log batch size (1..200)"))
                        .put("otlpLogsFlushIntervalMs", prop("integer", "Log flush interval ms (100..60000)"))
                        .put("otlpLogsMaxRetries", prop("integer", "Log export retries per batch (0..5)"))
                        .put("autoUpdateEnabled", prop("boolean", "Enable periodic GitHub Releases update checks"))
                        .put("autoUpdateAutoInstall", prop("boolean", "Auto-trigger install prompt when foregrounded"))
                        .put("autoUpdateCheckIntervalHours", prop("integer", "Update check interval hours (1..168)"))
                        .put("autoUpdateRepo", prop("string", "GitHub owner/repo slug for self-updates"))
                        .put("updateApiBaseUrl", prop("string", "HTTPS GitHub Releases API base URL"))
                        .put("updateConnectTimeoutMs", prop("integer", "Update checker connect timeout ms (1000..60000)"))
                        .put("updateReadTimeoutMs", prop("integer", "Update checker read timeout ms (2000..120000)"))
                        .put("updateMaxRedirects", prop("integer", "Max update checker redirects (0..15)"))
                        .put("maxAssetUploadBytes", prop("integer", "Max media/asset bytes (65536..33554432)"))
                        .put("maxPluginUploadBytes", prop("integer", "Max .dex/.jar plugin bytes (32768..8388608)"))
                        .put("maxApps", prop("integer", "Max non-pinned apps in grid (12..500)"))
                        .put("maxPins", prop("integer", "Max pinned apps on shelf (1..20)"))
                        .put("maxHidden", prop("integer", "Max hidden apps list size (10..500)"))
                        .put("mediaMaxWidth", prop("integer", "Max decoded wallpaper/splash width px (320..3840)"))
                        .put("mediaMaxHeight", prop("integer", "Max decoded wallpaper/splash height px (180..2160)"))
                        .put("allowLocalDexPlugins", prop("boolean", "Opt-in flag to upload & run .dex/.jar SplashPlugin files")),
                        null), false, false, true));
        tools.put(tool("show_tv_notification", "Display a non-intrusive TV notification banner on screen.",
                objSchema(new JSONObject()
                        .put("title", prop("string", "Short notification title"))
                        .put("message", prop("string", "Notification body message"))
                        .put("durationMs", prop("integer", "Display duration in ms (1000..15000)")),
                        new String[]{"message"}), false, false, false));
        tools.put(tool("get_device_status", "Get Mi Box 4 hardware status, CPU, RAM, /data storage, network I/O, uptime, and telemetry status.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("get_permissions_status", "Check whether all required & recommended Android TV permissions and capabilities are granted.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("return_home", "Return to RJ Super Launcher home screen and refresh installed apps.",
                objSchema(new JSONObject(), null), false, false, true));
    }

    private static void addUpdateAndTelemetryTools(JSONArray tools) throws JSONException {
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
        tools.put(tool("configure_managed_app_updates", "Set the list of Android apps tracked for GitHub Releases updates.",
                objSchema(new JSONObject()
                        .put("managedApps", arrayProp("Array of managed GitHub app specs", "object")),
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
    }

    private static void addThemeAndAssetTools(JSONArray tools) throws JSONException {
        tools.put(tool("list_themes", "List all built-in and custom device-folder themes, active theme tokens, and theme folder paths.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("get_theme_schema", "Inspect current active theme tokens plus every editable color, layout, backdrop, branding, and splash option before editing themes.",
                objSchema(new JSONObject(), null), true, false, true));
        tools.put(tool("edit_current_theme", "Live-edit the current theme (deep-merges colors/layout/backdrop/branding/splash with instant TV hot-reload).",
                objSchema(new JSONObject()
                        .put("theme", prop("string", "Optional base theme ID to switch to first"))
                        .put("colors", prop("object", "Partial hex color token edits"))
                        .put("layout", prop("object", "Partial layout edits"))
                        .put("backdrop", prop("object", "Partial backdrop edits (style, showHearts, image, imageOpacity, imageScaleType)"))
                        .put("branding", prop("object", "Partial branding edits (headerTitle, appsTitle, settingsTitle, watermarkText, badgeIcon)"))
                        .put("splash", prop("object", "Partial splash edits (enabled, style, title, subtitle, media, pluginDex, pluginClass, pluginSha256)"))
                        .put("resetOverrides", prop("boolean", "Clear existing live overrides first"))
                        .put("saveAs", prop("string", "Optional slug ID to persist as a new custom folder theme"))
                        .put("name", prop("string", "Display name when saveAs is set"))
                        .put("description", prop("string", "Description when saveAs is set")),
                        null), false, false, true));
        tools.put(tool("set_theme", "Switch active theme by ID and/or apply live Design System token overrides (hot-reloads TV immediately).",
                objSchema(new JSONObject()
                        .put("theme", prop("string", "Theme ID"))
                        .put("themeOverrides", prop("object", "Optional partial token overrides")),
                        null), false, false, true));
        tools.put(tool("upsert_custom_theme", "Create or update a custom JSON theme in the device themes/ folder with optional extends inheritance and live hot-reload.",
                objSchema(new JSONObject()
                        .put("id", prop("string", "Lowercase slug theme ID"))
                        .put("name", prop("string", "Display name"))
                        .put("description", prop("string", "Short description"))
                        .put("extends", prop("string", "Parent theme ID"))
                        .put("colors", prop("object", "Hex color token overrides"))
                        .put("layout", prop("object", "Shape/layout tokens"))
                        .put("backdrop", prop("object", "Backdrop tokens"))
                        .put("activate", prop("boolean", "Immediately switch to and hot-reload this theme (default: true)")),
                        new String[]{"id"}), false, false, true));
        tools.put(tool("delete_custom_theme", "Delete a custom theme JSON file from the device themes/ folder.",
                objSchema(new JSONObject().put("id", prop("string", "Custom theme ID to delete")),
                        new String[]{"id"}), false, true, false));
        tools.put(tool("reload_themes", "Rescan the device themes/ folder and hot-reload the active theme on TV.",
                objSchema(new JSONObject(), null), false, false, true));
        tools.put(tool("list_theme_assets", "List files and subfolders inside the device themes/ folder (optional dir parameter) with sizes, timestamps, content types, and HTTP download URLs.",
                objSchema(new JSONObject()
                        .put("dir", prop("string", "Optional relative subfolder inside themes/ (e.g. wallpapers, splash, plugins)")),
                        null), true, false, true));
        tools.put(tool("delete_theme_asset", "Delete a wallpaper, GIF, JSON, or plugin file from the device themes/ folder.",
                objSchema(new JSONObject()
                        .put("path", prop("string", "Relative file path inside themes/")),
                        new String[]{"path"}), false, true, false));
    }

    private static JSONObject tool(
            String name, String description, JSONObject inputSchema,
            boolean readOnly, boolean destructive, boolean idempotent) throws JSONException {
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

    private static JSONObject arrayProp(String desc, String itemType) throws JSONException {
        return new JSONObject()
                .put("type", "array")
                .put("items", new JSONObject().put("type", itemType))
                .put("description", desc);
    }

    private static JSONObject resource(String uri, String name, String desc) throws JSONException {
        return new JSONObject()
                .put("uri", uri)
                .put("name", name)
                .put("description", desc)
                .put("mimeType", "application/json");
    }
}
