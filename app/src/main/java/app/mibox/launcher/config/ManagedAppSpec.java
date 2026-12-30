package app.mibox.launcher.config;

import org.json.JSONException;
import org.json.JSONObject;

import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.updater.GitHubReleaseParser;

/**
 * Immutable configuration entry for tracking and updating an Android app from GitHub Releases.
 */
public final class ManagedAppSpec {

    public final String packageName;
    public final String repo;
    public final String assetPattern;
    public final String checksumAsset;
    public final boolean autoCheck;
    public final boolean autoInstall;

    public ManagedAppSpec(
            String packageName,
            String repo,
            String assetPattern,
            String checksumAsset,
            boolean autoCheck,
            boolean autoInstall) {
        String pkg = packageName != null ? packageName.trim() : "";
        String slug = repo != null ? repo.trim() : "";
        if (!UrlValidator.isValidPackageName(pkg)) {
            throw new IllegalArgumentException("Invalid managed app packageName: " + pkg);
        }
        if (!GitHubReleaseParser.isValidRepoSlug(slug)) {
            throw new IllegalArgumentException("Invalid GitHub repo slug (expected owner/repo): " + slug);
        }
        this.packageName = pkg;
        this.repo = slug;
        this.assetPattern = assetPattern != null ? assetPattern.trim() : "";
        this.checksumAsset = checksumAsset != null ? checksumAsset.trim() : "";
        this.autoCheck = autoCheck;
        this.autoInstall = autoInstall;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("packageName", packageName);
        o.put("repo", repo);
        o.put("assetPattern", assetPattern);
        o.put("checksumAsset", checksumAsset);
        o.put("autoCheck", autoCheck);
        o.put("autoInstall", autoInstall);
        return o;
    }

    public static ManagedAppSpec fromJson(JSONObject o) {
        if (o == null) {
            throw new IllegalArgumentException("Managed app entry must be a JSON object");
        }
        return new ManagedAppSpec(
                o.optString("packageName", ""),
                o.optString("repo", ""),
                o.optString("assetPattern", ""),
                o.optString("checksumAsset", ""),
                o.optBoolean("autoCheck", true),
                o.optBoolean("autoInstall", false));
    }
}
