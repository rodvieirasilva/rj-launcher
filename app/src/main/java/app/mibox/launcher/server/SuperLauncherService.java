package app.mibox.launcher.server;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import app.mibox.launcher.BuildConfig;
import app.mibox.launcher.MainActivity;
import app.mibox.launcher.R;
import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.installer.ApkInstaller;
import app.mibox.launcher.installer.InstallResultReceiver;
import app.mibox.launcher.telemetry.HostMetricsCollector;
import app.mibox.launcher.telemetry.OtlpReporter;

/**
 * Persistent lightweight Android Service hosting the embedded LAN REST/MCP HTTP server
 * and the OpenObserve OTLP hostmetrics background reporter.
 */
public final class SuperLauncherService extends Service implements LauncherController {

    public interface UiBridge {
        void onShowTvNotification(String title, String message, int durationMs);
        void onReturnHomeAndRefresh();
        boolean isLauncherForeground();
        String getActiveScreenName();
    }

    private static final String TAG = "SuperLauncherService";
    private static final String CHANNEL_ID = "rj_super_launcher_service";
    private static final int NOTIFICATION_ID = 4201;

    private static volatile SuperLauncherService activeInstance;
    private static volatile WeakReference<UiBridge> uiBridgeRef = new WeakReference<>(null);

    private ConfigStore configStore;
    private LauncherState launcherState;
    private HostMetricsCollector metricsCollector;
    private OtlpReporter otlpReporter;
    private EmbeddedHttpServer httpServer;
    private ApkInstaller apkInstaller;
    private BuildMetadata buildMetadata;
    private ServerMetrics serverMetrics;
    private String startedAtIso;
    private final ConfigStore.Listener configListener = this::onExternalConfigChanged;

    public static void ensureStarted(Context context) {
        Intent intent = new Intent(context.getApplicationContext(), SuperLauncherService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.getApplicationContext().startForegroundService(intent);
            } else {
                context.getApplicationContext().startService(intent);
            }
        } catch (RuntimeException e) {
            AppLogger.warn(TAG, "Foreground service start deferred: " + e.getMessage());
            try {
                context.getApplicationContext().startService(intent);
            } catch (RuntimeException ignored) {
                // Best effort
            }
        }
    }

    public static void attachUiBridge(UiBridge bridge) {
        uiBridgeRef = new WeakReference<>(bridge);
    }

    public static void detachUiBridge(UiBridge bridge) {
        UiBridge cur = uiBridgeRef.get();
        if (cur == bridge) {
            uiBridgeRef = new WeakReference<>(null);
        }
    }

    public static boolean isServerRunning() {
        SuperLauncherService svc = activeInstance;
        return svc != null && svc.httpServer != null && svc.httpServer.isRunning();
    }

    public static int getActivePort() {
        SuperLauncherService svc = activeInstance;
        return svc != null && svc.httpServer != null ? svc.httpServer.getBoundPort() : 8788;
    }

    public static TelemetryStatus getLiveTelemetryStatus() {
        SuperLauncherService svc = activeInstance;
        if (svc != null && svc.otlpReporter != null) {
            return svc.otlpReporter.getStatus();
        }
        return TelemetryStatus.idle(false, "", "mibox4", 60);
    }

    public static void triggerManualPushAsync(final Runnable onDone) {
        final SuperLauncherService svc = activeInstance;
        if (svc == null || svc.otlpReporter == null) return;
        Thread t = new Thread(() -> {
            svc.otlpReporter.pushNow();
            if (onDone != null) onDone.run();
        }, "rj-otlp-manual");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        activeInstance = this;
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        startedAtIso = fmt.format(new Date());

        buildMetadata = new BuildMetadata(
                BuildConfig.VERSION_NAME,
                BuildConfig.VERSION_CODE,
                BuildConfig.GIT_SHA,
                BuildConfig.BUILD_TIME_UTC,
                BuildConfig.REPO_URL);
        configStore = ConfigStore.getInstance(this);
        configStore.addListener(configListener);

        LauncherConfig initial = configStore.get();
        launcherState = new LauncherState(initial, configStore::save);
        metricsCollector = new HostMetricsCollector(this);
        apkInstaller = new ApkInstaller(this);
        serverMetrics = new ServerMetrics();

        otlpReporter = new OtlpReporter(
                initial,
                cfg -> metricsCollector.collect(cfg.hostName, isForeground(), listApps().size()),
                buildMetadata.versionName);
        otlpReporter.start();

        startHttpServer(initial);
        promoteForeground(initial.apiPort);
        AppLogger.info(TAG, "RJ Super Launcher Service initialized version=" + buildMetadata.compactLabel());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        configStore.removeListener(configListener);
        if (httpServer != null) {
            httpServer.stop();
        }
        if (otlpReporter != null) {
            otlpReporter.stop();
        }
        if (apkInstaller != null) {
            apkInstaller.shutdown();
        }
        if (activeInstance == this) {
            activeInstance = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void onExternalConfigChanged(LauncherConfig updated) {
        if (otlpReporter != null) {
            otlpReporter.updateConfig(updated);
        }
        if (httpServer == null || httpServer.getBoundPort() != updated.apiPort || !updated.apiEnabled) {
            if (httpServer != null) {
                httpServer.stop();
                httpServer = null;
            }
            if (updated.apiEnabled) {
                startHttpServer(updated);
            }
        }
    }

    private void startHttpServer(LauncherConfig cfg) {
        if (!cfg.apiEnabled) return;
        ApiRouter router = new ApiRouter(launcherState, this, buildMetadata, serverMetrics, startedAtIso);
        httpServer = new EmbeddedHttpServer("0.0.0.0", cfg.apiPort, router);
        try {
            httpServer.start();
        } catch (IOException e) {
            AppLogger.error(TAG, "Failed to bind HTTP server on port " + cfg.apiPort, e);
        }
    }

    private void promoteForeground(int port) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.service_channel_name),
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Notification notif = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.service_notification_title))
                .setContentText(getString(R.string.service_notification_text, port))
                .setSmallIcon(R.drawable.ic_launcher)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFICATION_ID, notif);
            }
        } catch (RuntimeException e) {
            AppLogger.warn(TAG, "Could not promote to foreground: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- LauncherController

    @Override
    public List<AppSummary> listApps() {
        PackageManager pm = getPackageManager();
        LinkedHashMap<String, ResolveInfo> leanbackMap = new LinkedHashMap<>();
        LinkedHashMap<String, ResolveInfo> allMap = new LinkedHashMap<>();
        collectCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, leanbackMap);
        allMap.putAll(leanbackMap);
        collectCategory(pm, Intent.CATEGORY_LAUNCHER, allMap);

        LauncherConfig cfg = configStore.get();
        List<AppSummary> result = new ArrayList<>();
        for (ResolveInfo ri : allMap.values()) {
            String pkg = ri.activityInfo.packageName;
            String label = String.valueOf(ri.loadLabel(pm));
            String versionName = "";
            long versionCode = 0L;
            try {
                PackageInfo pi = pm.getPackageInfo(pkg, 0);
                versionName = pi.versionName != null ? pi.versionName : "";
                versionCode = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            } catch (PackageManager.NameNotFoundException ignored) {
                // ignore
            }
            result.add(new AppSummary(
                    pkg,
                    label,
                    ri.activityInfo.name,
                    versionName,
                    versionCode,
                    cfg.pinnedPackages.contains(pkg),
                    cfg.hiddenPackages.contains(pkg),
                    leanbackMap.containsKey(pkg)));
        }
        Collections.sort(result, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return result;
    }

    @Override
    public ActionResult launchApp(String packageName, String activityName) {
        PackageManager pm = getPackageManager();
        Intent launchIntent;
        if (activityName != null && !activityName.isEmpty()) {
            launchIntent = new Intent(Intent.ACTION_MAIN);
            launchIntent.setComponent(new ComponentName(packageName, activityName));
        } else {
            launchIntent = pm.getLeanbackLaunchIntentForPackage(packageName);
            if (launchIntent == null) {
                launchIntent = pm.getLaunchIntentForPackage(packageName);
            }
        }
        if (launchIntent == null) {
            return ActionResult.error(404, "Launchable activity not found for " + packageName);
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(launchIntent);
            return ActionResult.ok("Launched " + packageName);
        } catch (Exception e) {
            return ActionResult.error(500, "Failed to launch " + packageName + ": " + e.getMessage());
        }
    }

    @Override
    public ActionResult installApk(String url, String expectedSha256) {
        apkInstaller.installAsync(url, expectedSha256, null);
        return ActionResult.accepted(
                "APK download and PackageInstaller session initiated",
                "On non-rooted Android 9 TV, confirm the system prompt on screen; lastStatus="
                        + InstallResultReceiver.getLastStatusMessage());
    }

    @Override
    public ActionResult uninstallApp(String packageName) {
        if (getPackageName().equals(packageName)) {
            return ActionResult.error(400, "Cannot uninstall active launcher via self API");
        }
        try {
            apkInstaller.requestUninstall(packageName);
            return ActionResult.accepted("Uninstall prompt launched for " + packageName,
                    "Confirm uninstall on TV screen");
        } catch (Exception e) {
            return ActionResult.error(500, "Failed to request uninstall: " + e.getMessage());
        }
    }

    @Override
    public ActionResult showNotification(String title, String message, int durationMs) {
        UiBridge bridge = uiBridgeRef.get();
        if (bridge == null) {
            return ActionResult.ok("Notification queued (launcher currently in background)");
        }
        bridge.onShowTvNotification(title, message, durationMs);
        return ActionResult.ok("Notification displayed on TV");
    }

    @Override
    public ActionResult returnHome() {
        Intent home = new Intent(this, MainActivity.class);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(home);
        UiBridge bridge = uiBridgeRef.get();
        if (bridge != null) {
            bridge.onReturnHomeAndRefresh();
        }
        return ActionResult.ok("Returned to RJ Super Launcher home");
    }

    @Override
    public DeviceSnapshot getDeviceSnapshot() {
        LauncherConfig cfg = configStore.get();
        return metricsCollector.collect(cfg.hostName, isForeground(), listApps().size());
    }

    @Override
    public TelemetryStatus getTelemetryStatus() {
        return otlpReporter != null ? otlpReporter.getStatus()
                : TelemetryStatus.idle(false, "", configStore.get().hostName, configStore.get().otlpIntervalSec);
    }

    @Override
    public TelemetryStatus pushTelemetryNow() {
        return otlpReporter != null ? otlpReporter.pushNow() : getTelemetryStatus();
    }

    @Override
    public String getActiveScreen() {
        UiBridge bridge = uiBridgeRef.get();
        return bridge != null ? bridge.getActiveScreenName() : "background";
    }

    @Override
    public String readAssetText(String assetPath) {
        try (InputStream in = getAssets().open(assetPath);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private boolean isForeground() {
        UiBridge bridge = uiBridgeRef.get();
        return bridge != null && bridge.isLauncherForeground();
    }

    private void collectCategory(PackageManager pm, String category, LinkedHashMap<String, ResolveInfo> out) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        for (ResolveInfo ri : list) {
            String p = ri.activityInfo.packageName;
            if (p.equals(getPackageName())) continue;
            if (!out.containsKey(p)) out.put(p, ri);
        }
    }
}
