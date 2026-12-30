package app.mibox.launcher.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Centralized structured logger with configurable log levels, per-thread MDC correlation fields,
 * and automatic secret redaction. Works identically on Android (Logcat) and plain JVM tests.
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

    public static final String MDC_REQUEST_ID = "request_id";
    public static final String MDC_METHOD = "method";
    public static final String MDC_ROUTE = "route";
    public static final String MDC_COMPONENT = "component";

    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]+");
    private static final Pattern BASIC_PATTERN = Pattern.compile("(?i)(Basic\\s+)[A-Za-z0-9+/=]+");
    private static final Pattern SECRET_KV_PATTERN = Pattern.compile(
            "(?i)((?:password|token|secret|authorization|api_key|apiKey)\\s*[:=]\\s*\"?)([^\"\\s,&}]+)");

    private static final ThreadLocal<Map<String, String>> MDC = new ThreadLocal<Map<String, String>>() {
        @Override
        protected Map<String, String> initialValue() {
            return new LinkedHashMap<>();
        }
    };

    private static volatile Level currentLevel = Level.INFO;
    private static volatile Sink sink = defaultSink();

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

    public static void putMdc(String key, String value) {
        if (key == null) return;
        Map<String, String> map = MDC.get();
        if (value == null) {
            map.remove(key);
        } else {
            map.put(key, redact(value));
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

    public static String redact(String input) {
        if (input == null || input.isEmpty()) return "";
        String out = BEARER_PATTERN.matcher(input).replaceAll("$1[REDACTED]");
        out = BASIC_PATTERN.matcher(out).replaceAll("$1[REDACTED]");
        out = SECRET_KV_PATTERN.matcher(out).replaceAll("$1[REDACTED]");
        return out;
    }

    public static String formatLine(Level level, String tag, String message) {
        StringBuilder sb = new StringBuilder();
        sb.append("level=").append(level.name().toLowerCase(Locale.US));
        sb.append(" tag=").append(tag != null ? tag : "RjLauncher");
        Map<String, String> ctx = MDC.get();
        if (ctx != null && !ctx.isEmpty()) {
            for (Map.Entry<String, String> entry : ctx.entrySet()) {
                sb.append(' ').append(entry.getKey()).append('=').append(entry.getValue());
            }
        }
        sb.append(" msg=").append(redact(message));
        return sb.toString();
    }

    private static void log(Level level, String tag, String message, Throwable err) {
        if (level.rank > currentLevel.rank || currentLevel == Level.SILENT) {
            return;
        }
        String line = formatLine(level, tag, message);
        sink.emit(level, tag != null ? tag : "RjLauncher", line, err);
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
