package app.mibox.launcher.telemetry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import app.mibox.launcher.core.ObservabilityResource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OtlpLogPayloadBuilderTest {

    private static final ObservabilityResource RES = new ObservabilityResource(
            "rj-super-launcher", "homelab", "mibox4",
            "2.1.0", "d06d38e", "2026-12-30T12:00:00Z");

    @Test
    public void buildsOtlpJsonLogsPayloadWithResourceAndProcessAttribute() throws Exception {
        JSONObject record = new JSONObject()
                .put("timestamp", "2027-01-01T12:00:00.000Z")
                .put("level", "error")
                .put("service", "rj-super-launcher")
                .put("env", "homelab")
                .put("host", "mibox4")
                .put("message", "boom")
                .put("request_id", "r-1")
                .put("endpoint", "/api/v1/device")
                .put("http_method", "GET")
                .put("http_status", 500)
                .put("duration_ms", 12)
                .put("trace_id", "0123456789abcdef0123456789abcdef")
                .put("span_id", "0123456789abcdef");

        JSONObject root = OtlpLogPayloadBuilder.build(RES, record);
        JSONObject resourceLog = root.getJSONArray("resourceLogs").getJSONObject(0);
        JSONArray resAttrs = resourceLog.getJSONObject("resource").getJSONArray("attributes");
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < resAttrs.length(); i++) keys.add(resAttrs.getJSONObject(i).getString("key"));
        assertTrue(keys.contains("service.name"));
        assertTrue(keys.contains("service.version"));
        assertTrue(keys.contains("vcs.revision"));
        assertTrue(keys.contains("host.name"));
        assertTrue(keys.contains("deployment.environment.name"));

        JSONObject scopeLog = resourceLog.getJSONArray("scopeLogs").getJSONObject(0);
        assertEquals("app.mibox.launcher.logs", scopeLog.getJSONObject("scope").getString("name"));
        assertEquals("2.1.0", scopeLog.getJSONObject("scope").getString("version"));

        JSONObject logRecord = scopeLog.getJSONArray("logRecords").getJSONObject(0);
        assertEquals("ERROR", logRecord.getString("severityText"));
        assertEquals(17, logRecord.getInt("severityNumber"));
        long expectedMs = OtlpLogPayloadBuilder.parseTimestampMs("2027-01-01T12:00:00.000Z", 0L);
        assertEquals(String.valueOf(expectedMs * 1_000_000L), logRecord.getString("timeUnixNano"));
        assertTrue(logRecord.has("observedTimeUnixNano"));

        JSONObject body = new JSONObject(logRecord.getJSONObject("body").getString("stringValue"));
        assertEquals("error", body.getString("level"));
        assertEquals("boom", body.getString("message"));
        assertEquals("r-1", body.getString("request_id"));
        assertEquals("/api/v1/device", body.getString("endpoint"));
        assertEquals(500, body.getInt("http_status"));
        assertEquals(12, body.getInt("duration_ms"));

        JSONArray attrs = logRecord.getJSONArray("attributes");
        assertEquals("process", attrs.getJSONObject(0).getString("key"));
        assertEquals("rj-super-launcher",
                attrs.getJSONObject(0).getJSONObject("value").getString("stringValue"));
    }

    @Test
    public void buildsBatchAndMapsSeverityLevels() throws Exception {
        JSONObject a = new JSONObject().put("level", "warn").put("message", "a");
        JSONObject b = new JSONObject().put("level", "debug").put("message", "b");
        JSONObject c = new JSONObject().put("level", "trace").put("message", "c");
        JSONObject payload = OtlpLogPayloadBuilder.buildBatch(RES, Arrays.asList(a, b, c));
        JSONArray logRecords = payload.getJSONArray("resourceLogs").getJSONObject(0)
                .getJSONArray("scopeLogs").getJSONObject(0).getJSONArray("logRecords");
        assertEquals(3, logRecords.length());
        assertEquals("WARN", logRecords.getJSONObject(0).getString("severityText"));
        assertEquals(13, logRecords.getJSONObject(0).getInt("severityNumber"));
        assertEquals("DEBUG", logRecords.getJSONObject(1).getString("severityText"));
        assertEquals(5, logRecords.getJSONObject(1).getInt("severityNumber"));
        assertEquals("TRACE", logRecords.getJSONObject(2).getString("severityText"));
        assertEquals(1, logRecords.getJSONObject(2).getInt("severityNumber"));

        assertEquals("INFO", OtlpLogPayloadBuilder.severityText("info"));
        assertEquals(9, OtlpLogPayloadBuilder.severityNumber("info"));
        assertEquals("INFO", OtlpLogPayloadBuilder.severityText(null));
        assertEquals("WARN", OtlpLogPayloadBuilder.severityText("warning"));
        assertEquals(17, OtlpLogPayloadBuilder.severityNumber("error"));

        // Empty / null batch still yields valid OTLP envelope
        JSONObject empty = OtlpLogPayloadBuilder.buildBatch(null, null);
        assertEquals(0, empty.getJSONArray("resourceLogs").getJSONObject(0)
                .getJSONArray("scopeLogs").getJSONObject(0).getJSONArray("logRecords").length());
        assertEquals(0, OtlpLogPayloadBuilder.build(RES, null)
                .getJSONArray("resourceLogs").getJSONObject(0)
                .getJSONArray("scopeLogs").getJSONObject(0).getJSONArray("logRecords").length());

        // Timestamp parsing formats and fallback
        assertEquals(0L, OtlpLogPayloadBuilder.parseTimestampMs("", 0L));
        assertEquals(42L, OtlpLogPayloadBuilder.parseTimestampMs("not-a-date", 42L));
        long isoMs = OtlpLogPayloadBuilder.parseTimestampMs("2027-01-01T12:00:00Z", 0L);
        assertTrue(isoMs > 0L);
        assertEquals(isoMs, OtlpLogPayloadBuilder.parseTimestampMs("2027-01-01T12:00:00.000Z", 0L));
    }
}
