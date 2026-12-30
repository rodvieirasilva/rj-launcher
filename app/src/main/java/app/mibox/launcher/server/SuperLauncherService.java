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

import org.json.JSONException;
import org.json.JSONObject;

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
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.installer.ApkInstaller;
import app.mibox.launcher.installer.InstallResultReceiver;
import app.mibox.launcher.telemetry.HostMetricsCollector;
import app.mibox.launcher.telemetry.OtlpReporter;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeStore;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.updater.AutoUpdateManager;
import app.mibox.launcher.updater.ManagedAppsUpdater;
import app.mibox.launcher.updater.UpdateChecker;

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
    private ThemeRegistry themeRegistry;
    private LauncherState launcherState;
    private HostMetricsCollector metricsCollector;
    private OtlpReporter otlpReporter;
    private UpdateChecker updateChecker;
    private AutoUpdateManager updateManager;
    private ManagedAppsUpdater managedAppsUpdater;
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

    public static UpdateStatus getLiveUpdateStatus() {
        SuperLauncherService svc = activeInstance;
        if (svc != null && svc.updateManager != null) {
            return svc.updateManager.getStatus();
        }
        return UpdateStatus.idle(true, false, LauncherConfig.DEFAULT_UPDATE_REPO, BuildConfig.VERSION_NAME);
    }

    public static void triggerUpdateCheckAsync(final Runnable onDone) {
        final SuperLauncherService svc = activeInstance;
        if (svc == null || svc.updateManager == null) return;
        Thread t = new Thread(() -> {
            svc.updateManager.checkNow();
            if (onDone != null) onDone.run();
        }, "rj-update-check");
        t.setDaemon(true);
        t.start();
    }

    public static void triggerUpdateInstallAsync(final boolean force, final Runnable onDone) {
        final SuperLauncherService svc = activeInstance;
        if (svc == null || svc.updateManager == null) return;
        Thread t = new Thread(() -> {
            svc.updateManager.installLatest(force);
            if (onDone != null) onDone.run();
        }, "rj-update-install");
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
        themeRegistry = ThemeStore.getInstance(this);

        LauncherConfig initial = configStore.get();
        themeRegistry.applyLimits(initial.maxAssetUploadBytes, initial.maxPluginUploadBytes);
        launcherState = new LauncherState(initial, configStore::save);
        metricsCollector = new HostMetricsCollector(this);
        apkInstaller = new ApkInstaller(this, initial);
        serverMetrics = new ServerMetrics();

        otlpReporter = new OtlpReporter(
                initial,
                cfg -> metricsCollector.collect("otlp", cfg.hostName, isForeground(), countLaunchableApps()),
                buildMetadata.versionName);
        otlpReporter.start();

        updateChecker = new UpdateChecker(buildMetadata.versionName);
        updateChecker.updateConfig(initial);
        updateManager = new AutoUpdateManager(
                initial,
                buildMetadata.versionName,
                updateChecker::check,
                (url, sha256, onDone) -> apkInstaller.installSelfUpdateAsync(url, sha256, onDone),
                new AutoUpdateManager.Listener() {
                    @Override
                    public void onUpdateAvailable(UpdateStatus found) {
                        UiBridge bridge = uiBridgeRef.get();
                        if (bridge != null) {
                            bridge.onShowTvNotification(
                                    getString(R.string.update_available_title),
                                    getString(R.string.update_available_message, found.tagName),
                                    7000);
                        }
                    }

                    @Override
                    public boolean isForeground() {
                        return SuperLauncherService.this.isForeground();
                    }
                });
        updateManager.start();

        managedAppsUpdater = new ManagedAppsUpdater(
                initial,
                this::resolveInstalledVersion,
                updateChecker::check,
                (url, sha256, onDone) -> apkInstaller.installSelfUpdateAsync(url, sha256, onDone),
                new ManagedAppsUpdater.Listener() {
                    @Override
                    public void onAppUpdateAvailable(String packageName, UpdateStatus found) {
                        UiBridge bridge = uiBridgeRef.get();
                        if (bridge != null) {
                            bridge.onShowTvNotification(
                                    getString(R.string.app_update_available_title),
                                    getString(R.string.app_update_available_message, packageName, found.tagName),
                                    6000);
                        }
                    }

                    @Override
                    public boolean isForeground() {
                        return SuperLauncherService.this.isForeground();
                    }
                });
        managedAppsUpdater.start();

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
        if (updateManager != null) {
            updateManager.stop();
        }
        if (managedAppsUpdater != null) {
            managedAppsUpdater.stop();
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

    private void onExternalConfigChanged(final LauncherConfig updated) {
        if (launcherState != null) {
            launcherState.syncFromExternal(updated);
        }
        if (themeRegistry != null) {
            themeRegistry.applyLimits(updated.maxAssetUploadBytes, updated.maxPluginUploadBytes);
        }
        if (apkInstaller != null) {
            apkInstaller.updateConfig(updated);
        }
        if (updateChecker != null) {
            updateChecker.updateConfig(updated);
        }
        if (otlpReporter != null) {
            otlpReporter.updateConfig(updated);
        }
        if (updateManager != null) {
            updateManager.updateConfig(updated);
        }
        if (managedAppsUpdater != null) {
            managedAppsUpdater.updateConfig(updated);
        }
        boolean needsServerRestart =
                (updated.apiEnabled && (httpServer == null
                        || httpServer.getBoundPort() != updated.apiPort
                        || httpServer.getSocketTimeoutMs() != updated.httpSocketTimeoutMs
                        || httpServer.getWorkerThreads() != updated.httpWorkerThreads
                        || httpServer.getMaxQueue() != updated.httpMaxQueue))
                        || (!updated.apiEnabled && httpServer != null);
        if (needsServerRestart) {
            // Reconfigure HTTP server off the worker thread to avoid self-deadlock during PUT /api/v1/ui/config.
            Thread t = new Thread(() -> reconfigureHttpServer(updated), "rj-http-reconfig");
            t.setDaemon(true);
            t.start();
        }
    }

    private synchronized void reconfigureHttpServer(LauncherConfig updated) {
        if (httpServer != null) {
            httpServer.stop();
            httpServer = null;
        }
        if (updated.apiEnabled) {
            startHttpServer(updated);
        }
    }

    private void startHttpServer(LauncherConfig cfg) {
        if (!cfg.apiEnabled) return;
        ApiRouter router = new ApiRouter(launcherState, this, buildMetadata, serverMetrics, startedAtIso);
        httpServer = new EmbeddedHttpServer("0.0.0.0", cfg.apiPort, router, configStore::get);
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
        return metricsCollector.collect("api", cfg.hostName, isForeground(), countLaunchableApps());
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
    public UpdateStatus getUpdateStatus() {
        return updateManager != null ? updateManager.getStatus()
                : UpdateStatus.idle(false, false, configStore.get().autoUpdateRepo, buildMetadata.versionName);
    }

    @Override
    public UpdateStatus checkForUpdate() {
        return updateManager != null ? updateManager.checkNow() : getUpdateStatus();
    }

    @Override
    public ActionResult installUpdate(boolean force) {
        if (updateManager == null) {
            return ActionResult.error(503, "Auto-updater is not initialized");
        }
        return updateManager.installLatest(force);
    }

    @Override
    public JSONObject getManagedAppUpdates() throws JSONException {
        return managedAppsUpdater != null ? managedAppsUpdater.getSnapshotJson() : new JSONObject();
    }

    @Override
    public JSONObject checkManagedAppUpdates(String packageName) throws JSONException {
        return managedAppsUpdater != null ? managedAppsUpdater.checkNow(packageName) : new JSONObject();
    }

    @Override
    public ActionResult installManagedAppUpdate(String packageName, boolean force) {
        if (managedAppsUpdater == null) {
            return ActionResult.error(503, "Managed apps updater is not initialized");
        }
        return managedAppsUpdater.installUpdate(packageName, force);
    }

    private String resolveInstalledVersion(String packageName) {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(packageName, 0);
            return pi.versionName != null ? pi.versionName : "";
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    @Override
    public JSONObject getThemesCatalog() throws JSONException {
        LauncherConfig cfg = configStore.get();
        return themeRegistry.toCatalogJson(cfg.theme, cfg.parsedThemeOverrides());
    }

    @Override
    public JSONObject getCurrentTheme() throws JSONException {
        LauncherConfig cfg = configStore.get();
        return themeRegistry.toCurrentThemeJson(cfg.theme, cfg.parsedThemeOverrides());
    }

    @Override
    public JSONObject getThemeSchema() throws JSONException {
        LauncherConfig cfg = configStore.get();
        return themeRegistry.toAiThemeSchemaJson(cfg.theme, cfg.parsedThemeOverrides());
    }

    @Override
    public ThemeTokens getTheme(String id) {
        return themeRegistry.getTheme(id);
    }

    @Override
    public ThemeTokens saveCustomTheme(String id, JSONObject definition, boolean activate) throws IOException {
        return themeRegistry.saveCustomTheme(id, definition);
    }

    @Override
    public boolean deleteCustomTheme(String id) throws IOException {
        return themeRegistry.deleteCustomTheme(id);
    }

    @Override
    public int reloadThemes() {
        return themeRegistry.reloadFromDisk();
    }

    @Override
    public JSONObject listThemeAssets(String relDir) throws JSONException {
        return themeRegistry.listFolderJson(relDir, configStore.get().allowLocalDexPlugins);
    }

    @Override
    public ThemeRegistry.AssetFile readThemeAsset(String relPath) throws IOException {
        return themeRegistry.readThemeFile(relPath);
    }

    @Override
    public boolean isThemeAssetDir(String relDir) {
        return themeRegistry.isExistingDirectory(relDir);
    }

    @Override
    public JSONObject saveThemeAsset(String relPath, byte[] bytes, boolean allowLocalDexPlugins)
            throws IOException, JSONException {
        ThemeRegistry.AssetSaveResult saved = themeRegistry.saveThemeFile(relPath, bytes, allowLocalDexPlugins);
        JSONObject out = new JSONObject();
        out.put("ok", true);
        out.put("path", saved.path);
        out.put("bytes", saved.bytes);
        out.put("sha256", saved.sha256);
        out.put("contentType", saved.contentType);
        out.put("downloadUrl", "/api/v1/themes/assets/" + saved.path);
        out.put("assets", new org.json.JSONArray(themeRegistry.listAssetFiles()));
        return out;
    }

    @Override
    public boolean deleteThemeAsset(String relPath) throws IOException {
        return themeRegistry.deleteThemeFile(relPath);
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

    private int countLaunchableApps() {
        PackageManager pm = getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        collectCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, map);
        collectCategory(pm, Intent.CATEGORY_LAUNCHER, map);
        return map.size();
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
