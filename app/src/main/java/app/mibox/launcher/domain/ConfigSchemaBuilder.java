package app.mibox.launcher.domain;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

import app.mibox.launcher.config.LauncherConfig;

/**
 * Pure-JVM discovery schema builder listing every live-configurable setting
 * with its type, min/max bounds, default, current value, and description.
 */
final class ConfigSchemaBuilder {

    private ConfigSchemaBuilder() {}

    static JSONObject build(LauncherConfig c) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("current", c.toPublicJson());

        JSONObject fields = new JSONObject();
        fields.put("apiPort", intField(c.apiPort, 8788, 1024, 65535, "Embedded LAN HTTP/MCP port (restarts HTTP server live)"));
        fields.put("httpSocketTimeoutMs", intField(c.httpSocketTimeoutMs, LauncherConfig.DEFAULT_HTTP_SOCKET_TIMEOUT_MS, 1000, 120000, "HTTP server socket timeout in ms"));
        fields.put("httpWorkerThreads", intField(c.httpWorkerThreads, LauncherConfig.DEFAULT_HTTP_WORKER_THREADS, 1, 16, "HTTP server worker pool thread count"));
        fields.put("httpMaxQueue", intField(c.httpMaxQueue, LauncherConfig.DEFAULT_HTTP_MAX_QUEUE, 4, 128, "HTTP server pending request queue capacity"));
        fields.put("httpMaxBodyBytes", intField(c.httpMaxBodyBytes, LauncherConfig.DEFAULT_HTTP_MAX_BODY_BYTES, 16 * 1024, 4 * 1024 * 1024, "Max JSON/text request body size in bytes"));
        fields.put("apkMaxBytes", longField(c.apkMaxBytes, LauncherConfig.DEFAULT_APK_MAX_BYTES, 1024L * 1024L, 500L * 1024L * 1024L, "Max downloadable APK size in bytes"));
        fields.put("apkConnectTimeoutMs", intField(c.apkConnectTimeoutMs, LauncherConfig.DEFAULT_APK_CONNECT_TIMEOUT_MS, 1000, 60000, "APK download TCP connect timeout in ms"));
        fields.put("apkReadTimeoutMs", intField(c.apkReadTimeoutMs, LauncherConfig.DEFAULT_APK_READ_TIMEOUT_MS, 2000, 300000, "APK download socket read timeout in ms"));
        fields.put("apkMaxRedirects", intField(c.apkMaxRedirects, LauncherConfig.DEFAULT_APK_MAX_REDIRECTS, 0, 15, "Max HTTP redirects followed during APK download"));
        fields.put("autoUpdateEnabled", boolField(c.autoUpdateEnabled, true, "Enable periodic GitHub Releases update checks"));
        fields.put("autoUpdateAutoInstall", boolField(c.autoUpdateAutoInstall, false, "Auto-trigger install prompt when foregrounded"));
        fields.put("autoUpdateRepo", strField(c.autoUpdateRepo, LauncherConfig.DEFAULT_UPDATE_REPO, "GitHub owner/repo slug for launcher self-updates"));
        fields.put("autoUpdateCheckIntervalHours", intField(c.autoUpdateCheckIntervalHours, 6, 1, 168, "Update check interval in hours"));
        fields.put("updateApiBaseUrl", strField(c.updateApiBaseUrl, LauncherConfig.DEFAULT_UPDATE_API_BASE_URL, "HTTPS GitHub Releases API base URL"));
        fields.put("updateConnectTimeoutMs", intField(c.updateConnectTimeoutMs, LauncherConfig.DEFAULT_UPDATE_CONNECT_TIMEOUT_MS, 1000, 60000, "Update checker HTTP connect timeout in ms"));
        fields.put("updateReadTimeoutMs", intField(c.updateReadTimeoutMs, LauncherConfig.DEFAULT_UPDATE_READ_TIMEOUT_MS, 2000, 120000, "Update checker HTTP read timeout in ms"));
        fields.put("updateMaxRedirects", intField(c.updateMaxRedirects, LauncherConfig.DEFAULT_UPDATE_MAX_REDIRECTS, 0, 15, "Max HTTP redirects followed during release checks"));
        fields.put("otlpEnabled", boolField(c.otlpEnabled, true, "Enable OpenObserve OTLP hostmetrics reporter"));
        fields.put("otlpEndpoint", strField(c.otlpEndpoint, "", "OpenObserve OTLP HTTP metrics URL"));
        fields.put("otlpHostHeader", strField(c.otlpHostHeader, "observe.home.arpa", "Optional HTTP Host header for OTLP pushes"));
        fields.put("otlpIntervalSec", intField(c.otlpIntervalSec, 60, 15, 3600, "OTLP telemetry push interval in seconds"));
        fields.put("otlpConnectTimeoutMs", intField(c.otlpConnectTimeoutMs, LauncherConfig.DEFAULT_OTLP_CONNECT_TIMEOUT_MS, 1000, 60000, "OTLP HTTP connect timeout in ms"));
        fields.put("otlpReadTimeoutMs", intField(c.otlpReadTimeoutMs, LauncherConfig.DEFAULT_OTLP_READ_TIMEOUT_MS, 2000, 120000, "OTLP HTTP read timeout in ms"));
        fields.put("otlpMaxBackoffSec", intField(c.otlpMaxBackoffSec, LauncherConfig.DEFAULT_OTLP_MAX_BACKOFF_SEC, 30, 3600, "Max exponential backoff delay in seconds on OTLP errors"));
        fields.put("observabilityEnabled", boolField(c.observabilityEnabled, false, "Master switch for direct OTLP log export (false = no network calls)"));
        fields.put("otlpLogsEnabled", boolField(c.otlpLogsEnabled, false, "Enable direct OTLP/HTTP JSON log export to OpenObserve"));
        fields.put("otlpLogsEndpoint", strField(c.otlpLogsEndpoint, LauncherConfig.DEFAULT_OTLP_LOGS_ENDPOINT, "OTLP/HTTP JSON logs endpoint (empty derives from otlpEndpoint or default)"));
        fields.put("otlpLogsStream", strField(c.otlpLogsStream, LauncherConfig.DEFAULT_OTLP_LOGS_STREAM, "OpenObserve stream-name header for OTLP logs"));
        fields.put("otlpLogsQueueCapacity", intField(c.otlpLogsQueueCapacity, LauncherConfig.DEFAULT_OTLP_LOGS_QUEUE_CAPACITY, 16, 4096, "Bounded non-blocking log export queue capacity"));
        fields.put("otlpLogsBatchSize", intField(c.otlpLogsBatchSize, LauncherConfig.DEFAULT_OTLP_LOGS_BATCH_SIZE, 1, 200, "Max log records per OTLP export request"));
        fields.put("otlpLogsFlushIntervalMs", intField(c.otlpLogsFlushIntervalMs, LauncherConfig.DEFAULT_OTLP_LOGS_FLUSH_INTERVAL_MS, 100, 60000, "Max wait in ms before flushing queued logs"));
        fields.put("otlpLogsMaxRetries", intField(c.otlpLogsMaxRetries, LauncherConfig.DEFAULT_OTLP_LOGS_MAX_RETRIES, 0, 5, "Retries per failed OTLP log batch before dropping"));
        fields.put("maxAssetUploadBytes", intField(c.maxAssetUploadBytes, LauncherConfig.DEFAULT_MAX_ASSET_UPLOAD_BYTES, 64 * 1024, 32 * 1024 * 1024, "Max wallpaper/GIF/file upload & download size in bytes"));
        fields.put("maxPluginUploadBytes", intField(c.maxPluginUploadBytes, LauncherConfig.DEFAULT_MAX_PLUGIN_UPLOAD_BYTES, 32 * 1024, 8 * 1024 * 1024, "Max .dex/.jar splash plugin size in bytes"));
        fields.put("allowLocalDexPlugins", boolField(c.allowLocalDexPlugins, false, "Opt-in flag to allow uploading & running .dex/.jar SplashPlugin files"));
        fields.put("maxApps", intField(c.maxApps, LauncherConfig.DEFAULT_MAX_APPS, 12, 500, "Maximum non-pinned apps displayed in All Apps grid"));
        fields.put("maxPins", intField(c.maxPins, LauncherConfig.DEFAULT_MAX_PINS, 1, 20, "Maximum pinned favorite apps on Home shelf"));
        fields.put("maxHidden", intField(c.maxHidden, LauncherConfig.DEFAULT_MAX_HIDDEN, 10, 500, "Maximum hidden apps list size"));
        fields.put("mediaMaxWidth", intField(c.mediaMaxWidth, LauncherConfig.DEFAULT_MEDIA_MAX_WIDTH, 320, 3840, "Max decoded width (px) for custom wallpapers & splash media"));
        fields.put("mediaMaxHeight", intField(c.mediaMaxHeight, LauncherConfig.DEFAULT_MEDIA_MAX_HEIGHT, 180, 2160, "Max decoded height (px) for custom wallpapers & splash media"));
        fields.put("theme", strField(c.theme, LauncherConfig.THEME_NAVY, "Active built-in or custom folder theme ID"));
        fields.put("splashEnabled", boolField(c.splashEnabled, true, "Enable startup splash screen"));
        fields.put("splashDurationMs", intField(c.splashDurationMs, 10000, 0, 30000, "Startup splash duration in ms"));
        fields.put("showClock", boolField(c.showClock, true, "Show top-right clock on TV home"));
        fields.put("headerTitle", strField(c.headerTitle, "", "Optional header title override (empty uses active theme)"));
        fields.put("appsTitle", strField(c.appsTitle, "", "Optional All Apps heading override"));
        fields.put("settingsTitle", strField(c.settingsTitle, "", "Optional Settings modal title override"));
        fields.put("watermarkText", strField(c.watermarkText, "", "Optional watermark override"));
        fields.put("splashTitle", strField(c.splashTitle, "", "Optional splash title override"));
        fields.put("splashSubtitle", strField(c.splashSubtitle, "", "Optional splash subtitle override"));
        fields.put("shelfScale", new JSONObject().put("type", "number").put("min", 0.8).put("max", 1.25)
                .put("default", 1.0).put("current", c.shelfScale).put("description", "Featured shelf scale factor"));
        fields.put("logLevel", new JSONObject().put("type", "string")
                .put("enum", new JSONArray(Arrays.asList("silent", "error", "warn", "info", "debug", "trace")))
                .put("default", "info").put("current", c.logLevel).put("description", "Runtime structured log level"));

        root.put("fields", fields);
        root.put("updateEndpoint", "PUT /api/v1/ui/config");
        root.put("mcpTool", "update_ui_config");
        return root;
    }

    private static JSONObject intField(int cur, int def, int min, int max, String desc) throws JSONException {
        return new JSONObject().put("type", "integer").put("min", min).put("max", max)
                .put("default", def).put("current", cur).put("description", desc);
    }

    private static JSONObject longField(long cur, long def, long min, long max, String desc) throws JSONException {
        return new JSONObject().put("type", "integer").put("min", min).put("max", max)
                .put("default", def).put("current", cur).put("description", desc);
    }

    private static JSONObject boolField(boolean cur, boolean def, String desc) throws JSONException {
        return new JSONObject().put("type", "boolean").put("default", def).put("current", cur).put("description", desc);
    }

    private static JSONObject strField(String cur, String def, String desc) throws JSONException {
        return new JSONObject().put("type", "string").put("default", def).put("current", cur).put("description", desc);
    }
}
