package app.mibox.launcher.config;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-JVM JSON serialization (redacted public view + app-private storage view)
 * and storage deserialization for {@link LauncherConfig}.
 */
final class LauncherConfigCodec {

    private LauncherConfigCodec() {}

    static JSONObject toPublicJson(LauncherConfig c) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("apiEnabled", c.apiEnabled);
        o.put("apiPort", c.apiPort);
        o.put("apiAuthEnabled", c.hasApiAuth());
        o.put("httpSocketTimeoutMs", c.httpSocketTimeoutMs);
        o.put("httpWorkerThreads", c.httpWorkerThreads);
        o.put("httpMaxQueue", c.httpMaxQueue);
        o.put("httpMaxBodyBytes", c.httpMaxBodyBytes);

        o.put("otlpEnabled", c.otlpEnabled);
        o.put("otlpEndpoint", c.otlpEndpoint);
        o.put("otlpHostHeader", c.otlpHostHeader);
        o.put("otlpAuthConfigured", c.hasOtlpCredentials());
        o.put("hostName", c.hostName);
        o.put("environment", c.environment);
        o.put("otlpIntervalSec", c.otlpIntervalSec);
        o.put("otlpConnectTimeoutMs", c.otlpConnectTimeoutMs);
        o.put("otlpReadTimeoutMs", c.otlpReadTimeoutMs);
        o.put("otlpMaxBackoffSec", c.otlpMaxBackoffSec);

        o.put("observabilityEnabled", c.observabilityEnabled);
        o.put("otlpLogsEnabled", c.otlpLogsEnabled);
        o.put("otlpLogsEndpoint", c.otlpLogsEndpoint);
        o.put("otlpLogsStream", c.otlpLogsStream);
        o.put("otlpLogsQueueCapacity", c.otlpLogsQueueCapacity);
        o.put("otlpLogsBatchSize", c.otlpLogsBatchSize);
        o.put("otlpLogsFlushIntervalMs", c.otlpLogsFlushIntervalMs);
        o.put("otlpLogsMaxRetries", c.otlpLogsMaxRetries);

        o.put("autoUpdateEnabled", c.autoUpdateEnabled);
        o.put("autoUpdateAutoInstall", c.autoUpdateAutoInstall);
        o.put("autoUpdateRepo", c.autoUpdateRepo);
        o.put("autoUpdateCheckIntervalHours", c.autoUpdateCheckIntervalHours);
        o.put("updateApiBaseUrl", c.updateApiBaseUrl);
        o.put("updateConnectTimeoutMs", c.updateConnectTimeoutMs);
        o.put("updateReadTimeoutMs", c.updateReadTimeoutMs);
        o.put("updateMaxRedirects", c.updateMaxRedirects);

        o.put("apkMaxBytes", c.apkMaxBytes);
        o.put("apkConnectTimeoutMs", c.apkConnectTimeoutMs);
        o.put("apkReadTimeoutMs", c.apkReadTimeoutMs);
        o.put("apkMaxRedirects", c.apkMaxRedirects);

        o.put("maxAssetUploadBytes", c.maxAssetUploadBytes);
        o.put("maxPluginUploadBytes", c.maxPluginUploadBytes);
        o.put("maxApps", c.maxApps);
        o.put("maxPins", c.maxPins);
        o.put("maxHidden", c.maxHidden);
        o.put("mediaMaxWidth", c.mediaMaxWidth);
        o.put("mediaMaxHeight", c.mediaMaxHeight);

        o.put("theme", c.theme);
        o.put("themeOverrides", c.parsedThemeOverrides());
        o.put("allowLocalDexPlugins", c.allowLocalDexPlugins);
        o.put("splashEnabled", c.splashEnabled);
        o.put("splashDurationMs", c.splashDurationMs);
        o.put("splashTitle", c.splashTitle);
        o.put("splashSubtitle", c.splashSubtitle);
        o.put("showClock", c.showClock);
        o.put("headerTitle", c.headerTitle);
        o.put("appsTitle", c.appsTitle);
        o.put("settingsTitle", c.settingsTitle);
        o.put("watermarkText", c.watermarkText);
        o.put("shelfScale", c.shelfScale);
        o.put("logLevel", c.logLevel);

        o.put("pins", new JSONArray(c.pinnedPackages));
        o.put("hidden", new JSONArray(c.hiddenPackages));
        JSONArray managed = new JSONArray();
        for (ManagedAppSpec spec : c.managedApps) {
            managed.put(spec.toJson());
        }
        o.put("managedApps", managed);
        return o;
    }

    static JSONObject toStorageJson(LauncherConfig c) throws JSONException {
        JSONObject o = toPublicJson(c);
        o.put("apiToken", c.apiToken);
        o.put("otlpUser", c.otlpUser);
        o.put("otlpPassword", c.otlpPassword);
        return o;
    }

    static LauncherConfig fromStorageJson(JSONObject o, LauncherConfig defaults) {
        if (o == null) return defaults;
        LauncherConfigBuilder b = defaults.toBuilder();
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
        if (o.has("observabilityEnabled")) b.observabilityEnabled(o.optBoolean("observabilityEnabled", defaults.observabilityEnabled));
        if (o.has("otlpLogsEnabled")) b.otlpLogsEnabled(o.optBoolean("otlpLogsEnabled", defaults.otlpLogsEnabled));
        if (o.has("otlpLogsEndpoint")) b.otlpLogsEndpoint(o.optString("otlpLogsEndpoint", defaults.otlpLogsEndpoint));
        if (o.has("otlpLogsStream")) b.otlpLogsStream(o.optString("otlpLogsStream", defaults.otlpLogsStream));
        if (o.has("otlpLogsQueueCapacity")) b.otlpLogsQueueCapacity(o.optInt("otlpLogsQueueCapacity", defaults.otlpLogsQueueCapacity));
        if (o.has("otlpLogsBatchSize")) b.otlpLogsBatchSize(o.optInt("otlpLogsBatchSize", defaults.otlpLogsBatchSize));
        if (o.has("otlpLogsFlushIntervalMs")) b.otlpLogsFlushIntervalMs(o.optInt("otlpLogsFlushIntervalMs", defaults.otlpLogsFlushIntervalMs));
        if (o.has("otlpLogsMaxRetries")) b.otlpLogsMaxRetries(o.optInt("otlpLogsMaxRetries", defaults.otlpLogsMaxRetries));
        if (o.has("autoUpdateEnabled")) b.autoUpdateEnabled(o.optBoolean("autoUpdateEnabled", defaults.autoUpdateEnabled));
        if (o.has("autoUpdateAutoInstall")) b.autoUpdateAutoInstall(o.optBoolean("autoUpdateAutoInstall", defaults.autoUpdateAutoInstall));
        if (o.has("autoUpdateRepo")) b.autoUpdateRepo(o.optString("autoUpdateRepo", defaults.autoUpdateRepo));
        if (o.has("autoUpdateCheckIntervalHours")) {
            b.autoUpdateCheckIntervalHours(o.optInt("autoUpdateCheckIntervalHours", defaults.autoUpdateCheckIntervalHours));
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
        if (o.has("allowLocalDexPlugins")) b.allowLocalDexPlugins(o.optBoolean("allowLocalDexPlugins", defaults.allowLocalDexPlugins));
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
}
