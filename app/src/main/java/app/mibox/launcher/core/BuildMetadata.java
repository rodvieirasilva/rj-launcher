package app.mibox.launcher.core;

import org.json.JSONException;
import org.json.JSONObject;

/** Build-time version, Git commit, and UTC timestamp metadata. */
public final class BuildMetadata {
    public final String versionName;
    public final int versionCode;
    public final String gitSha;
    public final String buildTimeUtc;
    public final String repoUrl;

    public BuildMetadata(String versionName, int versionCode, String gitSha, String buildTimeUtc, String repoUrl) {
        this.versionName = versionName != null ? versionName : "0.0.0";
        this.versionCode = versionCode;
        this.gitSha = gitSha != null ? gitSha : "unknown";
        this.buildTimeUtc = buildTimeUtc != null ? buildTimeUtc : "unknown";
        this.repoUrl = repoUrl != null ? repoUrl : "";
    }

    public String releaseUrl() {
        if (repoUrl.isEmpty()) {
            return "";
        }
        String base = repoUrl.endsWith("/") ? repoUrl.substring(0, repoUrl.length() - 1) : repoUrl;
        if (!"unknown".equals(gitSha) && !gitSha.isEmpty()) {
            return base + "/commit/" + gitSha;
        }
        return base + "/releases/tag/v" + versionName;
    }

    public String compactLabel() {
        return "v" + versionName + " (" + gitSha + ") • " + buildTimeUtc;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("version", versionName);
        o.put("versionCode", versionCode);
        o.put("gitSha", gitSha);
        o.put("buildTimeUtc", buildTimeUtc);
        o.put("repoUrl", repoUrl);
        o.put("releaseUrl", releaseUrl());
        return o;
    }
}
