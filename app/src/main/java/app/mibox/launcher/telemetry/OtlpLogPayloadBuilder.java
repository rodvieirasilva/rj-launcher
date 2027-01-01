package app.mibox.launcher.telemetry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import app.mibox.launcher.core.ObservabilityResource;

/**
 * Pure-JVM builder producing OpenTelemetry OTLP/JSON v1 logs payloads for OpenObserve
 * ({@code POST /api/{org}/v1/logs} with {@code stream-name: homelab_logs}).
 *
 * <p>Each OTLP log record carries the compact one-line JSON log object in {@code body.stringValue}
 * and an attribute {@code process=<service>} so OpenObserve indexes rows under the service name.
 * The resource carries service.name, service.version, vcs.revision, host.name and
 * deployment.environment.name.</p>
 */
public final class OtlpLogPayloadBuilder {

    private static final String SCOPE_NAME = "app.mibox.launcher.logs";

    private OtlpLogPayloadBuilder() {}

    public static JSONObject build(ObservabilityResource resource, JSONObject record) throws JSONException {
        List<JSONObject> records = new ArrayList<>(1);
        if (record != null) records.add(record);
        return buildBatch(resource, records);
    }

    public static JSONObject buildBatch(ObservabilityResource resource, List<JSONObject> records)
            throws JSONException {
        ObservabilityResource res = resource != null ? resource : ObservabilityResource.defaults();
        JSONArray logRecords = new JSONArray();
        if (records != null) {
            for (JSONObject record : records) {
                if (record != null) logRecords.put(buildLogRecord(res, record));
            }
        }

        JSONObject scope = new JSONObject();
        scope.put("name", SCOPE_NAME);
        scope.put("version", res.version);

        JSONObject scopeLog = new JSONObject();
        scopeLog.put("scope", scope);
        scopeLog.put("logRecords", logRecords);

        JSONObject resourceObj = new JSONObject();
        JSONArray resAttrs = new JSONArray();
        resAttrs.put(strAttr("service.name", res.service));
        resAttrs.put(strAttr("service.version", res.version));
        resAttrs.put(strAttr("vcs.revision", res.gitSha));
        resAttrs.put(strAttr("host.name", res.hostName));
        resAttrs.put(strAttr("deployment.environment.name", res.environment));
        resAttrs.put(strAttr("release_datetime", res.releaseDatetime));
        resourceObj.put("attributes", resAttrs);

        JSONObject resourceLog = new JSONObject();
        resourceLog.put("resource", resourceObj);
        resourceLog.put("scopeLogs", new JSONArray().put(scopeLog));

        JSONObject root = new JSONObject();
        root.put("resourceLogs", new JSONArray().put(resourceLog));
        return root;
    }

    private static JSONObject buildLogRecord(ObservabilityResource res, JSONObject record) throws JSONException {
        String level = record.optString("level", "info");
        long timestampMs = parseTimestampMs(record.optString("timestamp", ""), System.currentTimeMillis());
        String timeUnixNano = String.valueOf(timestampMs * 1_000_000L);
        String observedNano = String.valueOf(System.currentTimeMillis() * 1_000_000L);

        JSONObject logRecord = new JSONObject();
        logRecord.put("timeUnixNano", timeUnixNano);
        logRecord.put("observedTimeUnixNano", observedNano);
        logRecord.put("severityText", severityText(level));
        logRecord.put("severityNumber", severityNumber(level));
        logRecord.put("body", new JSONObject().put("stringValue", record.toString()));

        JSONArray attrs = new JSONArray();
        attrs.put(strAttr("process", res.service));
        logRecord.put("attributes", attrs);
        return logRecord;
    }

    public static String severityText(String level) {
        String l = level == null ? "" : level.trim().toUpperCase(Locale.US);
        if ("ERROR".equals(l)) return "ERROR";
        if ("WARN".equals(l) || "WARNING".equals(l)) return "WARN";
        if ("DEBUG".equals(l)) return "DEBUG";
        if ("TRACE".equals(l)) return "TRACE";
        return "INFO";
    }

    public static int severityNumber(String level) {
        String text = severityText(level);
        if ("ERROR".equals(text)) return 17;
        if ("WARN".equals(text)) return 13;
        if ("DEBUG".equals(text)) return 5;
        if ("TRACE".equals(text)) return 1;
        return 9;
    }

    public static long parseTimestampMs(String timestamp, long fallbackMs) {
        if (timestamp == null || timestamp.trim().isEmpty()) return fallbackMs;
        String trimmed = timestamp.trim();
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'"};
        for (String pattern : patterns) {
            try {
                SimpleDateFormat fmt = new SimpleDateFormat(pattern, Locale.US);
                fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date parsed = fmt.parse(trimmed);
                if (parsed != null) return parsed.getTime();
            } catch (ParseException ignored) {
                // try next pattern
            }
        }
        return fallbackMs;
    }

    private static JSONObject strAttr(String key, String value) throws JSONException {
        JSONObject val = new JSONObject();
        val.put("stringValue", value != null ? value : "");
        JSONObject attr = new JSONObject();
        attr.put("key", key);
        attr.put("value", val);
        return attr;
    }
}
