package app.mibox.launcher.updater;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Pattern;

import app.mibox.launcher.core.UrlValidator;

/**
 * Pure-JVM parser for GitHub Releases API payloads and SHA-256 checksum assets.
 */
public final class GitHubReleaseParser {

    public static final String PREFERRED_APK_NAME = "rj-super-launcher.apk";
    private static final int MAX_NOTES_LEN = 500;
    private static final Pattern REPO_PATTERN =
            Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}/[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$");

    private GitHubReleaseParser() {}

    public static final class ReleaseInfo {
        public final String tagName;
        public final String version;
        public final boolean draft;
        public final boolean prerelease;
        public final String releaseUrl;
        public final String releaseNotes;
        public final String apkName;
        public final String apkUrl;
        public final long apkSizeBytes;
        public final String sha256AssetUrl;

        public ReleaseInfo(
                String tagName,
                String version,
                boolean draft,
                boolean prerelease,
                String releaseUrl,
                String releaseNotes,
                String apkName,
                String apkUrl,
                long apkSizeBytes,
                String sha256AssetUrl) {
            this.tagName = tagName;
            this.version = version;
            this.draft = draft;
            this.prerelease = prerelease;
            this.releaseUrl = releaseUrl;
            this.releaseNotes = releaseNotes;
            this.apkName = apkName;
            this.apkUrl = apkUrl;
            this.apkSizeBytes = apkSizeBytes;
            this.sha256AssetUrl = sha256AssetUrl;
        }
    }

    public static boolean isValidRepoSlug(String repo) {
        if (repo == null) return false;
        String trimmed = repo.trim();
        return REPO_PATTERN.matcher(trimmed).matches() && !trimmed.contains("..");
    }

    public static ReleaseInfo parseRelease(JSONObject json) {
        return parseRelease(json, "", "");
    }

    public static ReleaseInfo parseRelease(JSONObject json, String assetPattern, String checksumAssetHint) {
        if (json == null) {
            throw new IllegalArgumentException("Empty GitHub release JSON");
        }
        String tagName = json.optString("tag_name", "").trim();
        SemVer parsed = SemVer.parse(tagName);
        if (parsed == null) {
            throw new IllegalArgumentException("Release tag is not valid SemVer: " + tagName);
        }
        boolean draft = json.optBoolean("draft", false);
        boolean prerelease = json.optBoolean("prerelease", false);
        String htmlUrl = json.optString("html_url", "").trim();
        String body = trimNotes(json.optString("body", ""));

        String patternLower = assetPattern != null ? assetPattern.trim().toLowerCase(Locale.US) : "";
        String checksumHintLower = checksumAssetHint != null ? checksumAssetHint.trim().toLowerCase(Locale.US) : "";

        String apkName = "";
        String apkUrl = "";
        long apkSize = 0L;
        int bestApkScore = -1;

        String exactShaUrl = "";
        String matchingApkShaUrl = "";
        String sumsFileUrl = "";
        String fallbackShaUrl = "";

        JSONArray assets = json.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "").trim();
                String dlUrl = asset.optString("browser_download_url", "").trim();
                if (name.isEmpty() || dlUrl.isEmpty()) continue;

                String lower = name.toLowerCase(Locale.US);
                if (lower.endsWith(".apk")) {
                    int score = scoreApkAsset(lower, patternLower);
                    if (score > bestApkScore) {
                        bestApkScore = score;
                        apkName = name;
                        apkUrl = dlUrl;
                        apkSize = Math.max(0L, asset.optLong("size", 0L));
                    }
                }
            }

            String apkShaExpected = !apkName.isEmpty() ? (apkName.toLowerCase(Locale.US) + ".sha256") : "";
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "").trim();
                String dlUrl = asset.optString("browser_download_url", "").trim();
                if (name.isEmpty() || dlUrl.isEmpty()) continue;
                String lower = name.toLowerCase(Locale.US);
                if (!checksumHintLower.isEmpty() && lower.equals(checksumHintLower)) {
                    exactShaUrl = dlUrl;
                } else if (!apkShaExpected.isEmpty() && lower.equals(apkShaExpected)) {
                    matchingApkShaUrl = dlUrl;
                } else if ("sha256sums.txt".equals(lower) || "sha256sums".equals(lower)
                        || "checksums.txt".equals(lower)) {
                    sumsFileUrl = dlUrl;
                } else if (fallbackShaUrl.isEmpty() && lower.endsWith(".sha256")) {
                    fallbackShaUrl = dlUrl;
                }
            }
        }

        String shaUrl = !exactShaUrl.isEmpty() ? exactShaUrl
                : !matchingApkShaUrl.isEmpty() ? matchingApkShaUrl
                : !sumsFileUrl.isEmpty() ? sumsFileUrl
                : fallbackShaUrl;
        return new ReleaseInfo(
                tagName,
                parsed.normalized(),
                draft,
                prerelease,
                htmlUrl,
                body,
                apkName,
                apkUrl,
                apkSize,
                shaUrl);
    }

    private static int scoreApkAsset(String lowerName, String patternLower) {
        if (!patternLower.isEmpty()) {
            if (lowerName.equals(patternLower)) return 100;
            if (lowerName.contains(patternLower)) return 80;
            return 10;
        }
        if (PREFERRED_APK_NAME.equals(lowerName)) return 100;
        if (lowerName.contains("armeabi-v7a") || lowerName.contains("armv7")) return 60;
        if (lowerName.contains("universal")) return 50;
        return 30;
    }

    /** Parses standard `sha256sum` output ("<64-hex>  filename.apk") or a bare 64-hex digest. */
    public static String parseSha256Text(String content) {
        return parseSha256ForFile(content, "");
    }

    /** Extracts the SHA-256 digest matching {@code fileName} from multi-file SHA256SUMS.txt or single-line files. */
    public static String parseSha256ForFile(String content, String fileName) {
        if (content == null || content.trim().isEmpty()) {
            return "";
        }
        String target = fileName != null ? fileName.trim().toLowerCase(Locale.US) : "";
        String firstValid = "";
        int validCount = 0;
        String[] lines = content.split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            String[] parts = trimmed.split("\\s+");
            if (parts.length > 0 && UrlValidator.isValidSha256(parts[0])) {
                String digest = parts[0].toLowerCase(Locale.US);
                if (firstValid.isEmpty()) firstValid = digest;
                validCount++;
                if (!target.isEmpty() && parts.length >= 2) {
                    String listed = parts[1].replace("*", "");
                    if (listed.startsWith("./")) listed = listed.substring(2);
                    if (listed.toLowerCase(Locale.US).equals(target)
                            || listed.toLowerCase(Locale.US).endsWith("/" + target)) {
                        return digest;
                    }
                }
            }
        }
        return (target.isEmpty() || validCount == 1) ? firstValid : "";
    }

    private static String trimNotes(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim();
        if (cleaned.length() <= MAX_NOTES_LEN) return cleaned;
        return cleaned.substring(0, MAX_NOTES_LEN - 3) + "...";
    }
}
