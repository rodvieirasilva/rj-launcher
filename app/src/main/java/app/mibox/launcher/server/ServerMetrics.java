package app.mibox.launcher.server;

import java.util.concurrent.atomic.AtomicLong;

/** Thread-safe RED request counters for the embedded LAN HTTP server. */
public final class ServerMetrics {
    private final AtomicLong requests = new AtomicLong();
    private final AtomicLong responses404 = new AtomicLong();
    private final AtomicLong responses4xx = new AtomicLong();
    private final AtomicLong responses5xx = new AtomicLong();
    private final AtomicLong durationMicros = new AtomicLong();

    public void record(int statusCode, long elapsedNanos) {
        requests.incrementAndGet();
        if (statusCode == 404) {
            responses404.incrementAndGet();
        }
        if (statusCode >= 400 && statusCode < 500) {
            responses4xx.incrementAndGet();
        } else if (statusCode >= 500) {
            responses5xx.incrementAndGet();
        }
        durationMicros.addAndGet(Math.max(0L, elapsedNanos / 1000L));
    }

    public long requestsTotal() {
        return requests.get();
    }

    public long responses404Total() {
        return responses404.get();
    }

    public long responses4xxTotal() {
        return responses4xx.get();
    }

    public long responses5xxTotal() {
        return responses5xx.get();
    }

    public double durationSecondsTotal() {
        return durationMicros.get() / 1_000_000.0;
    }
}
