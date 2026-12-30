package app.mibox.launcher.core;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Strict input validator for APK download URLs, OTLP endpoints, SHA-256 digests, and Android package names.
 * Guards against non-HTTP schemes, path traversal, embedded credentials, and cloud-metadata SSRF targets.
 */
public final class UrlValidator {

    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$");
    private static final Pattern SHA256_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");
    private static final Pattern NUMERIC_ONLY_PATTERN = Pattern.compile("^(?:[0-9]+|0x[0-9a-fA-F]+)$");

    private UrlValidator() {}

    public static final class Result {
        public final boolean valid;
        public final String normalizedUrl;
        public final String error;

        private Result(boolean valid, String normalizedUrl, String error) {
            this.valid = valid;
            this.normalizedUrl = normalizedUrl;
            this.error = error;
        }

        public static Result ok(String url) {
            return new Result(true, url, null);
        }

        public static Result fail(String error) {
            return new Result(false, null, error);
        }
    }

    public static Result validateApkUrl(String rawUrl) {
        return validateHttpUrl(rawUrl, false, false);
    }

    public static Result validateApkUrl(String rawUrl, boolean allowLoopback) {
        return validateHttpUrl(rawUrl, allowLoopback, false);
    }

    public static Result validateTelemetryUrl(String rawUrl) {
        return validateHttpUrl(rawUrl, false, false);
    }

    public static Result validateHttpUrl(String rawUrl, boolean allowLoopback, boolean allowUserInfo) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return Result.fail("URL is required");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > 2048) {
            return Result.fail("URL exceeds maximum length (2048)");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return Result.fail("URL contains control characters");
            }
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            return Result.fail("Malformed URL: " + e.getReason());
        }

        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            return Result.fail("Only http and https URLs are permitted");
        }
        if (!allowUserInfo && uri.getRawUserInfo() != null) {
            return Result.fail("Embedded URL credentials are not permitted");
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            return Result.fail("URL must include a valid host");
        }
        String lowerHost = host.toLowerCase(Locale.US);
        if (isMetadataHost(lowerHost)) {
            return Result.fail("Blocked cloud metadata address");
        }
        if (NUMERIC_ONLY_PATTERN.matcher(lowerHost).matches()) {
            return Result.fail("Obfuscated numeric IP hosts are not permitted");
        }
        if (!allowLoopback && isLoopbackHost(lowerHost)) {
            return Result.fail("Blocked loopback or unspecified address");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            return Result.fail("Port out of range");
        }
        String rawPath = uri.getRawPath();
        if (rawPath != null) {
            String lowerPath = rawPath.toLowerCase(Locale.US);
            if (lowerPath.contains("..") || lowerPath.contains("%2e%2e") || lowerPath.contains("\\")) {
                return Result.fail("Path traversal sequences are not permitted");
            }
        }
        return Result.ok(uri.toASCIIString());
    }

    public static boolean isValidPackageName(String pkg) {
        return pkg != null && pkg.length() <= 255 && PACKAGE_PATTERN.matcher(pkg).matches();
    }

    public static boolean isValidSha256(String sha256) {
        return sha256 != null && SHA256_PATTERN.matcher(sha256.trim()).matches();
    }

    /** Defense-in-depth check on DNS-resolved addresses to block DNS-rebinding SSRF. */
    public static boolean isBlockedResolvedAddress(InetAddress addr, boolean allowLoopback) {
        if (addr == null) return true;
        if (addr.isLinkLocalAddress() || addr.isAnyLocalAddress() || addr.isMulticastAddress()) {
            return true;
        }
        if (!allowLoopback && addr.isLoopbackAddress()) {
            return true;
        }
        String ip = addr.getHostAddress();
        return ip != null && isMetadataHost(ip.toLowerCase(Locale.US));
    }

    private static boolean isMetadataHost(String host) {
        return "169.254.169.254".equals(host)
                || "169.254.170.2".equals(host)
                || "metadata.google.internal".equals(host)
                || "metadata.goog".equals(host)
                || host.startsWith("169.254.")
                || host.contains("::ffff:169.254.")
                || host.contains("fd00:ec2::254");
    }

    private static boolean isLoopbackHost(String host) {
        return "localhost".equals(host)
                || host.endsWith(".localhost")
                || "0.0.0.0".equals(host)
                || host.startsWith("0.")
                || "::1".equals(host)
                || "[::1]".equals(host)
                || "::".equals(host)
                || "[::]".equals(host)
                || host.startsWith("127.")
                || host.contains("::ffff:127.")
                || host.contains("::ffff:0.");
    }
}
