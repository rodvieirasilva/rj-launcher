package app.mibox.launcher.domain;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.config.LauncherConfigBuilder;
import app.mibox.launcher.config.ManagedAppSpec;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.theme.BuiltInThemes;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.updater.GitHubReleaseParser;

/**
 * Pure-JVM fail-fast validator for {@link LauncherConfig} patches.
 * Live config schema discovery lives in {@link ConfigSchemaBuilder}.
 */
final class ConfigPatchValidator {

    private ConfigPatchValidator() {}

    static LauncherConfig applyPatch(LauncherConfig config, JSONObject patch) {
        if (patch == null) throw new IllegalArgumentException("Config patch object is required");
        LauncherConfigBuilder b = config.toBuilder();
        applyUiFields(config, patch, b);
        applyTelemetryAndUpdateFields(config, patch, b);
        applyRuntimeLimitFields(config, patch, b);
        applyListFields(config, patch, b);
        return b.build();
    }

    static JSONObject toConfigSchemaJson(LauncherConfig c) throws JSONException {
        return ConfigSchemaBuilder.build(c);
    }

    private static void applyUiFields(LauncherConfig config, JSONObject patch, LauncherConfigBuilder b) {
        if (patch.has("theme")) {
            String theme = patch.optString("theme", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidId(theme)) throw new IllegalArgumentException("Invalid theme id: " + theme);
            b.theme(theme);
        }
        if (patch.has("themeOverrides")) {
            if (patch.isNull("themeOverrides")) {
                b.themeOverridesJson("");
            } else {
                JSONObject ov = patch.optJSONObject("themeOverrides");
                if (ov == null) throw new IllegalArgumentException("themeOverrides must be a JSON object or null");
                if (ov.length() == 0) {
                    b.themeOverridesJson("");
                } else {
                    BuiltInThemes.NAVY.withOverrides(ov);
                    b.themeOverridesJson(ov.toString());
                }
            }
        }
        if (patch.has("allowLocalDexPlugins")) {
            b.allowLocalDexPlugins(patch.optBoolean("allowLocalDexPlugins", config.allowLocalDexPlugins));
        }
        if (patch.has("splashEnabled")) b.splashEnabled(patch.optBoolean("splashEnabled", config.splashEnabled));
        if (patch.has("splashDurationMs")) {
            b.splashDurationMs(requireRange(patch.optInt("splashDurationMs", config.splashDurationMs),
                    0, 30000, "splashDurationMs"));
        }
        if (patch.has("splashTitle")) b.splashTitle(requireMaxLen(patch.optString("splashTitle", ""), 32, "splashTitle"));
        if (patch.has("splashSubtitle")) b.splashSubtitle(requireMaxLen(patch.optString("splashSubtitle", ""), 48, "splashSubtitle"));
        if (patch.has("showClock")) b.showClock(patch.optBoolean("showClock", config.showClock));
        if (patch.has("headerTitle")) b.headerTitle(requireMaxLen(patch.optString("headerTitle", ""), 32, "headerTitle"));
        if (patch.has("appsTitle")) b.appsTitle(requireMaxLen(patch.optString("appsTitle", ""), 32, "appsTitle"));
        if (patch.has("settingsTitle")) b.settingsTitle(requireMaxLen(patch.optString("settingsTitle", ""), 40, "settingsTitle"));
        if (patch.has("watermarkText")) b.watermarkText(requireMaxLen(patch.optString("watermarkText", ""), 32, "watermarkText"));
        if (patch.has("shelfScale")) {
            double sc = patch.optDouble("shelfScale", config.shelfScale);
            if (sc < 0.8 || sc > 1.25) throw new IllegalArgumentException("shelfScale must be between 0.8 and 1.25");
            b.shelfScale((float) sc);
        }
        if (patch.has("logLevel")) {
            String lvl = patch.optString("logLevel", "info");
            if (AppLogger.Level.parse(lvl, null) == null) throw new IllegalArgumentException("Invalid logLevel: " + lvl);
            b.logLevel(lvl.toLowerCase(Locale.ROOT));
        }
    }

    private static void applyTelemetryAndUpdateFields(LauncherConfig config, JSONObject patch, LauncherConfigBuilder b) {
        if (patch.has("otlpEnabled")) b.otlpEnabled(patch.optBoolean("otlpEnabled", config.otlpEnabled));
        if (patch.has("otlpEndpoint")) {
            String ep = patch.optString("otlpEndpoint", "").trim();
            String nextEndpoint = "";
            if (!ep.isEmpty()) {
                UrlValidator.Result res = UrlValidator.validateTelemetryUrl(ep);
                if (!res.valid) throw new IllegalArgumentException("Invalid otlpEndpoint: " + res.error);
                nextEndpoint = res.normalizedUrl;
            }
            b.otlpEndpoint(nextEndpoint);
            if (!nextEndpoint.equals(config.otlpEndpoint) && !patch.has("otlpUser") && !patch.has("otlpPassword")) {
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
        if (patch.has("otlpUser")) b.otlpUser(patch.optString("otlpUser", ""));
        if (patch.has("otlpPassword")) b.otlpPassword(patch.optString("otlpPassword", ""));
        if (patch.has("hostName")) {
            String hn = patch.optString("hostName", "").trim();
            if (hn.isEmpty() || hn.length() > 64) throw new IllegalArgumentException("hostName must be 1..64 characters");
            b.hostName(hn);
        }
        if (patch.has("environment")) {
            String env = patch.optString("environment", "").trim();
            if (env.isEmpty() || env.length() > 64) throw new IllegalArgumentException("environment must be 1..64 characters");
            b.environment(env);
        }
        if (patch.has("otlpIntervalSec")) b.otlpIntervalSec(requireRange(patch.optInt("otlpIntervalSec", config.otlpIntervalSec), 15, 3600, "otlpIntervalSec"));
        if (patch.has("otlpConnectTimeoutMs")) b.otlpConnectTimeoutMs(requireRange(patch.optInt("otlpConnectTimeoutMs", config.otlpConnectTimeoutMs), 1000, 60000, "otlpConnectTimeoutMs"));
        if (patch.has("otlpReadTimeoutMs")) b.otlpReadTimeoutMs(requireRange(patch.optInt("otlpReadTimeoutMs", config.otlpReadTimeoutMs), 2000, 120000, "otlpReadTimeoutMs"));
        if (patch.has("otlpMaxBackoffSec")) b.otlpMaxBackoffSec(requireRange(patch.optInt("otlpMaxBackoffSec", config.otlpMaxBackoffSec), 30, 3600, "otlpMaxBackoffSec"));
        if (patch.has("observabilityEnabled")) b.observabilityEnabled(patch.optBoolean("observabilityEnabled", config.observabilityEnabled));
        if (patch.has("otlpLogsEnabled")) b.otlpLogsEnabled(patch.optBoolean("otlpLogsEnabled", config.otlpLogsEnabled));
        if (patch.has("otlpLogsEndpoint")) {
            String ep = patch.optString("otlpLogsEndpoint", "").trim();
            if (ep.isEmpty()) {
                b.otlpLogsEndpoint("");
            } else {
                UrlValidator.Result res = UrlValidator.validateTelemetryUrl(ep);
                if (!res.valid) throw new IllegalArgumentException("Invalid otlpLogsEndpoint: " + res.error);
                b.otlpLogsEndpoint(res.normalizedUrl);
            }
        }
        if (patch.has("otlpLogsStream")) {
            String stream = patch.optString("otlpLogsStream", "").trim();
            if (!stream.matches("[A-Za-z0-9_:]{1,64}")) {
                throw new IllegalArgumentException("Invalid otlpLogsStream (allowed: letters, numbers, _ and : up to 64 chars)");
            }
            b.otlpLogsStream(stream);
        }
        if (patch.has("otlpLogsQueueCapacity")) {
            b.otlpLogsQueueCapacity(requireRange(
                    patch.optInt("otlpLogsQueueCapacity", config.otlpLogsQueueCapacity), 16, 4096, "otlpLogsQueueCapacity"));
        }
        if (patch.has("otlpLogsBatchSize")) {
            b.otlpLogsBatchSize(requireRange(
                    patch.optInt("otlpLogsBatchSize", config.otlpLogsBatchSize), 1, 200, "otlpLogsBatchSize"));
        }
        if (patch.has("otlpLogsFlushIntervalMs")) {
            b.otlpLogsFlushIntervalMs(requireRange(
                    patch.optInt("otlpLogsFlushIntervalMs", config.otlpLogsFlushIntervalMs), 100, 60000, "otlpLogsFlushIntervalMs"));
        }
        if (patch.has("otlpLogsMaxRetries")) {
            b.otlpLogsMaxRetries(requireRange(
                    patch.optInt("otlpLogsMaxRetries", config.otlpLogsMaxRetries), 0, 5, "otlpLogsMaxRetries"));
        }
        if (patch.has("autoUpdateEnabled")) b.autoUpdateEnabled(patch.optBoolean("autoUpdateEnabled", config.autoUpdateEnabled));
        if (patch.has("autoUpdateAutoInstall")) b.autoUpdateAutoInstall(patch.optBoolean("autoUpdateAutoInstall", config.autoUpdateAutoInstall));
        if (patch.has("autoUpdateCheckIntervalHours")) {
            b.autoUpdateCheckIntervalHours(requireRange(
                    patch.optInt("autoUpdateCheckIntervalHours", config.autoUpdateCheckIntervalHours),
                    1, 168, "autoUpdateCheckIntervalHours"));
        }
        if (patch.has("autoUpdateRepo")) {
            String repo = patch.optString("autoUpdateRepo", "").trim();
            if (!GitHubReleaseParser.isValidRepoSlug(repo)) {
                throw new IllegalArgumentException("Invalid autoUpdateRepo (expected owner/repo): " + repo);
            }
            b.autoUpdateRepo(repo);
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
        if (patch.has("updateConnectTimeoutMs")) b.updateConnectTimeoutMs(requireRange(patch.optInt("updateConnectTimeoutMs", config.updateConnectTimeoutMs), 1000, 60000, "updateConnectTimeoutMs"));
        if (patch.has("updateReadTimeoutMs")) b.updateReadTimeoutMs(requireRange(patch.optInt("updateReadTimeoutMs", config.updateReadTimeoutMs), 2000, 120000, "updateReadTimeoutMs"));
        if (patch.has("updateMaxRedirects")) b.updateMaxRedirects(requireRange(patch.optInt("updateMaxRedirects", config.updateMaxRedirects), 0, 15, "updateMaxRedirects"));
    }

    private static void applyRuntimeLimitFields(LauncherConfig config, JSONObject patch, LauncherConfigBuilder b) {
        if (patch.has("apiToken")) b.apiToken(patch.optString("apiToken", ""));
        if (patch.has("apiPort")) b.apiPort(requireRange(patch.optInt("apiPort", config.apiPort), 1024, 65535, "apiPort"));
        if (patch.has("httpSocketTimeoutMs")) b.httpSocketTimeoutMs(requireRange(patch.optInt("httpSocketTimeoutMs", config.httpSocketTimeoutMs), 1000, 120000, "httpSocketTimeoutMs"));
        if (patch.has("httpWorkerThreads")) b.httpWorkerThreads(requireRange(patch.optInt("httpWorkerThreads", config.httpWorkerThreads), 1, 16, "httpWorkerThreads"));
        if (patch.has("httpMaxQueue")) b.httpMaxQueue(requireRange(patch.optInt("httpMaxQueue", config.httpMaxQueue), 4, 128, "httpMaxQueue"));
        if (patch.has("httpMaxBodyBytes")) b.httpMaxBodyBytes(requireRange(patch.optInt("httpMaxBodyBytes", config.httpMaxBodyBytes), 16 * 1024, 4 * 1024 * 1024, "httpMaxBodyBytes"));
        if (patch.has("apkMaxBytes")) {
            long bytes = patch.optLong("apkMaxBytes", config.apkMaxBytes);
            if (bytes < 1024L * 1024L || bytes > 500L * 1024L * 1024L) {
                throw new IllegalArgumentException("apkMaxBytes must be between 1048576 and 524288000");
            }
            b.apkMaxBytes(bytes);
        }
        if (patch.has("apkConnectTimeoutMs")) b.apkConnectTimeoutMs(requireRange(patch.optInt("apkConnectTimeoutMs", config.apkConnectTimeoutMs), 1000, 60000, "apkConnectTimeoutMs"));
        if (patch.has("apkReadTimeoutMs")) b.apkReadTimeoutMs(requireRange(patch.optInt("apkReadTimeoutMs", config.apkReadTimeoutMs), 2000, 300000, "apkReadTimeoutMs"));
        if (patch.has("apkMaxRedirects")) b.apkMaxRedirects(requireRange(patch.optInt("apkMaxRedirects", config.apkMaxRedirects), 0, 15, "apkMaxRedirects"));
        if (patch.has("maxAssetUploadBytes")) b.maxAssetUploadBytes(requireRange(patch.optInt("maxAssetUploadBytes", config.maxAssetUploadBytes), 64 * 1024, 32 * 1024 * 1024, "maxAssetUploadBytes"));
        if (patch.has("maxPluginUploadBytes")) b.maxPluginUploadBytes(requireRange(patch.optInt("maxPluginUploadBytes", config.maxPluginUploadBytes), 32 * 1024, 8 * 1024 * 1024, "maxPluginUploadBytes"));
        if (patch.has("maxApps")) b.maxApps(requireRange(patch.optInt("maxApps", config.maxApps), 12, 500, "maxApps"));
        if (patch.has("maxPins")) b.maxPins(requireRange(patch.optInt("maxPins", config.maxPins), 1, 20, "maxPins"));
        if (patch.has("maxHidden")) b.maxHidden(requireRange(patch.optInt("maxHidden", config.maxHidden), 10, 500, "maxHidden"));
        if (patch.has("mediaMaxWidth")) b.mediaMaxWidth(requireRange(patch.optInt("mediaMaxWidth", config.mediaMaxWidth), 320, 3840, "mediaMaxWidth"));
        if (patch.has("mediaMaxHeight")) b.mediaMaxHeight(requireRange(patch.optInt("mediaMaxHeight", config.mediaMaxHeight), 180, 2160, "mediaMaxHeight"));
    }

    private static void applyListFields(LauncherConfig config, JSONObject patch, LauncherConfigBuilder b) {
        int maxPins = patch.has("maxPins") ? patch.optInt("maxPins", config.maxPins) : config.maxPins;
        int maxHidden = patch.has("maxHidden") ? patch.optInt("maxHidden", config.maxHidden) : config.maxHidden;
        if (patch.has("pins")) {
            JSONArray arr = patch.optJSONArray("pins");
            if (arr != null) b.pinnedPackages(validatePackageList(arr, maxPins));
        }
        if (patch.has("hidden")) {
            JSONArray arr = patch.optJSONArray("hidden");
            if (arr != null) b.hiddenPackages(validatePackageList(arr, maxHidden));
        }
        if (patch.has("managedApps")) {
            JSONArray arr = patch.optJSONArray("managedApps");
            if (arr == null) throw new IllegalArgumentException("managedApps must be an array");
            List<ManagedAppSpec> specs = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < arr.length() && specs.size() < 32; i++) {
                ManagedAppSpec spec = ManagedAppSpec.fromJson(arr.optJSONObject(i));
                if (seen.add(spec.packageName)) specs.add(spec);
            }
            b.managedApps(specs);
        }
    }

    private static List<String> validatePackageList(JSONArray arr, int max) {
        List<String> cleaned = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            String p = arr.optString(i, "").trim();
            if (p.isEmpty()) continue;
            if (!UrlValidator.isValidPackageName(p)) throw new IllegalArgumentException("Invalid packageName: " + p);
            if (!cleaned.contains(p)) cleaned.add(p);
            if (cleaned.size() >= max) break;
        }
        return cleaned;
    }

    private static int requireRange(int val, int min, int max, String name) {
        if (val < min || val > max) throw new IllegalArgumentException(name + " must be between " + min + " and " + max);
        return val;
    }

    private static String requireMaxLen(String val, int max, String name) {
        if (val.length() > max) throw new IllegalArgumentException(name + " max length is " + max);
        return val;
    }
}
