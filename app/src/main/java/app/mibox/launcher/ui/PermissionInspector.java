package app.mibox.launcher.ui;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.R;
import app.mibox.launcher.domain.PermissionStatus;
import app.mibox.launcher.theme.ThemeRegistry;

/**
 * Inspects Android runtime/special permissions & TV launcher capabilities and opens real,
 * non-stub Android TV Settings screens (skipping Android TV's {@code frameworkpackagestubs}
 * no-op stubs) so users can grant missing permissions reliably with the remote.
 */
public final class PermissionInspector {

    private static final int REQ_NOTIFICATIONS = 4101;
    private static final String TV_SETTINGS_PKG = "com.android.tv.settings";

    private PermissionInspector() {}

    public static PermissionStatus inspect(Context ctx, ThemeRegistry themeRegistry) {
        Context app = ctx.getApplicationContext();
        List<PermissionStatus.Item> items = new ArrayList<>();

        items.add(new PermissionStatus.Item(
                PermissionStatus.ID_INSTALL_UNKNOWN_APPS,
                app.getString(R.string.perm_install_apps_title),
                app.getString(R.string.perm_install_apps_desc),
                canRequestPackageInstalls(app),
                true,
                "Settings -> Apps -> Special app access -> Install unknown apps"));

        items.add(new PermissionStatus.Item(
                PermissionStatus.ID_DEFAULT_HOME,
                app.getString(R.string.perm_default_home_title),
                app.getString(R.string.perm_default_home_desc),
                isDefaultHomeLauncher(app),
                true,
                "Settings -> Apps -> Default apps -> Home app"));

        items.add(new PermissionStatus.Item(
                PermissionStatus.ID_BATTERY_OPTIMIZATION,
                app.getString(R.string.perm_battery_title),
                app.getString(R.string.perm_battery_desc),
                isIgnoringBatteryOptimizations(app),
                false,
                "Settings -> Apps -> Special app access -> Energy optimization"));

        items.add(new PermissionStatus.Item(
                PermissionStatus.ID_NOTIFICATIONS,
                app.getString(R.string.perm_notifications_title),
                app.getString(R.string.perm_notifications_desc),
                areNotificationsGranted(app),
                false,
                "Settings -> Apps -> RJ Super Launcher -> Notifications"));

        items.add(new PermissionStatus.Item(
                PermissionStatus.ID_THEMES_STORAGE,
                app.getString(R.string.perm_themes_storage_title),
                app.getString(R.string.perm_themes_storage_desc),
                isThemesStorageWritable(themeRegistry),
                true,
                "App-private external storage themes/ directory"));

        items.add(new PermissionStatus.Item(
                PermissionStatus.ID_NETWORK_ACCESS,
                app.getString(R.string.perm_network_title),
                app.getString(R.string.perm_network_desc),
                hasNetworkPermissions(app),
                true,
                "Manifest INTERNET & ACCESS_NETWORK_STATE"));

        return new PermissionStatus(items);
    }

    public static boolean openPermissionSettings(Context ctx, String permissionId) {
        String pkg = ctx.getPackageName();
        Uri pkgUri = Uri.parse("package:" + pkg);

        if (PermissionStatus.ID_INSTALL_UNKNOWN_APPS.equals(permissionId)) {
            if (Build.VERSION.SDK_INT >= 26) {
                if (tryStartReal(ctx, new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri))) return true;
                if (tryStartReal(ctx, new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))) return true;
            }
            if (tryTvSettingsActivity(ctx, "com.android.tv.settings.device.apps.specialaccess.SpecialAccessActivity")) return true;
            if (tryStartReal(ctx, new Intent(Settings.ACTION_SECURITY_SETTINGS))) return true;
            return tryAppDetailsFallback(ctx, pkgUri);
        }
        if (PermissionStatus.ID_DEFAULT_HOME.equals(permissionId)) {
            if (tryStartReal(ctx, new Intent(Settings.ACTION_HOME_SETTINGS))) return true;
            if (Build.VERSION.SDK_INT >= 24
                    && tryStartReal(ctx, new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))) {
                return true;
            }
            return tryAppDetailsFallback(ctx, pkgUri);
        }
        if (PermissionStatus.ID_BATTERY_OPTIMIZATION.equals(permissionId)) {
            if (Build.VERSION.SDK_INT >= 23
                    && tryStartReal(ctx, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
                return true;
            }
            if (tryTvSettingsActivity(ctx, "com.android.tv.settings.device.apps.specialaccess.SpecialAccessActivity")) return true;
            return tryAppDetailsFallback(ctx, pkgUri);
        }
        if (PermissionStatus.ID_NOTIFICATIONS.equals(permissionId)) {
            if (ctx instanceof Activity && Build.VERSION.SDK_INT >= 33
                    && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                ((Activity) ctx).requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
                return true;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                Intent ni = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
                if (tryStartReal(ctx, ni)) return true;
            }
            return tryAppDetailsFallback(ctx, pkgUri);
        }
        return tryAppDetailsFallback(ctx, pkgUri);
    }

    public static boolean openAppDetails(Context ctx) {
        return tryAppDetailsFallback(ctx, Uri.parse("package:" + ctx.getPackageName()));
    }

    private static boolean tryAppDetailsFallback(Context ctx, Uri pkgUri) {
        return tryStartReal(ctx, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
                || tryStartReal(ctx, new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
                || tryStartReal(ctx, new Intent(Settings.ACTION_SETTINGS))
                || tryTvSettingsActivity(ctx, "com.android.tv.settings.MainSettings");
    }

    private static boolean tryTvSettingsActivity(Context ctx, String className) {
        return tryStartReal(ctx, new Intent().setComponent(new ComponentName(TV_SETTINGS_PKG, className)));
    }

    /**
     * Resolves the intent first and rejects Android TV's {@code frameworkpackagestubs} no-op stubs
     * so we reliably fall through to a real Settings screen instead of silently doing nothing.
     */
    private static boolean tryStartReal(Context ctx, Intent intent) {
        try {
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri == null || ri.activityInfo == null || !ri.activityInfo.exported) return false;
            String targetPkg = ri.activityInfo.packageName != null ? ri.activityInfo.packageName : "";
            String targetCls = ri.activityInfo.name != null ? ri.activityInfo.name : "";
            if (targetPkg.contains("packagestubs") || targetCls.contains("Stub")) return false;
            if (!(ctx instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private static boolean canRequestPackageInstalls(Context ctx) {
        return Build.VERSION.SDK_INT < 26 || ctx.getPackageManager().canRequestPackageInstalls();
    }

    private static boolean isDefaultHomeLauncher(Context ctx) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = ctx.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && ctx.getPackageName().equals(ri.activityInfo.packageName);
    }

    private static boolean isIgnoringBatteryOptimizations(Context ctx) {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
    }

    private static boolean areNotificationsGranted(Context ctx) {
        if (Build.VERSION.SDK_INT >= 33
                && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 24) {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm == null || nm.areNotificationsEnabled();
        }
        return true;
    }

    private static boolean isThemesStorageWritable(ThemeRegistry registry) {
        if (registry == null) return false;
        for (File dir : registry.getThemeDirs()) {
            if (dir != null && (dir.exists() || dir.mkdirs()) && dir.canWrite()) return true;
        }
        return false;
    }

    private static boolean hasNetworkPermissions(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        String pkg = ctx.getPackageName();
        return pm.checkPermission(Manifest.permission.INTERNET, pkg) == PackageManager.PERMISSION_GRANTED
                && pm.checkPermission(Manifest.permission.ACCESS_NETWORK_STATE, pkg)
                        == PackageManager.PERMISSION_GRANTED;
    }
}
