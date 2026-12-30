package app.mibox.launcher.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-JVM HTTP/1.1 request parser with strict header and body size caps.
 */
public final class HttpRequest {

    public static final int MAX_HEADER_BYTES = 16 * 1024;
    public static final int MAX_BODY_BYTES = 256 * 1024;

    public final String method;
    public final String rawTarget;
    public final String path;
    public final Map<String, String> query;
    public final Map<String, String> headers;
    public final String body;
    public final String requestId;

    public HttpRequest(
            String method,
            String rawTarget,
            Map<String, String> headers,
            String body) {
        this.method = method != null ? method.toUpperCase(Locale.US) : "GET";
        this.rawTarget = rawTarget != null ? rawTarget : "/";
        int qIdx = this.rawTarget.indexOf('?');
        String rawPath = qIdx >= 0 ? this.rawTarget.substring(0, qIdx) : this.rawTarget;
        this.path = normalizePath(rawPath);
        this.query = qIdx >= 0 ? parseQuery(this.rawTarget.substring(qIdx + 1)) : Collections.<String, String>emptyMap();

        Map<String, String> lowerHeaders = new LinkedHashMap<>();
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    lowerHeaders.put(e.getKey().toLowerCase(Locale.US), e.getValue().trim());
                }
            }
        }
        this.headers = Collections.unmodifiableMap(lowerHeaders);
        this.body = body != null ? body : "";
        String incomingReqId = this.headers.get("x-request-id");
        this.requestId = (incomingReqId != null && !incomingReqId.isEmpty() && incomingReqId.length() <= 64)
                ? incomingReqId
                : UUID.randomUUID().toString().substring(0, 8);
    }

    public String header(String name) {
        if (name == null) return null;
        return headers.get(name.toLowerCase(Locale.US));
    }

    public static HttpRequest parse(InputStream in) throws IOException {
        String requestLine = readLine(in, MAX_HEADER_BYTES);
        if (requestLine == null || requestLine.trim().isEmpty()) {
            return null;
        }
        String[] parts = requestLine.trim().split("\\s+");
        if (parts.length < 2) {
            throw new IllegalArgumentException("Malformed HTTP request line");
        }
        String method = parts[0];
        String target = parts[1];

        Map<String, String> headers = new LinkedHashMap<>();
        int totalHeaderBytes = requestLine.length();
        while (true) {
            String line = readLine(in, MAX_HEADER_BYTES - totalHeaderBytes);
            if (line == null || line.isEmpty()) break;
            totalHeaderBytes += line.length() + 2;
            if (totalHeaderBytes > MAX_HEADER_BYTES) {
                throw new IllegalArgumentException("HTTP headers exceed limit");
            }
            int colon = line.indexOf(':');
            if (colon > 0) {
                String key = line.substring(0, colon).trim().toLowerCase(Locale.US);
                String value = line.substring(colon + 1).trim();
                headers.put(key, value);
            }
        }

        int contentLength = 0;
        if (headers.containsKey("content-length")) {
            try {
                contentLength = Integer.parseInt(headers.get("content-length"));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid Content-Length header");
            }
            if (contentLength < 0 || contentLength > MAX_BODY_BYTES) {
                throw new PayloadTooLargeException("Request body exceeds " + MAX_BODY_BYTES + " bytes");
            }
        }

        String body = "";
        if (contentLength > 0) {
            byte[] buf = new byte[contentLength];
            int offset = 0;
            while (offset < contentLength) {
                int n = in.read(buf, offset, contentLength - offset);
                if (n < 0) break;
                offset += n;
            }
            body = new String(buf, 0, offset, StandardCharsets.UTF_8);
        }
        return new HttpRequest(method, target, headers, body);
    }

    public static final class PayloadTooLargeException extends IOException {
        public PayloadTooLargeException(String message) {
            super(message);
        }
    }

    private static String readLine(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(128);
        int b;
        int count = 0;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b == '\r') continue;
            out.write(b);
            count++;
            if (count > Math.max(128, maxBytes)) {
                throw new IllegalArgumentException("Header line exceeds limit");
            }
        }
        if (b == -1 && out.size() == 0) {
            return null;
        }
        return new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private static String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) return "/";
        if (rawPath.length() > 1 && rawPath.endsWith("/")) {
            return rawPath.substring(0, rawPath.length() - 1);
        }
        return rawPath;
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new LinkedHashMap<>();
        if (query == null || query.isEmpty()) return Collections.emptyMap();
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            try {
                if (eq >= 0) {
                    String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8");
                    String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                    map.put(k, v);
                } else {
                    map.put(URLDecoder.decode(pair, "UTF-8"), "");
                }
            } catch (Exception ignored) {
                // ignore malformed escape
            }
        }
        return Collections.unmodifiableMap(map);
    }
}
