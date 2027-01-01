package app.mibox.launcher.server;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import app.mibox.launcher.BuildConfig;
import app.mibox.launcher.R;
import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.core.ObservabilityResource;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.installer.ApkInstaller;
import app.mibox.launcher.telemetry.HostMetricsCollector;
import app.mibox.launcher.telemetry.OtlpLogExporter;
import app.mibox.launcher.telemetry.OtlpReporter;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeStore;
import app.mibox.launcher.updater.AutoUpdateManager;
import app.mibox.launcher.updater.ManagedAppsUpdater;
import app.mibox.launcher.updater.UpdateChecker;

/**
 * Persistent lightweight Android Service hosting the embedded LAN REST/MCP HTTP server,
 * OpenObserve OTLP hostmetrics reporter, and GitHub Releases updaters.
 * {@link app.mibox.launcher.domain.LauncherController} delegation lives in {@link ServiceControllerAdapter}.
 */
public final class SuperLauncherService extends Service {

    public interface UiBridge {
        void onShowTvNotification(String title, String message, int durationMs);
        void onReturnHomeAndRefresh();
        boolean isLauncherForeground();
        String getActiveScreenName();
        String getFocusedControl();
    }

    private static final String TAG = "SuperLauncherService";
    private static final String CHANNEL_ID = "rj_super_launcher_service";
    private static final int NOTIFICATION_ID = 4201;

    private static volatile SuperLauncherService activeInstance;
    private static volatile WeakReference<UiBridge> uiBridgeRef = new WeakReference<>(null);

    private ConfigStore configStore;
    private ThemeRegistry themeRegistry;
    private LauncherState launcherState;
    private OtlpReporter otlpReporter;
    private OtlpLogExporter logExporter;
    private UpdateChecker updateChecker;
    private AutoUpdateManager updateManager;
    private ManagedAppsUpdater managedAppsUpdater;
    private EmbeddedHttpServer httpServer;
    private ApkInstaller apkInstaller;
    private ServiceControllerAdapter controllerAdapter;
    private BuildMetadata buildMetadata;
    private ServerMetrics serverMetrics;
    private String startedAtIso;
    private final ConfigStore.Listener configListener = this::onExternalConfigChanged;

    public static void ensureStarted(Context context) {
        Intent intent = new Intent(context.getApplicationContext(), SuperLauncherService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.getApplicationContext().startForegroundService(intent);
            else context.getApplicationContext().startService(intent);
        } catch (RuntimeException e) {
            AppLogger.warn(TAG, "Foreground service start deferred: " + e.getMessage());
            try { context.getApplicationContext().startService(intent); } catch (RuntimeException ignored) { /* best effort */ }
        }
    }

    public static void attachUiBridge(UiBridge bridge) { uiBridgeRef = new WeakReference<>(bridge); }

    public static void detachUiBridge(UiBridge bridge) {
        if (uiBridgeRef.get() == bridge) uiBridgeRef = new WeakReference<>(null);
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
        return svc != null && svc.otlpReporter != null
                ? svc.otlpReporter.getStatus()
                : TelemetryStatus.idle(false, "", "mibox4", 60);
    }

    public static UpdateStatus getLiveUpdateStatus() {
        SuperLauncherService svc = activeInstance;
        return svc != null && svc.updateManager != null
                ? svc.updateManager.getStatus()
                : UpdateStatus.idle(true, false, LauncherConfig.DEFAULT_UPDATE_REPO, BuildConfig.VERSION_NAME);
    }

    public static void triggerManualPushAsync(final Runnable onDone) {
        final SuperLauncherService svc = activeInstance;
        if (svc == null || svc.otlpReporter == null) return;
        runDaemon("rj-otlp-manual", () -> { svc.otlpReporter.pushNow(); if (onDone != null) onDone.run(); });
    }

    public static void triggerUpdateCheckAsync(final Runnable onDone) {
        final SuperLauncherService svc = activeInstance;
        if (svc == null || svc.updateManager == null) return;
        runDaemon("rj-update-check", () -> { svc.updateManager.checkNow(); if (onDone != null) onDone.run(); });
    }

    public static void triggerUpdateInstallAsync(final boolean force, final Runnable onDone) {
        final SuperLauncherService svc = activeInstance;
        if (svc == null || svc.updateManager == null) return;
        runDaemon("rj-update-install", () -> { svc.updateManager.installLatest(force); if (onDone != null) onDone.run(); });
    }

    private static void runDaemon(String name, Runnable task) {
        Thread t = new Thread(task, name);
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
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE,
                BuildConfig.GIT_SHA, BuildConfig.BUILD_TIME_UTC, BuildConfig.REPO_URL);
        configStore = ConfigStore.getInstance(this);
        configStore.addListener(configListener);
        themeRegistry = ThemeStore.getInstance(this);

        LauncherConfig initial = configStore.get();
        applyLogResource(initial);
        logExporter = new OtlpLogExporter(initial);
        logExporter.start();
        AppLogger.setRecordSink(logExporter);
        themeRegistry.applyLimits(initial.maxAssetUploadBytes, initial.maxPluginUploadBytes);
        launcherState = new LauncherState(initial, configStore::save);
        AndroidAppBridge appBridge = new AndroidAppBridge(this);
        HostMetricsCollector metricsCollector = new HostMetricsCollector(this);
        apkInstaller = new ApkInstaller(this, initial);
        serverMetrics = new ServerMetrics();

        otlpReporter = new OtlpReporter(
                initial,
                cfg -> metricsCollector.collect("otlp", cfg.hostName, isForeground(), appBridge.countLaunchableApps()),
                buildMetadata.versionName);
        otlpReporter.start();

        updateChecker = new UpdateChecker(buildMetadata.versionName);
        updateChecker.updateConfig(initial);
        updateManager = new AutoUpdateManager(
                initial, buildMetadata.versionName, updateChecker::check,
                (url, sha256, onDone) -> apkInstaller.installSelfUpdateAsync(url, sha256, onDone),
                new AutoUpdateManager.Listener() {
                    @Override
                    public void onUpdateAvailable(UpdateStatus found) {
                        UiBridge b = uiBridgeRef.get();
                        if (b != null) {
                            b.onShowTvNotification(getString(R.string.update_available_title),
                                    getString(R.string.update_available_message, found.tagName), 7000);
                        }
                    }
                    @Override public boolean isForeground() { return SuperLauncherService.this.isForeground(); }
                });
        updateManager.start();

        managedAppsUpdater = new ManagedAppsUpdater(
                initial, appBridge::resolveInstalledVersion, updateChecker::check,
                (url, sha256, onDone) -> apkInstaller.installSelfUpdateAsync(url, sha256, onDone),
                new ManagedAppsUpdater.Listener() {
                    @Override
                    public void onAppUpdateAvailable(String pkg, UpdateStatus found) {
                        UiBridge b = uiBridgeRef.get();
                        if (b != null) {
                            b.onShowTvNotification(getString(R.string.app_update_available_title),
                                    getString(R.string.app_update_available_message, pkg, found.tagName), 6000);
                        }
                    }
                    @Override public boolean isForeground() { return SuperLauncherService.this.isForeground(); }
                });
        managedAppsUpdater.start();

        controllerAdapter = new ServiceControllerAdapter(
                this, configStore, themeRegistry, appBridge, metricsCollector,
                apkInstaller, otlpReporter, updateManager, managedAppsUpdater, buildMetadata,
                new ServiceControllerAdapter.Host() {
                    @Override public UiBridge getUiBridge() { return uiBridgeRef.get(); }
                    @Override public boolean isForeground() { return SuperLauncherService.this.isForeground(); }
                });

        startHttpServer(initial);
        promoteForeground(initial.apiPort);
        AppLogger.info(TAG, "RJ Super Launcher Service initialized version=" + buildMetadata.compactLabel());
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }
    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        configStore.removeListener(configListener);
        AppLogger.setRecordSink(null);
        if (logExporter != null) logExporter.stop();
        if (httpServer != null) httpServer.stop();
        if (otlpReporter != null) otlpReporter.stop();
        if (updateManager != null) updateManager.stop();
        if (managedAppsUpdater != null) managedAppsUpdater.stop();
        if (apkInstaller != null) apkInstaller.shutdown();
        if (activeInstance == this) activeInstance = null;
        super.onDestroy();
    }

    private void onExternalConfigChanged(final LauncherConfig updated) {
        if (launcherState != null) launcherState.syncFromExternal(updated);
        applyLogResource(updated);
        if (logExporter != null) logExporter.updateConfig(updated);
        if (themeRegistry != null) themeRegistry.applyLimits(updated.maxAssetUploadBytes, updated.maxPluginUploadBytes);
        if (apkInstaller != null) apkInstaller.updateConfig(updated);
        if (updateChecker != null) updateChecker.updateConfig(updated);
        if (otlpReporter != null) otlpReporter.updateConfig(updated);
        if (updateManager != null) updateManager.updateConfig(updated);
        if (managedAppsUpdater != null) managedAppsUpdater.updateConfig(updated);

        boolean needsRestart = (updated.apiEnabled && (httpServer == null
                || httpServer.getBoundPort() != updated.apiPort
                || httpServer.getSocketTimeoutMs() != updated.httpSocketTimeoutMs
                || httpServer.getWorkerThreads() != updated.httpWorkerThreads
                || httpServer.getMaxQueue() != updated.httpMaxQueue))
                || (!updated.apiEnabled && httpServer != null);
        if (needsRestart) {
            runDaemon("rj-http-reconfig", () -> reconfigureHttpServer(updated));
        }
    }

    private synchronized void reconfigureHttpServer(LauncherConfig updated) {
        if (httpServer != null) {
            httpServer.stop();
            httpServer = null;
        }
        if (updated.apiEnabled) startHttpServer(updated);
    }

    private void startHttpServer(LauncherConfig cfg) {
        if (!cfg.apiEnabled) return;
        ApiRouter router = new ApiRouter(launcherState, controllerAdapter, buildMetadata, serverMetrics, startedAtIso);
        httpServer = new EmbeddedHttpServer("0.0.0.0", cfg.apiPort, router, configStore::get);
        try {
            httpServer.start();
        } catch (IOException e) {
            AppLogger.error(TAG, "Failed to bind HTTP server on port " + cfg.apiPort, e);
        }
    }

    private static void applyLogResource(LauncherConfig cfg) {
        AppLogger.setResource(new ObservabilityResource(
                BuildConfig.DEFAULT_OBSERVABILITY_SERVICE,
                cfg.environment,
                cfg.hostName,
                BuildConfig.DEFAULT_OBSERVABILITY_VERSION,
                BuildConfig.DEFAULT_OBSERVABILITY_GIT_SHA,
                BuildConfig.DEFAULT_OBSERVABILITY_RELEASE_DATETIME));
    }

    private void promoteForeground(int port) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, getString(R.string.service_channel_name), NotificationManager.IMPORTANCE_MIN);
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

    private boolean isForeground() {
        UiBridge bridge = uiBridgeRef.get();
        return bridge != null && bridge.isLauncherForeground();
    }
}
