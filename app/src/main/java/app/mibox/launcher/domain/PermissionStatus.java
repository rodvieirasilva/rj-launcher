package app.mibox.launcher.domain;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-JVM snapshot of Android TV permissions & system capabilities required or recommended
 * by RJ Super Launcher, used by both the TV D-pad checklist UI and REST/MCP APIs.
 */
public final class PermissionStatus {

    public static final String ID_INSTALL_UNKNOWN_APPS = "install_unknown_apps";
    public static final String ID_DEFAULT_HOME = "default_home_launcher";
    public static final String ID_BATTERY_OPTIMIZATION = "battery_optimization";
    public static final String ID_NOTIFICATIONS = "notifications";
    public static final String ID_THEMES_STORAGE = "themes_folder_writable";
    public static final String ID_NETWORK_ACCESS = "network_access";

    public static final class Item {
        public final String id;
        public final String label;
        public final String description;
        public final boolean granted;
        public final boolean required;
        public final String settingsHint;

        public Item(String id, String label, String description,
                    boolean granted, boolean required, String settingsHint) {
            this.id = id != null ? id : "";
            this.label = label != null ? label : "";
            this.description = description != null ? description : "";
            this.granted = granted;
            this.required = required;
            this.settingsHint = settingsHint != null ? settingsHint : "";
        }

        public JSONObject toJson() throws JSONException {
            return new JSONObject()
                    .put("id", id)
                    .put("label", label)
                    .put("description", description)
                    .put("granted", granted)
                    .put("required", required)
                    .put("settingsHint", settingsHint);
        }
    }

    public final List<Item> items;
    public final int grantedCount;
    public final int totalCount;
    public final int missingCount;
    public final int missingRequiredCount;
    public final boolean allGranted;
    public final boolean allRequiredGranted;

    public PermissionStatus(List<Item> rawItems) {
        List<Item> copy = rawItems != null ? new ArrayList<>(rawItems) : new ArrayList<>();
        this.items = Collections.unmodifiableList(copy);
        int granted = 0;
        int missingReq = 0;
        for (Item item : copy) {
            if (item.granted) {
                granted++;
            } else if (item.required) {
                missingReq++;
            }
        }
        this.grantedCount = granted;
        this.totalCount = copy.size();
        this.missingCount = copy.size() - granted;
        this.missingRequiredCount = missingReq;
        this.allGranted = this.missingCount == 0;
        this.allRequiredGranted = missingReq == 0;
    }

    public JSONObject toJson() throws JSONException {
        JSONArray arr = new JSONArray();
        for (Item item : items) arr.put(item.toJson());
        return new JSONObject()
                .put("allGranted", allGranted)
                .put("allRequiredGranted", allRequiredGranted)
                .put("grantedCount", grantedCount)
                .put("totalCount", totalCount)
                .put("missingCount", missingCount)
                .put("missingRequiredCount", missingRequiredCount)
                .put("permissions", arr);
    }
}
