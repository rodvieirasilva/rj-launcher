package app.mibox.launcher.config;

import org.json.JSONArray;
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
 * embedded LAN API/MCP server, OpenObserve OTLP hostmetrics reporter, and UI/shelf preferences.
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

    // Operational defaults (all configurable and live-reloaded via API/MCP)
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

    public static final int DEFAULT_MAX_ASSET_UPLOAD_BYTES = 8 * 1024 * 1024;
    public static final int DEFAULT_MAX_PLUGIN_UPLOAD_BYTES = 2 * 1024 * 1024;
    public static final int DEFAULT_MAX_APPS = 120;
    public static final int DEFAULT_MAX_PINS = 8;
    public static final int DEFAULT_MAX_HIDDEN = 200;
    public static final int DEFAULT_MEDIA_MAX_WIDTH = 1920;
    public static final int DEFAULT_MEDIA_MAX_HEIGHT = 1080;

    public final int apiPort;
    public final String apiToken;
    public final boolean apiEnabled;
    public final int httpSocketTimeoutMs;
    public final int httpWorkerThreads;
    public final int httpMaxQueue;
    public final int httpMaxBodyBytes;

    public final boolean otlpEnabled;
    public final String otlpEndpoint;
    public final String otlpHostHeader;
    public final String otlpUser;
    public final String otlpPassword;
    public final String hostName;
    public final String environment;
    public final int otlpIntervalSec;
    public final int otlpConnectTimeoutMs;
    public final int otlpReadTimeoutMs;
    public final int otlpMaxBackoffSec;

    public final boolean autoUpdateEnabled;
    public final boolean autoUpdateAutoInstall;
    public final String autoUpdateRepo;
    public final int autoUpdateCheckIntervalHours;
    public final String updateApiBaseUrl;
    public final int updateConnectTimeoutMs;
    public final int updateReadTimeoutMs;
    public final int updateMaxRedirects;

    public final long apkMaxBytes;
    public final int apkConnectTimeoutMs;
    public final int apkReadTimeoutMs;
    public final int apkMaxRedirects;

    public final int maxAssetUploadBytes;
    public final int maxPluginUploadBytes;
    public final int maxApps;
    public final int maxPins;
    public final int maxHidden;
    public final int mediaMaxWidth;
    public final int mediaMaxHeight;

    public final String theme;
    public final String themeOverridesJson;
    public final boolean allowLocalDexPlugins;
    public final boolean splashEnabled;
    public final int splashDurationMs;
    public final String splashTitle;
    public final String splashSubtitle;
    public final boolean showClock;
    public final String headerTitle;
    public final String appsTitle;
    public final String settingsTitle;
    public final String watermarkText;
    public final float shelfScale;
    public final String logLevel;

    public final List<String> pinnedPackages;
    public final List<String> hiddenPackages;
    public final List<ManagedAppSpec> managedApps;

    private LauncherConfig(Builder b) {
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

    public static Builder builder() {
        return new Builder();
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    public boolean hasApiAuth() {
        return !apiToken.isEmpty();
    }

    public boolean hasOtlpCredentials() {
        return !otlpUser.isEmpty() && !otlpPassword.isEmpty();
    }

    public boolean canPushOtlp() {
        return otlpEnabled && !otlpEndpoint.isEmpty();
    }

    public JSONObject parsedThemeOverrides() {
        if (themeOverridesJson.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(themeOverridesJson);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** Public/redacted view safe to expose over REST API and MCP (never contains passwords or tokens). */
    public JSONObject toPublicJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("apiEnabled", apiEnabled);
        o.put("apiPort", apiPort);
        o.put("apiAuthEnabled", hasApiAuth());
        o.put("httpSocketTimeoutMs", httpSocketTimeoutMs);
        o.put("httpWorkerThreads", httpWorkerThreads);
        o.put("httpMaxQueue", httpMaxQueue);
        o.put("httpMaxBodyBytes", httpMaxBodyBytes);

        o.put("otlpEnabled", otlpEnabled);
        o.put("otlpEndpoint", otlpEndpoint);
        o.put("otlpHostHeader", otlpHostHeader);
        o.put("otlpAuthConfigured", hasOtlpCredentials());
        o.put("hostName", hostName);
        o.put("environment", environment);
        o.put("otlpIntervalSec", otlpIntervalSec);
        o.put("otlpConnectTimeoutMs", otlpConnectTimeoutMs);
        o.put("otlpReadTimeoutMs", otlpReadTimeoutMs);
        o.put("otlpMaxBackoffSec", otlpMaxBackoffSec);

        o.put("autoUpdateEnabled", autoUpdateEnabled);
        o.put("autoUpdateAutoInstall", autoUpdateAutoInstall);
        o.put("autoUpdateRepo", autoUpdateRepo);
        o.put("autoUpdateCheckIntervalHours", autoUpdateCheckIntervalHours);
        o.put("updateApiBaseUrl", updateApiBaseUrl);
        o.put("updateConnectTimeoutMs", updateConnectTimeoutMs);
        o.put("updateReadTimeoutMs", updateReadTimeoutMs);
        o.put("updateMaxRedirects", updateMaxRedirects);

        o.put("apkMaxBytes", apkMaxBytes);
        o.put("apkConnectTimeoutMs", apkConnectTimeoutMs);
        o.put("apkReadTimeoutMs", apkReadTimeoutMs);
        o.put("apkMaxRedirects", apkMaxRedirects);

        o.put("maxAssetUploadBytes", maxAssetUploadBytes);
        o.put("maxPluginUploadBytes", maxPluginUploadBytes);
        o.put("maxApps", maxApps);
        o.put("maxPins", maxPins);
        o.put("maxHidden", maxHidden);
        o.put("mediaMaxWidth", mediaMaxWidth);
        o.put("mediaMaxHeight", mediaMaxHeight);

        o.put("theme", theme);
        o.put("themeOverrides", parsedThemeOverrides());
        o.put("allowLocalDexPlugins", allowLocalDexPlugins);
        o.put("splashEnabled", splashEnabled);
        o.put("splashDurationMs", splashDurationMs);
        o.put("splashTitle", splashTitle);
        o.put("splashSubtitle", splashSubtitle);
        o.put("showClock", showClock);
        o.put("headerTitle", headerTitle);
        o.put("appsTitle", appsTitle);
        o.put("settingsTitle", settingsTitle);
        o.put("watermarkText", watermarkText);
        o.put("shelfScale", shelfScale);
        o.put("logLevel", logLevel);

        o.put("pins", new JSONArray(pinnedPackages));
        o.put("hidden", new JSONArray(hiddenPackages));
        JSONArray managed = new JSONArray();
        for (ManagedAppSpec spec : managedApps) {
            managed.put(spec.toJson());
        }
        o.put("managedApps", managed);
        return o;
    }

    /** Full serialization for local app-private persistence only. */
    public JSONObject toStorageJson() throws JSONException {
        JSONObject o = toPublicJson();
        o.put("apiToken", apiToken);
        o.put("otlpUser", otlpUser);
        o.put("otlpPassword", otlpPassword);
        return o;
    }

    public static LauncherConfig fromStorageJson(JSONObject o, LauncherConfig defaults) {
        if (o == null) return defaults;
        Builder b = defaults.toBuilder();
        if (o.has("apiEnabled")) b.apiEnabled(o.optBoolean("apiEnabled", defaults.apiEnabled));
        if (o.has("apiPort")) b.apiPort(o.optInt("apiPort", defaults.apiPort));
        if (o.has("apiToken")) b.apiToken(o.optString("apiToken", defaults.apiToken));
        if (o.has("httpSocketTimeoutMs")) b.httpSocketTimeoutMs(o.optInt("httpSocketTimeoutMs", defaults.httpSocketTimeoutMs));
        if (o.has("httpWorkerThreads")) b.httpWorkerThreads(o.optInt("httpWorkerThreads", defaults.httpWorkerThreads));
        if (o.has("httpMaxQueue")) b.httpMaxQueue(o.optInt("httpMaxQueue", defaults.httpMaxQueue));
        if (o.has("httpMaxBodyBytes")) b.httpMaxBodyBytes(o.optInt("httpMaxBodyBytes", defaults.httpMaxBodyBytes));
        if (o.has("otlpEnabled")) b.otlpEnabled(o.optBoolean("otlpEnabled", defaults.otlpEnabled));
        if (o.has("otlpEndpoint")) b.otlpEndpoint(o.optString("otlpEndpoint", defaults.otlpEndpoint));
        if (o.has("otlpHostHeader")) b.otlpHostHeader(o.optString("otlpHostHeader", defaults.otlpHostHeader));
        if (o.has("otlpUser")) b.otlpUser(o.optString("otlpUser", defaults.otlpUser));
        if (o.has("otlpPassword")) b.otlpPassword(o.optString("otlpPassword", defaults.otlpPassword));
        if (o.has("hostName")) b.hostName(o.optString("hostName", defaults.hostName));
        if (o.has("environment")) b.environment(o.optString("environment", defaults.environment));
        if (o.has("otlpIntervalSec")) b.otlpIntervalSec(o.optInt("otlpIntervalSec", defaults.otlpIntervalSec));
        if (o.has("otlpConnectTimeoutMs")) b.otlpConnectTimeoutMs(o.optInt("otlpConnectTimeoutMs", defaults.otlpConnectTimeoutMs));
        if (o.has("otlpReadTimeoutMs")) b.otlpReadTimeoutMs(o.optInt("otlpReadTimeoutMs", defaults.otlpReadTimeoutMs));
        if (o.has("otlpMaxBackoffSec")) b.otlpMaxBackoffSec(o.optInt("otlpMaxBackoffSec", defaults.otlpMaxBackoffSec));
        if (o.has("autoUpdateEnabled")) {
            b.autoUpdateEnabled(o.optBoolean("autoUpdateEnabled", defaults.autoUpdateEnabled));
        }
        if (o.has("autoUpdateAutoInstall")) {
            b.autoUpdateAutoInstall(o.optBoolean("autoUpdateAutoInstall", defaults.autoUpdateAutoInstall));
        }
        if (o.has("autoUpdateRepo")) {
            b.autoUpdateRepo(o.optString("autoUpdateRepo", defaults.autoUpdateRepo));
        }
        if (o.has("autoUpdateCheckIntervalHours")) {
            b.autoUpdateCheckIntervalHours(
                    o.optInt("autoUpdateCheckIntervalHours", defaults.autoUpdateCheckIntervalHours));
        }
        if (o.has("updateApiBaseUrl")) b.updateApiBaseUrl(o.optString("updateApiBaseUrl", defaults.updateApiBaseUrl));
        if (o.has("updateConnectTimeoutMs")) b.updateConnectTimeoutMs(o.optInt("updateConnectTimeoutMs", defaults.updateConnectTimeoutMs));
        if (o.has("updateReadTimeoutMs")) b.updateReadTimeoutMs(o.optInt("updateReadTimeoutMs", defaults.updateReadTimeoutMs));
        if (o.has("updateMaxRedirects")) b.updateMaxRedirects(o.optInt("updateMaxRedirects", defaults.updateMaxRedirects));
        if (o.has("apkMaxBytes")) b.apkMaxBytes(o.optLong("apkMaxBytes", defaults.apkMaxBytes));
        if (o.has("apkConnectTimeoutMs")) b.apkConnectTimeoutMs(o.optInt("apkConnectTimeoutMs", defaults.apkConnectTimeoutMs));
        if (o.has("apkReadTimeoutMs")) b.apkReadTimeoutMs(o.optInt("apkReadTimeoutMs", defaults.apkReadTimeoutMs));
        if (o.has("apkMaxRedirects")) b.apkMaxRedirects(o.optInt("apkMaxRedirects", defaults.apkMaxRedirects));
        if (o.has("maxAssetUploadBytes")) b.maxAssetUploadBytes(o.optInt("maxAssetUploadBytes", defaults.maxAssetUploadBytes));
        if (o.has("maxPluginUploadBytes")) b.maxPluginUploadBytes(o.optInt("maxPluginUploadBytes", defaults.maxPluginUploadBytes));
        if (o.has("maxApps")) b.maxApps(o.optInt("maxApps", defaults.maxApps));
        if (o.has("maxPins")) b.maxPins(o.optInt("maxPins", defaults.maxPins));
        if (o.has("maxHidden")) b.maxHidden(o.optInt("maxHidden", defaults.maxHidden));
        if (o.has("mediaMaxWidth")) b.mediaMaxWidth(o.optInt("mediaMaxWidth", defaults.mediaMaxWidth));
        if (o.has("mediaMaxHeight")) b.mediaMaxHeight(o.optInt("mediaMaxHeight", defaults.mediaMaxHeight));
        if (o.has("theme")) b.theme(o.optString("theme", defaults.theme));
        if (o.has("themeOverrides")) {
            JSONObject ov = o.optJSONObject("themeOverrides");
            b.themeOverridesJson(ov != null && ov.length() > 0 ? ov.toString() : "");
        }
        if (o.has("allowLocalDexPlugins")) {
            b.allowLocalDexPlugins(o.optBoolean("allowLocalDexPlugins", defaults.allowLocalDexPlugins));
        }
        if (o.has("splashEnabled")) b.splashEnabled(o.optBoolean("splashEnabled", defaults.splashEnabled));
        if (o.has("splashDurationMs")) b.splashDurationMs(o.optInt("splashDurationMs", defaults.splashDurationMs));
        if (o.has("splashTitle")) b.splashTitle(o.optString("splashTitle", defaults.splashTitle));
        if (o.has("splashSubtitle")) b.splashSubtitle(o.optString("splashSubtitle", defaults.splashSubtitle));
        if (o.has("showClock")) b.showClock(o.optBoolean("showClock", defaults.showClock));
        if (o.has("headerTitle")) b.headerTitle(o.optString("headerTitle", defaults.headerTitle));
        if (o.has("appsTitle")) b.appsTitle(o.optString("appsTitle", defaults.appsTitle));
        if (o.has("settingsTitle")) b.settingsTitle(o.optString("settingsTitle", defaults.settingsTitle));
        if (o.has("watermarkText")) b.watermarkText(o.optString("watermarkText", defaults.watermarkText));
        if (o.has("shelfScale")) b.shelfScale((float) o.optDouble("shelfScale", defaults.shelfScale));
        if (o.has("logLevel")) b.logLevel(o.optString("logLevel", defaults.logLevel));
        if (o.has("pins")) b.pinnedPackages(readStringList(o.optJSONArray("pins")));
        if (o.has("hidden")) b.hiddenPackages(readStringList(o.optJSONArray("hidden")));
        if (o.has("managedApps")) b.managedApps(readManagedApps(o.optJSONArray("managedApps")));
        return b.build();
    }

    private static List<ManagedAppSpec> readManagedApps(JSONArray arr) {
        List<ManagedAppSpec> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            try {
                list.add(ManagedAppSpec.fromJson(obj));
            } catch (IllegalArgumentException ignored) {
                // skip corrupt saved entry
            }
        }
        return list;
    }

    private static List<String> readStringList(JSONArray arr) {
        List<String> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, "").trim();
            if (!v.isEmpty() && !list.contains(v)) {
                list.add(v);
            }
        }
        return list;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static long clampLong(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String nonNull(String s) {
        return s == null ? "" : s.trim();
    }

    public static final class Builder {
        private int apiPort = 8788;
        private String apiToken = "";
        private boolean apiEnabled = true;
        private int httpSocketTimeoutMs = DEFAULT_HTTP_SOCKET_TIMEOUT_MS;
        private int httpWorkerThreads = DEFAULT_HTTP_WORKER_THREADS;
        private int httpMaxQueue = DEFAULT_HTTP_MAX_QUEUE;
        private int httpMaxBodyBytes = DEFAULT_HTTP_MAX_BODY_BYTES;

        private boolean otlpEnabled = true;
        private String otlpEndpoint = "";
        private String otlpHostHeader = "observe.home.arpa";
        private String otlpUser = "";
        private String otlpPassword = "";
        private String hostName = "mibox4";
        private String environment = "homelab";
        private int otlpIntervalSec = 60;
        private int otlpConnectTimeoutMs = DEFAULT_OTLP_CONNECT_TIMEOUT_MS;
        private int otlpReadTimeoutMs = DEFAULT_OTLP_READ_TIMEOUT_MS;
        private int otlpMaxBackoffSec = DEFAULT_OTLP_MAX_BACKOFF_SEC;

        private boolean autoUpdateEnabled = true;
        private boolean autoUpdateAutoInstall = false;
        private String autoUpdateRepo = DEFAULT_UPDATE_REPO;
        private int autoUpdateCheckIntervalHours = 6;
        private String updateApiBaseUrl = DEFAULT_UPDATE_API_BASE_URL;
        private int updateConnectTimeoutMs = DEFAULT_UPDATE_CONNECT_TIMEOUT_MS;
        private int updateReadTimeoutMs = DEFAULT_UPDATE_READ_TIMEOUT_MS;
        private int updateMaxRedirects = DEFAULT_UPDATE_MAX_REDIRECTS;

        private long apkMaxBytes = DEFAULT_APK_MAX_BYTES;
        private int apkConnectTimeoutMs = DEFAULT_APK_CONNECT_TIMEOUT_MS;
        private int apkReadTimeoutMs = DEFAULT_APK_READ_TIMEOUT_MS;
        private int apkMaxRedirects = DEFAULT_APK_MAX_REDIRECTS;

        private int maxAssetUploadBytes = DEFAULT_MAX_ASSET_UPLOAD_BYTES;
        private int maxPluginUploadBytes = DEFAULT_MAX_PLUGIN_UPLOAD_BYTES;
        private int maxApps = DEFAULT_MAX_APPS;
        private int maxPins = DEFAULT_MAX_PINS;
        private int maxHidden = DEFAULT_MAX_HIDDEN;
        private int mediaMaxWidth = DEFAULT_MEDIA_MAX_WIDTH;
        private int mediaMaxHeight = DEFAULT_MEDIA_MAX_HEIGHT;

        private String theme = THEME_NAVY;
        private String themeOverridesJson = "";
        private boolean allowLocalDexPlugins = false;
        private boolean splashEnabled = true;
        private int splashDurationMs = 10000;
        private String splashTitle = "";
        private String splashSubtitle = "";
        private boolean showClock = true;
        private String headerTitle = "";
        private String appsTitle = "";
        private String settingsTitle = "";
        private String watermarkText = "";
        private float shelfScale = 1.0f;
        private String logLevel = "info";

        private List<String> pinnedPackages = new ArrayList<>(DEFAULT_PINS);
        private List<String> hiddenPackages = new ArrayList<>();
        private List<ManagedAppSpec> managedApps = new ArrayList<>();

        public Builder() {}

        private Builder(LauncherConfig src) {
            this.apiPort = src.apiPort;
            this.apiToken = src.apiToken;
            this.apiEnabled = src.apiEnabled;
            this.httpSocketTimeoutMs = src.httpSocketTimeoutMs;
            this.httpWorkerThreads = src.httpWorkerThreads;
            this.httpMaxQueue = src.httpMaxQueue;
            this.httpMaxBodyBytes = src.httpMaxBodyBytes;
            this.otlpEnabled = src.otlpEnabled;
            this.otlpEndpoint = src.otlpEndpoint;
            this.otlpHostHeader = src.otlpHostHeader;
            this.otlpUser = src.otlpUser;
            this.otlpPassword = src.otlpPassword;
            this.hostName = src.hostName;
            this.environment = src.environment;
            this.otlpIntervalSec = src.otlpIntervalSec;
            this.otlpConnectTimeoutMs = src.otlpConnectTimeoutMs;
            this.otlpReadTimeoutMs = src.otlpReadTimeoutMs;
            this.otlpMaxBackoffSec = src.otlpMaxBackoffSec;
            this.autoUpdateEnabled = src.autoUpdateEnabled;
            this.autoUpdateAutoInstall = src.autoUpdateAutoInstall;
            this.autoUpdateRepo = src.autoUpdateRepo;
            this.autoUpdateCheckIntervalHours = src.autoUpdateCheckIntervalHours;
            this.updateApiBaseUrl = src.updateApiBaseUrl;
            this.updateConnectTimeoutMs = src.updateConnectTimeoutMs;
            this.updateReadTimeoutMs = src.updateReadTimeoutMs;
            this.updateMaxRedirects = src.updateMaxRedirects;
            this.apkMaxBytes = src.apkMaxBytes;
            this.apkConnectTimeoutMs = src.apkConnectTimeoutMs;
            this.apkReadTimeoutMs = src.apkReadTimeoutMs;
            this.apkMaxRedirects = src.apkMaxRedirects;
            this.maxAssetUploadBytes = src.maxAssetUploadBytes;
            this.maxPluginUploadBytes = src.maxPluginUploadBytes;
            this.maxApps = src.maxApps;
            this.maxPins = src.maxPins;
            this.maxHidden = src.maxHidden;
            this.mediaMaxWidth = src.mediaMaxWidth;
            this.mediaMaxHeight = src.mediaMaxHeight;
            this.theme = src.theme;
            this.themeOverridesJson = src.themeOverridesJson;
            this.allowLocalDexPlugins = src.allowLocalDexPlugins;
            this.splashEnabled = src.splashEnabled;
            this.splashDurationMs = src.splashDurationMs;
            this.splashTitle = src.splashTitle;
            this.splashSubtitle = src.splashSubtitle;
            this.showClock = src.showClock;
            this.headerTitle = src.headerTitle;
            this.appsTitle = src.appsTitle;
            this.settingsTitle = src.settingsTitle;
            this.watermarkText = src.watermarkText;
            this.shelfScale = src.shelfScale;
            this.logLevel = src.logLevel;
            this.pinnedPackages = new ArrayList<>(src.pinnedPackages);
            this.hiddenPackages = new ArrayList<>(src.hiddenPackages);
            this.managedApps = new ArrayList<>(src.managedApps);
        }

        public Builder apiPort(int v) { this.apiPort = v; return this; }
        public Builder apiToken(String v) { this.apiToken = v; return this; }
        public Builder apiEnabled(boolean v) { this.apiEnabled = v; return this; }
        public Builder httpSocketTimeoutMs(int v) { this.httpSocketTimeoutMs = v; return this; }
        public Builder httpWorkerThreads(int v) { this.httpWorkerThreads = v; return this; }
        public Builder httpMaxQueue(int v) { this.httpMaxQueue = v; return this; }
        public Builder httpMaxBodyBytes(int v) { this.httpMaxBodyBytes = v; return this; }
        public Builder otlpEnabled(boolean v) { this.otlpEnabled = v; return this; }
        public Builder otlpEndpoint(String v) { this.otlpEndpoint = v; return this; }
        public Builder otlpHostHeader(String v) { this.otlpHostHeader = v; return this; }
        public Builder otlpUser(String v) { this.otlpUser = v; return this; }
        public Builder otlpPassword(String v) { this.otlpPassword = v; return this; }
        public Builder hostName(String v) { this.hostName = v; return this; }
        public Builder environment(String v) { this.environment = v; return this; }
        public Builder otlpIntervalSec(int v) { this.otlpIntervalSec = v; return this; }
        public Builder otlpConnectTimeoutMs(int v) { this.otlpConnectTimeoutMs = v; return this; }
        public Builder otlpReadTimeoutMs(int v) { this.otlpReadTimeoutMs = v; return this; }
        public Builder otlpMaxBackoffSec(int v) { this.otlpMaxBackoffSec = v; return this; }
        public Builder autoUpdateEnabled(boolean v) { this.autoUpdateEnabled = v; return this; }
        public Builder autoUpdateAutoInstall(boolean v) { this.autoUpdateAutoInstall = v; return this; }
        public Builder autoUpdateRepo(String v) { this.autoUpdateRepo = v; return this; }
        public Builder autoUpdateCheckIntervalHours(int v) { this.autoUpdateCheckIntervalHours = v; return this; }
        public Builder updateApiBaseUrl(String v) { this.updateApiBaseUrl = v; return this; }
        public Builder updateConnectTimeoutMs(int v) { this.updateConnectTimeoutMs = v; return this; }
        public Builder updateReadTimeoutMs(int v) { this.updateReadTimeoutMs = v; return this; }
        public Builder updateMaxRedirects(int v) { this.updateMaxRedirects = v; return this; }
        public Builder apkMaxBytes(long v) { this.apkMaxBytes = v; return this; }
        public Builder apkConnectTimeoutMs(int v) { this.apkConnectTimeoutMs = v; return this; }
        public Builder apkReadTimeoutMs(int v) { this.apkReadTimeoutMs = v; return this; }
        public Builder apkMaxRedirects(int v) { this.apkMaxRedirects = v; return this; }
        public Builder maxAssetUploadBytes(int v) { this.maxAssetUploadBytes = v; return this; }
        public Builder maxPluginUploadBytes(int v) { this.maxPluginUploadBytes = v; return this; }
        public Builder maxApps(int v) { this.maxApps = v; return this; }
        public Builder maxPins(int v) { this.maxPins = v; return this; }
        public Builder maxHidden(int v) { this.maxHidden = v; return this; }
        public Builder mediaMaxWidth(int v) { this.mediaMaxWidth = v; return this; }
        public Builder mediaMaxHeight(int v) { this.mediaMaxHeight = v; return this; }
        public Builder theme(String v) { this.theme = v; return this; }
        public Builder themeOverridesJson(String v) { this.themeOverridesJson = v; return this; }
        public Builder allowLocalDexPlugins(boolean v) { this.allowLocalDexPlugins = v; return this; }
        public Builder splashEnabled(boolean v) { this.splashEnabled = v; return this; }
        public Builder splashDurationMs(int v) { this.splashDurationMs = v; return this; }
        public Builder splashTitle(String v) { this.splashTitle = v; return this; }
        public Builder splashSubtitle(String v) { this.splashSubtitle = v; return this; }
        public Builder showClock(boolean v) { this.showClock = v; return this; }
        public Builder headerTitle(String v) { this.headerTitle = v; return this; }
        public Builder appsTitle(String v) { this.appsTitle = v; return this; }
        public Builder settingsTitle(String v) { this.settingsTitle = v; return this; }
        public Builder watermarkText(String v) { this.watermarkText = v; return this; }
        public Builder shelfScale(float v) { this.shelfScale = v; return this; }
        public Builder logLevel(String v) { this.logLevel = v; return this; }
        public Builder pinnedPackages(List<String> v) {
            this.pinnedPackages = v != null ? new ArrayList<>(v) : new ArrayList<String>();
            return this;
        }
        public Builder hiddenPackages(List<String> v) {
            this.hiddenPackages = v != null ? new ArrayList<>(v) : new ArrayList<String>();
            return this;
        }
        public Builder managedApps(List<ManagedAppSpec> v) {
            this.managedApps = v != null ? new ArrayList<>(v) : new ArrayList<ManagedAppSpec>();
            return this;
        }

        public LauncherConfig build() {
            return new LauncherConfig(this);
        }
    }
}
