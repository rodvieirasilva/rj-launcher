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
            if (cleaned.size() >= MAX_PINS) break;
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
        if (next.size() >= MAX_PINS) {
            throw new IllegalArgumentException("Maximum of " + MAX_PINS + " pinned apps reached");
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
            if (cleaned.size() >= MAX_HIDDEN) break;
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
        if (patch.has("showClock")) {
            b.showClock(patch.optBoolean("showClock", config.showClock));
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
        if (patch.has("pins")) {
            JSONArray arr = patch.optJSONArray("pins");
            if (arr != null) {
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    list.add(arr.optString(i, ""));
                }
                b.pinnedPackages(validatePackageList(list, MAX_PINS));
            }
        }
        if (patch.has("hidden")) {
            JSONArray arr = patch.optJSONArray("hidden");
            if (arr != null) {
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    list.add(arr.optString(i, ""));
                }
                b.hiddenPackages(validatePackageList(list, MAX_HIDDEN));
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
