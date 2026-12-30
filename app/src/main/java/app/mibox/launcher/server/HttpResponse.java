package app.mibox.launcher.server;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-JVM HTTP/1.1 response representation with RFC 9457 Problem Details error helpers.
 */
public final class HttpResponse {

    public final int status;
    public final String contentType;
    public final byte[] body;
    public final Map<String, String> headers;

    public HttpResponse(int status, String contentType, byte[] body, Map<String, String> extraHeaders) {
        this.status = status;
        this.contentType = contentType;
        this.body = body != null ? body : new byte[0];
        Map<String, String> map = new LinkedHashMap<>();
        map.put("X-Content-Type-Options", "nosniff");
        map.put("Cache-Control", "no-store");
        if (extraHeaders != null) {
            map.putAll(extraHeaders);
        }
        this.headers = Collections.unmodifiableMap(map);
    }

    public String bodyText() {
        return new String(body, StandardCharsets.UTF_8);
    }

    public HttpResponse withHeader(String key, String value) {
        Map<String, String> next = new LinkedHashMap<>(headers);
        next.put(key, value);
        return new HttpResponse(status, contentType, body, next);
    }

    public static HttpResponse json(int status, JSONObject json) {
        byte[] bytes = (json != null ? json.toString() : "{}").getBytes(StandardCharsets.UTF_8);
        return new HttpResponse(status, "application/json; charset=utf-8", bytes, null);
    }

    public static HttpResponse rawJson(int status, String rawJson) {
        byte[] bytes = (rawJson != null ? rawJson : "{}").getBytes(StandardCharsets.UTF_8);
        return new HttpResponse(status, "application/json; charset=utf-8", bytes, null);
    }

    public static HttpResponse text(int status, String contentType, String text) {
        byte[] bytes = (text != null ? text : "").getBytes(StandardCharsets.UTF_8);
        return new HttpResponse(status, contentType, bytes, null);
    }

    public static HttpResponse noContent() {
        return new HttpResponse(204, "text/plain; charset=utf-8", new byte[0], null);
    }

    /** RFC 9457 Problem Details JSON response with stable error code and zero stack trace leakage. */
    public static HttpResponse problem(int status, String code, String title, String detail) {
        JSONObject obj = new JSONObject();
        try {
            obj.put("type", "urn:rj-launcher:error:" + (code != null ? code : "unknown"));
            obj.put("code", code != null ? code : "unknown");
            obj.put("title", title != null ? title : reasonPhrase(status));
            obj.put("status", status);
            if (detail != null && !detail.isEmpty()) {
                obj.put("detail", detail);
            }
        } catch (JSONException ignored) {
            // cannot happen with string/int puts
        }
        byte[] bytes = obj.toString().getBytes(StandardCharsets.UTF_8);
        return new HttpResponse(status, "application/problem+json; charset=utf-8", bytes, null);
    }

    public void writeTo(OutputStream out) throws IOException {
        StringBuilder sb = new StringBuilder(256);
        sb.append("HTTP/1.1 ").append(status).append(' ').append(reasonPhrase(status)).append("\r\n");
        if (contentType != null && !contentType.isEmpty()) {
            sb.append("Content-Type: ").append(contentType).append("\r\n");
        }
        sb.append("Content-Length: ").append(body.length).append("\r\n");
        sb.append("Connection: close\r\n");
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            sb.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
        }
        sb.append("\r\n");
        out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
        if (body.length > 0) {
            out.write(body);
        }
        out.flush();
    }

    public static String reasonPhrase(int status) {
        switch (status) {
            case 200: return "OK";
            case 202: return "Accepted";
            case 204: return "No Content";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 413: return "Payload Too Large";
            case 500: return "Internal Server Error";
            case 503: return "Service Unavailable";
            default: return "Status";
        }
    }
}
