package app.mibox.launcher.domain;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Plain-JVM snapshot of Mi Box 4 hardware, OS, CPU, RAM, storage, network, and launcher status. */
public final class DeviceSnapshot {

    public static final class CpuCoreSample {
        public final String cpu;
        public final double userSec;
        public final double systemSec;
        public final double idleSec;
        public final double iowaitSec;
        public final double userUtil;
        public final double systemUtil;
        public final double idleUtil;
        public final double iowaitUtil;

        public CpuCoreSample(
                String cpu,
                double userSec,
                double systemSec,
                double idleSec,
                double iowaitSec,
                double userUtil,
                double systemUtil,
                double idleUtil,
                double iowaitUtil) {
            this.cpu = cpu;
            this.userSec = userSec;
            this.systemSec = systemSec;
            this.idleSec = idleSec;
            this.iowaitSec = iowaitSec;
            this.userUtil = userUtil;
            this.systemUtil = systemUtil;
            this.idleUtil = idleUtil;
            this.iowaitUtil = iowaitUtil;
        }
    }

    public final long timestampMs;
    public final long startTimeEpochMs;
    public final String hostName;
    public final String hostArch;
    public final String osDescription;
    public final String model;
    public final String androidVersion;
    public final int apiLevel;
    public final String ipAddress;
    public final boolean foreground;
    public final double uptimeSec;

    public final int logicalCpuCount;
    public final double loadAvg1m;
    public final double loadAvg5m;
    public final double loadAvg15m;
    public final Map<String, CpuCoreSample> cpuCores;
    public final double cpuTotalUtilization;

    public final long memTotalBytes;
    public final long memUsedBytes;
    public final long memFreeBytes;

    public final String fsMountPoint;
    public final String fsDevice;
    public final String fsType;
    public final long fsTotalBytes;
    public final long fsUsedBytes;
    public final long fsFreeBytes;

    public final String netDevice;
    public final long netRxBytes;
    public final long netTxBytes;

    public final int installedAppCount;

    private DeviceSnapshot(Builder b) {
        this.timestampMs = b.timestampMs;
        this.startTimeEpochMs = b.startTimeEpochMs;
        this.hostName = b.hostName;
        this.hostArch = b.hostArch;
        this.osDescription = b.osDescription;
        this.model = b.model;
        this.androidVersion = b.androidVersion;
        this.apiLevel = b.apiLevel;
        this.ipAddress = b.ipAddress;
        this.foreground = b.foreground;
        this.uptimeSec = b.uptimeSec;
        this.logicalCpuCount = Math.max(1, b.logicalCpuCount);
        this.loadAvg1m = b.loadAvg1m;
        this.loadAvg5m = b.loadAvg5m;
        this.loadAvg15m = b.loadAvg15m;
        this.cpuCores = Collections.unmodifiableMap(new LinkedHashMap<>(b.cpuCores));
        this.cpuTotalUtilization = b.cpuTotalUtilization;
        this.memTotalBytes = Math.max(0L, b.memTotalBytes);
        this.memUsedBytes = Math.max(0L, b.memUsedBytes);
        this.memFreeBytes = Math.max(0L, b.memFreeBytes);
        this.fsMountPoint = b.fsMountPoint;
        this.fsDevice = b.fsDevice;
        this.fsType = b.fsType;
        this.fsTotalBytes = Math.max(0L, b.fsTotalBytes);
        this.fsUsedBytes = Math.max(0L, b.fsUsedBytes);
        this.fsFreeBytes = Math.max(0L, b.fsFreeBytes);
        this.netDevice = b.netDevice;
        this.netRxBytes = Math.max(0L, b.netRxBytes);
        this.netTxBytes = Math.max(0L, b.netTxBytes);
        this.installedAppCount = Math.max(0, b.installedAppCount);
    }

    public double memUsedRatio() {
        return memTotalBytes > 0 ? (double) memUsedBytes / (double) memTotalBytes : 0.0;
    }

    public double memFreeRatio() {
        return memTotalBytes > 0 ? (double) memFreeBytes / (double) memTotalBytes : 0.0;
    }

    public double fsUsedRatio() {
        return fsTotalBytes > 0 ? (double) fsUsedBytes / (double) fsTotalBytes : 0.0;
    }

    public JSONObject toJson(String launcherVersion, TelemetryStatus telemetry) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("hostName", hostName);
        o.put("hostArch", hostArch);
        o.put("model", model);
        o.put("androidVersion", androidVersion);
        o.put("apiLevel", apiLevel);
        o.put("osDescription", osDescription);
        o.put("ipAddress", ipAddress);
        o.put("foreground", foreground);
        o.put("uptimeSec", uptimeSec);
        o.put("launcherVersion", launcherVersion);
        o.put("installedAppCount", installedAppCount);

        JSONObject cpu = new JSONObject();
        cpu.put("cores", logicalCpuCount);
        cpu.put("utilization", cpuTotalUtilization);
        cpu.put("load1m", loadAvg1m);
        cpu.put("load5m", loadAvg5m);
        cpu.put("load15m", loadAvg15m);
        o.put("cpu", cpu);

        JSONObject mem = new JSONObject();
        mem.put("totalBytes", memTotalBytes);
        mem.put("usedBytes", memUsedBytes);
        mem.put("freeBytes", memFreeBytes);
        mem.put("usedRatio", memUsedRatio());
        o.put("memory", mem);

        JSONObject storage = new JSONObject();
        storage.put("mountpoint", fsMountPoint);
        storage.put("totalBytes", fsTotalBytes);
        storage.put("usedBytes", fsUsedBytes);
        storage.put("freeBytes", fsFreeBytes);
        storage.put("usedRatio", fsUsedRatio());
        o.put("storage", storage);

        JSONObject net = new JSONObject();
        net.put("device", netDevice);
        net.put("rxBytes", netRxBytes);
        net.put("txBytes", netTxBytes);
        o.put("network", net);

        if (telemetry != null) {
            o.put("telemetry", telemetry.toJson());
        }
        return o;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private long timestampMs = System.currentTimeMillis();
        private long startTimeEpochMs = System.currentTimeMillis();
        private String hostName = "mibox4";
        private String hostArch = "arm";
        private String osDescription = "Android 9 TV (Mi Box 4)";
        private String model = "Mi Box 4";
        private String androidVersion = "9";
        private int apiLevel = 28;
        private String ipAddress = "0.0.0.0";
        private boolean foreground = true;
        private double uptimeSec = 0.0;
        private int logicalCpuCount = 4;
        private double loadAvg1m;
        private double loadAvg5m;
        private double loadAvg15m;
        private final Map<String, CpuCoreSample> cpuCores = new LinkedHashMap<>();
        private double cpuTotalUtilization;
        private long memTotalBytes;
        private long memUsedBytes;
        private long memFreeBytes;
        private String fsMountPoint = "/data";
        private String fsDevice = "/dev/block/userdata";
        private String fsType = "ext4";
        private long fsTotalBytes;
        private long fsUsedBytes;
        private long fsFreeBytes;
        private String netDevice = "wlan0";
        private long netRxBytes;
        private long netTxBytes;
        private int installedAppCount;

        public Builder timestampMs(long v) { this.timestampMs = v; return this; }
        public Builder startTimeEpochMs(long v) { this.startTimeEpochMs = v; return this; }
        public Builder hostName(String v) { this.hostName = v; return this; }
        public Builder hostArch(String v) { this.hostArch = v; return this; }
        public Builder osDescription(String v) { this.osDescription = v; return this; }
        public Builder model(String v) { this.model = v; return this; }
        public Builder androidVersion(String v) { this.androidVersion = v; return this; }
        public Builder apiLevel(int v) { this.apiLevel = v; return this; }
        public Builder ipAddress(String v) { this.ipAddress = v; return this; }
        public Builder foreground(boolean v) { this.foreground = v; return this; }
        public Builder uptimeSec(double v) { this.uptimeSec = v; return this; }
        public Builder logicalCpuCount(int v) { this.logicalCpuCount = v; return this; }
        public Builder loadAvg(double m1, double m5, double m15) {
            this.loadAvg1m = m1;
            this.loadAvg5m = m5;
            this.loadAvg15m = m15;
            return this;
        }
        public Builder addCpuCore(CpuCoreSample sample) {
            this.cpuCores.put(sample.cpu, sample);
            return this;
        }
        public Builder cpuTotalUtilization(double v) { this.cpuTotalUtilization = v; return this; }
        public Builder memory(long total, long used, long free) {
            this.memTotalBytes = total;
            this.memUsedBytes = used;
            this.memFreeBytes = free;
            return this;
        }
        public Builder filesystem(String mount, String device, String type, long total, long used, long free) {
            this.fsMountPoint = mount;
            this.fsDevice = device;
            this.fsType = type;
            this.fsTotalBytes = total;
            this.fsUsedBytes = used;
            this.fsFreeBytes = free;
            return this;
        }
        public Builder network(String device, long rx, long tx) {
            this.netDevice = device;
            this.netRxBytes = rx;
            this.netTxBytes = tx;
            return this;
        }
        public Builder installedAppCount(int v) { this.installedAppCount = v; return this; }

        public DeviceSnapshot build() {
            return new DeviceSnapshot(this);
        }
    }
}
