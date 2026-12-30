package app.mibox.launcher.telemetry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.server.ServerMetrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TelemetryBuilderTest {

    @Test
    public void procStatParserComputesPerCoreDeltasLoadAndMemory() {
        String stat1 = ""
                + "cpu  1000 100 400 8000 50 10 20 0 0 0\n"
                + "cpu0 250 25 100 2000 10 2 5 0 0 0\n"
                + "cpu1 250 25 100 2000 15 3 5 0 0 0\n";
        String stat2 = ""
                + "cpu  1100 100 450 8200 50 10 20 0 0 0\n"
                + "cpu0 300 25 125 2075 10 2 5 0 0 0\n"
                + "cpu1 300 25 125 2075 15 3 5 0 0 0\n";

        Map<String, ProcStatParser.CpuTicks> t1 = ProcStatParser.parseProcStat(stat1);
        Map<String, ProcStatParser.CpuTicks> t2 = ProcStatParser.parseProcStat(stat2);
        assertEquals(3, t1.size());

        Map<String, DeviceSnapshot.CpuCoreSample> cores = ProcStatParser.computeCoreSamples(t1, t2, 100.0);
        assertEquals(2, cores.size());
        DeviceSnapshot.CpuCoreSample c0 = cores.get("cpu0");
        assertEquals(3.25, c0.userSec, 0.001);
        assertEquals(50.0 / 150.0, c0.userUtil, 0.001);
        assertEquals(25.0 / 150.0, c0.systemUtil, 0.001);
        assertEquals(75.0 / 150.0, c0.idleUtil, 0.001);

        double totalUtil = ProcStatParser.computeTotalUtilization(t1, t2);
        assertEquals(150.0 / 350.0, totalUtil, 0.001);

        ProcStatParser.LoadAvg load = ProcStatParser.parseLoadAvg("0.42 0.35 0.28 1/312 1900");
        assertEquals(0.42, load.m1, 0.001);
        assertEquals(0.35, load.m5, 0.001);
        assertEquals(0.28, load.m15, 0.001);

        ProcStatParser.MemInfo mem = ProcStatParser.parseMemInfo(
                "MemTotal:        2048000 kB\nMemFree:          200000 kB\nMemAvailable:     512000 kB\n");
        assertEquals(2048000L * 1024L, mem.totalBytes);
        assertEquals(512000L * 1024L, mem.freeBytes);
        assertEquals(1536000L * 1024L, mem.usedBytes);

        assertEquals("arm", ProcStatParser.normalizeArch("armeabi-v7a"));
        assertEquals("arm64", ProcStatParser.normalizeArch("arm64-v8a"));
        assertEquals("amd64", ProcStatParser.normalizeArch("x86_64"));
        assertEquals("386", ProcStatParser.normalizeArch("x86"));
    }

    @Test
    public void otlpPayloadMatchesOpenObserveHostMetricsSchema() throws Exception {
        DeviceSnapshot snap = DeviceSnapshot.builder()
                .timestampMs(1767090000000L)
                .startTimeEpochMs(1767080000000L)
                .hostName("mibox4")
                .hostArch("arm")
                .osDescription("Android 9 TV (Mi Box 4)")
                .logicalCpuCount(4)
                .loadAvg(0.65, 0.50, 0.40)
                .addCpuCore(new DeviceSnapshot.CpuCoreSample("cpu0", 12.5, 4.0, 100.0, 0.5, 0.15, 0.05, 0.79, 0.01))
                .addCpuCore(new DeviceSnapshot.CpuCoreSample("cpu1", 11.0, 3.5, 102.0, 0.4, 0.12, 0.04, 0.83, 0.01))
                .cpuTotalUtilization(0.18)
                .memory(2_000_000_000L, 1_300_000_000L, 700_000_000L)
                .filesystem("/data", "/dev/block/userdata", "ext4", 5_000_000_000L, 4_300_000_000L, 700_000_000L)
                .network("wlan0", 102400L, 51200L)
                .uptimeSec(86400.0)
                .installedAppCount(24)
                .build();

        JSONObject root = OtlpPayloadBuilder.build(snap, "homelab", "2.0.0");
        JSONObject rm = root.getJSONArray("resourceMetrics").getJSONObject(0);
        JSONArray resAttrs = rm.getJSONObject("resource").getJSONArray("attributes");

        Set<String> resKeys = new HashSet<>();
        for (int i = 0; i < resAttrs.length(); i++) {
            resKeys.add(resAttrs.getJSONObject(i).getString("key"));
        }
        assertTrue(resKeys.contains("host.name"));
        assertTrue(resKeys.contains("host.id"));
        assertTrue(resKeys.contains("host.arch"));
        assertTrue(resKeys.contains("os.type"));
        assertTrue(resKeys.contains("os.description"));
        assertTrue(resKeys.contains("deployment.environment"));

        JSONArray metrics = rm.getJSONArray("scopeMetrics").getJSONObject(0).getJSONArray("metrics");
        Set<String> metricNames = new HashSet<>();
        for (int i = 0; i < metrics.length(); i++) {
            metricNames.add(metrics.getJSONObject(i).getString("name"));
        }
        assertTrue(metricNames.contains("system.cpu.time"));
        assertTrue(metricNames.contains("system.cpu.utilization"));
        assertTrue(metricNames.contains("system.cpu.logical.count"));
        assertTrue(metricNames.contains("system.cpu.load_average.1m"));
        assertTrue(metricNames.contains("system.cpu.load_average.5m"));
        assertTrue(metricNames.contains("system.cpu.load_average.15m"));
        assertTrue(metricNames.contains("system.memory.usage"));
        assertTrue(metricNames.contains("system.memory.utilization"));
        assertTrue(metricNames.contains("system.filesystem.usage"));
        assertTrue(metricNames.contains("system.network.io"));
        assertTrue(metricNames.contains("system.uptime"));
    }

    @Test
    public void prometheusAndStatLiteFormattersRenderAllMetrics() throws Exception {
        DeviceSnapshot snap = DeviceSnapshot.builder()
                .hostName("mibox4")
                .memory(2000L, 1200L, 800L)
                .filesystem("/data", "/dev/block/userdata", "ext4", 5000L, 4000L, 1000L)
                .cpuTotalUtilization(0.25)
                .loadAvg(0.5, 0.4, 0.3)
                .uptimeSec(3600.0)
                .installedAppCount(15)
                .build();
        TelemetryStatus status = new TelemetryStatus(
                true, "http://192.168.15.188/api/default/v1/metrics", "mibox4", 60,
                1767090000000L, true, 200, 12, 1, 0, "");
        ServerMetrics sm = new ServerMetrics();
        sm.record(200, 5_000_000L);
        sm.record(404, 1_000_000L);
        sm.record(500, 2_000_000L);

        String prom = PrometheusFormatter.formatPrometheus(snap, status, sm);
        assertTrue(prom.contains("rj_launcher_http_requests_total 3"));
        assertTrue(prom.contains("rj_launcher_apps_installed 15"));
        assertTrue(prom.contains("rj_launcher_telemetry_last_push_ok 1"));
        assertTrue(prom.contains("rj_launcher_memory_used_bytes{host=\"mibox4\"} 1200"));
        assertTrue(prom.contains("rj_launcher_filesystem_used_bytes{host=\"mibox4\",mountpoint=\"/data\"} 4000"));

        JSONObject statlite = PrometheusFormatter.formatStatLite(snap, sm, "2026-12-30T10:00:00Z");
        assertEquals("statlite-metrics/v1", statlite.getString("schema"));
        assertEquals("UP", statlite.getString("status"));
        assertEquals(3, statlite.getLong("requests_total"));
        assertEquals(1, statlite.getLong("responses_404_total"));
        assertEquals(1, statlite.getLong("responses_5xx_total"));
    }
}
