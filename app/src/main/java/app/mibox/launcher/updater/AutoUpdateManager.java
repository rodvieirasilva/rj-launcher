package app.mibox.launcher.updater;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.UpdateStatus;

/**
 * Pure-JVM background auto-update coordinator:
 * - Periodically checks GitHub Releases for newer signed APKs
 * - Notifies foreground TV UI once per discovered version (never interrupts playback apps)
 * - Optionally triggers self-install when foregrounded (or on explicit UI/API/MCP request)
 */
public final class AutoUpdateManager {

    public interface ReleaseFetcher {
        UpdateStatus fetch(String repo, String currentVersion, boolean enabled, boolean autoInstall);
    }

    public interface InstallTrigger {
        void startInstall(String apkUrl, String expectedSha256, Runnable onDone);
    }

    public interface Listener {
        void onUpdateAvailable(UpdateStatus status);
        boolean isForeground();
    }

    private static final String TAG = "AutoUpdateManager";
    private static final long INITIAL_DELAY_SEC = 25L;
    private static final long MAX_ERROR_BACKOFF_SEC = 6L * 3600L;

    private final String currentVersion;
    private final ReleaseFetcher fetcher;
    private final InstallTrigger installer;
    private final Listener listener;
    private final ScheduledExecutorService executor;

    private volatile LauncherConfig config;
    private volatile UpdateStatus status;
    private ScheduledFuture<?> scheduledTask;
    private boolean running;
    private int consecutiveFailures;
    private String notifiedVersion = "";
    private String autoInstalledVersion = "";

    public AutoUpdateManager(
            LauncherConfig initialConfig,
            String currentVersion,
            ReleaseFetcher fetcher,
            InstallTrigger installer,
            Listener listener) {
        this.config = initialConfig;
        this.currentVersion = currentVersion != null ? currentVersion : "0.0.0";
        this.fetcher = fetcher;
        this.installer = installer;
        this.listener = listener;
        this.status = UpdateStatus.idle(
                initialConfig.autoUpdateEnabled,
                initialConfig.autoUpdateAutoInstall,
                initialConfig.autoUpdateRepo,
                this.currentVersion);
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "rj-auto-updater");
            t.setDaemon(true);
            return t;
        });
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        if (config.autoUpdateEnabled) {
            scheduleNext(INITIAL_DELAY_SEC);
        }
    }

    public synchronized void updateConfig(LauncherConfig updated) {
        if (updated == null) return;
        boolean repoChanged = !updated.autoUpdateRepo.equals(this.config.autoUpdateRepo);
        this.config = updated;
        this.status = this.status.withConfig(
                updated.autoUpdateEnabled, updated.autoUpdateAutoInstall, updated.autoUpdateRepo);
        if (repoChanged) {
            notifiedVersion = "";
            autoInstalledVersion = "";
        }
        if (running) {
            if (updated.autoUpdateEnabled) {
                scheduleNext(repoChanged ? 3L : intervalSec(updated));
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

    public UpdateStatus getStatus() {
        return status;
    }

    public synchronized UpdateStatus checkNow() {
        LauncherConfig cfg = this.config;
        UpdateStatus next = fetcher.fetch(
                cfg.autoUpdateRepo, currentVersion, cfg.autoUpdateEnabled, cfg.autoUpdateAutoInstall);
        this.status = next;
        if (!next.lastError.isEmpty()) {
            consecutiveFailures++;
            AppLogger.warn(TAG, "Update check failed: " + next.lastError);
        } else {
            consecutiveFailures = 0;
            if (next.updateAvailable) {
                AppLogger.info(TAG, "New release available: " + next.tagName + " (current=" + currentVersion + ")");
                handleUpdateDiscovered(next, cfg);
            }
        }
        return next;
    }

    public synchronized LauncherController.ActionResult installLatest(boolean force) {
        UpdateStatus cur = this.status;
        if (cur.apkUrl.isEmpty() || (!cur.updateAvailable && !force)) {
            cur = checkNow();
        }
        if (!cur.lastError.isEmpty() && cur.apkUrl.isEmpty()) {
            return LauncherController.ActionResult.error(502, "Update check failed: " + cur.lastError);
        }
        if (cur.apkUrl.isEmpty()) {
            return LauncherController.ActionResult.error(404, "No release APK found for " + cur.repo);
        }
        if (!cur.updateAvailable && !force) {
            return LauncherController.ActionResult.ok("Already up to date (v" + currentVersion + ")");
        }
        if (cur.installing) {
            return LauncherController.ActionResult.accepted(
                    "Self-update already in progress for " + cur.tagName, cur.apkUrl);
        }
        this.status = cur.withInstalling(true, "");
        final String targetTag = cur.tagName;
        installer.startInstall(cur.apkUrl, cur.sha256, () -> {
            synchronized (AutoUpdateManager.this) {
                this.status = this.status.withInstalling(false, null);
            }
        });
        return LauncherController.ActionResult.accepted(
                "Downloading verified self-update " + targetTag,
                "Confirm the Android system prompt on TV to finish upgrading");
    }

    private void handleUpdateDiscovered(UpdateStatus found, LauncherConfig cfg) {
        if (listener == null) return;
        boolean fg = listener.isForeground();
        if (!found.latestVersion.equals(notifiedVersion) && fg) {
            notifiedVersion = found.latestVersion;
            listener.onUpdateAvailable(found);
        }
        if (cfg.autoUpdateAutoInstall && fg && !found.latestVersion.equals(autoInstalledVersion)) {
            autoInstalledVersion = found.latestVersion;
            installLatest(false);
        }
    }

    private synchronized void scheduleNext(long delaySec) {
        if (!running) return;
        if (scheduledTask != null) {
            scheduledTask.cancel(false);
        }
        scheduledTask = executor.schedule(this::tick, Math.max(1L, delaySec), TimeUnit.SECONDS);
    }

    private void tick() {
        LauncherConfig cfg = this.config;
        if (!running || !cfg.autoUpdateEnabled) return;
        checkNow();
        long delay = intervalSec(cfg);
        if (consecutiveFailures > 0) {
            delay = Math.min(MAX_ERROR_BACKOFF_SEC, 300L * (1L << Math.min(consecutiveFailures - 1, 4)));
        }
        scheduleNext(delay);
    }

    private static long intervalSec(LauncherConfig cfg) {
        return Math.max(3600L, cfg.autoUpdateCheckIntervalHours * 3600L);
    }
}
