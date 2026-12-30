package app.mibox.launcher.domain;

import org.json.JSONException;
import org.json.JSONObject;

/** Plain-JVM representation of an installed launchable application. */
public final class AppSummary {
    public final String packageName;
    public final String label;
    public final String activityName;
    public final String versionName;
    public final long versionCode;
    public final boolean pinned;
    public final boolean hidden;
    public final boolean leanback;

    public AppSummary(
            String packageName,
            String label,
            String activityName,
            String versionName,
            long versionCode,
            boolean pinned,
            boolean hidden,
            boolean leanback) {
        this.packageName = packageName;
        this.label = label;
        this.activityName = activityName != null ? activityName : "";
        this.versionName = versionName != null ? versionName : "";
        this.versionCode = versionCode;
        this.pinned = pinned;
        this.hidden = hidden;
        this.leanback = leanback;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("packageName", packageName);
        o.put("label", label);
        o.put("activityName", activityName);
        o.put("versionName", versionName);
        o.put("versionCode", versionCode);
        o.put("pinned", pinned);
        o.put("hidden", hidden);
        o.put("leanback", leanback);
        return o;
    }
}
