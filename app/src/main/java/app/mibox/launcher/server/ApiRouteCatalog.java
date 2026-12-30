package app.mibox.launcher.server;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Declarative REST & MCP route metadata catalog driving auto-generated OpenAPI 3.1
 * on {@code GET /openapi.json}.
 */
final class ApiRouteCatalog {

    private ApiRouteCatalog() {}

    static List<OpenApiGenerator.EndpointSpec> build() {
        List<OpenApiGenerator.EndpointSpec> list = new ArrayList<>();
        try {
            addOperationalRoutes(list);
            addAppRoutes(list);
            addUiRoutes(list);
            addThemeRoutes(list);
            addTelemetryAndUpdateRoutes(list);
        } catch (JSONException ignored) {
            // static schema definitions cannot fail
        }
        return list;
    }

    private static void addOperationalRoutes(List<OpenApiGenerator.EndpointSpec> list) throws JSONException {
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
    }

    private static void addAppRoutes(List<OpenApiGenerator.EndpointSpec> list) throws JSONException {
        list.add(authed("GET", "/api/v1/device", "getDevice", "Device", "Device hardware, CPU, RAM, storage, network, and telemetry snapshot", 200, null, null));
        list.add(authed("GET", "/api/v1/device/permissions", "getPermissions", "Device", "Check all required & recommended Android TV permissions and capabilities", 200, null, null));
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
    }

    private static void addUiRoutes(List<OpenApiGenerator.EndpointSpec> list) throws JSONException {
        list.add(authed("GET", "/api/v1/ui/state", "getUiState", "UI", "Get pins, hidden apps, theme, config, and telemetry status", 200, null, null));
        list.add(authed("GET", "/api/v1/ui/config", "getConfig", "UI", "Get current redacted runtime configuration", 200, null, null));
        list.add(authed("GET", "/api/v1/ui/config/schema", "getConfigSchema", "UI", "Discover all live-configurable settings with bounds, defaults, and current values", 200, null, null));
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
        list.add(authed("PUT", "/api/v1/ui/config", "updateConfig", "UI", "Patch any UI, theme, splash, server, downloader, updater, OTLP, or asset limit setting (live-reloads immediately)", 200,
                OpenApiGenerator.objectSchema(new JSONObject()
                        .put("theme", OpenApiGenerator.prop("string", "Built-in or custom folder theme ID"))
                        .put("themeOverrides", OpenApiGenerator.prop("object", "Live partial token overrides"))
                        .put("allowLocalDexPlugins", OpenApiGenerator.prop("boolean", "Opt-in flag for .dex/.jar SplashPlugin upload & execution"))
                        .put("apkMaxBytes", OpenApiGenerator.prop("integer", "Max APK download bytes (1 MB..500 MB)"))
                        .put("httpWorkerThreads", OpenApiGenerator.prop("integer", "HTTP server worker threads (1..16)"))
                        .put("maxAssetUploadBytes", OpenApiGenerator.prop("integer", "Max theme asset bytes (64 KB..32 MB)"))),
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
    }

    private static void addThemeRoutes(List<OpenApiGenerator.EndpointSpec> list) throws JSONException {
        list.add(authed("GET", "/api/v1/themes", "listThemes", "Themes", "List all built-in and device-folder themes, resolved tokens, and folder paths", 200, null, null));
        list.add(authed("GET", "/api/v1/themes/schema", "getThemeSchema", "Themes", "AI-friendly theme handbook with current tokens, editable options, assets, and examples", 200, null, null));
        list.add(authed("GET", "/api/v1/themes/current", "getCurrentTheme", "Themes", "Get current active theme ID, live overrides, and resolved tokens", 200, null, null));
        list.add(authed("PATCH", "/api/v1/themes/current", "editCurrentTheme", "Themes", "Live-edit current theme tokens with instant TV hot-reload (supports saveAs and resetOverrides)", 200,
                OpenApiGenerator.objectSchema(new JSONObject()
                        .put("theme", OpenApiGenerator.prop("string", "Optional base theme ID"))
                        .put("colors", OpenApiGenerator.prop("object", "Partial hex color overrides"))
                        .put("layout", OpenApiGenerator.prop("object", "Partial layout overrides"))
                        .put("backdrop", OpenApiGenerator.prop("object", "Partial backdrop overrides (style, image, imageOpacity, imageScaleType)"))
                        .put("branding", OpenApiGenerator.prop("object", "Partial branding overrides (headerTitle, appsTitle, settingsTitle, watermarkText, badgeIcon)"))
                        .put("splash", OpenApiGenerator.prop("object", "Partial splash overrides (style, title, subtitle, media, pluginDex, pluginClass, pluginSha256)"))
                        .put("resetOverrides", OpenApiGenerator.prop("boolean", "Clear live overrides first"))
                        .put("saveAs", OpenApiGenerator.prop("string", "Optional slug ID to persist as folder theme"))),
                null));
        list.add(authed("POST", "/api/v1/themes/current/edit", "editCurrentThemePost", "Themes", "POST alias for PATCH /api/v1/themes/current", 200,
                OpenApiGenerator.objectSchema(new JSONObject()
                        .put("colors", OpenApiGenerator.prop("object", "Partial hex color overrides"))
                        .put("backdrop", OpenApiGenerator.prop("object", "Partial backdrop overrides"))
                        .put("splash", OpenApiGenerator.prop("object", "Partial splash overrides"))),
                null));
        list.add(authed("POST", "/api/v1/themes/reload", "reloadThemes", "Themes", "Rescan device themes/ folders and hot-reload the TV UI", 200, null, null));
        list.add(authed("GET", "/api/v1/themes/assets", "listThemeAssets", "Themes", "List files and subfolders in device themes/ folder (supports optional ?dir=subfolder)", 200, null, null));
        list.add(authed("GET", "/api/v1/themes/assets/{path}", "getThemeAssetOrFolder", "Themes", "Download a raw file (PNG/JPG/WebP/GIF/JSON/DEX/JAR) or list a subfolder inside device themes/", 200, null, "path"));
        list.add(authed("PUT", "/api/v1/themes/assets/{path}", "uploadThemeAsset", "Themes", "Save a wallpaper/GIF/JSON file or opt-in .dex/.jar SplashPlugin over HTTP & hot-reload TV", 200, null, "path"));
        list.add(authed("DELETE", "/api/v1/themes/assets/{path}", "deleteThemeAsset", "Themes", "Delete a file from the device themes/ folder & hot-reload TV", 200, null, "path"));
        list.add(authed("GET", "/api/v1/themes/{id}", "getTheme", "Themes", "Get full design tokens for a theme", 200, null, "id"));
        list.add(authed("PUT", "/api/v1/themes/{id}", "upsertCustomTheme", "Themes", "Create or update a custom JSON theme in the device folder", 200,
                OpenApiGenerator.objectSchema(new JSONObject()
                        .put("name", OpenApiGenerator.prop("string", "Display name"))
                        .put("extends", OpenApiGenerator.prop("string", "Parent theme ID"))
                        .put("colors", OpenApiGenerator.prop("object", "Semantic hex color tokens"))
                        .put("activate", OpenApiGenerator.prop("boolean", "Switch to and hot-reload immediately"))),
                "id"));
        list.add(authed("DELETE", "/api/v1/themes/{id}", "deleteCustomTheme", "Themes", "Delete a custom theme JSON from the device folder", 200, null, "id"));
    }

    private static void addTelemetryAndUpdateRoutes(List<OpenApiGenerator.EndpointSpec> list) throws JSONException {
        list.add(authed("POST", "/api/v1/telemetry/push", "pushTelemetry", "Telemetry", "Trigger an immediate OpenObserve OTLP hostmetrics push", 200, null, null));
        list.add(authed("GET", "/api/v1/update/status", "getUpdateStatus", "Updates", "Get current GitHub Releases self-update status and SHA-256 metadata", 200, null, null));
        list.add(authed("POST", "/api/v1/update/check", "checkForUpdate", "Updates", "Check GitHub Releases immediately for a newer signed APK", 200, null, null));
        list.add(authed("POST", "/api/v1/update/install", "installUpdate", "Updates", "Download SHA-256 verified latest GitHub Release APK and start self-update", 202,
                OpenApiGenerator.objectSchema(new JSONObject()
                        .put("force", OpenApiGenerator.prop("boolean", "Reinstall even if already up to date"))),
                null));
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
}
