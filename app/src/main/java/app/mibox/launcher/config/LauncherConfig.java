package app.mibox.launcher.config;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.theme.ThemeTokens;

/**
 * Immutable runtime configuration for RJ Super Launcher:
 * embedded LAN API/MCP server, OpenObserve OTLP hostmetrics reporter, updater, file limits, and UI preferences.
 * Builder lives in {@link LauncherConfigBuilder}; JSON codec lives in {@link LauncherConfigCodec}.
 */
public final class LauncherConfig {

    public static final String THEME_NAVY = "navy";
    public static final String THEME_MIDNIGHT = "midnight";
    public static final String THEME_AURORA = "aurora";
    public static final List<String> VALID_THEMES = Collections.unmodifiableList(
            Arrays.asList(THEME_NAVY, THEME_MIDNIGHT, THEME_AURORA));
    public static final List<String> DEFAULT_PINS = Collections.unmodifiableList(
            Arrays.asList("com.stremio.one", "org.smarttube.stable", "app.tiviate"));

    public static final String DEFAULT_UPDATE_REPO = "rodvieirasilva/rj-launcher";
    public static final String DEFAULT_UPDATE_API_BASE_URL = "https://api.github.com";

    public static final int DEFAULT_HTTP_SOCKET_TIMEOUT_MS = 10000;
    public static final int DEFAULT_HTTP_WORKER_THREADS = 4;
    public static final int DEFAULT_HTTP_MAX_QUEUE = 16;
    public static final int DEFAULT_HTTP_MAX_BODY_BYTES = 256 * 1024;

    public static final long DEFAULT_APK_MAX_BYTES = 150L * 1024L * 1024L;
    public static final int DEFAULT_APK_CONNECT_TIMEOUT_MS = 10000;
    public static final int DEFAULT_APK_READ_TIMEOUT_MS = 30000;
    public static final int DEFAULT_APK_MAX_REDIRECTS = 5;

    public static final int DEFAULT_UPDATE_CONNECT_TIMEOUT_MS = 8000;
    public static final int DEFAULT_UPDATE_READ_TIMEOUT_MS = 10000;
    public static final int DEFAULT_UPDATE_MAX_REDIRECTS = 5;

    public static final int DEFAULT_OTLP_CONNECT_TIMEOUT_MS = 8000;
    public static final int DEFAULT_OTLP_READ_TIMEOUT_MS = 10000;
    public static final int DEFAULT_OTLP_MAX_BACKOFF_SEC = 300;

    public static final String DEFAULT_OTLP_LOGS_ENDPOINT =
            "http://observe.home.arpa/api/default/v1/logs";
    public static final String DEFAULT_OTLP_LOGS_STREAM = "homelab_logs";
    public static final int DEFAULT_OTLP_LOGS_QUEUE_CAPACITY = 512;
    public static final int DEFAULT_OTLP_LOGS_BATCH_SIZE = 20;
    public static final int DEFAULT_OTLP_LOGS_FLUSH_INTERVAL_MS = 2000;
    public static final int DEFAULT_OTLP_LOGS_MAX_RETRIES = 2;

    public static final int DEFAULT_MAX_ASSET_UPLOAD_BYTES = 8 * 1024 * 1024;
    public static final int DEFAULT_MAX_PLUGIN_UPLOAD_BYTES = 2 * 1024 * 1024;
    public static final int DEFAULT_MAX_APPS = 120;
    public static final int DEFAULT_MAX_PINS = 8;
    public static final int DEFAULT_MAX_HIDDEN = 200;
    public static final int DEFAULT_MEDIA_MAX_WIDTH = 1920;
    public static final int DEFAULT_MEDIA_MAX_HEIGHT = 1080;

    public final int apiPort, httpSocketTimeoutMs, httpWorkerThreads, httpMaxQueue, httpMaxBodyBytes;
    public final String apiToken;
    public final boolean apiEnabled;

    public final boolean otlpEnabled;
    public final String otlpEndpoint, otlpHostHeader, otlpUser, otlpPassword, hostName, environment;
    public final int otlpIntervalSec, otlpConnectTimeoutMs, otlpReadTimeoutMs, otlpMaxBackoffSec;

    public final boolean observabilityEnabled, otlpLogsEnabled;
    public final String otlpLogsEndpoint, otlpLogsStream;
    public final int otlpLogsQueueCapacity, otlpLogsBatchSize, otlpLogsFlushIntervalMs, otlpLogsMaxRetries;

    public final boolean autoUpdateEnabled, autoUpdateAutoInstall;
    public final String autoUpdateRepo, updateApiBaseUrl;
    public final int autoUpdateCheckIntervalHours, updateConnectTimeoutMs, updateReadTimeoutMs, updateMaxRedirects;

    public final long apkMaxBytes;
    public final int apkConnectTimeoutMs, apkReadTimeoutMs, apkMaxRedirects;

    public final int maxAssetUploadBytes, maxPluginUploadBytes, maxApps, maxPins, maxHidden;
    public final int mediaMaxWidth, mediaMaxHeight;

    public final String theme, themeOverridesJson, splashTitle, splashSubtitle;
    public final String headerTitle, appsTitle, settingsTitle, watermarkText, logLevel;
    public final boolean allowLocalDexPlugins, splashEnabled, showClock;
    public final int splashDurationMs;
    public final float shelfScale;

    public final List<String> pinnedPackages;
    public final List<String> hiddenPackages;
    public final List<ManagedAppSpec> managedApps;

    LauncherConfig(LauncherConfigBuilder b) {
        this.apiPort = clamp(b.apiPort, 1024, 65535);
        this.apiToken = nonNull(b.apiToken);
        this.apiEnabled = b.apiEnabled;
        this.httpSocketTimeoutMs = clamp(b.httpSocketTimeoutMs, 1000, 120000);
        this.httpWorkerThreads = clamp(b.httpWorkerThreads, 1, 16);
        this.httpMaxQueue = clamp(b.httpMaxQueue, 4, 128);
        this.httpMaxBodyBytes = clamp(b.httpMaxBodyBytes, 16 * 1024, 4 * 1024 * 1024);

        this.otlpEnabled = b.otlpEnabled;
        this.otlpEndpoint = nonNull(b.otlpEndpoint);
        this.otlpHostHeader = nonNull(b.otlpHostHeader);
        this.otlpUser = nonNull(b.otlpUser);
        this.otlpPassword = nonNull(b.otlpPassword);
        this.hostName = b.hostName == null || b.hostName.trim().isEmpty() ? "mibox4" : b.hostName.trim();
        this.environment = b.environment == null || b.environment.trim().isEmpty() ? "homelab" : b.environment.trim();
        this.otlpIntervalSec = clamp(b.otlpIntervalSec, 15, 3600);
        this.otlpConnectTimeoutMs = clamp(b.otlpConnectTimeoutMs, 1000, 60000);
        this.otlpReadTimeoutMs = clamp(b.otlpReadTimeoutMs, 2000, 120000);
        this.otlpMaxBackoffSec = clamp(b.otlpMaxBackoffSec, 30, 3600);

        this.observabilityEnabled = b.observabilityEnabled;
        this.otlpLogsEnabled = b.otlpLogsEnabled;
        this.otlpLogsEndpoint = nonNull(b.otlpLogsEndpoint);
        this.otlpLogsStream = b.otlpLogsStream == null || b.otlpLogsStream.trim().isEmpty()
                ? DEFAULT_OTLP_LOGS_STREAM : b.otlpLogsStream.trim();
        this.otlpLogsQueueCapacity = clamp(b.otlpLogsQueueCapacity, 16, 4096);
        this.otlpLogsBatchSize = clamp(b.otlpLogsBatchSize, 1, 200);
        this.otlpLogsFlushIntervalMs = clamp(b.otlpLogsFlushIntervalMs, 100, 60000);
        this.otlpLogsMaxRetries = clamp(b.otlpLogsMaxRetries, 0, 5);

        this.autoUpdateEnabled = b.autoUpdateEnabled;
        this.autoUpdateAutoInstall = b.autoUpdateAutoInstall;
        this.autoUpdateRepo = b.autoUpdateRepo == null || b.autoUpdateRepo.trim().isEmpty()
                ? DEFAULT_UPDATE_REPO : b.autoUpdateRepo.trim();
        this.autoUpdateCheckIntervalHours = clamp(b.autoUpdateCheckIntervalHours, 1, 168);
        this.updateApiBaseUrl = b.updateApiBaseUrl == null || b.updateApiBaseUrl.trim().isEmpty()
                ? DEFAULT_UPDATE_API_BASE_URL : b.updateApiBaseUrl.trim();
        this.updateConnectTimeoutMs = clamp(b.updateConnectTimeoutMs, 1000, 60000);
        this.updateReadTimeoutMs = clamp(b.updateReadTimeoutMs, 2000, 120000);
        this.updateMaxRedirects = clamp(b.updateMaxRedirects, 0, 15);

        this.apkMaxBytes = clampLong(b.apkMaxBytes, 1024L * 1024L, 500L * 1024L * 1024L);
        this.apkConnectTimeoutMs = clamp(b.apkConnectTimeoutMs, 1000, 60000);
        this.apkReadTimeoutMs = clamp(b.apkReadTimeoutMs, 2000, 300000);
        this.apkMaxRedirects = clamp(b.apkMaxRedirects, 0, 15);

        this.maxAssetUploadBytes = clamp(b.maxAssetUploadBytes, 64 * 1024, 32 * 1024 * 1024);
        this.maxPluginUploadBytes = clamp(b.maxPluginUploadBytes, 32 * 1024, 8 * 1024 * 1024);
        this.maxApps = clamp(b.maxApps, 12, 500);
        this.maxPins = clamp(b.maxPins, 1, 20);
        this.maxHidden = clamp(b.maxHidden, 10, 500);
        this.mediaMaxWidth = clamp(b.mediaMaxWidth, 320, 3840);
        this.mediaMaxHeight = clamp(b.mediaMaxHeight, 180, 2160);

        String normalizedTheme = b.theme != null ? b.theme.trim().toLowerCase(Locale.US) : THEME_NAVY;
        this.theme = ThemeTokens.isValidId(normalizedTheme) ? normalizedTheme : THEME_NAVY;
        this.themeOverridesJson = nonNull(b.themeOverridesJson);
        this.allowLocalDexPlugins = b.allowLocalDexPlugins;
        this.splashEnabled = b.splashEnabled;
        this.splashDurationMs = clamp(b.splashDurationMs, 0, 30000);
        this.splashTitle = nonNull(b.splashTitle);
        this.splashSubtitle = nonNull(b.splashSubtitle);
        this.showClock = b.showClock;
        this.headerTitle = nonNull(b.headerTitle);
        this.appsTitle = nonNull(b.appsTitle);
        this.settingsTitle = nonNull(b.settingsTitle);
        this.watermarkText = nonNull(b.watermarkText);
        this.shelfScale = Math.max(0.8f, Math.min(1.25f, b.shelfScale));
        this.logLevel = b.logLevel == null || b.logLevel.trim().isEmpty() ? "info" : b.logLevel.trim();

        this.pinnedPackages = Collections.unmodifiableList(new ArrayList<>(b.pinnedPackages));
        this.hiddenPackages = Collections.unmodifiableList(new ArrayList<>(b.hiddenPackages));
        this.managedApps = Collections.unmodifiableList(new ArrayList<>(b.managedApps));
    }

    public static LauncherConfigBuilder builder() { return new LauncherConfigBuilder(); }
    public LauncherConfigBuilder toBuilder() { return new LauncherConfigBuilder(this); }
    public boolean hasApiAuth() { return !apiToken.isEmpty(); }
    public boolean hasOtlpCredentials() { return !otlpUser.isEmpty() && !otlpPassword.isEmpty(); }
    public boolean canPushOtlp() { return otlpEnabled && !otlpEndpoint.isEmpty(); }

    /** OTLP/HTTP logs endpoint: explicit value, else derived from the metrics endpoint, else default. */
    public String resolvedOtlpLogsEndpoint() {
        if (!otlpLogsEndpoint.isEmpty()) return otlpLogsEndpoint;
        if (!otlpEndpoint.isEmpty()) {
            int idx = otlpEndpoint.indexOf("/v1/metrics");
            if (idx >= 0) return otlpEndpoint.substring(0, idx) + "/v1/logs";
        }
        return DEFAULT_OTLP_LOGS_ENDPOINT;
    }

    public String resolvedOtlpLogsStream() {
        return otlpLogsStream.isEmpty() ? DEFAULT_OTLP_LOGS_STREAM : otlpLogsStream;
    }

    /** Direct OTLP log shipping is enabled only when the master switch and logs switch are both on. */
    public boolean canShipOtlpLogs() {
        return observabilityEnabled && otlpLogsEnabled && !resolvedOtlpLogsEndpoint().isEmpty();
    }

    public JSONObject parsedThemeOverrides() {
        if (themeOverridesJson.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(themeOverridesJson);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public JSONObject toPublicJson() throws JSONException { return LauncherConfigCodec.toPublicJson(this); }
    public JSONObject toStorageJson() throws JSONException { return LauncherConfigCodec.toStorageJson(this); }
    public static LauncherConfig fromStorageJson(JSONObject o, LauncherConfig defaults) {
        return LauncherConfigCodec.fromStorageJson(o, defaults);
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
    private static long clampLong(long value, long min, long max) { return Math.max(min, Math.min(max, value)); }
    private static String nonNull(String s) { return s == null ? "" : s.trim(); }
}
