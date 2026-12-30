package app.mibox.launcher.telemetry;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import app.mibox.launcher.domain.DeviceSnapshot;

/**
 * Pure-JVM parser for Linux/Android /proc/stat, /proc/loadavg, and /proc/meminfo.
 */
public final class ProcStatParser {

    public static final double DEFAULT_HZ = 100.0;

    public static final class CpuTicks {
        public final String cpu;
        public final long user;
        public final long system;
        public final long idle;
        public final long iowait;

        public CpuTicks(String cpu, long user, long system, long idle, long iowait) {
            this.cpu = cpu;
            this.user = Math.max(0L, user);
            this.system = Math.max(0L, system);
            this.idle = Math.max(0L, idle);
            this.iowait = Math.max(0L, iowait);
        }

        public long total() {
            return user + system + idle + iowait;
        }
    }

    public static final class MemInfo {
        public final long totalBytes;
        public final long usedBytes;
        public final long freeBytes;

        public MemInfo(long totalBytes, long usedBytes, long freeBytes) {
            this.totalBytes = Math.max(0L, totalBytes);
            this.usedBytes = Math.max(0L, usedBytes);
            this.freeBytes = Math.max(0L, freeBytes);
        }
    }

    public static final class LoadAvg {
        public final double m1;
        public final double m5;
        public final double m15;

        public LoadAvg(double m1, double m5, double m15) {
            this.m1 = m1;
            this.m5 = m5;
            this.m15 = m15;
        }
    }

    private ProcStatParser() {}

    /** Parses /proc/stat returning a map keyed by "cpu", "cpu0", "cpu1", etc. */
    public static Map<String, CpuTicks> parseProcStat(String content) {
        if (content == null || content.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, CpuTicks> result = new LinkedHashMap<>();
        String[] lines = content.split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (!line.startsWith("cpu")) continue;
            String[] parts = line.split("\\s+");
            if (parts.length < 5) continue;
            String name = parts[0];
            if (!"cpu".equals(name) && !isCoreName(name)) continue;
            long user = parseLong(parts, 1) + parseLong(parts, 2); // user + nice
            long sys = parseLong(parts, 3) + parseLong(parts, 6) + parseLong(parts, 7); // system + irq + softirq
            long idle = parseLong(parts, 4);
            long iowait = parseLong(parts, 5);
            result.put(name, new CpuTicks(name, user, sys, idle, iowait));
        }
        return result;
    }

    /** Computes per-core CpuCoreSample entries using previous ticks for utilization deltas. */
    public static Map<String, DeviceSnapshot.CpuCoreSample> computeCoreSamples(
            Map<String, CpuTicks> previous,
            Map<String, CpuTicks> current,
            double hz) {
        double clockHz = hz > 0 ? hz : DEFAULT_HZ;
        Map<String, DeviceSnapshot.CpuCoreSample> out = new LinkedHashMap<>();
        for (Map.Entry<String, CpuTicks> entry : current.entrySet()) {
            String key = entry.getKey();
            if ("cpu".equals(key)) continue;
            CpuTicks cur = entry.getValue();
            CpuTicks prev = previous != null ? previous.get(key) : null;
            out.put(key, buildSample(prev, cur, clockHz));
        }
        if (out.isEmpty() && current.containsKey("cpu")) {
            CpuTicks agg = current.get("cpu");
            CpuTicks prevAgg = previous != null ? previous.get("cpu") : null;
            out.put("cpu0", buildSample(prevAgg, agg, clockHz));
        }
        return out;
    }

    public static double computeTotalUtilization(Map<String, CpuTicks> previous, Map<String, CpuTicks> current) {
        CpuTicks cur = current != null ? current.get("cpu") : null;
        if (cur == null) return 0.0;
        CpuTicks prev = previous != null ? previous.get("cpu") : null;
        long dUser = prev != null ? Math.max(0L, cur.user - prev.user) : cur.user;
        long dSys = prev != null ? Math.max(0L, cur.system - prev.system) : cur.system;
        long dIdle = prev != null ? Math.max(0L, cur.idle - prev.idle) : cur.idle;
        long dIo = prev != null ? Math.max(0L, cur.iowait - prev.iowait) : cur.iowait;
        long dTotal = dUser + dSys + dIdle + dIo;
        if (dTotal <= 0L) return 0.0;
        return clampUnit((double) (dUser + dSys + dIo) / (double) dTotal);
    }

    public static LoadAvg parseLoadAvg(String content) {
        if (content == null || content.trim().isEmpty()) {
            return new LoadAvg(0.0, 0.0, 0.0);
        }
        String[] parts = content.trim().split("\\s+");
        if (parts.length < 3) {
            return new LoadAvg(0.0, 0.0, 0.0);
        }
        return new LoadAvg(parseDouble(parts[0]), parseDouble(parts[1]), parseDouble(parts[2]));
    }

    public static MemInfo parseMemInfo(String content) {
        if (content == null || content.isEmpty()) {
            return new MemInfo(0L, 0L, 0L);
        }
        long memTotalKb = -1L;
        long memAvailableKb = -1L;
        long memFreeKb = 0L;
        long buffersKb = 0L;
        long cachedKb = 0L;
        for (String raw : content.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("MemTotal:")) {
                memTotalKb = extractKb(line);
            } else if (line.startsWith("MemAvailable:")) {
                memAvailableKb = extractKb(line);
            } else if (line.startsWith("MemFree:")) {
                memFreeKb = extractKb(line);
            } else if (line.startsWith("Buffers:")) {
                buffersKb = extractKb(line);
            } else if (line.startsWith("Cached:")) {
                cachedKb = extractKb(line);
            }
        }
        if (memTotalKb <= 0L) {
            return new MemInfo(0L, 0L, 0L);
        }
        long freeKb = memAvailableKb >= 0L ? memAvailableKb : (memFreeKb + buffersKb + cachedKb);
        freeKb = Math.min(memTotalKb, Math.max(0L, freeKb));
        long totalBytes = memTotalKb * 1024L;
        long freeBytes = freeKb * 1024L;
        long usedBytes = Math.max(0L, totalBytes - freeBytes);
        return new MemInfo(totalBytes, usedBytes, freeBytes);
    }

    public static String normalizeArch(String abi) {
        if (abi == null || abi.trim().isEmpty()) return "arm";
        String lower = abi.trim().toLowerCase(Locale.US);
        if (lower.startsWith("arm64") || lower.contains("aarch64")) return "arm64";
        if (lower.startsWith("arm")) return "arm";
        if (lower.contains("x86_64") || lower.contains("amd64")) return "amd64";
        if (lower.contains("x86") || lower.contains("386")) return "386";
        return lower;
    }

    private static DeviceSnapshot.CpuCoreSample buildSample(CpuTicks prev, CpuTicks cur, double hz) {
        long dUser = prev != null ? Math.max(0L, cur.user - prev.user) : cur.user;
        long dSys = prev != null ? Math.max(0L, cur.system - prev.system) : cur.system;
        long dIdle = prev != null ? Math.max(0L, cur.idle - prev.idle) : cur.idle;
        long dIo = prev != null ? Math.max(0L, cur.iowait - prev.iowait) : cur.iowait;
        long dTotal = dUser + dSys + dIdle + dIo;

        double uUtil = dTotal > 0 ? clampUnit((double) dUser / (double) dTotal) : 0.0;
        double sUtil = dTotal > 0 ? clampUnit((double) dSys / (double) dTotal) : 0.0;
        double iUtil = dTotal > 0 ? clampUnit((double) dIdle / (double) dTotal) : 1.0;
        double ioUtil = dTotal > 0 ? clampUnit((double) dIo / (double) dTotal) : 0.0;

        return new DeviceSnapshot.CpuCoreSample(
                cur.cpu,
                cur.user / hz,
                cur.system / hz,
                cur.idle / hz,
                cur.iowait / hz,
                uUtil,
                sUtil,
                iUtil,
                ioUtil);
    }

    private static boolean isCoreName(String name) {
        if (name.length() <= 3 || !name.startsWith("cpu")) return false;
        for (int i = 3; i < name.length(); i++) {
            if (!Character.isDigit(name.charAt(i))) return false;
        }
        return true;
    }

    private static long extractKb(String line) {
        String[] parts = line.split("\\s+");
        if (parts.length < 2) return 0L;
        return parseLong(parts, 1);
    }

    private static long parseLong(String[] parts, int idx) {
        if (idx >= parts.length) return 0L;
        try {
            return Long.parseLong(parts[idx]);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static double parseDouble(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static double clampUnit(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
