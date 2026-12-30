package app.mibox.launcher.telemetry;

import android.util.Base64;

import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.TelemetryStatus;

/**
 * Background pure-Java OTLP/JSON HTTP reporter sending OpenObserve-compatible hostmetrics
 * on a configurable interval with exponential backoff on network errors.
 */
public final class OtlpReporter {

    public interface SnapshotProvider {
        DeviceSnapshot collect(LauncherConfig config);
    }

    private static final String TAG = "OtlpReporter";
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int MAX_BACKOFF_SEC = 300;

    static {
        try {
            System.setProperty("sun.net.http.allowRestrictedHeaders", "true");
        } catch (SecurityException ignored) {
            // Optional on non-Sun JVMs
        }
    }

    private final SnapshotProvider snapshotProvider;
    private final String serviceVersion;
    private final ScheduledExecutorService executor;

    private volatile LauncherConfig config;
    private volatile TelemetryStatus status;
    private ScheduledFuture<?> scheduledTask;
    private boolean running;

    private long lastPushEpochMs;
    private boolean lastPushOk;
    private int lastHttpStatus;
    private long totalPushes;
    private long totalFailures;
    private int consecutiveFailures;
    private String lastError = "";

    public OtlpReporter(LauncherConfig initialConfig, SnapshotProvider snapshotProvider, String serviceVersion) {
        this.config = initialConfig;
        this.snapshotProvider = snapshotProvider;
        this.serviceVersion = serviceVersion;
        this.status = TelemetryStatus.idle(
                initialConfig.otlpEnabled,
                initialConfig.otlpEndpoint,
                initialConfig.hostName,
                initialConfig.otlpIntervalSec);
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "rj-otlp-reporter");
            t.setDaemon(true);
            return t;
        });
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        scheduleNext(5);
    }

    public synchronized void updateConfig(LauncherConfig updated) {
        if (updated == null) return;
        this.config = updated;
        refreshStatus();
        if (running) {
            scheduleNext(2);
        }
    }

    public synchronized void stop() {
        running = false;
        if (scheduledTask != null) {
            scheduledTask.cancel(false);
            scheduledTask = null;
        }
        executor.shutdownNow();
    }

    public TelemetryStatus getStatus() {
        return status;
    }

    public TelemetryStatus pushNow() {
        return executePush();
    }

    private synchronized void scheduleNext(long delaySec) {
        if (!running) return;
        if (scheduledTask != null) {
            scheduledTask.cancel(false);
        }
        scheduledTask = executor.schedule(this::tick, Math.max(1L, delaySec), TimeUnit.SECONDS);
    }

    private void tick() {
        LauncherConfig cfg = this.config;
        if (!running) return;
        if (!cfg.canPushOtlp()) {
            refreshStatus();
            scheduleNext(cfg.otlpIntervalSec);
            return;
        }
        executePush();
        long nextDelay = cfg.otlpIntervalSec;
        if (consecutiveFailures > 0) {
            long exp = (long) cfg.otlpIntervalSec * (1L << Math.min(consecutiveFailures, 4));
            nextDelay = Math.min(MAX_BACKOFF_SEC, exp);
        }
        scheduleNext(nextDelay);
    }

    private synchronized TelemetryStatus executePush() {
        LauncherConfig cfg = this.config;
        if (!cfg.canPushOtlp()) {
            lastError = cfg.otlpEnabled ? "OTLP endpoint not configured" : "Telemetry disabled";
            lastPushOk = false;
            refreshStatus();
            return status;
        }

        totalPushes++;
        lastPushEpochMs = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            DeviceSnapshot snapshot = snapshotProvider.collect(cfg);
            JSONObject payload = OtlpPayloadBuilder.build(snapshot, cfg.environment, serviceVersion);
            byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);

            URL url = new URL(cfg.otlpEndpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            if (!cfg.otlpHostHeader.isEmpty()) {
                conn.setRequestProperty("Host", cfg.otlpHostHeader);
            }
            if (cfg.hasOtlpCredentials()) {
                String raw = cfg.otlpUser + ":" + cfg.otlpPassword;
                String encoded = Base64.encodeToString(raw.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
                conn.setRequestProperty("Authorization", "Basic " + encoded);
            }
            conn.setFixedLengthStreamingMode(body.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body);
            }

            int code = conn.getResponseCode();
            lastHttpStatus = code;
            if (code >= 200 && code < 300) {
                lastPushOk = true;
                consecutiveFailures = 0;
                lastError = "";
                AppLogger.debug(TAG, "OTLP push OK status=" + code + " bytes=" + body.length);
            } else {
                recordFailure("HTTP " + code);
            }
        } catch (IOException | RuntimeException | org.json.JSONException e) {
            lastHttpStatus = 0;
            recordFailure(e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        refreshStatus();
        return status;
    }

    private void recordFailure(String message) {
        totalFailures++;
        consecutiveFailures++;
        lastPushOk = false;
        lastError = AppLogger.redact(message);
        AppLogger.warn(TAG, "OTLP push failed failures=" + consecutiveFailures + " err=" + lastError);
    }

    private void refreshStatus() {
        LauncherConfig cfg = this.config;
        this.status = new TelemetryStatus(
                cfg.otlpEnabled,
                cfg.otlpEndpoint,
                cfg.hostName,
                cfg.otlpIntervalSec,
                lastPushEpochMs,
                lastPushOk,
                lastHttpStatus,
                totalPushes,
                totalFailures,
                consecutiveFailures,
                lastError);
    }
}
