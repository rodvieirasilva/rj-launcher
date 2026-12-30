package app.mibox.launcher.ui;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.AppEntry;
import app.mibox.launcher.R;
import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.domain.LauncherState;

/**
 * Long-press TV app context actions (Launch, Add/Remove Favorites, App Settings, Force Stop,
 * Hide, Uninstall) rendered through the fully themed {@link AppActionsOverlay}, plus Android TV
 * system settings intent helper.
 */
public final class AppActionsController {

    public interface LaunchCallback {
        void onLaunch(AppEntry entry);
    }

    private final Context context;
    private final ConfigStore configStore;
    private final TvToastOverlay toastOverlay;
    private final AppActionsOverlay overlay;

    public AppActionsController(
            Context context, FrameLayout root, float scale,
            ConfigStore configStore, TvToastOverlay toastOverlay, AppActionsOverlay.Host host) {
        this.context = context;
        this.configStore = configStore;
        this.toastOverlay = toastOverlay;
        this.overlay = new AppActionsOverlay(context, scale, host);
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public boolean isShowing() { return overlay.isShowing(); }
    public void dismiss() { overlay.dismiss(); }
    public void applyPalette(Palette palette) { overlay.applyPalette(palette); }

    public void showDialog(
            final AppEntry entry,
            final boolean isPinnedCard,
            final LauncherConfig currentConfig,
            final Palette palette,
            final LaunchCallback launchCallback) {
        if (entry == null || overlay == null) return;
        final boolean running = isPackageRunning(entry.pkg);
        List<AppActionsOverlay.ActionItem> items = new ArrayList<>();
        items.add(new AppActionsOverlay.ActionItem(
                context.getString(R.string.app_action_launch), false,
                () -> { if (launchCallback != null) launchCallback.onLaunch(entry); }));
        items.add(new AppActionsOverlay.ActionItem(
                context.getString(isPinnedCard ? R.string.app_action_unpin : R.string.app_action_pin), false,
                () -> runSafe(() -> {
                    LauncherState state = new LauncherState(currentConfig, configStore::save);
                    if (isPinnedCard) state.removePin(entry.pkg);
                    else state.addPin(entry.pkg, null);
                })));
        items.add(new AppActionsOverlay.ActionItem(
                context.getString(R.string.app_action_settings), false,
                () -> openAppSettings(entry.pkg)));
        items.add(new AppActionsOverlay.ActionItem(
                context.getString(running ? R.string.app_action_force_stop_running : R.string.app_action_force_stop),
                false, () -> forceStopApp(entry.pkg)));
        items.add(new AppActionsOverlay.ActionItem(
                context.getString(R.string.app_action_hide), false,
                () -> runSafe(() -> new LauncherState(currentConfig, configStore::save).toggleHidden(entry.pkg))));
        items.add(new AppActionsOverlay.ActionItem(
                context.getString(R.string.app_action_uninstall), true,
                () -> requestUninstall(entry.pkg)));
        items.add(new AppActionsOverlay.ActionItem(
                context.getString(R.string.app_action_cancel), false, null));

        overlay.show(entry.label, entry.pkg, items, palette);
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

    private void runSafe(Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            Toast.makeText(context, e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void requestUninstall(String packageName) {
        Intent del = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + packageName));
        del.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(del);
        } catch (Exception e) {
            Toast.makeText(context, e.getMessage(), Toast.LENGTH_SHORT).show();
        }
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
