package app.mibox.launcher.core;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import app.mibox.launcher.config.LauncherConfig;

/**
 * Stable product-analytics / user-interaction event taxonomy and helpers.
 *
 * <p>Event names follow the backend log/analytics taxonomy {@code domain.object.action}:</p>
 * <ul>
 *   <li>{@code api.request} - embedded REST/MCP request completed</li>
 *   <li>{@code app.launch} - an app was launched from TV UI or the REST/MCP API</li>
 *   <li>{@code theme.change} - active theme changed</li>
 *   <li>{@code favorite.pin} / {@code favorite.unpin} / {@code favorite.reorder} - home shelf pins changed</li>
 *   <li>{@code settings.change} - runtime configuration changed (key names only, never values)</li>
 * </ul>
 * Every event carries {@code session_id} (a random per-process id) and never logs credentials or PII.
 */
public final class AnalyticsEvents {

    public static final String API_REQUEST = "api.request";
    public static final String APP_LAUNCH = "app.launch";
    public static final String THEME_CHANGE = "theme.change";
    public static final String FAVORITE_PIN = "favorite.pin";
    public static final String FAVORITE_UNPIN = "favorite.unpin";
    public static final String FAVORITE_REORDER = "favorite.reorder";
    public static final String SETTINGS_CHANGE = "settings.change";

    private static final String SESSION_ID =
            UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    private AnalyticsEvents() {}

    /** Pseudonymous random per-process session id attached to interaction analytics events. */
    public static String sessionId() {
        return SESSION_ID;
    }

    public static void trackAppLaunch(String packageName, String source, boolean ok, int status) {
        JSONObject fields = new JSONObject();
        put(fields, "package_name", packageName != null ? packageName : "");
        put(fields, "source", source != null ? source : "unknown");
        put(fields, "success", ok);
        put(fields, "http_status", status);
        put(fields, "session_id", SESSION_ID);
        AppLogger.event(APP_LAUNCH, "Analytics", ok ? "App launched" : "App launch failed", fields);
    }

    /** Emits theme/settings/favorite events by diffing the previous and updated config. */
    public static void trackConfigChange(LauncherConfig previous, LauncherConfig updated) {
        if (previous == null || updated == null) return;
        if (!previous.theme.equals(updated.theme)) {
            JSONObject fields = new JSONObject();
            put(fields, "theme", updated.theme);
            put(fields, "previous_theme", previous.theme);
            put(fields, "source", "config");
            put(fields, "session_id", SESSION_ID);
            AppLogger.event(THEME_CHANGE, "Analytics", "Theme changed", fields);
        }
        trackPinDiff(previous.pinnedPackages, updated.pinnedPackages);
        String changed = changedKeys(previous, updated);
        if (!changed.isEmpty()) {
            JSONObject fields = new JSONObject();
            put(fields, "changed_keys", changed);
            put(fields, "source", "config");
            put(fields, "session_id", SESSION_ID);
            AppLogger.event(SETTINGS_CHANGE, "Analytics", "Settings changed", fields);
        }
    }

    /** Comma-separated sorted names of public config keys whose values changed. */
    public static String changedKeys(LauncherConfig previous, LauncherConfig updated) {
        if (previous == null || updated == null) return "";
        try {
            JSONObject before = previous.toPublicJson();
            JSONObject after = updated.toPublicJson();
            List<String> changed = new ArrayList<>();
            Iterator<String> keys = after.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object oldVal = before.opt(key);
                Object newVal = after.opt(key);
                if (!String.valueOf(oldVal).equals(String.valueOf(newVal))) {
                    changed.add(key);
                }
            }
            Collections.sort(changed);
            return String.join(",", changed);
        } catch (JSONException | RuntimeException e) {
            return "";
        }
    }

    private static void trackPinDiff(List<String> previous, List<String> updated) {
        List<String> prev = previous != null ? previous : Collections.<String>emptyList();
        List<String> next = updated != null ? updated : Collections.<String>emptyList();
        for (String pkg : next) {
            if (!prev.contains(pkg)) emitFavoriteEvent(FAVORITE_PIN, pkg, next.size());
        }
        for (String pkg : prev) {
            if (!next.contains(pkg)) emitFavoriteEvent(FAVORITE_UNPIN, pkg, next.size());
        }
        if (prev.size() == next.size() && prev.containsAll(next) && !prev.equals(next)) {
            emitFavoriteEvent(FAVORITE_REORDER, "", next.size());
        }
    }

    private static void emitFavoriteEvent(String event, String packageName, int totalPins) {
        JSONObject fields = new JSONObject();
        put(fields, "package_name", packageName);
        put(fields, "total_pins", totalPins);
        put(fields, "source", "config");
        put(fields, "session_id", SESSION_ID);
        AppLogger.event(event, "Analytics",
                FAVORITE_PIN.equals(event) ? "Favorite pinned"
                        : FAVORITE_UNPIN.equals(event) ? "Favorite unpinned" : "Favorites reordered",
                fields);
    }

    private static void put(JSONObject obj, String key, Object value) {
        try {
            obj.put(key, value);
        } catch (JSONException ignored) {
            // JSON keys above are constant and valid
        }
    }
}
