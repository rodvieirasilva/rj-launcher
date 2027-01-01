package app.mibox.launcher.config;

import java.util.ArrayList;
import java.util.List;

/**
 * Fluent builder for immutable {@link LauncherConfig} instances.
 */
public final class LauncherConfigBuilder {

    int apiPort = 8788;
    String apiToken = "";
    boolean apiEnabled = true;
    int httpSocketTimeoutMs = LauncherConfig.DEFAULT_HTTP_SOCKET_TIMEOUT_MS;
    int httpWorkerThreads = LauncherConfig.DEFAULT_HTTP_WORKER_THREADS;
    int httpMaxQueue = LauncherConfig.DEFAULT_HTTP_MAX_QUEUE;
    int httpMaxBodyBytes = LauncherConfig.DEFAULT_HTTP_MAX_BODY_BYTES;

    boolean otlpEnabled = true;
    String otlpEndpoint = "";
    String otlpHostHeader = "observe.home.arpa";
    String otlpUser = "";
    String otlpPassword = "";
    String hostName = "mibox4";
    String environment = "homelab";
    int otlpIntervalSec = 60;
    int otlpConnectTimeoutMs = LauncherConfig.DEFAULT_OTLP_CONNECT_TIMEOUT_MS;
    int otlpReadTimeoutMs = LauncherConfig.DEFAULT_OTLP_READ_TIMEOUT_MS;
    int otlpMaxBackoffSec = LauncherConfig.DEFAULT_OTLP_MAX_BACKOFF_SEC;

    boolean observabilityEnabled = false;
    boolean otlpLogsEnabled = false;
    String otlpLogsEndpoint = LauncherConfig.DEFAULT_OTLP_LOGS_ENDPOINT;
    String otlpLogsStream = LauncherConfig.DEFAULT_OTLP_LOGS_STREAM;
    int otlpLogsQueueCapacity = LauncherConfig.DEFAULT_OTLP_LOGS_QUEUE_CAPACITY;
    int otlpLogsBatchSize = LauncherConfig.DEFAULT_OTLP_LOGS_BATCH_SIZE;
    int otlpLogsFlushIntervalMs = LauncherConfig.DEFAULT_OTLP_LOGS_FLUSH_INTERVAL_MS;
    int otlpLogsMaxRetries = LauncherConfig.DEFAULT_OTLP_LOGS_MAX_RETRIES;

    boolean autoUpdateEnabled = true;
    boolean autoUpdateAutoInstall = false;
    String autoUpdateRepo = LauncherConfig.DEFAULT_UPDATE_REPO;
    int autoUpdateCheckIntervalHours = 6;
    String updateApiBaseUrl = LauncherConfig.DEFAULT_UPDATE_API_BASE_URL;
    int updateConnectTimeoutMs = LauncherConfig.DEFAULT_UPDATE_CONNECT_TIMEOUT_MS;
    int updateReadTimeoutMs = LauncherConfig.DEFAULT_UPDATE_READ_TIMEOUT_MS;
    int updateMaxRedirects = LauncherConfig.DEFAULT_UPDATE_MAX_REDIRECTS;

    long apkMaxBytes = LauncherConfig.DEFAULT_APK_MAX_BYTES;
    int apkConnectTimeoutMs = LauncherConfig.DEFAULT_APK_CONNECT_TIMEOUT_MS;
    int apkReadTimeoutMs = LauncherConfig.DEFAULT_APK_READ_TIMEOUT_MS;
    int apkMaxRedirects = LauncherConfig.DEFAULT_APK_MAX_REDIRECTS;

    int maxAssetUploadBytes = LauncherConfig.DEFAULT_MAX_ASSET_UPLOAD_BYTES;
    int maxPluginUploadBytes = LauncherConfig.DEFAULT_MAX_PLUGIN_UPLOAD_BYTES;
    int maxApps = LauncherConfig.DEFAULT_MAX_APPS;
    int maxPins = LauncherConfig.DEFAULT_MAX_PINS;
    int maxHidden = LauncherConfig.DEFAULT_MAX_HIDDEN;
    int mediaMaxWidth = LauncherConfig.DEFAULT_MEDIA_MAX_WIDTH;
    int mediaMaxHeight = LauncherConfig.DEFAULT_MEDIA_MAX_HEIGHT;

    String theme = LauncherConfig.THEME_NAVY;
    String themeOverridesJson = "";
    boolean allowLocalDexPlugins = false;
    boolean splashEnabled = true;
    int splashDurationMs = 10000;
    String splashTitle = "";
    String splashSubtitle = "";
    boolean showClock = true;
    String headerTitle = "";
    String appsTitle = "";
    String settingsTitle = "";
    String watermarkText = "";
    float shelfScale = 1.0f;
    String logLevel = "info";

    List<String> pinnedPackages = new ArrayList<>(LauncherConfig.DEFAULT_PINS);
    List<String> hiddenPackages = new ArrayList<>();
    List<ManagedAppSpec> managedApps = new ArrayList<>();

    public LauncherConfigBuilder() {}

    LauncherConfigBuilder(LauncherConfig src) {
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
        this.observabilityEnabled = src.observabilityEnabled;
        this.otlpLogsEnabled = src.otlpLogsEnabled;
        this.otlpLogsEndpoint = src.otlpLogsEndpoint;
        this.otlpLogsStream = src.otlpLogsStream;
        this.otlpLogsQueueCapacity = src.otlpLogsQueueCapacity;
        this.otlpLogsBatchSize = src.otlpLogsBatchSize;
        this.otlpLogsFlushIntervalMs = src.otlpLogsFlushIntervalMs;
        this.otlpLogsMaxRetries = src.otlpLogsMaxRetries;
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

    public LauncherConfigBuilder apiPort(int v) { this.apiPort = v; return this; }
    public LauncherConfigBuilder apiToken(String v) { this.apiToken = v; return this; }
    public LauncherConfigBuilder apiEnabled(boolean v) { this.apiEnabled = v; return this; }
    public LauncherConfigBuilder httpSocketTimeoutMs(int v) { this.httpSocketTimeoutMs = v; return this; }
    public LauncherConfigBuilder httpWorkerThreads(int v) { this.httpWorkerThreads = v; return this; }
    public LauncherConfigBuilder httpMaxQueue(int v) { this.httpMaxQueue = v; return this; }
    public LauncherConfigBuilder httpMaxBodyBytes(int v) { this.httpMaxBodyBytes = v; return this; }
    public LauncherConfigBuilder otlpEnabled(boolean v) { this.otlpEnabled = v; return this; }
    public LauncherConfigBuilder otlpEndpoint(String v) { this.otlpEndpoint = v; return this; }
    public LauncherConfigBuilder otlpHostHeader(String v) { this.otlpHostHeader = v; return this; }
    public LauncherConfigBuilder otlpUser(String v) { this.otlpUser = v; return this; }
    public LauncherConfigBuilder otlpPassword(String v) { this.otlpPassword = v; return this; }
    public LauncherConfigBuilder hostName(String v) { this.hostName = v; return this; }
    public LauncherConfigBuilder environment(String v) { this.environment = v; return this; }
    public LauncherConfigBuilder otlpIntervalSec(int v) { this.otlpIntervalSec = v; return this; }
    public LauncherConfigBuilder otlpConnectTimeoutMs(int v) { this.otlpConnectTimeoutMs = v; return this; }
    public LauncherConfigBuilder otlpReadTimeoutMs(int v) { this.otlpReadTimeoutMs = v; return this; }
    public LauncherConfigBuilder otlpMaxBackoffSec(int v) { this.otlpMaxBackoffSec = v; return this; }
    public LauncherConfigBuilder observabilityEnabled(boolean v) { this.observabilityEnabled = v; return this; }
    public LauncherConfigBuilder otlpLogsEnabled(boolean v) { this.otlpLogsEnabled = v; return this; }
    public LauncherConfigBuilder otlpLogsEndpoint(String v) { this.otlpLogsEndpoint = v; return this; }
    public LauncherConfigBuilder otlpLogsStream(String v) { this.otlpLogsStream = v; return this; }
    public LauncherConfigBuilder otlpLogsQueueCapacity(int v) { this.otlpLogsQueueCapacity = v; return this; }
    public LauncherConfigBuilder otlpLogsBatchSize(int v) { this.otlpLogsBatchSize = v; return this; }
    public LauncherConfigBuilder otlpLogsFlushIntervalMs(int v) { this.otlpLogsFlushIntervalMs = v; return this; }
    public LauncherConfigBuilder otlpLogsMaxRetries(int v) { this.otlpLogsMaxRetries = v; return this; }
    public LauncherConfigBuilder autoUpdateEnabled(boolean v) { this.autoUpdateEnabled = v; return this; }
    public LauncherConfigBuilder autoUpdateAutoInstall(boolean v) { this.autoUpdateAutoInstall = v; return this; }
    public LauncherConfigBuilder autoUpdateRepo(String v) { this.autoUpdateRepo = v; return this; }
    public LauncherConfigBuilder autoUpdateCheckIntervalHours(int v) { this.autoUpdateCheckIntervalHours = v; return this; }
    public LauncherConfigBuilder updateApiBaseUrl(String v) { this.updateApiBaseUrl = v; return this; }
    public LauncherConfigBuilder updateConnectTimeoutMs(int v) { this.updateConnectTimeoutMs = v; return this; }
    public LauncherConfigBuilder updateReadTimeoutMs(int v) { this.updateReadTimeoutMs = v; return this; }
    public LauncherConfigBuilder updateMaxRedirects(int v) { this.updateMaxRedirects = v; return this; }
    public LauncherConfigBuilder apkMaxBytes(long v) { this.apkMaxBytes = v; return this; }
    public LauncherConfigBuilder apkConnectTimeoutMs(int v) { this.apkConnectTimeoutMs = v; return this; }
    public LauncherConfigBuilder apkReadTimeoutMs(int v) { this.apkReadTimeoutMs = v; return this; }
    public LauncherConfigBuilder apkMaxRedirects(int v) { this.apkMaxRedirects = v; return this; }
    public LauncherConfigBuilder maxAssetUploadBytes(int v) { this.maxAssetUploadBytes = v; return this; }
    public LauncherConfigBuilder maxPluginUploadBytes(int v) { this.maxPluginUploadBytes = v; return this; }
    public LauncherConfigBuilder maxApps(int v) { this.maxApps = v; return this; }
    public LauncherConfigBuilder maxPins(int v) { this.maxPins = v; return this; }
    public LauncherConfigBuilder maxHidden(int v) { this.maxHidden = v; return this; }
    public LauncherConfigBuilder mediaMaxWidth(int v) { this.mediaMaxWidth = v; return this; }
    public LauncherConfigBuilder mediaMaxHeight(int v) { this.mediaMaxHeight = v; return this; }
    public LauncherConfigBuilder theme(String v) { this.theme = v; return this; }
    public LauncherConfigBuilder themeOverridesJson(String v) { this.themeOverridesJson = v; return this; }
    public LauncherConfigBuilder allowLocalDexPlugins(boolean v) { this.allowLocalDexPlugins = v; return this; }
    public LauncherConfigBuilder splashEnabled(boolean v) { this.splashEnabled = v; return this; }
    public LauncherConfigBuilder splashDurationMs(int v) { this.splashDurationMs = v; return this; }
    public LauncherConfigBuilder splashTitle(String v) { this.splashTitle = v; return this; }
    public LauncherConfigBuilder splashSubtitle(String v) { this.splashSubtitle = v; return this; }
    public LauncherConfigBuilder showClock(boolean v) { this.showClock = v; return this; }
    public LauncherConfigBuilder headerTitle(String v) { this.headerTitle = v; return this; }
    public LauncherConfigBuilder appsTitle(String v) { this.appsTitle = v; return this; }
    public LauncherConfigBuilder settingsTitle(String v) { this.settingsTitle = v; return this; }
    public LauncherConfigBuilder watermarkText(String v) { this.watermarkText = v; return this; }
    public LauncherConfigBuilder shelfScale(float v) { this.shelfScale = v; return this; }
    public LauncherConfigBuilder logLevel(String v) { this.logLevel = v; return this; }
    public LauncherConfigBuilder pinnedPackages(List<String> v) {
        this.pinnedPackages = v != null ? new ArrayList<>(v) : new ArrayList<String>();
        return this;
    }
    public LauncherConfigBuilder hiddenPackages(List<String> v) {
        this.hiddenPackages = v != null ? new ArrayList<>(v) : new ArrayList<String>();
        return this;
    }
    public LauncherConfigBuilder managedApps(List<ManagedAppSpec> v) {
        this.managedApps = v != null ? new ArrayList<>(v) : new ArrayList<ManagedAppSpec>();
        return this;
    }

    public LauncherConfig build() {
        return new LauncherConfig(this);
    }
}
