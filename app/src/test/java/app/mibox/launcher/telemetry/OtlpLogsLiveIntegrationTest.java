package app.mibox.launcher.telemetry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import app.mibox.launcher.BuildConfig;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AnalyticsEvents;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.ObservabilityResource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Live integration test: ships one real structured log record through {@link OtlpLogExporter}
 * to OpenObserve and proves it is queryable in stream {@code homelab_logs} for
 * {@code process = 'rj-super-launcher'}.
 *
 * <p>Runs only when {@code OPENOBSERVE_USER} and {@code OPENOBSERVE_PASSWORD} are set in the
 * environment (e.g. {@code set -a; source ~/.credentials; set +a}); otherwise skipped.
 * Credentials are read from the environment and never written to disk or logs.</p>
 */
public class OtlpLogsLiveIntegrationTest {

    @After
    public void tearDown() {
        AppLogger.setRecordSink(null);
        AppLogger.clearMdc();
        AppLogger.setLevel(AppLogger.Level.INFO);
        AppLogger.setResource(ObservabilityResource.defaults());
    }

    @Test
    public void shipsLogRecordToOpenObserveHomelabLogs() throws Exception {
        String user = System.getenv("OPENOBSERVE_USER");
        String password = System.getenv("OPENOBSERVE_PASSWORD");
        Assume.assumeTrue("OPENOBSERVE_USER/PASSWORD not set; skipping live OpenObserve test",
                user != null && !user.isEmpty() && password != null && !password.isEmpty());

        String endpoint = envOrDefault("OBSERVABILITY_OTLP_ENDPOINT",
                "http://observe.home.arpa/api/default/v1/logs");
        String stream = envOrDefault("OBSERVABILITY_STREAM", "homelab_logs");
        String runId = "it-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String message = "Live OTLP log validation " + runId;

        AppLogger.setResource(new ObservabilityResource(
                BuildConfig.DEFAULT_OBSERVABILITY_SERVICE,
                BuildConfig.DEFAULT_OBSERVABILITY_ENV,
                "mibox4",
                BuildConfig.VERSION_NAME,
                BuildConfig.GIT_SHA,
                BuildConfig.BUILD_TIME_UTC));
        AppLogger.setLevel(AppLogger.Level.INFO);

        LauncherConfig cfg = LauncherConfig.builder()
                .observabilityEnabled(true)
                .otlpLogsEnabled(true)
                .otlpLogsEndpoint(endpoint)
                .otlpLogsStream(stream)
                .otlpUser(user)
                .otlpPassword(password)
                .otlpHostHeader("")
                .otlpLogsQueueCapacity(32)
                .otlpLogsBatchSize(1)
                .otlpLogsFlushIntervalMs(100)
                .otlpLogsMaxRetries(1)
                .otlpConnectTimeoutMs(5000)
                .otlpReadTimeoutMs(10000)
                .build();

        OtlpLogExporter exporter = new OtlpLogExporter(cfg);
        exporter.start();
        AppLogger.setRecordSink(exporter);
        try {
            AppLogger.putMdc(AppLogger.MDC_REQUEST_ID, runId);
            AppLogger.putMdc(AppLogger.MDC_TRACE_ID, "0123456789abcdef0123456789abcdef");
            AppLogger.putMdc(AppLogger.MDC_SPAN_ID, "0123456789abcdef");
            AppLogger.putMdc(AppLogger.MDC_SESSION_ID, AnalyticsEvents.sessionId());

            JSONObject fields = new JSONObject()
                    .put("endpoint", "/api/v1/device")
                    .put("http_method", "GET")
                    .put("http_status", 200)
                    .put("duration_ms", 1);
            AppLogger.event(AnalyticsEvents.API_REQUEST, "ApiRouter", message, fields);

            long deadline = System.currentTimeMillis() + 15000L;
            while (exporter.sentRecords() < 1 && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertTrue("OTLP log export failed: sent=" + exporter.sentRecords()
                            + " failed=" + exporter.failedRecords()
                            + " lastError=" + exporter.lastError(),
                    exporter.sentRecords() >= 1);

            JSONObject hit = null;
            String lastQuery = "";
            long searchStart = (System.currentTimeMillis() / 1000L - 900L) * 1_000_000L;
            long searchEnd = (System.currentTimeMillis() / 1000L + 60L) * 1_000_000L;
            String sql = "SELECT * FROM \"" + stream + "\" WHERE process = 'rj-super-launcher'"
                    + " AND request_id = '" + runId + "' ORDER BY _timestamp DESC";
            JSONObject queryBody = new JSONObject().put("query", new JSONObject()
                    .put("sql", sql)
                    .put("start_time", searchStart)
                    .put("end_time", searchEnd)
                    .put("from", 0)
                    .put("size", 5));
            long queryDeadline = System.currentTimeMillis() + 30000L;
            while (hit == null && System.currentTimeMillis() < queryDeadline) {
                String[] response = httpPost(
                        "http://observe.home.arpa/api/default/_search?type=logs",
                        user, password, queryBody.toString());
                int status = Integer.parseInt(response[0]);
                lastQuery = "status=" + status + " body=" + trim(response[1], 400);
                if (status == 200) {
                    JSONObject parsed = new JSONObject(response[1]);
                    JSONArray hits = parsed.optJSONArray("hits");
                    if (hits != null && hits.length() > 0) {
                        hit = hits.getJSONObject(0);
                        break;
                    }
                }
                Thread.sleep(1000);
            }

            assertNotNull("No homelab_logs row found for process=rj-super-launcher request_id="
                    + runId + " lastQuery=" + lastQuery, hit);
            assertEquals("rj-super-launcher", hit.optString("process"));
            assertEquals("rj-super-launcher", hit.optString("service_name"));
            assertEquals("info", hit.optString("level"));
            assertEquals(message, hit.optString("message"));
            assertEquals(runId, hit.optString("request_id"));
            assertEquals("/api/v1/device", hit.optString("endpoint"));
            assertEquals("GET", hit.optString("http_method"));
            assertEquals(200, hit.optInt("http_status"));
            assertEquals(1, hit.optInt("duration_ms"));
            assertEquals("homelab", hit.optString("env"));
            assertEquals("mibox4", hit.optString("host"));
            assertEquals(BuildConfig.VERSION_NAME, hit.optString("version"));
            assertEquals(BuildConfig.GIT_SHA, hit.optString("git_sha"));
            assertEquals("api.request", hit.optString("event"));
        } finally {
            exporter.stop();
        }
    }

    private static String envOrDefault(String name, String fallback) {
        String value = System.getenv(name);
        return value != null && !value.trim().isEmpty() ? value.trim() : fallback;
    }

    private static String[] httpPost(String url, String user, String password, String body) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(10000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Basic " + OtlpLogExporter.basicAuth(user, password));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int status = conn.getResponseCode();
            InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) {
                try (InputStream stream = in) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = stream.read(buf)) != -1) out.write(buf, 0, n);
                }
            }
            return new String[]{String.valueOf(status), new String(out.toByteArray(), StandardCharsets.UTF_8)};
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
