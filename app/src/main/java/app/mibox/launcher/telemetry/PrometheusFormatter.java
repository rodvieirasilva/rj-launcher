package app.mibox.launcher.telemetry;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.server.ServerMetrics;

/**
 * Pure-JVM formatters for Prometheus text exposition (/metrics) and StatLite v1 JSON (/statlite/metrics).
 */
public final class PrometheusFormatter {

    private PrometheusFormatter() {}

    public static String formatPrometheus(
            DeviceSnapshot snapshot,
            TelemetryStatus telemetry,
            ServerMetrics serverMetrics) {
        StringBuilder sb = new StringBuilder(1024);
        String host = escapeLabel(snapshot.hostName);

        appendMetric(sb, "rj_launcher_http_requests_total", "counter",
                "Total HTTP requests served by the embedded LAN API",
                serverMetrics.requestsTotal());
        appendMetric(sb, "rj_launcher_http_responses_4xx_total", "counter",
                "Total HTTP 4xx responses",
                serverMetrics.responses4xxTotal());
        appendMetric(sb, "rj_launcher_http_responses_5xx_total", "counter",
                "Total HTTP 5xx responses",
                serverMetrics.responses5xxTotal());
        appendMetric(sb, "rj_launcher_http_request_duration_seconds_total", "counter",
                "Total HTTP request duration in seconds",
                serverMetrics.durationSecondsTotal());

        appendMetric(sb, "rj_launcher_apps_installed", "gauge",
                "Number of launchable apps discovered on the device",
                snapshot.installedAppCount);

        if (telemetry != null) {
            appendMetric(sb, "rj_launcher_telemetry_pushes_total", "counter",
                    "Total OpenObserve OTLP push attempts",
                    telemetry.totalPushes);
            appendMetric(sb, "rj_launcher_telemetry_failures_total", "counter",
                    "Total failed OpenObserve OTLP push attempts",
                    telemetry.totalFailures);
            appendMetric(sb, "rj_launcher_telemetry_last_push_ok", "gauge",
                    "1 if the last OpenObserve OTLP push succeeded, 0 otherwise",
                    telemetry.lastPushOk ? 1 : 0);
        }

        sb.append("# HELP rj_launcher_memory_used_bytes Device RAM used in bytes\n");
        sb.append("# TYPE rj_launcher_memory_used_bytes gauge\n");
        sb.append("rj_launcher_memory_used_bytes{host=\"").append(host).append("\"} ")
                .append(snapshot.memUsedBytes).append('\n');

        sb.append("# HELP rj_launcher_memory_total_bytes Device total RAM in bytes\n");
        sb.append("# TYPE rj_launcher_memory_total_bytes gauge\n");
        sb.append("rj_launcher_memory_total_bytes{host=\"").append(host).append("\"} ")
                .append(snapshot.memTotalBytes).append('\n');

        sb.append("# HELP rj_launcher_filesystem_used_bytes Device /data storage used in bytes\n");
        sb.append("# TYPE rj_launcher_filesystem_used_bytes gauge\n");
        sb.append("rj_launcher_filesystem_used_bytes{host=\"").append(host)
                .append("\",mountpoint=\"").append(escapeLabel(snapshot.fsMountPoint)).append("\"} ")
                .append(snapshot.fsUsedBytes).append('\n');

        sb.append("# HELP rj_launcher_filesystem_total_bytes Device /data storage total in bytes\n");
        sb.append("# TYPE rj_launcher_filesystem_total_bytes gauge\n");
        sb.append("rj_launcher_filesystem_total_bytes{host=\"").append(host)
                .append("\",mountpoint=\"").append(escapeLabel(snapshot.fsMountPoint)).append("\"} ")
                .append(snapshot.fsTotalBytes).append('\n');

        sb.append("# HELP rj_launcher_cpu_utilization_ratio Current device CPU utilization ratio\n");
        sb.append("# TYPE rj_launcher_cpu_utilization_ratio gauge\n");
        sb.append("rj_launcher_cpu_utilization_ratio{host=\"").append(host).append("\"} ")
                .append(String.format(Locale.US, "%.6f", snapshot.cpuTotalUtilization)).append('\n');

        sb.append("# HELP rj_launcher_load_average_1m Device 1-minute load average\n");
        sb.append("# TYPE rj_launcher_load_average_1m gauge\n");
        sb.append("rj_launcher_load_average_1m{host=\"").append(host).append("\"} ")
                .append(String.format(Locale.US, "%.4f", snapshot.loadAvg1m)).append('\n');

        sb.append("# HELP rj_launcher_uptime_seconds Device uptime in seconds\n");
        sb.append("# TYPE rj_launcher_uptime_seconds gauge\n");
        sb.append("rj_launcher_uptime_seconds{host=\"").append(host).append("\"} ")
                .append(String.format(Locale.US, "%.2f", snapshot.uptimeSec)).append('\n');

        return sb.toString();
    }

    public static JSONObject formatStatLite(
            DeviceSnapshot snapshot,
            ServerMetrics serverMetrics,
            String startedAtIso) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("schema", "statlite-metrics/v1");
        root.put("status", "UP");
        root.put("started_at", startedAtIso);
        root.put("requests_total", serverMetrics.requestsTotal());
        root.put("responses_404_total", serverMetrics.responses404Total());
        root.put("responses_4xx_total", serverMetrics.responses4xxTotal());
        root.put("responses_5xx_total", serverMetrics.responses5xxTotal());
        root.put("request_duration_seconds_total", serverMetrics.durationSecondsTotal());

        JSONObject host = new JSONObject();
        host.put("cpu_ratio", snapshot.cpuTotalUtilization);
        host.put("memory_used_bytes", snapshot.memUsedBytes);
        host.put("memory_total_bytes", snapshot.memTotalBytes);
        host.put("disk_used_bytes", snapshot.fsUsedBytes);
        host.put("disk_total_bytes", snapshot.fsTotalBytes);
        root.put("host", host);
        return root;
    }

    private static void appendMetric(StringBuilder sb, String name, String type, String help, long value) {
        sb.append("# HELP ").append(name).append(' ').append(help).append('\n');
        sb.append("# TYPE ").append(name).append(' ').append(type).append('\n');
        sb.append(name).append(' ').append(value).append('\n');
    }

    private static void appendMetric(StringBuilder sb, String name, String type, String help, double value) {
        sb.append("# HELP ").append(name).append(' ').append(help).append('\n');
        sb.append("# TYPE ").append(name).append(' ').append(type).append('\n');
        sb.append(name).append(' ').append(String.format(Locale.US, "%.6f", value)).append('\n');
    }

    private static String escapeLabel(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "");
    }
}
