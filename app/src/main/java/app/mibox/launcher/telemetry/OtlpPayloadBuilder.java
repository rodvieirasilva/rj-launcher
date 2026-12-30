package app.mibox.launcher.telemetry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

import app.mibox.launcher.domain.DeviceSnapshot;

/**
 * Pure-JVM builder producing OpenTelemetry OTLP/JSON v1 metrics payloads compatible with
 * OpenObserve Infrastructure -> Hosts and the Homelab Hosts & Storage dashboard.
 */
public final class OtlpPayloadBuilder {

    private static final int AGGREGATION_TEMPORALITY_CUMULATIVE = 2;
    private static final String SCOPE_NAME = "app.mibox.launcher.hostmetrics";

    private OtlpPayloadBuilder() {}

    public static JSONObject build(DeviceSnapshot snapshot, String environment, String serviceVersion)
            throws JSONException {
        String timeUnixNano = String.valueOf(snapshot.timestampMs * 1_000_000L);
        String startUnixNano = String.valueOf(snapshot.startTimeEpochMs * 1_000_000L);

        JSONArray metrics = new JSONArray();
        metrics.put(buildCpuTime(snapshot, startUnixNano, timeUnixNano));
        metrics.put(buildCpuUtilization(snapshot, startUnixNano, timeUnixNano));
        metrics.put(buildCpuLogicalCount(snapshot, startUnixNano, timeUnixNano));
        metrics.put(buildGauge("system.cpu.load_average.1m", "{thread}", snapshot.loadAvg1m, timeUnixNano));
        metrics.put(buildGauge("system.cpu.load_average.5m", "{thread}", snapshot.loadAvg5m, timeUnixNano));
        metrics.put(buildGauge("system.cpu.load_average.15m", "{thread}", snapshot.loadAvg15m, timeUnixNano));
        metrics.put(buildMemoryUsage(snapshot, startUnixNano, timeUnixNano));
        metrics.put(buildMemoryUtilization(snapshot, timeUnixNano));
        metrics.put(buildFilesystemUsage(snapshot, startUnixNano, timeUnixNano));
        metrics.put(buildNetworkIo(snapshot, startUnixNano, timeUnixNano));
        metrics.put(buildUptime(snapshot, startUnixNano, timeUnixNano));

        JSONObject scope = new JSONObject();
        scope.put("name", SCOPE_NAME);
        scope.put("version", serviceVersion != null ? serviceVersion : "2.0.0");

        JSONObject scopeMetric = new JSONObject();
        scopeMetric.put("scope", scope);
        scopeMetric.put("metrics", metrics);

        JSONObject resource = new JSONObject();
        JSONArray resAttrs = new JSONArray();
        resAttrs.put(strAttr("host.name", snapshot.hostName));
        resAttrs.put(strAttr("host.id", snapshot.hostName));
        resAttrs.put(strAttr("host.arch", snapshot.hostArch));
        resAttrs.put(strAttr("os.type", "linux"));
        resAttrs.put(strAttr("os.description", snapshot.osDescription));
        resAttrs.put(strAttr("deployment.environment", environment != null ? environment : "homelab"));
        resAttrs.put(strAttr("service.name", "rj-super-launcher"));
        resAttrs.put(strAttr("service.version", serviceVersion != null ? serviceVersion : "2.0.0"));
        resource.put("attributes", resAttrs);

        JSONObject rm = new JSONObject();
        rm.put("resource", resource);
        rm.put("scopeMetrics", new JSONArray().put(scopeMetric));

        JSONObject root = new JSONObject();
        root.put("resourceMetrics", new JSONArray().put(rm));
        return root;
    }

    private static JSONObject buildCpuTime(DeviceSnapshot s, String startNs, String timeNs) throws JSONException {
        JSONArray dps = new JSONArray();
        if (s.cpuCores.isEmpty()) {
            dps.put(doublePoint(attrs("cpu", "cpu0", "state", "idle"), startNs, timeNs, s.uptimeSec));
        } else {
            for (DeviceSnapshot.CpuCoreSample core : s.cpuCores.values()) {
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "user"), startNs, timeNs, core.userSec));
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "system"), startNs, timeNs, core.systemSec));
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "idle"), startNs, timeNs, core.idleSec));
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "iowait"), startNs, timeNs, core.iowaitSec));
            }
        }
        return sumMetric("system.cpu.time", "s", true, dps);
    }

    private static JSONObject buildCpuUtilization(DeviceSnapshot s, String startNs, String timeNs)
            throws JSONException {
        JSONArray dps = new JSONArray();
        if (s.cpuCores.isEmpty()) {
            dps.put(doublePoint(attrs("cpu", "cpu0", "state", "user"), startNs, timeNs, s.cpuTotalUtilization));
            dps.put(doublePoint(attrs("cpu", "cpu0", "state", "idle"), startNs, timeNs,
                    Math.max(0.0, 1.0 - s.cpuTotalUtilization)));
        } else {
            for (DeviceSnapshot.CpuCoreSample core : s.cpuCores.values()) {
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "user"), startNs, timeNs, core.userUtil));
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "system"), startNs, timeNs, core.systemUtil));
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "idle"), startNs, timeNs, core.idleUtil));
                dps.put(doublePoint(attrs("cpu", core.cpu, "state", "iowait"), startNs, timeNs, core.iowaitUtil));
            }
        }
        return gaugeMetric("system.cpu.utilization", "1", dps);
    }

    private static JSONObject buildCpuLogicalCount(DeviceSnapshot s, String startNs, String timeNs)
            throws JSONException {
        JSONArray dps = new JSONArray();
        dps.put(doublePoint(null, startNs, timeNs, (double) s.logicalCpuCount));
        return sumMetric("system.cpu.logical.count", "{cpu}", false, dps);
    }

    private static JSONObject buildMemoryUsage(DeviceSnapshot s, String startNs, String timeNs) throws JSONException {
        JSONArray dps = new JSONArray();
        dps.put(doublePoint(attrs("state", "used"), startNs, timeNs, (double) s.memUsedBytes));
        dps.put(doublePoint(attrs("state", "free"), startNs, timeNs, (double) s.memFreeBytes));
        return sumMetric("system.memory.usage", "By", false, dps);
    }

    private static JSONObject buildMemoryUtilization(DeviceSnapshot s, String timeNs) throws JSONException {
        JSONArray dps = new JSONArray();
        dps.put(doublePoint(attrs("state", "used"), null, timeNs, s.memUsedRatio()));
        dps.put(doublePoint(attrs("state", "free"), null, timeNs, s.memFreeRatio()));
        return gaugeMetric("system.memory.utilization", "1", dps);
    }

    private static JSONObject buildFilesystemUsage(DeviceSnapshot s, String startNs, String timeNs)
            throws JSONException {
        JSONArray dps = new JSONArray();
        Map<String, String> usedAttrs = new LinkedHashMap<>();
        usedAttrs.put("device", s.fsDevice);
        usedAttrs.put("mode", "rw");
        usedAttrs.put("mountpoint", s.fsMountPoint);
        usedAttrs.put("state", "used");
        usedAttrs.put("type", s.fsType);
        dps.put(doublePoint(usedAttrs, startNs, timeNs, (double) s.fsUsedBytes));

        Map<String, String> freeAttrs = new LinkedHashMap<>(usedAttrs);
        freeAttrs.put("state", "free");
        dps.put(doublePoint(freeAttrs, startNs, timeNs, (double) s.fsFreeBytes));

        return sumMetric("system.filesystem.usage", "By", false, dps);
    }

    private static JSONObject buildNetworkIo(DeviceSnapshot s, String startNs, String timeNs) throws JSONException {
        JSONArray dps = new JSONArray();
        dps.put(doublePoint(attrs("device", s.netDevice, "direction", "receive"),
                startNs, timeNs, (double) s.netRxBytes));
        dps.put(doublePoint(attrs("device", s.netDevice, "direction", "transmit"),
                startNs, timeNs, (double) s.netTxBytes));
        return sumMetric("system.network.io", "By", true, dps);
    }

    private static JSONObject buildUptime(DeviceSnapshot s, String startNs, String timeNs) throws JSONException {
        JSONArray dps = new JSONArray();
        dps.put(doublePoint(null, startNs, timeNs, s.uptimeSec));
        return sumMetric("system.uptime", "s", true, dps);
    }

    private static JSONObject buildGauge(String name, String unit, double value, String timeNs) throws JSONException {
        JSONArray dps = new JSONArray();
        dps.put(doublePoint(null, null, timeNs, value));
        return gaugeMetric(name, unit, dps);
    }

    private static JSONObject gaugeMetric(String name, String unit, JSONArray dataPoints) throws JSONException {
        JSONObject metric = new JSONObject();
        metric.put("name", name);
        metric.put("unit", unit);
        JSONObject gauge = new JSONObject();
        gauge.put("dataPoints", dataPoints);
        metric.put("gauge", gauge);
        return metric;
    }

    private static JSONObject sumMetric(String name, String unit, boolean monotonic, JSONArray dataPoints)
            throws JSONException {
        JSONObject metric = new JSONObject();
        metric.put("name", name);
        metric.put("unit", unit);
        JSONObject sum = new JSONObject();
        sum.put("aggregationTemporality", AGGREGATION_TEMPORALITY_CUMULATIVE);
        sum.put("isMonotonic", monotonic);
        sum.put("dataPoints", dataPoints);
        metric.put("sum", sum);
        return metric;
    }

    private static JSONObject doublePoint(Map<String, String> attributes, String startNs, String timeNs, double value)
            throws JSONException {
        JSONObject dp = new JSONObject();
        if (attributes != null && !attributes.isEmpty()) {
            JSONArray arr = new JSONArray();
            for (Map.Entry<String, String> e : attributes.entrySet()) {
                arr.put(strAttr(e.getKey(), e.getValue()));
            }
            dp.put("attributes", arr);
        }
        if (startNs != null) {
            dp.put("startTimeUnixNano", startNs);
        }
        dp.put("timeUnixNano", timeNs);
        dp.put("asDouble", value);
        return dp;
    }

    private static JSONObject strAttr(String key, String value) throws JSONException {
        JSONObject val = new JSONObject();
        val.put("stringValue", value != null ? value : "");
        JSONObject attr = new JSONObject();
        attr.put("key", key);
        attr.put("value", val);
        return attr;
    }

    private static Map<String, String> attrs(String... kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(kv[i], kv[i + 1]);
        }
        return map;
    }
}
