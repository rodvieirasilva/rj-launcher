package app.mibox.launcher.core;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Pattern;

/**
 * Centralized structured JSON logger with configurable log levels, per-thread MDC correlation
 * fields, automatic secret redaction, and an optional pluggable {@link RecordSink} (used by the
 * bounded non-blocking OTLP/HTTP log exporter). Works identically on Android (Logcat) and plain JVM.
 *
 * <p>Every line is one JSON object with at least: timestamp, level, service, env, host, version,
 * git_sha, release_datetime, logger, message. Request-scoped fields (request_id, trace_id, span_id,
 * session_id, user_id, endpoint, http_method, http_status, duration_ms) come from the MDC.
 * Errors are one record carrying a nested exception {type, message, stacktrace}.</p>
 */
public final class AppLogger {

    public enum Level {
        SILENT(0), ERROR(1), WARN(2), INFO(3), DEBUG(4);

        final int rank;

        Level(int rank) {
            this.rank = rank;
        }

        public static Level parse(String raw, Level fallback) {
            if (raw == null || raw.trim().isEmpty()) return fallback;
            try {
                return Level.valueOf(raw.trim().toUpperCase(Locale.US));
            } catch (IllegalArgumentException e) {
                return fallback;
            }
        }
    }

    public interface Sink {
        void emit(Level level, String tag, String line, Throwable error);
    }

    /** Receives the structured JSON record in addition to the rendered line. */
    public interface RecordSink {
        void emit(Level level, String tag, JSONObject record, String line, Throwable error);
    }

    public static final String MDC_REQUEST_ID = "request_id";
    public static final String MDC_TRACE_ID = "trace_id";
    public static final String MDC_SPAN_ID = "span_id";
    public static final String MDC_SESSION_ID = "session_id";
    public static final String MDC_USER_ID = "user_id";
    public static final String MDC_ENDPOINT = "endpoint";
    public static final String MDC_HTTP_METHOD = "http_method";
    public static final String MDC_HTTP_STATUS = "http_status";
    public static final String MDC_DURATION_MS = "duration_ms";
    public static final String MDC_COMPONENT = "component";
    /** Legacy alias kept for callers/tests that still use the short route key. */
    public static final String MDC_ROUTE = MDC_ENDPOINT;

    private static final int MAX_MESSAGE_CHARS = 4096;
    private static final int MAX_FIELD_CHARS = 1024;
    private static final int MAX_STACKTRACE_CHARS = 8192;

    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]+");
    private static final Pattern BASIC_PATTERN = Pattern.compile("(?i)(Basic\\s+)[A-Za-z0-9+/=]+");
    private static final Pattern SECRET_KV_PATTERN = Pattern.compile(
            "(?i)((?:password|passwd|token|secret|authorization|api_key|apiKey)\\s*[:=]\\s*\"?)([^\"\\s,&}]+)");

    private static final ThreadLocal<Map<String, String>> MDC = new ThreadLocal<Map<String, String>>() {
        @Override
        protected Map<String, String> initialValue() {
            return new LinkedHashMap<>();
        }
    };

    private static final ThreadLocal<SimpleDateFormat> TIMESTAMP_FORMAT = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
            return fmt;
        }
    };

    private static volatile Level currentLevel = Level.INFO;
    private static volatile Sink sink = defaultSink();
    private static volatile RecordSink recordSink;
    private static volatile ObservabilityResource resource = ObservabilityResource.defaults();

    private AppLogger() {}

    public static void setLevel(Level level) {
        if (level != null) {
            currentLevel = level;
        }
    }

    public static Level getLevel() {
        return currentLevel;
    }

    public static void setSink(Sink customSink) {
        sink = customSink != null ? customSink : defaultSink();
    }

    public static void setRecordSink(RecordSink customRecordSink) {
        recordSink = customRecordSink;
    }

    public static void setResource(ObservabilityResource updated) {
        if (updated != null) {
            resource = updated;
        }
    }

    public static ObservabilityResource getResource() {
        return resource;
    }

    public static void putMdc(String key, String value) {
        if (key == null) return;
        Map<String, String> map = MDC.get();
        if (value == null) {
            map.remove(key);
        } else {
            map.put(key, sanitizeField(value));
        }
    }

    public static Map<String, String> snapshotMdc() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(MDC.get()));
    }

    public static void clearMdc() {
        MDC.get().clear();
    }

    public static void debug(String tag, String message) {
        log(Level.DEBUG, tag, message, null);
    }

    public static void info(String tag, String message) {
        log(Level.INFO, tag, message, null);
    }

    public static void warn(String tag, String message) {
        log(Level.WARN, tag, message, null);
    }

    public static void error(String tag, String message, Throwable err) {
        log(Level.ERROR, tag, message, err);
    }

    /**
     * Emits a product-analytics/user-interaction event as a structured INFO log record with a stable
     * event name (taxonomy: {@code domain.object.action}, e.g. {@code app.launch}).
     */
    public static void event(String eventName, String message) {
        event(eventName, "Analytics", message, null);
    }

    public static void event(String eventName, String message, JSONObject fields) {
        event(eventName, "Analytics", message, fields);
    }

    public static void event(String eventName, String tag, String message, JSONObject fields) {
        if (Level.INFO.rank > currentLevel.rank || currentLevel == Level.SILENT) {
            return;
        }
        emitRecord(Level.INFO, tag, message, eventName, fields, null);
    }

    public static String redact(String input) {
        if (input == null || input.isEmpty()) return "";
        String out = BEARER_PATTERN.matcher(input).replaceAll("$1[REDACTED]");
        out = BASIC_PATTERN.matcher(out).replaceAll("$1[REDACTED]");
        out = SECRET_KV_PATTERN.matcher(out).replaceAll("$1[REDACTED]");
        return out;
    }

    public static String formatTimestamp(long epochMs) {
        return TIMESTAMP_FORMAT.get().format(new Date(epochMs));
    }

    /** Renders the JSON log line that the configured sink receives. */
    public static String formatLine(Level level, String tag, String message) {
        return buildRecord(level, tag, message, null, null, null).toString();
    }

    /** Renders the JSON log line for one error including the structured exception object. */
    public static String formatLine(Level level, String tag, String message, Throwable err) {
        return buildRecord(level, tag, message, null, null, err).toString();
    }

    public static JSONObject buildRecord(
            Level level, String tag, String message, String eventName, JSONObject extra, Throwable err) {
        JSONObject record = new JSONObject();
        try {
            ObservabilityResource res = resource;
            record.put("timestamp", formatTimestamp(System.currentTimeMillis()));
            record.put("level", level.name().toLowerCase(Locale.US));
            record.put("service", res.service);
            record.put("env", res.environment);
            record.put("host", res.hostName);
            record.put("version", res.version);
            record.put("git_sha", res.gitSha);
            record.put("release_datetime", res.releaseDatetime);
            record.put("logger", tag != null && !tag.trim().isEmpty() ? sanitizeField(tag) : "RjLauncher");

            Map<String, String> ctx = MDC.get();
            if (ctx != null) {
                for (Map.Entry<String, String> entry : ctx.entrySet()) {
                    String key = entry.getKey();
                    if (key == null || isReserved(key)) continue;
                    record.put(key, isSensitiveKey(key) ? "[REDACTED]" : sanitizeField(entry.getValue()));
                }
            }
            if (extra != null) {
                Iterator<String> keys = extra.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if (key == null || isReserved(key) || key.trim().isEmpty()) continue;
                    Object value = extra.opt(key);
                    if (value == null || value == JSONObject.NULL) continue;
                    if (isSensitiveKey(key)) {
                        record.put(key, "[REDACTED]");
                    } else if (value instanceof String) {
                        record.put(key, sanitizeField((String) value));
                    } else if (value instanceof Number || value instanceof Boolean) {
                        record.put(key, value);
                    } else {
                        record.put(key, sanitizeField(String.valueOf(value)));
                    }
                }
            }
            if (eventName != null && !eventName.trim().isEmpty()) {
                record.put("event", sanitizeField(eventName));
            }
            record.put("message", sanitizeMessage(message));
            if (err != null) {
                record.put("exception", buildException(err));
            }
        } catch (JSONException | RuntimeException e) {
            // Logging must never crash the app; fall back to a minimal escaped record.
            try {
                record.put("timestamp", formatTimestamp(System.currentTimeMillis()));
                record.put("level", level != null ? level.name().toLowerCase(Locale.US) : "info");
                record.put("message", sanitizeMessage(message));
            } catch (JSONException ignored) {
                // give up silently
            }
        }
        return record;
    }

    private static JSONObject buildException(Throwable err) throws JSONException {
        JSONObject ex = new JSONObject();
        ex.put("type", sanitizeField(err.getClass().getName()));
        ex.put("message", sanitizeMessage(err.getMessage() == null ? "" : err.getMessage()));
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        try {
            err.printStackTrace(pw);
            pw.flush();
        } catch (RuntimeException ignored) {
            // best effort
        }
        ex.put("stacktrace", cap(redact(sw.toString()), MAX_STACKTRACE_CHARS));
        return ex;
    }

    private static void log(Level level, String tag, String message, Throwable err) {
        if (level.rank > currentLevel.rank || currentLevel == Level.SILENT) {
            return;
        }
        emitRecord(level, tag, message, null, null, err);
    }

    private static void emitRecord(
            Level level, String tag, String message, String eventName, JSONObject extra, Throwable err) {
        String effectiveTag = tag != null && !tag.trim().isEmpty() ? tag : "RjLauncher";
        JSONObject record = buildRecord(level, effectiveTag, message, eventName, extra, err);
        String line = record.toString();
        try {
            sink.emit(level, effectiveTag, line, err);
        } catch (Throwable ignored) {
            // a logging sink must never crash the app
        }
        RecordSink rs = recordSink;
        if (rs != null) {
            try {
                rs.emit(level, effectiveTag, record, line, err);
            } catch (Throwable ignored) {
                // an exporter sink must never crash the app
            }
        }
    }

    private static boolean isSensitiveKey(String key) {
        String k = key.toLowerCase(Locale.US);
        return k.contains("password")
                || k.contains("passwd")
                || k.contains("secret")
                || k.contains("token")
                || k.contains("authorization")
                || k.contains("api_key")
                || k.contains("apikey")
                || k.contains("credential");
    }

    private static boolean isReserved(String key) {
        return "timestamp".equals(key)
                || "level".equals(key)
                || "service".equals(key)
                || "env".equals(key)
                || "host".equals(key)
                || "version".equals(key)
                || "git_sha".equals(key)
                || "release_datetime".equals(key)
                || "logger".equals(key)
                || "message".equals(key)
                || "exception".equals(key);
    }

    private static String sanitizeMessage(String input) {
        return cap(redact(oneLine(input)), MAX_MESSAGE_CHARS);
    }

    private static String sanitizeField(String input) {
        return cap(redact(oneLine(input)), MAX_FIELD_CHARS);
    }

    private static String oneLine(String input) {
        if (input == null) return "";
        return input.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private static String cap(String input, int max) {
        if (input == null) return "";
        return input.length() <= max ? input : input.substring(0, max);
    }

    private static Sink defaultSink() {
        return new Sink() {
            @Override
            public void emit(Level level, String tag, String line, Throwable error) {
                try {
                    switch (level) {
                        case ERROR:
                            android.util.Log.e(tag, line, error);
                            break;
                        case WARN:
                            android.util.Log.w(tag, line, error);
                            break;
                        case INFO:
                            android.util.Log.i(tag, line);
                            break;
                        case DEBUG:
                            android.util.Log.d(tag, line);
                            break;
                        default:
                            break;
                    }
                } catch (Throwable ignored) {
                    // Fallback when android.util.Log is stubbed on JVM
                }
            }
        };
    }
}
