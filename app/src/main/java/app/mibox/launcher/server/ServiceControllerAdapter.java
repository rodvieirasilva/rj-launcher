package app.mibox.launcher.server;

import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

import app.mibox.launcher.MainActivity;
import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AnalyticsEvents;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.PermissionStatus;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.installer.ApkInstaller;
import app.mibox.launcher.installer.InstallResultReceiver;
import app.mibox.launcher.telemetry.HostMetricsCollector;
import app.mibox.launcher.telemetry.OtlpReporter;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.ui.PermissionInspector;
import app.mibox.launcher.updater.AutoUpdateManager;
import app.mibox.launcher.updater.ManagedAppsUpdater;

/**
 * Android {@link LauncherController} adapter bridging {@link ApiRouter}/{@link McpHandler}
 * to {@link SuperLauncherService}'s platform collaborators.
 */
final class ServiceControllerAdapter implements LauncherController {

    interface Host {
        SuperLauncherService.UiBridge getUiBridge();
        boolean isForeground();
    }

    private final Context context;
    private final ConfigStore configStore;
    private final ThemeRegistry themeRegistry;
    private final AndroidAppBridge appBridge;
    private final HostMetricsCollector metricsCollector;
    private final ApkInstaller apkInstaller;
    private final OtlpReporter otlpReporter;
    private final AutoUpdateManager updateManager;
    private final ManagedAppsUpdater managedAppsUpdater;
    private final BuildMetadata buildMetadata;
    private final Host host;

    ServiceControllerAdapter(
            Context context,
            ConfigStore configStore,
            ThemeRegistry themeRegistry,
            AndroidAppBridge appBridge,
            HostMetricsCollector metricsCollector,
            ApkInstaller apkInstaller,
            OtlpReporter otlpReporter,
            AutoUpdateManager updateManager,
            ManagedAppsUpdater managedAppsUpdater,
            BuildMetadata buildMetadata,
            Host host) {
        this.context = context.getApplicationContext();
        this.configStore = configStore;
        this.themeRegistry = themeRegistry;
        this.appBridge = appBridge;
        this.metricsCollector = metricsCollector;
        this.apkInstaller = apkInstaller;
        this.otlpReporter = otlpReporter;
        this.updateManager = updateManager;
        this.managedAppsUpdater = managedAppsUpdater;
        this.buildMetadata = buildMetadata;
        this.host = host;
    }

    @Override
    public List<AppSummary> listApps() {
        return appBridge.listApps(configStore.get());
    }

    @Override
    public ActionResult launchApp(String packageName, String activityName) {
        ActionResult result = appBridge.launchApp(packageName, activityName);
        AnalyticsEvents.trackAppLaunch(packageName, "api", result.ok, result.httpStatus);
        return result;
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
        if (context.getPackageName().equals(packageName)) {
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
        SuperLauncherService.UiBridge bridge = host.getUiBridge();
        if (bridge == null) return ActionResult.ok("Notification queued (launcher currently in background)");
        bridge.onShowTvNotification(title, message, durationMs);
        return ActionResult.ok("Notification displayed on TV");
    }

    @Override
    public ActionResult returnHome() {
        Intent home = new Intent(context, MainActivity.class);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        context.startActivity(home);
        SuperLauncherService.UiBridge bridge = host.getUiBridge();
        if (bridge != null) bridge.onReturnHomeAndRefresh();
        return ActionResult.ok("Returned to RJ Super Launcher home");
    }

    @Override
    public DeviceSnapshot getDeviceSnapshot() {
        LauncherConfig cfg = configStore.get();
        return metricsCollector.collect("api", cfg.hostName, host.isForeground(), appBridge.countLaunchableApps());
    }

    @Override
    public PermissionStatus getPermissionStatus() {
        return PermissionInspector.inspect(context, themeRegistry);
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
        return updateManager != null ? updateManager.installLatest(force)
                : ActionResult.error(503, "Auto-updater is not initialized");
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
        return managedAppsUpdater != null ? managedAppsUpdater.installUpdate(packageName, force)
                : ActionResult.error(503, "Managed apps updater is not initialized");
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
    public ThemeTokens getTheme(String id) { return themeRegistry.getTheme(id); }

    @Override
    public ThemeTokens saveCustomTheme(String id, JSONObject definition, boolean activate) throws IOException {
        return themeRegistry.saveCustomTheme(id, definition);
    }

    @Override
    public boolean deleteCustomTheme(String id) throws IOException { return themeRegistry.deleteCustomTheme(id); }

    @Override
    public int reloadThemes() { return themeRegistry.reloadFromDisk(); }

    @Override
    public JSONObject listThemeAssets(String relDir) throws JSONException {
        return themeRegistry.listFolderJson(relDir, configStore.get().allowLocalDexPlugins);
    }

    @Override
    public ThemeRegistry.AssetFile readThemeAsset(String relPath) throws IOException {
        return themeRegistry.readThemeFile(relPath);
    }

    @Override
    public boolean isThemeAssetDir(String relDir) { return themeRegistry.isExistingDirectory(relDir); }

    @Override
    public JSONObject saveThemeAsset(String relPath, byte[] bytes, boolean allowLocalDexPlugins)
            throws IOException, JSONException {
        ThemeRegistry.AssetSaveResult saved = themeRegistry.saveThemeFile(relPath, bytes, allowLocalDexPlugins);
        return new JSONObject()
                .put("ok", true)
                .put("path", saved.path)
                .put("bytes", saved.bytes)
                .put("sha256", saved.sha256)
                .put("contentType", saved.contentType)
                .put("downloadUrl", "/api/v1/themes/assets/" + saved.path)
                .put("assets", new JSONArray(themeRegistry.listAssetFiles()));
    }

    @Override
    public boolean deleteThemeAsset(String relPath) throws IOException { return themeRegistry.deleteThemeFile(relPath); }

    @Override
    public String getActiveScreen() {
        SuperLauncherService.UiBridge bridge = host.getUiBridge();
        return bridge != null ? bridge.getActiveScreenName() : "background";
    }

    @Override
    public String getFocusedControl() {
        SuperLauncherService.UiBridge bridge = host.getUiBridge();
        return bridge != null ? bridge.getFocusedControl() : "";
    }

    @Override
    public String readAssetText(String assetPath) { return appBridge.readAssetText(assetPath); }
}
