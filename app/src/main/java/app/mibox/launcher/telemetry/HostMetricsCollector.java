package app.mibox.launcher.telemetry;

import android.app.ActivityManager;
import android.content.Context;
import android.net.TrafficStats;
import android.os.Build;
import android.os.StatFs;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

import app.mibox.launcher.domain.DeviceSnapshot;

/**
 * Collects live Android host telemetry from /proc, ActivityManager, StatFs("/data"), and TrafficStats.
 */
public final class HostMetricsCollector {

    private final Context appContext;
    private final long startTimeEpochMs;
    private final Map<String, Map<String, ProcStatParser.CpuTicks>> lastCpuTicksByConsumer = new HashMap<>();

    public HostMetricsCollector(Context context) {
        this.appContext = context.getApplicationContext();
        this.startTimeEpochMs = System.currentTimeMillis();
    }

    public synchronized DeviceSnapshot collect(String hostName, boolean foreground, int installedAppCount) {
        return collect("default", hostName, foreground, installedAppCount);
    }

    public synchronized DeviceSnapshot collect(
            String consumerKey,
            String hostName,
            boolean foreground,
            int installedAppCount) {
        long now = System.currentTimeMillis();
        String key = consumerKey != null && !consumerKey.isEmpty() ? consumerKey : "default";
        Map<String, ProcStatParser.CpuTicks> prevTicks = lastCpuTicksByConsumer.get(key);
        if (prevTicks == null) {
            prevTicks = Collections.emptyMap();
        }
        Map<String, ProcStatParser.CpuTicks> curTicks = ProcStatParser.parseProcStat(readFile("/proc/stat"));
        Map<String, DeviceSnapshot.CpuCoreSample> cores =
                ProcStatParser.computeCoreSamples(prevTicks, curTicks, ProcStatParser.DEFAULT_HZ);
        double totalCpu = ProcStatParser.computeTotalUtilization(prevTicks, curTicks);
        if (!curTicks.isEmpty()) {
            lastCpuTicksByConsumer.put(key, curTicks);
        }

        ProcStatParser.LoadAvg load = ProcStatParser.parseLoadAvg(readFile("/proc/loadavg"));
        ProcStatParser.MemInfo mem = readMemory();

        long fsTotal = 0L;
        long fsFree = 0L;
        long fsUsed = 0L;
        try {
            StatFs statFs = new StatFs("/data");
            fsTotal = statFs.getTotalBytes();
            fsFree = statFs.getAvailableBytes();
            fsUsed = Math.max(0L, fsTotal - fsFree);
        } catch (RuntimeException ignored) {
            // /data unavailable
        }

        long rx = TrafficStats.getTotalRxBytes();
        long tx = TrafficStats.getTotalTxBytes();
        if (rx == TrafficStats.UNSUPPORTED || rx < 0) rx = 0L;
        if (tx == TrafficStats.UNSUPPORTED || tx < 0) tx = 0L;

        int cpuCount = Math.max(Runtime.getRuntime().availableProcessors(), cores.size());
        String abi = Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0
                ? Build.SUPPORTED_ABIS[0] : "armeabi-v7a";
        String osDesc = "Android " + Build.VERSION.RELEASE + " TV (" + Build.MODEL + ")";

        DeviceSnapshot.Builder b = DeviceSnapshot.builder()
                .timestampMs(now)
                .startTimeEpochMs(startTimeEpochMs)
                .hostName(hostName)
                .hostArch(ProcStatParser.normalizeArch(abi))
                .osDescription(osDesc)
                .model(Build.MODEL != null ? Build.MODEL : "Android TV")
                .androidVersion(Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "unknown")
                .apiLevel(Build.VERSION.SDK_INT)
                .ipAddress(resolveLanIpv4())
                .foreground(foreground)
                .uptimeSec(SystemClock.elapsedRealtime() / 1000.0)
                .logicalCpuCount(cpuCount)
                .loadAvg(load.m1, load.m5, load.m15)
                .cpuTotalUtilization(totalCpu)
                .memory(mem.totalBytes, mem.usedBytes, mem.freeBytes)
                .filesystem("/data", "/dev/block/userdata", "ext4", fsTotal, fsUsed, fsFree)
                .network("wlan0", rx, tx)
                .installedAppCount(installedAppCount);

        for (DeviceSnapshot.CpuCoreSample sample : cores.values()) {
            b.addCpuCore(sample);
        }
        return b.build();
    }

    public static String resolveLanIpv4() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            if (ifaces == null) return "0.0.0.0";
            while (ifaces.hasMoreElements()) {
                NetworkInterface iface = ifaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) continue;
                Enumeration<InetAddress> addrs = iface.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall through
        }
        return "0.0.0.0";
    }

    private ProcStatParser.MemInfo readMemory() {
        ProcStatParser.MemInfo procMem = ProcStatParser.parseMemInfo(readFile("/proc/meminfo"));
        if (procMem.totalBytes > 0L) {
            return procMem;
        }
        ActivityManager am = (ActivityManager) appContext.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            long total = Math.max(0L, mi.totalMem);
            long free = Math.max(0L, mi.availMem);
            long used = Math.max(0L, total - free);
            return new ProcStatParser.MemInfo(total, used, free);
        }
        return new ProcStatParser.MemInfo(0L, 0L, 0L);
    }

    private static String readFile(String path) {
        File file = new File(path);
        if (!file.exists() || !file.canRead()) return "";
        StringBuilder sb = new StringBuilder(512);
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (IOException ignored) {
            return "";
        }
        return sb.toString();
    }
}
