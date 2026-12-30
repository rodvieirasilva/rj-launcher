package app.mibox.launcher.domain;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.config.ManagedAppSpec;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.theme.BuiltInThemes;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.updater.GitHubReleaseParser;

/**
 * Pure-JVM state manager for pinned apps, hidden apps, and validated UI/telemetry configuration patches.
 */
public final class LauncherState {

    public static final int MAX_PINS = 8;
    public static final int MAX_HIDDEN = 200;

    public interface Persistence {
        void persist(LauncherConfig updated);
    }

    private final Persistence persistence;
    private volatile LauncherConfig config;

    public LauncherState(LauncherConfig initial, Persistence persistence) {
        this.config = initial != null ? initial : LauncherConfig.builder().build();
        this.persistence = persistence;
    }

    public LauncherConfig getConfig() {
        return config;
    }

    /** Keeps in-memory state in sync when UI overlays persist directly to ConfigStore. */
    public synchronized void syncFromExternal(LauncherConfig updated) {
        if (updated != null) {
            this.config = updated;
        }
    }

    public synchronized LauncherConfig replacePins(List<String> requested) {
        if (requested == null) {
            throw new IllegalArgumentException("pins list is required");
        }
        List<String> cleaned = new ArrayList<>();
        for (String pkg : requested) {
            if (pkg == null) continue;
            String p = pkg.trim();
            if (p.isEmpty()) continue;
            if (!UrlValidator.isValidPackageName(p)) {
                throw new IllegalArgumentException("Invalid packageName: " + p);
            }
            if (!cleaned.contains(p)) {
                cleaned.add(p);
            }
            if (cleaned.size() >= config.maxPins) break;
        }
        LauncherConfig updated = config.toBuilder().pinnedPackages(cleaned).build();
        return commit(updated);
    }

    public synchronized LauncherConfig addPin(String packageName, Integer index) {
        if (!UrlValidator.isValidPackageName(packageName)) {
            throw new IllegalArgumentException("Invalid packageName: " + packageName);
        }
        List<String> next = new ArrayList<>(config.pinnedPackages);
        next.remove(packageName);
        if (next.size() >= config.maxPins) {
            throw new IllegalArgumentException("Maximum of " + config.maxPins + " pinned apps reached");
        }
        if (index != null) {
            int pos = Math.max(0, Math.min(index, next.size()));
            next.add(pos, packageName);
        } else {
            next.add(packageName);
        }
        return commit(config.toBuilder().pinnedPackages(next).build());
    }

    public synchronized LauncherConfig removePin(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) {
            throw new IllegalArgumentException("packageName is required");
        }
        List<String> next = new ArrayList<>(config.pinnedPackages);
        next.remove(packageName.trim());
        return commit(config.toBuilder().pinnedPackages(next).build());
    }

    public synchronized LauncherConfig replaceHidden(List<String> requested) {
        if (requested == null) {
            throw new IllegalArgumentException("hidden list is required");
        }
        List<String> cleaned = new ArrayList<>();
        for (String pkg : requested) {
            if (pkg == null) continue;
            String p = pkg.trim();
            if (p.isEmpty()) continue;
            if (!UrlValidator.isValidPackageName(p)) {
                throw new IllegalArgumentException("Invalid packageName: " + p);
            }
            if (!cleaned.contains(p)) {
                cleaned.add(p);
            }
            if (cleaned.size() >= config.maxHidden) break;
        }
        return commit(config.toBuilder().hiddenPackages(cleaned).build());
    }

    public synchronized LauncherConfig toggleHidden(String packageName) {
        if (!UrlValidator.isValidPackageName(packageName)) {
            throw new IllegalArgumentException("Invalid packageName: " + packageName);
        }
        List<String> next = new ArrayList<>(config.hiddenPackages);
        if (next.contains(packageName)) {
            next.remove(packageName);
        } else {
            next.add(packageName);
        }
        return commit(config.toBuilder().hiddenPackages(next).build());
    }

    public synchronized LauncherConfig applyConfigPatch(JSONObject patch) {
        if (patch == null) {
            throw new IllegalArgumentException("Config patch object is required");
        }
        LauncherConfig.Builder b = config.toBuilder();

        if (patch.has("theme")) {
            String theme = patch.optString("theme", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidId(theme)) {
                throw new IllegalArgumentException("Invalid theme id: " + theme);
            }
            b.theme(theme);
        }
        if (patch.has("themeOverrides")) {
            if (patch.isNull("themeOverrides")) {
                b.themeOverridesJson("");
            } else {
                JSONObject ov = patch.optJSONObject("themeOverrides");
                if (ov == null) {
                    throw new IllegalArgumentException("themeOverrides must be a JSON object or null");
                }
                if (ov.length() == 0) {
                    b.themeOverridesJson("");
                } else {
                    // Validate all color/layout/backdrop token values before saving
                    BuiltInThemes.NAVY.withOverrides(ov);
                    b.themeOverridesJson(ov.toString());
                }
            }
        }
        if (patch.has("allowLocalDexPlugins")) {
            b.allowLocalDexPlugins(patch.optBoolean("allowLocalDexPlugins", config.allowLocalDexPlugins));
        }
        if (patch.has("splashEnabled")) {
            b.splashEnabled(patch.optBoolean("splashEnabled", config.splashEnabled));
        }
        if (patch.has("splashDurationMs")) {
            int dur = patch.optInt("splashDurationMs", config.splashDurationMs);
            if (dur < 0 || dur > 30000) {
                throw new IllegalArgumentException("splashDurationMs must be between 0 and 30000");
            }
            b.splashDurationMs(dur);
        }
        if (patch.has("splashTitle")) {
            String st = patch.optString("splashTitle", "");
            if (st.length() > 32) {
                throw new IllegalArgumentException("splashTitle max length is 32");
            }
            b.splashTitle(st);
        }
        if (patch.has("splashSubtitle")) {
            String sub = patch.optString("splashSubtitle", "");
            if (sub.length() > 48) {
                throw new IllegalArgumentException("splashSubtitle max length is 48");
            }
            b.splashSubtitle(sub);
        }
        if (patch.has("showClock")) {
            b.showClock(patch.optBoolean("showClock", config.showClock));
        }
        if (patch.has("headerTitle")) {
            String ht = patch.optString("headerTitle", "");
            if (ht.length() > 32) {
                throw new IllegalArgumentException("headerTitle max length is 32");
            }
            b.headerTitle(ht);
        }
        if (patch.has("appsTitle")) {
            String at = patch.optString("appsTitle", "");
            if (at.length() > 32) {
                throw new IllegalArgumentException("appsTitle max length is 32");
            }
            b.appsTitle(at);
        }
        if (patch.has("settingsTitle")) {
            String st = patch.optString("settingsTitle", "");
            if (st.length() > 40) {
                throw new IllegalArgumentException("settingsTitle max length is 40");
            }
            b.settingsTitle(st);
        }
        if (patch.has("watermarkText")) {
            String wm = patch.optString("watermarkText", "");
            if (wm.length() > 32) {
                throw new IllegalArgumentException("watermarkText max length is 32");
            }
            b.watermarkText(wm);
        }
        if (patch.has("shelfScale")) {
            double sc = patch.optDouble("shelfScale", config.shelfScale);
            if (sc < 0.8 || sc > 1.25) {
                throw new IllegalArgumentException("shelfScale must be between 0.8 and 1.25");
            }
            b.shelfScale((float) sc);
        }
        if (patch.has("logLevel")) {
            String lvl = patch.optString("logLevel", "info");
            AppLogger.Level parsed = AppLogger.Level.parse(lvl, null);
            if (parsed == null) {
                throw new IllegalArgumentException("Invalid logLevel: " + lvl);
            }
            b.logLevel(lvl.toLowerCase(Locale.ROOT));
        }
        if (patch.has("otlpEnabled")) {
            b.otlpEnabled(patch.optBoolean("otlpEnabled", config.otlpEnabled));
        }
        if (patch.has("otlpEndpoint")) {
            String ep = patch.optString("otlpEndpoint", "").trim();
            String nextEndpoint;
            if (!ep.isEmpty()) {
                UrlValidator.Result res = UrlValidator.validateTelemetryUrl(ep);
                if (!res.valid) {
                    throw new IllegalArgumentException("Invalid otlpEndpoint: " + res.error);
                }
                nextEndpoint = res.normalizedUrl;
            } else {
                nextEndpoint = "";
            }
            b.otlpEndpoint(nextEndpoint);
            // Prevent credential exfiltration: changing the OTLP endpoint clears stored Basic credentials
            // unless new credentials are explicitly provided in the same patch.
            if (!nextEndpoint.equals(config.otlpEndpoint)
                    && !patch.has("otlpUser")
                    && !patch.has("otlpPassword")) {
                b.otlpUser("");
                b.otlpPassword("");
            }
        }
        if (patch.has("otlpHostHeader")) {
            String hh = patch.optString("otlpHostHeader", "").trim();
            if (hh.length() > 253 || hh.contains("\r") || hh.contains("\n")) {
                throw new IllegalArgumentException("Invalid otlpHostHeader");
            }
            b.otlpHostHeader(hh);
        }
        if (patch.has("otlpUser")) {
            b.otlpUser(patch.optString("otlpUser", ""));
        }
        if (patch.has("otlpPassword")) {
            b.otlpPassword(patch.optString("otlpPassword", ""));
        }
        if (patch.has("hostName")) {
            String hn = patch.optString("hostName", "").trim();
            if (hn.isEmpty() || hn.length() > 64) {
                throw new IllegalArgumentException("hostName must be 1..64 characters");
            }
            b.hostName(hn);
        }
        if (patch.has("environment")) {
            String env = patch.optString("environment", "").trim();
            if (env.isEmpty() || env.length() > 64) {
                throw new IllegalArgumentException("environment must be 1..64 characters");
            }
            b.environment(env);
        }
        if (patch.has("otlpIntervalSec")) {
            int interval = patch.optInt("otlpIntervalSec", config.otlpIntervalSec);
            if (interval < 15 || interval > 3600) {
                throw new IllegalArgumentException("otlpIntervalSec must be between 15 and 3600");
            }
            b.otlpIntervalSec(interval);
        }
        if (patch.has("autoUpdateEnabled")) {
            b.autoUpdateEnabled(patch.optBoolean("autoUpdateEnabled", config.autoUpdateEnabled));
        }
        if (patch.has("autoUpdateAutoInstall")) {
            b.autoUpdateAutoInstall(patch.optBoolean("autoUpdateAutoInstall", config.autoUpdateAutoInstall));
        }
        if (patch.has("autoUpdateCheckIntervalHours")) {
            int hours = patch.optInt("autoUpdateCheckIntervalHours", config.autoUpdateCheckIntervalHours);
            if (hours < 1 || hours > 168) {
                throw new IllegalArgumentException("autoUpdateCheckIntervalHours must be between 1 and 168");
            }
            b.autoUpdateCheckIntervalHours(hours);
        }
        if (patch.has("autoUpdateRepo")) {
            String repo = patch.optString("autoUpdateRepo", "").trim();
            if (!GitHubReleaseParser.isValidRepoSlug(repo)) {
                throw new IllegalArgumentException("Invalid autoUpdateRepo (expected owner/repo): " + repo);
            }
            b.autoUpdateRepo(repo);
        }
        if (patch.has("apiToken")) {
            b.apiToken(patch.optString("apiToken", ""));
        }
        if (patch.has("apiPort")) {
            int port = patch.optInt("apiPort", config.apiPort);
            if (port < 1024 || port > 65535) {
                throw new IllegalArgumentException("apiPort must be between 1024 and 65535");
            }
            b.apiPort(port);
        }
        if (patch.has("httpSocketTimeoutMs")) {
            b.httpSocketTimeoutMs(requireRange(patch.optInt("httpSocketTimeoutMs", config.httpSocketTimeoutMs),
                    1000, 120000, "httpSocketTimeoutMs"));
        }
        if (patch.has("httpWorkerThreads")) {
            b.httpWorkerThreads(requireRange(patch.optInt("httpWorkerThreads", config.httpWorkerThreads),
                    1, 16, "httpWorkerThreads"));
        }
        if (patch.has("httpMaxQueue")) {
            b.httpMaxQueue(requireRange(patch.optInt("httpMaxQueue", config.httpMaxQueue),
                    4, 128, "httpMaxQueue"));
        }
        if (patch.has("httpMaxBodyBytes")) {
            b.httpMaxBodyBytes(requireRange(patch.optInt("httpMaxBodyBytes", config.httpMaxBodyBytes),
                    16 * 1024, 4 * 1024 * 1024, "httpMaxBodyBytes"));
        }
        if (patch.has("otlpConnectTimeoutMs")) {
            b.otlpConnectTimeoutMs(requireRange(patch.optInt("otlpConnectTimeoutMs", config.otlpConnectTimeoutMs),
                    1000, 60000, "otlpConnectTimeoutMs"));
        }
        if (patch.has("otlpReadTimeoutMs")) {
            b.otlpReadTimeoutMs(requireRange(patch.optInt("otlpReadTimeoutMs", config.otlpReadTimeoutMs),
                    2000, 120000, "otlpReadTimeoutMs"));
        }
        if (patch.has("otlpMaxBackoffSec")) {
            b.otlpMaxBackoffSec(requireRange(patch.optInt("otlpMaxBackoffSec", config.otlpMaxBackoffSec),
                    30, 3600, "otlpMaxBackoffSec"));
        }
        if (patch.has("updateApiBaseUrl")) {
            String base = patch.optString("updateApiBaseUrl", "").trim();
            if (base.isEmpty()) {
                b.updateApiBaseUrl(LauncherConfig.DEFAULT_UPDATE_API_BASE_URL);
            } else {
                UrlValidator.Result res = UrlValidator.validateHttpUrl(base, false, false);
                if (!res.valid || !res.normalizedUrl.startsWith("https://")) {
                    throw new IllegalArgumentException("updateApiBaseUrl must be a valid HTTPS URL");
                }
                b.updateApiBaseUrl(res.normalizedUrl);
            }
        }
        if (patch.has("updateConnectTimeoutMs")) {
            b.updateConnectTimeoutMs(requireRange(patch.optInt("updateConnectTimeoutMs", config.updateConnectTimeoutMs),
                    1000, 60000, "updateConnectTimeoutMs"));
        }
        if (patch.has("updateReadTimeoutMs")) {
            b.updateReadTimeoutMs(requireRange(patch.optInt("updateReadTimeoutMs", config.updateReadTimeoutMs),
                    2000, 120000, "updateReadTimeoutMs"));
        }
        if (patch.has("updateMaxRedirects")) {
            b.updateMaxRedirects(requireRange(patch.optInt("updateMaxRedirects", config.updateMaxRedirects),
                    0, 15, "updateMaxRedirects"));
        }
        if (patch.has("apkMaxBytes")) {
            long bytes = patch.optLong("apkMaxBytes", config.apkMaxBytes);
            if (bytes < 1024L * 1024L || bytes > 500L * 1024L * 1024L) {
                throw new IllegalArgumentException("apkMaxBytes must be between 1048576 and 524288000");
            }
            b.apkMaxBytes(bytes);
        }
        if (patch.has("apkConnectTimeoutMs")) {
            b.apkConnectTimeoutMs(requireRange(patch.optInt("apkConnectTimeoutMs", config.apkConnectTimeoutMs),
                    1000, 60000, "apkConnectTimeoutMs"));
        }
        if (patch.has("apkReadTimeoutMs")) {
            b.apkReadTimeoutMs(requireRange(patch.optInt("apkReadTimeoutMs", config.apkReadTimeoutMs),
                    2000, 300000, "apkReadTimeoutMs"));
        }
        if (patch.has("apkMaxRedirects")) {
            b.apkMaxRedirects(requireRange(patch.optInt("apkMaxRedirects", config.apkMaxRedirects),
                    0, 15, "apkMaxRedirects"));
        }
        if (patch.has("maxAssetUploadBytes")) {
            b.maxAssetUploadBytes(requireRange(patch.optInt("maxAssetUploadBytes", config.maxAssetUploadBytes),
                    64 * 1024, 32 * 1024 * 1024, "maxAssetUploadBytes"));
        }
        if (patch.has("maxPluginUploadBytes")) {
            b.maxPluginUploadBytes(requireRange(patch.optInt("maxPluginUploadBytes", config.maxPluginUploadBytes),
                    32 * 1024, 8 * 1024 * 1024, "maxPluginUploadBytes"));
        }
        if (patch.has("maxApps")) {
            b.maxApps(requireRange(patch.optInt("maxApps", config.maxApps), 12, 500, "maxApps"));
        }
        if (patch.has("maxPins")) {
            b.maxPins(requireRange(patch.optInt("maxPins", config.maxPins), 1, 20, "maxPins"));
        }
        if (patch.has("maxHidden")) {
            b.maxHidden(requireRange(patch.optInt("maxHidden", config.maxHidden), 10, 500, "maxHidden"));
        }
        if (patch.has("mediaMaxWidth")) {
            b.mediaMaxWidth(requireRange(patch.optInt("mediaMaxWidth", config.mediaMaxWidth), 320, 3840, "mediaMaxWidth"));
        }
        if (patch.has("mediaMaxHeight")) {
            b.mediaMaxHeight(requireRange(patch.optInt("mediaMaxHeight", config.mediaMaxHeight), 180, 2160, "mediaMaxHeight"));
        }
        int effectiveMaxPins = patch.has("maxPins") ? patch.optInt("maxPins", config.maxPins) : config.maxPins;
        int effectiveMaxHidden = patch.has("maxHidden") ? patch.optInt("maxHidden", config.maxHidden) : config.maxHidden;
        if (patch.has("pins")) {
            JSONArray arr = patch.optJSONArray("pins");
            if (arr != null) {
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    list.add(arr.optString(i, ""));
                }
                b.pinnedPackages(validatePackageList(list, effectiveMaxPins));
            }
        }
        if (patch.has("hidden")) {
            JSONArray arr = patch.optJSONArray("hidden");
            if (arr != null) {
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    list.add(arr.optString(i, ""));
                }
                b.hiddenPackages(validatePackageList(list, effectiveMaxHidden));
            }
        }
        if (patch.has("managedApps")) {
            JSONArray arr = patch.optJSONArray("managedApps");
            if (arr == null) {
                throw new IllegalArgumentException("managedApps must be an array");
            }
            List<ManagedAppSpec> specs = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int i = 0; i < arr.length() && specs.size() < 32; i++) {
                JSONObject item = arr.optJSONObject(i);
                ManagedAppSpec spec = ManagedAppSpec.fromJson(item);
                if (seen.add(spec.packageName)) {
                    specs.add(spec);
                }
            }
            b.managedApps(specs);
        }

        return commit(b.build());
    }

    public JSONObject toUiStateJson(String activeScreen, TelemetryStatus telemetry) throws JSONException {
        JSONObject state = config.toPublicJson();
        state.put("activeScreen", activeScreen != null ? activeScreen : "home");
        if (telemetry != null) {
            state.put("telemetry", telemetry.toJson());
        }
        return state;
    }

    /** AI & operator discovery schema listing every live-configurable setting, type, range, default, and current value. */
    public JSONObject toConfigSchemaJson() throws JSONException {
        LauncherConfig c = config;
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
                .put("enum", new JSONArray(java.util.Arrays.asList("silent", "error", "warn", "info", "debug", "trace")))
                .put("default", "info").put("current", c.logLevel).put("description", "Runtime structured log level"));

        root.put("fields", fields);
        root.put("updateEndpoint", "PUT /api/v1/ui/config");
        root.put("mcpTool", "update_ui_config");
        return root;
    }

    private static int requireRange(int val, int min, int max, String name) {
        if (val < min || val > max) {
            throw new IllegalArgumentException(name + " must be between " + min + " and " + max);
        }
        return val;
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

    private List<String> validatePackageList(List<String> list, int max) {
        List<String> cleaned = new ArrayList<>();
        for (String pkg : list) {
            String p = pkg != null ? pkg.trim() : "";
            if (p.isEmpty()) continue;
            if (!UrlValidator.isValidPackageName(p)) {
                throw new IllegalArgumentException("Invalid packageName: " + p);
            }
            if (!cleaned.contains(p)) cleaned.add(p);
            if (cleaned.size() >= max) break;
        }
        return cleaned;
    }

    private LauncherConfig commit(LauncherConfig updated) {
        this.config = updated;
        if (persistence != null) {
            persistence.persist(updated);
        }
        return updated;
    }
}
