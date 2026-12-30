package app.mibox.launcher.domain;

import org.json.JSONException;
import org.json.JSONObject;

/** Snapshot of OpenObserve OTLP telemetry reporter status. */
public final class TelemetryStatus {
    public final boolean enabled;
    public final String endpoint;
    public final String hostName;
    public final int intervalSec;
    public final long lastPushEpochMs;
    public final boolean lastPushOk;
    public final int lastHttpStatus;
    public final long totalPushes;
    public final long totalFailures;
    public final int consecutiveFailures;
    public final String lastError;

    public TelemetryStatus(
            boolean enabled,
            String endpoint,
            String hostName,
            int intervalSec,
            long lastPushEpochMs,
            boolean lastPushOk,
            int lastHttpStatus,
            long totalPushes,
            long totalFailures,
            int consecutiveFailures,
            String lastError) {
        this.enabled = enabled;
        this.endpoint = endpoint != null ? endpoint : "";
        this.hostName = hostName != null ? hostName : "mibox4";
        this.intervalSec = intervalSec;
        this.lastPushEpochMs = lastPushEpochMs;
        this.lastPushOk = lastPushOk;
        this.lastHttpStatus = lastHttpStatus;
        this.totalPushes = totalPushes;
        this.totalFailures = totalFailures;
        this.consecutiveFailures = consecutiveFailures;
        this.lastError = lastError != null ? lastError : "";
    }

    public static TelemetryStatus idle(boolean enabled, String endpoint, String hostName, int intervalSec) {
        return new TelemetryStatus(enabled, endpoint, hostName, intervalSec, 0L, false, 0, 0L, 0L, 0, "");
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("enabled", enabled);
        o.put("endpoint", endpoint);
        o.put("hostName", hostName);
        o.put("intervalSec", intervalSec);
        o.put("lastPushEpochMs", lastPushEpochMs);
        o.put("lastPushOk", lastPushOk);
        o.put("lastHttpStatus", lastHttpStatus);
        o.put("totalPushes", totalPushes);
        o.put("totalFailures", totalFailures);
        o.put("consecutiveFailures", consecutiveFailures);
        o.put("lastError", lastError);
        return o;
    }
}
