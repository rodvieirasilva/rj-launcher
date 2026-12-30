package app.mibox.launcher.updater;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.UrlValidator;
import app.mibox.launcher.domain.UpdateStatus;

/**
 * Pure-JVM GitHub Releases update checker with configurable API base URL, timeouts, and redirect caps,
 * strict HTTPS enforcement (unless loopback testing), bounded reads, and SHA-256 checksum retrieval.
 */
public final class UpdateChecker {

    public static final String DEFAULT_GITHUB_API_BASE = LauncherConfig.DEFAULT_UPDATE_API_BASE_URL;
    private static final int MAX_JSON_BYTES = 256 * 1024;
    private static final int MAX_SHA_BYTES = 4 * 1024;

    private volatile String apiBaseUrl;
    private volatile int connectTimeoutMs;
    private volatile int readTimeoutMs;
    private volatile int maxRedirects;
    private final String userAgent;
    private final boolean allowLoopback;

    public UpdateChecker(String launcherVersion) {
        this(DEFAULT_GITHUB_API_BASE, "RJSuperLauncher/" + (launcherVersion != null ? launcherVersion : "2.0.0"), false);
    }

    public UpdateChecker(String apiBaseUrl, String userAgent, boolean allowLoopback) {
        this(apiBaseUrl, userAgent, allowLoopback,
                LauncherConfig.DEFAULT_UPDATE_CONNECT_TIMEOUT_MS,
                LauncherConfig.DEFAULT_UPDATE_READ_TIMEOUT_MS,
                LauncherConfig.DEFAULT_UPDATE_MAX_REDIRECTS);
    }

    public UpdateChecker(
            String apiBaseUrl,
            String userAgent,
            boolean allowLoopback,
            int connectTimeoutMs,
            int readTimeoutMs,
            int maxRedirects) {
        this.apiBaseUrl = normalizeBaseUrl(apiBaseUrl);
        this.userAgent = userAgent != null && !userAgent.isEmpty() ? userAgent : "RJSuperLauncher/2.0.0";
        this.allowLoopback = allowLoopback;
        this.connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : LauncherConfig.DEFAULT_UPDATE_CONNECT_TIMEOUT_MS;
        this.readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : LauncherConfig.DEFAULT_UPDATE_READ_TIMEOUT_MS;
        this.maxRedirects = Math.max(0, maxRedirects);
    }

    /** Live-reloads API base URL, timeouts, and redirect caps from LauncherConfig. */
    public void updateConfig(LauncherConfig cfg) {
        if (cfg == null) return;
        this.apiBaseUrl = normalizeBaseUrl(cfg.updateApiBaseUrl);
        this.connectTimeoutMs = cfg.updateConnectTimeoutMs;
        this.readTimeoutMs = cfg.updateReadTimeoutMs;
        this.maxRedirects = cfg.updateMaxRedirects;
    }

    private static String normalizeBaseUrl(String raw) {
        String base = raw != null && !raw.trim().isEmpty() ? raw.trim() : DEFAULT_GITHUB_API_BASE;
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    public UpdateStatus check(
            String repo,
            String currentVersion,
            boolean enabled,
            boolean autoInstall) {
        return check(repo, currentVersion, enabled, autoInstall, "", "");
    }

    public UpdateStatus check(
            String repo,
            String currentVersion,
            boolean enabled,
            boolean autoInstall,
            String assetPattern,
            String checksumAsset) {
        long now = System.currentTimeMillis();
        if (!GitHubReleaseParser.isValidRepoSlug(repo)) {
            return errorStatus(enabled, autoInstall, repo, currentVersion, now,
                    "Invalid GitHub repository slug: " + repo);
        }

        String releaseApiUrl = apiBaseUrl + "/repos/" + repo.trim() + "/releases/latest";
        try {
            String jsonBody = fetchText(releaseApiUrl, "application/vnd.github+json", MAX_JSON_BYTES);
            GitHubReleaseParser.ReleaseInfo info =
                    GitHubReleaseParser.parseRelease(new JSONObject(jsonBody), assetPattern, checksumAsset);
            if (info.draft || info.prerelease) {
                return errorStatus(enabled, autoInstall, repo, currentVersion, now,
                        "Latest release is a draft or prerelease");
            }
            if (info.apkUrl.isEmpty()) {
                return errorStatus(enabled, autoInstall, repo, currentVersion, now,
                        "Release " + info.tagName + " has no APK asset");
            }

            UrlValidator.Result apkValid = validateAssetUrl(info.apkUrl);
            if (!apkValid.valid) {
                return errorStatus(enabled, autoInstall, repo, currentVersion, now,
                        "Unsafe release APK URL: " + apkValid.error);
            }

            String sha256 = "";
            if (!info.sha256AssetUrl.isEmpty()) {
                UrlValidator.Result shaValid = validateAssetUrl(info.sha256AssetUrl);
                if (!shaValid.valid) {
                    return errorStatus(enabled, autoInstall, repo, currentVersion, now,
                            "Unsafe SHA-256 asset URL: " + shaValid.error);
                }
                String shaBody = fetchText(shaValid.normalizedUrl, "text/plain", MAX_SHA_BYTES);
                sha256 = GitHubReleaseParser.parseSha256ForFile(shaBody, info.apkName);
                if (sha256.isEmpty()) {
                    return errorStatus(enabled, autoInstall, repo, currentVersion, now,
                            "Release checksum asset is malformed or missing entry for " + info.apkName);
                }
            }

            boolean notInstalled = currentVersion == null || currentVersion.trim().isEmpty();
            boolean newer = notInstalled || SemVer.isNewer(info.version, currentVersion);
            return new UpdateStatus(
                    enabled,
                    autoInstall,
                    repo.trim(),
                    currentVersion != null ? currentVersion : "",
                    info.version,
                    info.tagName,
                    newer,
                    apkValid.normalizedUrl,
                    sha256,
                    info.apkSizeBytes,
                    info.releaseUrl,
                    info.releaseNotes,
                    now,
                    false,
                    "");
        } catch (IOException | JSONException | IllegalArgumentException e) {
            return errorStatus(enabled, autoInstall, repo, currentVersion, now,
                    AppLogger.redact(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        }
    }

    private UrlValidator.Result validateAssetUrl(String url) {
        UrlValidator.Result res = UrlValidator.validateHttpUrl(url, allowLoopback, false);
        if (!res.valid) return res;
        if (!allowLoopback && !res.normalizedUrl.startsWith("https://")) {
            return UrlValidator.Result.fail("Self-update URLs must use HTTPS");
        }
        return res;
    }

    private String fetchText(String rawUrl, String accept, int maxBytes) throws IOException {
        UrlValidator.Result valid = validateAssetUrl(rawUrl);
        if (!valid.valid) {
            throw new IOException(valid.error);
        }

        String currentUrl = valid.normalizedUrl;
        HttpURLConnection conn = null;
        try {
            int redirects = 0;
            while (true) {
                conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(connectTimeoutMs);
                conn.setReadTimeout(readTimeoutMs);
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", userAgent);
                conn.setRequestProperty("Accept", accept);

                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    if (++redirects > maxRedirects) {
                        throw new IOException("Too many redirects while checking updates");
                    }
                    String location = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (location == null || location.trim().isEmpty()) {
                        throw new IOException("Redirect missing Location header");
                    }
                    URL resolved = new URL(new URL(currentUrl), location);
                    UrlValidator.Result next = validateAssetUrl(resolved.toString());
                    if (!next.valid) {
                        throw new IOException("Blocked update redirect: " + next.error);
                    }
                    currentUrl = next.normalizedUrl;
                    continue;
                }
                if (code == 404) {
                    throw new IOException("No published GitHub release found (HTTP 404)");
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("GitHub release check failed with HTTP " + code);
                }
                break;
            }

            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                int total = 0;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > maxBytes) {
                        throw new IOException("Update response exceeded " + maxBytes + " bytes");
                    }
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static UpdateStatus errorStatus(
            boolean enabled,
            boolean autoInstall,
            String repo,
            String currentVersion,
            long now,
            String error) {
        return new UpdateStatus(
                enabled,
                autoInstall,
                repo != null ? repo : "",
                currentVersion,
                "",
                "",
                false,
                "",
                "",
                0L,
                "",
                "",
                now,
                false,
                error);
    }
}
