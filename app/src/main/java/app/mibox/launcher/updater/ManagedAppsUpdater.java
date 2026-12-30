package app.mibox.launcher.updater;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.config.ManagedAppSpec;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.UpdateStatus;

/**
 * Pure-JVM config-driven GitHub Releases updater for tracked Android apps
 * (e.g., {@code app.rjfiles -> rodvieirasilva/rj-files}, SmartTube, etc.).
 */
public final class ManagedAppsUpdater {

    public interface InstalledVersionProvider {
        /** Returns installed versionName for packageName, or empty string if not installed. */
        String getInstalledVersion(String packageName);
    }

    public interface AppReleaseFetcher {
        UpdateStatus fetch(
                String repo,
                String installedVersion,
                boolean enabled,
                boolean autoInstall,
                String assetPattern,
                String checksumAsset);
    }

    public interface Listener {
        void onAppUpdateAvailable(String packageName, UpdateStatus status);
        boolean isForeground();
    }

    private static final String TAG = "ManagedAppsUpdater";
    private static final long INITIAL_DELAY_SEC = 45L;

    private final InstalledVersionProvider versionProvider;
    private final AppReleaseFetcher fetcher;
    private final AutoUpdateManager.InstallTrigger installer;
    private final Listener listener;
    private final ScheduledExecutorService executor;

    private volatile LauncherConfig config;
    private final Map<String, UpdateStatus> cache = new ConcurrentHashMap<>();
    private final Map<String, String> notifiedVersions = new ConcurrentHashMap<>();
    private final Map<String, String> autoInstalledVersions = new ConcurrentHashMap<>();
    private ScheduledFuture<?> scheduledTask;
    private boolean running;

    public ManagedAppsUpdater(
            LauncherConfig initialConfig,
            InstalledVersionProvider versionProvider,
            AppReleaseFetcher fetcher,
            AutoUpdateManager.InstallTrigger installer,
            Listener listener) {
        this.config = initialConfig;
        this.versionProvider = versionProvider;
        this.fetcher = fetcher;
        this.installer = installer;
        this.listener = listener;
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "rj-apps-updater");
            t.setDaemon(true);
            return t;
        });
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        if (!config.managedApps.isEmpty()) {
            scheduleNext(INITIAL_DELAY_SEC);
        }
    }

    public synchronized void updateConfig(LauncherConfig updated) {
        if (updated == null) return;
        this.config = updated;
        // Prune removed packages from cache
        Map<String, ManagedAppSpec> active = indexByPackage(updated.managedApps);
        for (String pkg : new java.util.ArrayList<>(cache.keySet())) {
            if (!active.containsKey(pkg)) {
                cache.remove(pkg);
                notifiedVersions.remove(pkg);
                autoInstalledVersions.remove(pkg);
            }
        }
        if (running) {
            if (!updated.managedApps.isEmpty()) {
                scheduleNext(Math.max(3600L, updated.autoUpdateCheckIntervalHours * 3600L));
            } else if (scheduledTask != null) {
                scheduledTask.cancel(false);
                scheduledTask = null;
            }
        }
    }

    public synchronized void stop() {
        running = false;
        if (scheduledTask != null) {
            scheduledTask.cancel(false);
            scheduledTask = null;
        }
        executor.shutdownNow();
    }

    public JSONObject getSnapshotJson() throws JSONException {
        LauncherConfig cfg = this.config;
        JSONArray arr = new JSONArray();
        int updatesAvailable = 0;
        for (ManagedAppSpec spec : cfg.managedApps) {
            String installedVer = safeVersion(spec.packageName);
            UpdateStatus st = cache.get(spec.packageName);
            if (st == null) {
                st = UpdateStatus.idle(spec.autoCheck, spec.autoInstall, spec.repo, installedVer);
            }
            if (st.updateAvailable) updatesAvailable++;
            JSONObject item = spec.toJson();
            item.put("installed", !installedVer.isEmpty());
            item.put("installedVersion", installedVer);
            item.put("status", st.toJson());
            arr.put(item);
        }
        JSONObject root = new JSONObject();
        root.put("count", arr.length());
        root.put("updatesAvailable", updatesAvailable);
        root.put("apps", arr);
        return root;
    }

    public synchronized JSONObject checkNow(String onlyPackageName) throws JSONException {
        LauncherConfig cfg = this.config;
        String filter = onlyPackageName != null ? onlyPackageName.trim() : "";
        boolean matchedFilter = filter.isEmpty();
        for (ManagedAppSpec spec : cfg.managedApps) {
            if (!filter.isEmpty() && !spec.packageName.equals(filter)) continue;
            matchedFilter = true;
            if (filter.isEmpty() && !spec.autoCheck) continue;
            checkSpec(spec);
        }
        if (!matchedFilter) {
            throw new IllegalArgumentException("Package is not configured in managedApps: " + filter);
        }
        return getSnapshotJson();
    }

    public synchronized LauncherController.ActionResult installUpdate(String packageName, boolean force) {
        String pkg = packageName != null ? packageName.trim() : "";
        ManagedAppSpec spec = findSpec(pkg);
        if (spec == null) {
            return LauncherController.ActionResult.error(404, "Managed app not configured: " + pkg);
        }
        UpdateStatus st = cache.get(pkg);
        if (st == null || st.apkUrl.isEmpty() || (!st.updateAvailable && !force)) {
            st = checkSpec(spec);
        }
        if (!st.lastError.isEmpty() && st.apkUrl.isEmpty()) {
            return LauncherController.ActionResult.error(502, "Update check failed for " + pkg + ": " + st.lastError);
        }
        if (st.apkUrl.isEmpty()) {
            return LauncherController.ActionResult.error(404, "No release APK found for " + spec.repo);
        }
        if (!st.updateAvailable && !force) {
            return LauncherController.ActionResult.ok(pkg + " is already up to date (" + st.currentVersion + ")");
        }
        if (st.installing) {
            return LauncherController.ActionResult.accepted("Install already in progress for " + pkg, st.tagName);
        }
        cache.put(pkg, st.withInstalling(true, ""));
        final String targetTag = st.tagName;
        installer.startInstall(st.apkUrl, st.sha256, () -> {
            UpdateStatus cur = cache.get(pkg);
            if (cur != null) {
                cache.put(pkg, cur.withInstalling(false, null));
            }
        });
        return LauncherController.ActionResult.accepted(
                "Downloading verified GitHub release " + targetTag + " for " + pkg,
                "Confirm the Android system prompt on TV to finish installing");
    }

    private UpdateStatus checkSpec(ManagedAppSpec spec) {
        String installedVer = safeVersion(spec.packageName);
        UpdateStatus res = fetcher.fetch(
                spec.repo, installedVer, spec.autoCheck, spec.autoInstall, spec.assetPattern, spec.checksumAsset);
        cache.put(spec.packageName, res);
        if (!res.lastError.isEmpty()) {
            AppLogger.warn(TAG, "GitHub update check failed pkg=" + spec.packageName + " err=" + res.lastError);
        } else if (res.updateAvailable) {
            handleUpdateDiscovered(spec, res);
        }
        return res;
    }

    private void handleUpdateDiscovered(ManagedAppSpec spec, UpdateStatus found) {
        if (listener == null || !listener.isForeground()) return;
        String prevNotified = notifiedVersions.get(spec.packageName);
        if (!found.latestVersion.equals(prevNotified)) {
            notifiedVersions.put(spec.packageName, found.latestVersion);
            listener.onAppUpdateAvailable(spec.packageName, found);
        }
        String prevAuto = autoInstalledVersions.get(spec.packageName);
        if (spec.autoInstall && !found.latestVersion.equals(prevAuto)) {
            autoInstalledVersions.put(spec.packageName, found.latestVersion);
            installUpdate(spec.packageName, false);
        }
    }

    private ManagedAppSpec findSpec(String pkg) {
        for (ManagedAppSpec s : config.managedApps) {
            if (s.packageName.equals(pkg)) return s;
        }
        return null;
    }

    private String safeVersion(String packageName) {
        String v = versionProvider != null ? versionProvider.getInstalledVersion(packageName) : "";
        return v != null ? v.trim() : "";
    }

    private static Map<String, ManagedAppSpec> indexByPackage(List<ManagedAppSpec> list) {
        Map<String, ManagedAppSpec> map = new LinkedHashMap<>();
        for (ManagedAppSpec s : list) {
            map.put(s.packageName, s);
        }
        return map;
    }

    private synchronized void scheduleNext(long delaySec) {
        if (!running) return;
        if (scheduledTask != null) scheduledTask.cancel(false);
        scheduledTask = executor.schedule(this::tick, Math.max(1L, delaySec), TimeUnit.SECONDS);
    }

    private void tick() {
        LauncherConfig cfg = this.config;
        if (!running || cfg.managedApps.isEmpty()) return;
        try {
            checkNow("");
        } catch (Exception e) {
            AppLogger.warn(TAG, "Periodic managed apps update check error: " + e.getMessage());
        }
        scheduleNext(Math.max(3600L, cfg.autoUpdateCheckIntervalHours * 3600L));
    }
}
