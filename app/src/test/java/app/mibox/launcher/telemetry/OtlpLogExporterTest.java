package app.mibox.launcher.telemetry;

import fi.iki.elonen.NanoHTTPD;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.ObservabilityResource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class OtlpLogExporterTest {

    @After
    public void tearDown() {
        AppLogger.setRecordSink(null);
        AppLogger.clearMdc();
        AppLogger.setLevel(AppLogger.Level.INFO);
        AppLogger.setResource(ObservabilityResource.defaults());
    }

    @Test
    public void exportsBatchedOtlpLogsWithStreamHeaderAndBasicAuth() throws Exception {
        AppLogger.setResource(new ObservabilityResource(
                "rj-super-launcher", "homelab", "mibox4",
                "2.1.0", "abc1234", "2027-01-01T00:00:00Z"));
        AppLogger.setLevel(AppLogger.Level.DEBUG);

        final AtomicReference<String> capturedBody = new AtomicReference<>();
        final AtomicReference<String> streamHeader = new AtomicReference<>();
        final AtomicReference<String> authHeader = new AtomicReference<>();
        final AtomicReference<String> contentType = new AtomicReference<>();
        final CountDownLatch requestLatch = new CountDownLatch(1);
        final AtomicInteger calls = new AtomicInteger();

        MockOtlpServer server = startServer((session, body) -> {
            calls.incrementAndGet();
            capturedBody.set(body);
            streamHeader.set(session.getHeaders().get("stream-name"));
            authHeader.set(session.getHeaders().get("authorization"));
            contentType.set(session.getHeaders().get("content-type"));
            requestLatch.countDown();
            return 204;
        });
        try {
            LauncherConfig cfg = LauncherConfig.builder()
                    .observabilityEnabled(true)
                    .otlpLogsEnabled(true)
                    .otlpLogsEndpoint(server.url())
                    .otlpLogsStream("homelab_logs")
                    .otlpUser("user")
                    .otlpPassword("pass")
                    .otlpHostHeader("")
                    .otlpLogsQueueCapacity(16)
                    .otlpLogsBatchSize(2)
                    .otlpLogsFlushIntervalMs(100)
                    .otlpLogsMaxRetries(0)
                    .build();

            OtlpLogExporter exporter = new OtlpLogExporter(cfg);
            assertEquals(16, exporter.queueCapacity());
            exporter.updateConfig(null);
            exporter.updateConfig(cfg);
            exporter.start();
            exporter.start(); // idempotent
            assertTrue(exporter.isRunning());
            AppLogger.setRecordSink(exporter);

            AppLogger.putMdc(AppLogger.MDC_REQUEST_ID, "req-export-1");
            AppLogger.info("ExporterTest", "hello from exporter");
            AppLogger.event("app.launch", "App launched", new JSONObject()
                    .put("package_name", "com.stremio.one"));

            assertTrue("exporter request did not arrive", requestLatch.await(5, TimeUnit.SECONDS));
            assertTrue(waitFor(() -> exporter.sentRecords() >= 2, 3000));

            assertEquals("homelab_logs", streamHeader.get());
            assertEquals("Basic " + OtlpLogExporter.basicAuth("user", "pass"), authHeader.get());
            assertEquals("application/json", contentType.get());
            assertEquals(0, exporter.droppedRecords());
            assertEquals(0, exporter.failedRecords());
            assertEquals("", exporter.lastError());
            assertEquals(0, exporter.queueSize());

            JSONObject payload = new JSONObject(capturedBody.get());
            JSONObject resourceLog = payload.getJSONArray("resourceLogs").getJSONObject(0);
            assertEquals("rj-super-launcher", stringAttr(resourceLog, "service.name"));
            assertEquals("homelab", stringAttr(resourceLog, "deployment.environment.name"));
            assertEquals("mibox4", stringAttr(resourceLog, "host.name"));
            assertEquals("2.1.0", stringAttr(resourceLog, "service.version"));
            assertEquals("abc1234", stringAttr(resourceLog, "vcs.revision"));

            JSONObject logRecord = resourceLog.getJSONArray("scopeLogs").getJSONObject(0)
                    .getJSONArray("logRecords").getJSONObject(0);
            String bodyString = logRecord.getJSONObject("body").getString("stringValue");
            assertTrue(bodyString.contains("hello from exporter") || bodyString.contains("App launched"));

            exporter.stop();
            exporter.stop(); // idempotent
            assertFalse(exporter.isRunning());
            assertTrue(calls.get() >= 1);
        } finally {
            server.stop();
        }
    }

    @Test
    public void disabledOrUnstartedExporterDoesNotQueueOrSend() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        MockOtlpServer server = startServer((session, body) -> {
            calls.incrementAndGet();
            return 204;
        });
        try {
            LauncherConfig disabled = LauncherConfig.builder()
                    .observabilityEnabled(false)
                    .otlpLogsEnabled(true)
                    .otlpLogsEndpoint(server.url())
                    .otlpLogsFlushIntervalMs(100)
                    .build();
            assertFalse(disabled.canShipOtlpLogs());

            OtlpLogExporter unstarted = new OtlpLogExporter(
                    disabled.toBuilder().observabilityEnabled(true).build());
            unstarted.emit(AppLogger.Level.INFO, "T", new JSONObject(), "{}", null);
            assertEquals(0, unstarted.queueSize());

            OtlpLogExporter exporter = new OtlpLogExporter(disabled);
            exporter.start();
            AppLogger.setRecordSink(exporter);
            AppLogger.setLevel(AppLogger.Level.INFO);
            AppLogger.info("T", "must not ship");
            AppLogger.event("app.launch", "must not ship");
            Thread.sleep(250);
            assertEquals(0, exporter.queueSize());
            assertEquals(0, exporter.sentRecords());
            assertEquals(0, calls.get());

            // Enabling only the logs switch without the master switch keeps it off
            exporter.updateConfig(disabled.toBuilder().otlpLogsEnabled(true).build());
            AppLogger.info("T", "still must not ship");
            Thread.sleep(200);
            assertEquals(0, exporter.queueSize());
            assertEquals(0, calls.get());

            exporter.emit(AppLogger.Level.INFO, "T", null, null, null); // null record ignored
            exporter.stop();
        } finally {
            server.stop();
        }
    }

    @Test
    public void boundedQueueDropsRecordsAndNeverBlocksCaller() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        MockOtlpServer server = startServer((session, body) -> {
            started.countDown();
            try {
                Thread.sleep(300);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            return 204;
        });
        try {
            LauncherConfig cfg = LauncherConfig.builder()
                    .observabilityEnabled(true)
                    .otlpLogsEnabled(true)
                    .otlpLogsEndpoint(server.url())
                    .otlpHostHeader("")
                    .otlpLogsQueueCapacity(16)
                    .otlpLogsBatchSize(1)
                    .otlpLogsFlushIntervalMs(100)
                    .otlpLogsMaxRetries(0)
                    .build();
            OtlpLogExporter exporter = new OtlpLogExporter(cfg);
            exporter.start();
            AppLogger.setRecordSink(exporter);
            AppLogger.setLevel(AppLogger.Level.INFO);

            AppLogger.info("T", "first");
            assertTrue(started.await(5, TimeUnit.SECONDS));

            long begin = System.nanoTime();
            for (int i = 0; i < 200; i++) {
                AppLogger.info("T", "burst " + i);
            }
            long elapsedMs = (System.nanoTime() - begin) / 1_000_000L;
            assertTrue("emit loop blocked caller for " + elapsedMs + "ms", elapsedMs < 2000);
            assertTrue("expected dropped records when queue is full, got " + exporter.droppedRecords(),
                    exporter.droppedRecords() > 0);
            assertEquals(16, exporter.queueCapacity());

            exporter.stop();
        } finally {
            server.stop();
        }
    }

    @Test
    public void failedBatchesRetryAndAreCountedWithoutCrashing() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        MockOtlpServer server = startServer((session, body) -> {
            calls.incrementAndGet();
            return 503;
        });
        try {
            LauncherConfig cfg = LauncherConfig.builder()
                    .observabilityEnabled(true)
                    .otlpLogsEnabled(true)
                    .otlpLogsEndpoint(server.url())
                    .otlpHostHeader("")
                    .otlpLogsFlushIntervalMs(100)
                    .otlpLogsMaxRetries(1)
                    .build();
            OtlpLogExporter exporter = new OtlpLogExporter(cfg);
            exporter.start();
            List<JSONObject> batch = new ArrayList<>();
            batch.add(new JSONObject().put("level", "info").put("message", "will fail"));
            exporter.sendBatch(batch, cfg);

            assertTrue(waitFor(() -> exporter.failedRecords() == 1, 2000));
            assertEquals(0, exporter.sentRecords());
            assertEquals("HTTP 503", exporter.lastError());
            assertEquals(2, calls.get()); // initial attempt + 1 retry
            exporter.stop();
        } finally {
            server.stop();
        }
    }

    @Test
    public void postPayloadValidatesEndpointAndEncodesAuth() throws Exception {
        assertEquals("dXNlcjpwYXNz", OtlpLogExporter.basicAuth("user", "pass"));
        assertEquals("Og==", OtlpLogExporter.basicAuth("", ""));
        assertEquals("Zg==", OtlpLogExporter.base64("f".getBytes(StandardCharsets.UTF_8)));
        assertEquals("Zm8=", OtlpLogExporter.base64("fo".getBytes(StandardCharsets.UTF_8)));
        assertEquals("Zm9v", OtlpLogExporter.base64("foo".getBytes(StandardCharsets.UTF_8)));
        assertEquals("", OtlpLogExporter.base64(null));

        final AtomicReference<String> received = new AtomicReference<>();
        MockOtlpServer server = startServer((session, body) -> {
            received.set(body);
            if (session.getUri().endsWith("/bad")) {
                return 500;
            }
            if (session.getUri().endsWith("/error")) {
                return 503;
            }
            return 200;
        });
        try {
            OtlpLogExporter exporter = new OtlpLogExporter(LauncherConfig.builder().build());
            assertEquals(0, exporter.postPayload("", "homelab_logs", "", "", "", 1000, 1000, "{}"));
            assertFalse(exporter.lastError().isEmpty());

            assertEquals(500, exporter.postPayload(server.url() + "/bad", "homelab_logs",
                    "", "", "", 1000, 1000, "{\"x\":1}"));
            assertEquals("{\"x\":1}", received.get());

            assertEquals(503, exporter.postPayload(server.url() + "/error", "homelab_logs",
                    "", "", "", 1000, 1000, "{}"));

            assertEquals(0, exporter.postPayload("http://127.0.0.1:1/v1/logs", "homelab_logs",
                    "", "", "", 1000, 1000, "{}"));
            assertFalse(exporter.lastError().isEmpty());

            exporter.sendBatch(null, null);
            exporter.sendBatch(Collections.<JSONObject>emptyList(), LauncherConfig.builder().build());
            assertNotNull(exporter.lastError());
        } finally {
            server.stop();
        }
    }

    private static String stringAttr(JSONObject resourceLog, String key) throws Exception {
        org.json.JSONArray attrs = resourceLog.getJSONObject("resource").getJSONArray("attributes");
        for (int i = 0; i < attrs.length(); i++) {
            JSONObject attr = attrs.getJSONObject(i);
            if (key.equals(attr.getString("key"))) {
                return attr.getJSONObject("value").getString("stringValue");
            }
        }
        return null;
    }

    private interface RequestHandler {
        int handle(NanoHTTPD.IHTTPSession session, String body) throws IOException;
    }

    private static final class MockOtlpServer extends NanoHTTPD {
        private final RequestHandler handler;

        MockOtlpServer(RequestHandler handler) throws IOException {
            super("127.0.0.1", 0);
            this.handler = handler;
        }

        @Override
        public Response serve(IHTTPSession session) {
            try {
                String body = readBody(session);
                int status = handler.handle(session, body);
                Response.IStatus st = Response.Status.lookup(status);
                if (st == null) st = Response.Status.OK;
                return newFixedLengthResponse(st, "application/json", "");
            } catch (IOException e) {
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "io error");
            }
        }

        String url() {
            return "http://127.0.0.1:" + getListeningPort() + "/v1/logs";
        }

        private static String readBody(IHTTPSession session) throws IOException {
            String cl = session.getHeaders().get("content-length");
            int len = 0;
            if (cl != null) {
                try {
                    len = Integer.parseInt(cl.trim());
                } catch (NumberFormatException ignored) {
                    len = 0;
                }
            }
            if (len <= 0) return "";
            byte[] buf = new byte[len];
            int off = 0;
            InputStream in = session.getInputStream();
            while (off < len) {
                int n = in.read(buf, off, len - off);
                if (n < 0) break;
                off += n;
            }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        }
    }

    private static MockOtlpServer startServer(RequestHandler handler) throws IOException {
        MockOtlpServer server = new MockOtlpServer(handler);
        server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true);
        return server;
    }

    private interface Condition {
        boolean check() throws Exception;
    }

    private static boolean waitFor(Condition condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.check()) return true;
            Thread.sleep(20);
        }
        return condition.check();
    }
}
