package app.mibox.launcher.telemetry;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;

/**
 * Bounded, non-blocking OTLP/HTTP JSON log exporter.
 *
 * <p>Log records from {@link AppLogger} are offered to a bounded {@link ArrayBlockingQueue} with
 * {@link ArrayBlockingQueue#offer(Object)} (never blocks the caller, including the UI thread).
 * A single daemon worker thread batches records and POSTs them to the configured OTLP/HTTP logs
 * endpoint with the {@code stream-name} header. When the queue is full, records are dropped and a
 * throttled local warning is written directly to Android Logcat (never through {@link AppLogger},
 * so the exporter can never feed itself). Network failures are bounded, retried, and never crash
 * the launcher.</p>
 */
public final class OtlpLogExporter implements AppLogger.RecordSink {

    private static final String TAG = "OtlpLogExporter";
    private static final int RETRY_BASE_MS = 250;
    private static final long DROP_WARN_INTERVAL_MS = 5000L;
    private static final char[] BASE64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    static {
        try {
            System.setProperty("sun.net.http.allowRestrictedHeaders", "true");
        } catch (SecurityException ignored) {
            // Optional on non-Sun JVMs
        }
    }

    private final ArrayBlockingQueue<JSONObject> queue;
    private final int queueCapacity;
    private volatile LauncherConfig config;
    private volatile boolean running;
    private volatile String lastError = "";
    private volatile long lastDropWarnMs;
    private Thread worker;

    private final AtomicLong droppedRecords = new AtomicLong();
    private final AtomicLong sentRecords = new AtomicLong();
    private final AtomicLong failedRecords = new AtomicLong();

    public OtlpLogExporter(LauncherConfig initialConfig) {
        this.config = initialConfig != null ? initialConfig : LauncherConfig.builder().build();
        this.queueCapacity = this.config.otlpLogsQueueCapacity;
        this.queue = new ArrayBlockingQueue<>(this.queueCapacity);
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        Thread t = new Thread(this::runLoop, "rj-otlp-logs");
        t.setDaemon(true);
        worker = t;
        t.start();
    }

    public synchronized void stop() {
        running = false;
        Thread t = worker;
        if (t != null) {
            t.interrupt();
            worker = null;
        }
    }

    public void updateConfig(LauncherConfig updated) {
        if (updated != null) {
            this.config = updated;
        }
    }

    public boolean isRunning() {
        return running;
    }

    public int queueSize() {
        return queue.size();
    }

    public int queueCapacity() {
        return queueCapacity;
    }

    public long droppedRecords() {
        return droppedRecords.get();
    }

    public long sentRecords() {
        return sentRecords.get();
    }

    public long failedRecords() {
        return failedRecords.get();
    }

    public String lastError() {
        return lastError;
    }

    @Override
    public void emit(AppLogger.Level level, String tag, JSONObject record, String line, Throwable error) {
        if (record == null || !running) return;
        if (!config.canShipOtlpLogs()) return;
        if (!queue.offer(record)) {
            droppedRecords.incrementAndGet();
            warnDropped();
        }
    }

    private void runLoop() {
        while (running) {
            JSONObject first;
            try {
                long timeout = Math.max(100L, config.otlpLogsFlushIntervalMs);
                first = queue.poll(timeout, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                if (!running) return;
                continue;
            }
            if (first == null) continue;

            List<JSONObject> batch = new ArrayList<>();
            batch.add(first);
            int batchSize = Math.max(1, config.otlpLogsBatchSize);
            if (batchSize > 1) {
                queue.drainTo(batch, batchSize - 1);
            }

            LauncherConfig cfg = config;
            if (!cfg.canShipOtlpLogs()) {
                droppedRecords.addAndGet(batch.size());
                continue;
            }
            sendBatch(batch, cfg);
        }
    }

    void sendBatch(List<JSONObject> batch, LauncherConfig cfg) {
        if (batch == null || batch.isEmpty() || cfg == null) return;
        JSONObject payload;
        try {
            payload = OtlpLogPayloadBuilder.buildBatch(AppLogger.getResource(), batch);
        } catch (JSONException e) {
            failedRecords.addAndGet(batch.size());
            lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            return;
        }
        String body = payload.toString();
        int maxRetries = Math.max(0, cfg.otlpLogsMaxRetries);
        String endpoint = cfg.resolvedOtlpLogsEndpoint();
        String stream = cfg.resolvedOtlpLogsStream();
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            if (!running && attempt > 0) break;
            int status = postPayload(
                    endpoint,
                    stream,
                    cfg.otlpHostHeader,
                    cfg.otlpUser,
                    cfg.otlpPassword,
                    cfg.otlpConnectTimeoutMs,
                    cfg.otlpReadTimeoutMs,
                    body);
            if (status >= 200 && status < 300) {
                sentRecords.addAndGet(batch.size());
                lastError = "";
                return;
            }
            if (status > 0) {
                lastError = "HTTP " + status;
            }
            if (attempt < maxRetries) {
                try {
                    Thread.sleep((long) RETRY_BASE_MS * (attempt + 1));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        failedRecords.addAndGet(batch.size());
    }

    int postPayload(
            String endpoint,
            String stream,
            String hostHeader,
            String user,
            String password,
            int connectTimeoutMs,
            int readTimeoutMs,
            String body) {
        if (endpoint == null || endpoint.trim().isEmpty() || body == null) {
            lastError = "OTLP logs endpoint is not configured";
            return 0;
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(endpoint.trim());
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(Math.max(1000, connectTimeoutMs));
            conn.setReadTimeout(Math.max(1000, readTimeoutMs));
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            String streamName = stream != null && !stream.trim().isEmpty()
                    ? stream.trim() : LauncherConfig.DEFAULT_OTLP_LOGS_STREAM;
            conn.setRequestProperty("stream-name", streamName);
            if (hostHeader != null && !hostHeader.trim().isEmpty()) {
                conn.setRequestProperty("Host", hostHeader.trim());
            }
            if (user != null && !user.isEmpty() && password != null && !password.isEmpty()) {
                conn.setRequestProperty("Authorization", "Basic " + basicAuth(user, password));
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            return conn.getResponseCode();
        } catch (IOException | RuntimeException e) {
            lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            return 0;
        } finally {
            if (conn != null) {
                try {
                    conn.disconnect();
                } catch (RuntimeException ignored) {
                    // best effort
                }
            }
        }
    }

    public static String basicAuth(String user, String password) {
        String raw = (user != null ? user : "") + ":" + (password != null ? password : "");
        return base64(raw.getBytes(StandardCharsets.UTF_8));
    }

    static String base64(byte[] data) {
        if (data == null || data.length == 0) return "";
        StringBuilder sb = new StringBuilder(((data.length + 2) / 3) * 4);
        int i = 0;
        while (i < data.length) {
            int b0 = data[i++] & 0xff;
            int b1 = i < data.length ? data[i++] & 0xff : -1;
            int b2 = i < data.length ? data[i++] & 0xff : -1;
            sb.append(BASE64[b0 >> 2]);
            sb.append(BASE64[((b0 & 0x03) << 4) | (b1 < 0 ? 0 : (b1 >> 4))]);
            sb.append(b1 < 0 ? '=' : BASE64[((b1 & 0x0f) << 2) | (b2 < 0 ? 0 : (b2 >> 6))]);
            sb.append(b2 < 0 ? '=' : BASE64[b2 & 0x3f]);
        }
        return sb.toString();
    }

    private void warnDropped() {
        long now = System.currentTimeMillis();
        if (now - lastDropWarnMs < DROP_WARN_INTERVAL_MS) return;
        lastDropWarnMs = now;
        try {
            android.util.Log.w(TAG, "OTLP log queue full; dropping records dropped="
                    + droppedRecords.get() + " capacity=" + queueCapacity);
        } catch (Throwable ignored) {
            // android.util.Log stubbed on JVM
        }
    }
}
