package app.mibox.launcher.installer;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.mibox.launcher.BuildConfig;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;

/**
 * Downloads an APK into app cache, streams it into an Android PackageInstaller session,
 * cleans up the cached temp file immediately, and triggers system confirmation (or silent
 * install when Device Owner is active).
 */
public final class ApkInstaller {

    private static final String TAG = "ApkInstaller";
    private final Context appContext;
    private final String userAgent;
    private volatile ApkDownloader lanDownloader;
    private volatile ApkDownloader httpsDownloader;
    private final ExecutorService executor;

    public ApkInstaller(Context context) {
        this(context, LauncherConfig.builder().build());
    }

    public ApkInstaller(Context context, LauncherConfig initialConfig) {
        this.appContext = context.getApplicationContext();
        this.userAgent = "RJSuperLauncher/" + BuildConfig.VERSION_NAME;
        updateConfig(initialConfig);
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "rj-apk-installer");
            t.setDaemon(true);
            return t;
        });
    }

    /** Live-reloads downloader byte limits, timeouts, and redirect caps when config changes. */
    public void updateConfig(LauncherConfig cfg) {
        this.lanDownloader = ApkDownloader.fromConfig(cfg, false, userAgent);
        this.httpsDownloader = ApkDownloader.fromConfig(cfg, true, userAgent);
    }

    public void installAsync(final String url, final String expectedSha256, final Runnable onDone) {
        runInstall(lanDownloader, url, expectedSha256, onDone);
    }

    public void installSelfUpdateAsync(final String url, final String expectedSha256, final Runnable onDone) {
        runInstall(httpsDownloader, url, expectedSha256, onDone);
    }

    private void runInstall(
            final ApkDownloader activeDownloader,
            final String url,
            final String expectedSha256,
            final Runnable onDone) {
        executor.execute(() -> {
            File downloaded = null;
            try {
                ApkDownloader.DownloadResult res =
                        activeDownloader.download(url, expectedSha256, appContext.getCacheDir());
                downloaded = res.file;
                AppLogger.info(TAG, "Downloaded APK bytes=" + res.sizeBytes + " sha256=" + res.sha256);
                commitPackageInstallerSession(downloaded, res.sizeBytes);
            } catch (Exception e) {
                AppLogger.error(TAG, "APK install pipeline failed", e);
            } finally {
                if (downloaded != null && downloaded.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    downloaded.delete();
                }
                if (onDone != null) {
                    onDone.run();
                }
            }
        });
    }

    public void requestUninstall(String packageName) {
        Intent intent = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + packageName));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        appContext.startActivity(intent);
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    private void commitPackageInstallerSession(File apkFile, long sizeBytes) throws IOException {
        PackageInstaller installer = appContext.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setSize(sizeBytes);

        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = null;
        try {
            session = installer.openSession(sessionId);
            try (FileInputStream in = new FileInputStream(apkFile);
                 OutputStream out = session.openWrite("rj_install.apk", 0, sizeBytes)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
            }

            // Explicit component intent for PackageInstaller callback (required for FLAG_MUTABLE safety on API 31+)
            Intent callbackIntent = new Intent(appContext, InstallResultReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pi = PendingIntent.getBroadcast(appContext, sessionId, callbackIntent, flags);
            session.commit(pi.getIntentSender());
        } catch (IOException | RuntimeException e) {
            if (session != null) {
                session.abandon();
            }
            throw e;
        } finally {
            if (session != null) {
                session.close();
            }
        }
    }
}
