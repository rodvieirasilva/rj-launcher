package app.mibox.launcher.installer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

import app.mibox.launcher.core.AppLogger;

/**
 * Receives Android PackageInstaller session commit callbacks.
 * On non-rooted Android 9 TV, STATUS_PENDING_USER_ACTION launches the system confirmation prompt.
 */
public final class InstallResultReceiver extends BroadcastReceiver {

    private static final String TAG = "InstallResultReceiver";
    private static volatile String lastStatusMessage = "idle";

    public static String getLastStatusMessage() {
        return lastStatusMessage;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);

        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION: {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                lastStatusMessage = "pending_user_confirmation" + (pkg != null ? ":" + pkg : "");
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        context.startActivity(confirm);
                    } catch (Exception e) {
                        AppLogger.error(TAG, "Failed to launch install confirmation prompt", e);
                    }
                }
                break;
            }
            case PackageInstaller.STATUS_SUCCESS:
                lastStatusMessage = "success" + (pkg != null ? ":" + pkg : "");
                AppLogger.info(TAG, "APK install succeeded pkg=" + pkg);
                break;
            default:
                lastStatusMessage = "failed(" + status + "):" + (msg != null ? msg : "unknown");
                AppLogger.warn(TAG, "APK install failed status=" + status + " msg=" + msg);
                break;
        }
    }
}
