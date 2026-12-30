package app.mibox.launcher.ui;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.AppEntry;
import app.mibox.launcher.R;
import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.domain.LauncherState;

/**
 * Long-press TV app context menu (Launch, Add/Remove Favorites, App Settings, Force Stop,
 * Hide, Uninstall) and Android TV system settings intent helper.
 */
public final class AppActionsController {

    public interface LaunchCallback {
        void onLaunch(AppEntry entry);
    }

    private final Context context;
    private final ConfigStore configStore;
    private final TvToastOverlay toastOverlay;

    public AppActionsController(Context context, ConfigStore configStore, TvToastOverlay toastOverlay) {
        this.context = context;
        this.configStore = configStore;
        this.toastOverlay = toastOverlay;
    }

    public void showDialog(
            final AppEntry entry,
            final boolean isPinnedCard,
            final LauncherConfig currentConfig,
            final LaunchCallback launchCallback) {
        if (entry == null) return;
        final boolean running = isPackageRunning(entry.pkg);
        final List<String> actions = new ArrayList<>();
        actions.add(context.getString(R.string.app_action_launch));
        actions.add(context.getString(isPinnedCard ? R.string.app_action_unpin : R.string.app_action_pin));
        actions.add(context.getString(R.string.app_action_settings));
        actions.add(context.getString(running ? R.string.app_action_force_stop_running : R.string.app_action_force_stop));
        actions.add(context.getString(R.string.app_action_hide));
        actions.add(context.getString(R.string.app_action_uninstall));
        actions.add(context.getString(R.string.app_action_cancel));

        new AlertDialog.Builder(context)
                .setTitle(entry.label)
                .setItems(actions.toArray(new String[0]), (dialog, which) -> {
                    LauncherState state = new LauncherState(currentConfig, configStore::save);
                    try {
                        if (which == 0 && launchCallback != null) {
                            launchCallback.onLaunch(entry);
                        } else if (which == 1) {
                            if (isPinnedCard) state.removePin(entry.pkg);
                            else state.addPin(entry.pkg, null);
                        } else if (which == 2) {
                            openAppSettings(entry.pkg);
                        } else if (which == 3) {
                            forceStopApp(entry.pkg);
                        } else if (which == 4) {
                            state.toggleHidden(entry.pkg);
                        } else if (which == 5) {
                            Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + entry.pkg));
                            del.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            context.startActivity(del);
                        }
                    } catch (Exception e) {
                        Toast.makeText(context, e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    public void openSystemSettings() {
        Intent[] attempts = {
                new Intent(Settings.ACTION_SETTINGS),
                new Intent().setComponent(new ComponentName(
                        "com.android.tv.settings", "com.android.tv.settings.MainSettings")),
        };
        for (Intent i : attempts) {
            try {
                context.startActivity(i);
                return;
            } catch (Exception ignored) {
                // try next
            }
        }
        Toast.makeText(context, R.string.settings_failed, Toast.LENGTH_SHORT).show();
    }

    private boolean isPackageRunning(String packageName) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs == null) return false;
            for (ActivityManager.RunningAppProcessInfo info : procs) {
                if (info.pkgList != null) {
                    for (String p : info.pkgList) {
                        if (packageName.equals(p)) return true;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // restricted on newer API levels
        }
        return false;
    }

    private void openAppSettings(String packageName) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(context, R.string.settings_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void forceStopApp(String packageName) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) am.killBackgroundProcesses(packageName);
        } catch (RuntimeException ignored) {
            // best effort
        }
        if (toastOverlay != null) {
            toastOverlay.show(context.getString(R.string.app_action_force_stop),
                    context.getString(R.string.app_force_stop_hint), 3500);
        }
        openAppSettings(packageName);
    }
}
