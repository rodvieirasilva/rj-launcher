package app.mibox.launcher.server;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.LauncherController;

/**
 * Android platform adapter encapsulating {@link PackageManager} app discovery, launching,
 * version lookups, and APK asset text reading for {@link SuperLauncherService}.
 */
final class AndroidAppBridge {

    private final Context context;

    AndroidAppBridge(Context context) {
        this.context = context.getApplicationContext();
    }

    List<AppSummary> listApps(LauncherConfig cfg) {
        PackageManager pm = context.getPackageManager();
        LinkedHashMap<String, ResolveInfo> leanbackMap = new LinkedHashMap<>();
        LinkedHashMap<String, ResolveInfo> allMap = new LinkedHashMap<>();
        collectCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, leanbackMap);
        allMap.putAll(leanbackMap);
        collectCategory(pm, Intent.CATEGORY_LAUNCHER, allMap);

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

    LauncherController.ActionResult launchApp(String packageName, String activityName) {
        PackageManager pm = context.getPackageManager();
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
            return LauncherController.ActionResult.error(404, "Launchable activity not found for " + packageName);
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            context.startActivity(launchIntent);
            return LauncherController.ActionResult.ok("Launched " + packageName);
        } catch (Exception e) {
            return LauncherController.ActionResult.error(500, "Failed to launch " + packageName + ": " + e.getMessage());
        }
    }

    String resolveInstalledVersion(String packageName) {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(packageName, 0);
            return pi.versionName != null ? pi.versionName : "";
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    int countLaunchableApps() {
        PackageManager pm = context.getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        collectCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, map);
        collectCategory(pm, Intent.CATEGORY_LAUNCHER, map);
        return map.size();
    }

    String readAssetText(String assetPath) {
        try (InputStream in = context.getAssets().open(assetPath);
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

    private void collectCategory(PackageManager pm, String category, LinkedHashMap<String, ResolveInfo> out) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        for (ResolveInfo ri : list) {
            String p = ri.activityInfo.packageName;
            if (p.equals(context.getPackageName())) continue;
            if (!out.containsKey(p)) out.put(p, ri);
        }
    }
}
