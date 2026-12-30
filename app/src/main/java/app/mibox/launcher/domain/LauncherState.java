package app.mibox.launcher.domain;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.UrlValidator;

/**
 * Pure-JVM thread-safe state holder for pinned apps, hidden apps, and validated runtime config patches.
 * Field validation and schema generation live in {@link ConfigPatchValidator}.
 */
public final class LauncherState {

    public static final int MAX_PINS = LauncherConfig.DEFAULT_MAX_PINS;
    public static final int MAX_HIDDEN = LauncherConfig.DEFAULT_MAX_HIDDEN;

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
        if (requested == null) throw new IllegalArgumentException("pins list is required");
        List<String> cleaned = new ArrayList<>();
        for (String pkg : requested) {
            if (pkg == null) continue;
            String p = pkg.trim();
            if (p.isEmpty()) continue;
            if (!UrlValidator.isValidPackageName(p)) {
                throw new IllegalArgumentException("Invalid packageName: " + p);
            }
            if (!cleaned.contains(p)) cleaned.add(p);
            if (cleaned.size() >= config.maxPins) break;
        }
        return commit(config.toBuilder().pinnedPackages(cleaned).build());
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
            next.add(Math.max(0, Math.min(index, next.size())), packageName);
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
        if (requested == null) throw new IllegalArgumentException("hidden list is required");
        List<String> cleaned = new ArrayList<>();
        for (String pkg : requested) {
            if (pkg == null) continue;
            String p = pkg.trim();
            if (p.isEmpty()) continue;
            if (!UrlValidator.isValidPackageName(p)) {
                throw new IllegalArgumentException("Invalid packageName: " + p);
            }
            if (!cleaned.contains(p)) cleaned.add(p);
            if (cleaned.size() >= config.maxHidden) break;
        }
        return commit(config.toBuilder().hiddenPackages(cleaned).build());
    }

    public synchronized LauncherConfig toggleHidden(String packageName) {
        if (!UrlValidator.isValidPackageName(packageName)) {
            throw new IllegalArgumentException("Invalid packageName: " + packageName);
        }
        List<String> next = new ArrayList<>(config.hiddenPackages);
        if (next.contains(packageName)) next.remove(packageName);
        else next.add(packageName);
        return commit(config.toBuilder().hiddenPackages(next).build());
    }

    public synchronized LauncherConfig applyConfigPatch(JSONObject patch) {
        return commit(ConfigPatchValidator.applyPatch(config, patch));
    }

    public JSONObject toUiStateJson(String activeScreen, TelemetryStatus telemetry) throws JSONException {
        return toUiStateJson(activeScreen, "", telemetry);
    }

    public JSONObject toUiStateJson(String activeScreen, String focusedControl, TelemetryStatus telemetry)
            throws JSONException {
        JSONObject state = config.toPublicJson();
        state.put("activeScreen", activeScreen != null ? activeScreen : "home");
        state.put("focusedControl", focusedControl != null ? focusedControl : "");
        if (telemetry != null) {
            state.put("telemetry", telemetry.toJson());
        }
        return state;
    }

    /** AI & operator discovery schema listing every live-configurable setting, type, range, default, and current value. */
    public JSONObject toConfigSchemaJson() throws JSONException {
        return ConfigPatchValidator.toConfigSchemaJson(config);
    }

    private LauncherConfig commit(LauncherConfig updated) {
        this.config = updated;
        if (persistence != null) {
            persistence.persist(updated);
        }
        return updated;
    }
}
