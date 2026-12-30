package app.mibox.launcher.server;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Transport-agnostic HTTP request value object populated by NanoHTTPD (or unit tests).
 */
public final class HttpRequest {

    public static final int MAX_BODY_BYTES = 256 * 1024;
    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    public final String method;
    public final String path;
    public final Map<String, String> query;
    public final Map<String, String> headers;
    public final String body;
    public final byte[] rawBody;
    public final String requestId;

    public HttpRequest(
            String method,
            String rawPath,
            Map<String, String> headers,
            String body) {
        this(method, rawPath, Collections.<String, String>emptyMap(), headers, body);
    }

    public HttpRequest(
            String method,
            String rawPath,
            Map<String, String> query,
            Map<String, String> headers,
            String body) {
        this(method, rawPath, query, headers,
                body != null ? body.getBytes(StandardCharsets.UTF_8) : new byte[0],
                body != null ? body : "");
    }

    public HttpRequest(
            String method,
            String rawPath,
            Map<String, String> query,
            Map<String, String> headers,
            byte[] rawBody,
            boolean decodeUtf8) {
        this(method, rawPath, query, headers,
                rawBody != null ? rawBody : new byte[0],
                decodeUtf8 && rawBody != null && rawBody.length > 0
                        ? new String(rawBody, StandardCharsets.UTF_8)
                        : "");
    }

    private HttpRequest(
            String method,
            String rawPath,
            Map<String, String> query,
            Map<String, String> headers,
            byte[] rawBody,
            String body) {
        this.method = method != null ? method.toUpperCase(Locale.US) : "GET";
        this.path = normalizePath(rawPath);
        this.query = query != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(query))
                : Collections.<String, String>emptyMap();

        Map<String, String> lowerHeaders = new LinkedHashMap<>();
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    lowerHeaders.put(e.getKey().toLowerCase(Locale.US), e.getValue().trim());
                }
            }
        }
        this.headers = Collections.unmodifiableMap(lowerHeaders);
        this.rawBody = rawBody != null ? rawBody : new byte[0];
        this.body = body != null ? body : "";
        String incomingReqId = this.headers.get("x-request-id");
        this.requestId = (incomingReqId != null && REQUEST_ID_PATTERN.matcher(incomingReqId).matches())
                ? incomingReqId
                : UUID.randomUUID().toString().substring(0, 8);
    }

    public String header(String name) {
        if (name == null) return null;
        return headers.get(name.toLowerCase(Locale.US));
    }

    private static String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) return "/";
        int qIdx = rawPath.indexOf('?');
        String clean = qIdx >= 0 ? rawPath.substring(0, qIdx) : rawPath;
        if (clean.length() > 1 && clean.endsWith("/")) {
            return clean.substring(0, clean.length() - 1);
        }
        return clean.isEmpty() ? "/" : clean;
    }
}
