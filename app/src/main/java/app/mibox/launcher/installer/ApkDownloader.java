package app.mibox.launcher.installer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.UrlValidator;

/**
 * Pure-JVM streaming APK downloader with configurable size limit, timeouts, redirect re-validation,
 * ZIP/APK magic header check, optional SHA-256 verification, and atomic temp cleanup.
 */
public final class ApkDownloader {

    public static final long DEFAULT_MAX_BYTES = LauncherConfig.DEFAULT_APK_MAX_BYTES;
    public static final int DEFAULT_CONNECT_TIMEOUT_MS = LauncherConfig.DEFAULT_APK_CONNECT_TIMEOUT_MS;
    public static final int DEFAULT_READ_TIMEOUT_MS = LauncherConfig.DEFAULT_APK_READ_TIMEOUT_MS;
    public static final int DEFAULT_MAX_REDIRECTS = LauncherConfig.DEFAULT_APK_MAX_REDIRECTS;

    public static final class DownloadResult {
        public final File file;
        public final long sizeBytes;
        public final String sha256;

        public DownloadResult(File file, long sizeBytes, String sha256) {
            this.file = file;
            this.sizeBytes = sizeBytes;
            this.sha256 = sha256;
        }
    }

    private final long maxBytes;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final int maxRedirects;
    private final boolean allowLoopback;
    private final boolean requireHttps;
    private final String userAgent;

    public ApkDownloader() {
        this(DEFAULT_MAX_BYTES, false, false, "RJSuperLauncher");
    }

    public ApkDownloader(long maxBytes, boolean allowLoopback) {
        this(maxBytes, allowLoopback, false, "RJSuperLauncher");
    }

    public ApkDownloader(long maxBytes, boolean allowLoopback, boolean requireHttps, String userAgent) {
        this(maxBytes, DEFAULT_CONNECT_TIMEOUT_MS, DEFAULT_READ_TIMEOUT_MS, DEFAULT_MAX_REDIRECTS,
                allowLoopback, requireHttps, userAgent);
    }

    public ApkDownloader(
            long maxBytes,
            int connectTimeoutMs,
            int readTimeoutMs,
            int maxRedirects,
            boolean allowLoopback,
            boolean requireHttps,
            String userAgent) {
        this.maxBytes = maxBytes > 0 ? maxBytes : DEFAULT_MAX_BYTES;
        this.connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
        this.readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : DEFAULT_READ_TIMEOUT_MS;
        this.maxRedirects = Math.max(0, maxRedirects);
        this.allowLoopback = allowLoopback;
        this.requireHttps = requireHttps;
        this.userAgent = userAgent != null && !userAgent.trim().isEmpty() ? userAgent.trim() : "RJSuperLauncher";
    }

    public static ApkDownloader fromConfig(LauncherConfig cfg, boolean requireHttps, String userAgent) {
        LauncherConfig c = cfg != null ? cfg : LauncherConfig.builder().build();
        return new ApkDownloader(
                c.apkMaxBytes, c.apkConnectTimeoutMs, c.apkReadTimeoutMs, c.apkMaxRedirects,
                false, requireHttps, userAgent);
    }

    public DownloadResult download(String rawUrl, String expectedSha256, File cacheDir) throws IOException {
        UrlValidator.Result valid = validateUrl(rawUrl);
        if (!valid.valid) {
            throw new IOException("Invalid APK URL: " + valid.error);
        }
        String normalizedSha = expectedSha256 != null ? expectedSha256.trim().toLowerCase(Locale.US) : "";
        if (!normalizedSha.isEmpty() && !UrlValidator.isValidSha256(normalizedSha)) {
            throw new IOException("Invalid SHA-256 format");
        }
        if (cacheDir == null || (!cacheDir.exists() && !cacheDir.mkdirs())) {
            throw new IOException("Cache directory unavailable");
        }

        String currentUrl = valid.normalizedUrl;
        HttpURLConnection conn = null;
        File tempFile = File.createTempFile("rj-apk-", ".apk.tmp", cacheDir);
        boolean keepFile = false;

        try {
            int redirects = 0;
            while (true) {
                URL parsedUrl = new URL(currentUrl);
                verifyResolvedAddresses(parsedUrl.getHost());
                conn = (HttpURLConnection) parsedUrl.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(connectTimeoutMs);
                conn.setReadTimeout(readTimeoutMs);
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", userAgent);

                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    if (++redirects > maxRedirects) {
                        throw new IOException("Too many redirects");
                    }
                    String location = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (location == null || location.trim().isEmpty()) {
                        throw new IOException("Redirect missing Location header");
                    }
                    URL resolved = new URL(parsedUrl, location);
                    UrlValidator.Result nextValid = validateUrl(resolved.toString());
                    if (!nextValid.valid) {
                        throw new IOException("Blocked redirect target: " + nextValid.error);
                    }
                    currentUrl = nextValid.normalizedUrl;
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("Download failed with HTTP " + code);
                }
                break;
            }

            long contentLength = parseContentLength(conn.getHeaderField("Content-Length"));
            if (contentLength > maxBytes) {
                throw new IOException("APK exceeds size limit (" + maxBytes + " bytes)");
            }

            MessageDigest md = sha256Digest();
            long total = 0L;
            byte[] header = new byte[4];
            int headerRead = 0;

            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(tempFile)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > maxBytes) {
                        throw new IOException("APK download exceeded size limit (" + maxBytes + " bytes)");
                    }
                    if (headerRead < 4) {
                        int copy = Math.min(4 - headerRead, n);
                        System.arraycopy(buf, 0, header, headerRead, copy);
                        headerRead += copy;
                    }
                    md.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
                out.flush();
            }

            if (headerRead < 4 || header[0] != 'P' || header[1] != 'K' || header[2] != 0x03 || header[3] != 0x04) {
                throw new IOException("Downloaded file is not a valid APK/ZIP archive");
            }

            String actualSha = toHex(md.digest());
            if (!normalizedSha.isEmpty() && !normalizedSha.equals(actualSha)) {
                throw new IOException("SHA-256 mismatch: expected " + normalizedSha + ", got " + actualSha);
            }

            keepFile = true;
            return new DownloadResult(tempFile, total, actualSha);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
            if (!keepFile && tempFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
        }
    }

    private UrlValidator.Result validateUrl(String rawUrl) {
        UrlValidator.Result res = UrlValidator.validateApkUrl(rawUrl, allowLoopback);
        if (!res.valid) return res;
        if (requireHttps && !allowLoopback && !res.normalizedUrl.startsWith("https://")) {
            return UrlValidator.Result.fail("HTTPS is required for this download");
        }
        return res;
    }

    private void verifyResolvedAddresses(String host) throws IOException {
        if (allowLoopback || host == null || host.isEmpty()) return;
        InetAddress[] addrs = InetAddress.getAllByName(host);
        for (InetAddress addr : addrs) {
            if (UrlValidator.isBlockedResolvedAddress(addr, false)) {
                throw new IOException("Blocked resolved target address for host: " + host);
            }
        }
    }

    private static long parseContentLength(String raw) {
        if (raw == null || raw.trim().isEmpty()) return -1L;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static MessageDigest sha256Digest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
