package app.mibox.launcher.server;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

import app.mibox.launcher.config.LauncherConfig;

/**
 * Enforces optional constant-time Bearer token authentication and Origin/DNS-rebinding guards.
 */
public final class AuthGuard {

    private AuthGuard() {}

    public static boolean isAuthorized(HttpRequest req, LauncherConfig config) {
        if (config == null || !config.hasApiAuth()) {
            return true;
        }
        String auth = req.header("authorization");
        if (auth == null || !auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return false;
        }
        String provided = auth.substring(7).trim();
        return constantTimeEquals(config.apiToken, provided);
    }

    /**
     * Protects the MCP endpoint against browser DNS-rebinding attacks:
     * non-browser clients (no Origin header) are allowed; browser Origin headers must be loopback or LAN/RFC1918.
     */
    public static boolean isAllowedOrigin(HttpRequest req) {
        String origin = req.header("origin");
        if (origin == null || origin.trim().isEmpty()) {
            return true;
        }
        try {
            URI uri = new URI(origin.trim());
            String host = uri.getHost();
            if (host == null) return false;
            String h = host.toLowerCase(Locale.US);
            return "localhost".equals(h)
                    || "127.0.0.1".equals(h)
                    || "::1".equals(h)
                    || h.endsWith(".local")
                    || h.endsWith(".home.arpa")
                    || h.endsWith(".local.arpa")
                    || isPrivateIpv4(h);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) return false;
        byte[] a = expected.getBytes(StandardCharsets.UTF_8);
        byte[] b = actual.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }

    private static boolean isPrivateIpv4(String host) {
        if (host.startsWith("10.") || host.startsWith("192.168.")) return true;
        if (host.startsWith("172.")) {
            String[] parts = host.split("\\.");
            if (parts.length == 4) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
    }
}
