package app.mibox.launcher.domain;

import org.json.JSONException;
import org.json.JSONObject;

/** Immutable snapshot of GitHub Releases self-update status. */
public final class UpdateStatus {

    public final boolean enabled;
    public final boolean autoInstall;
    public final String repo;
    public final String currentVersion;
    public final String latestVersion;
    public final String tagName;
    public final boolean updateAvailable;
    public final String apkUrl;
    public final String sha256;
    public final long apkSizeBytes;
    public final String releaseUrl;
    public final String releaseNotes;
    public final long lastCheckedEpochMs;
    public final boolean installing;
    public final String lastError;

    public UpdateStatus(
            boolean enabled,
            boolean autoInstall,
            String repo,
            String currentVersion,
            String latestVersion,
            String tagName,
            boolean updateAvailable,
            String apkUrl,
            String sha256,
            long apkSizeBytes,
            String releaseUrl,
            String releaseNotes,
            long lastCheckedEpochMs,
            boolean installing,
            String lastError) {
        this.enabled = enabled;
        this.autoInstall = autoInstall;
        this.repo = repo != null ? repo : "";
        this.currentVersion = currentVersion != null ? currentVersion : "0.0.0";
        this.latestVersion = latestVersion != null ? latestVersion : "";
        this.tagName = tagName != null ? tagName : "";
        this.updateAvailable = updateAvailable;
        this.apkUrl = apkUrl != null ? apkUrl : "";
        this.sha256 = sha256 != null ? sha256 : "";
        this.apkSizeBytes = Math.max(0L, apkSizeBytes);
        this.releaseUrl = releaseUrl != null ? releaseUrl : "";
        this.releaseNotes = releaseNotes != null ? releaseNotes : "";
        this.lastCheckedEpochMs = Math.max(0L, lastCheckedEpochMs);
        this.installing = installing;
        this.lastError = lastError != null ? lastError : "";
    }

    public static UpdateStatus idle(boolean enabled, boolean autoInstall, String repo, String currentVersion) {
        return new UpdateStatus(
                enabled, autoInstall, repo, currentVersion,
                "", "", false, "", "", 0L, "", "", 0L, false, "");
    }

    public UpdateStatus withInstalling(boolean isInstalling, String error) {
        return new UpdateStatus(
                enabled, autoInstall, repo, currentVersion,
                latestVersion, tagName, updateAvailable,
                apkUrl, sha256, apkSizeBytes, releaseUrl, releaseNotes,
                lastCheckedEpochMs, isInstalling,
                error != null ? error : lastError);
    }

    public UpdateStatus withConfig(boolean isEnabled, boolean isAutoInstall, String repoSlug) {
        return new UpdateStatus(
                isEnabled, isAutoInstall, repoSlug, currentVersion,
                latestVersion, tagName, updateAvailable,
                apkUrl, sha256, apkSizeBytes, releaseUrl, releaseNotes,
                lastCheckedEpochMs, installing, lastError);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("enabled", enabled);
        o.put("autoInstall", autoInstall);
        o.put("repo", repo);
        o.put("currentVersion", currentVersion);
        o.put("latestVersion", latestVersion);
        o.put("tagName", tagName);
        o.put("updateAvailable", updateAvailable);
        o.put("apkUrl", apkUrl);
        o.put("sha256", sha256);
        o.put("apkSizeBytes", apkSizeBytes);
        o.put("releaseUrl", releaseUrl);
        o.put("releaseNotes", releaseNotes);
        o.put("lastCheckedEpochMs", lastCheckedEpochMs);
        o.put("installing", installing);
        o.put("lastError", lastError);
        return o;
    }
}
