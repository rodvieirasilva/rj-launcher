package app.mibox.launcher.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;

import app.mibox.launcher.AppEntry;
import app.mibox.launcher.Pins;
import app.mibox.launcher.R;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AnalyticsEvents;

/**
 * Loads launchable Android TV + mobile apps, resolves featured pins vs All Apps grid,
 * computes change signatures to skip redundant redraws, and handles app launching.
 */
public final class HomeAppCatalog {

    public static final String SPLASH_DEMO = "app.mibox.launcher.splash.demo";

    public final List<Pins.Pin> activePins = new ArrayList<>();
    public final List<AppEntry> pinned = new ArrayList<>();
    public final List<AppEntry> others = new ArrayList<>();

    private final Context ctx;
    private String signature = "";

    public HomeAppCatalog(Context context) {
        this.ctx = context;
    }

    /** Refreshes catalog from PackageManager; returns true if the UI shelves should rebuild. */
    public boolean reload(LauncherConfig cfg, Palette palette, boolean force) {
        PackageManager pm = ctx.getPackageManager();
        LinkedHashMap<String, ResolveInfo> map = new LinkedHashMap<>();
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, map);
        collect(pm, Intent.CATEGORY_LAUNCHER, map);

        List<AppEntry> all = new ArrayList<>();
        for (ResolveInfo ri : map.values()) {
            String label = String.valueOf(ri.loadLabel(pm));
            String pkg = ri.activityInfo.packageName;
            all.add(new AppEntry(label, pkg, new ComponentName(pkg, ri.activityInfo.name), ri));
        }
        Collections.sort(all, (a, b) -> a.label.compareToIgnoreCase(b.label));

        if (palette.showSplashDemoTile) {
            ResolveInfo self = pm.resolveActivity(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                    .setPackage(ctx.getPackageName()), 0);
            if (self != null) {
                String label = !palette.splashTitle.isEmpty()
                        ? palette.splashTitle + " Splash"
                        : ctx.getString(R.string.splash_preview_tile);
                all.add(new AppEntry(label, SPLASH_DEMO, new ComponentName(SPLASH_DEMO, self.activityInfo.name), self));
            }
        }

        List<Pins.Pin> resolvedPins = new ArrayList<>();
        List<AppEntry> resolvedEntries = new ArrayList<>();
        if (cfg.pinnedPackages.isEmpty()) {
            for (Pins.Pin p : Pins.ALL) {
                resolvedPins.add(p);
                resolvedEntries.add(Pins.match(p, all));
            }
        } else {
            for (String pkg : cfg.pinnedPackages) {
                Pins.Pin p = Pins.forPackage(pkg);
                resolvedPins.add(p);
                resolvedEntries.add(Pins.match(p, all));
            }
        }

        List<AppEntry> rest = new ArrayList<>();
        for (AppEntry e : all) {
            if (cfg.hiddenPackages.contains(e.pkg)) continue;
            boolean isPinned = false;
            for (AppEntry p : resolvedEntries) {
                if (p == e) isPinned = true;
            }
            if (!isPinned && rest.size() < cfg.maxApps) rest.add(e);
        }

        StringBuilder sig = new StringBuilder().append(cfg.theme).append('|');
        for (int i = 0; i < resolvedPins.size(); i++) {
            AppEntry p = resolvedEntries.get(i);
            sig.append(resolvedPins.get(i).label).append('=')
                    .append(p == null ? "-" : p.component.flattenToString()).append('|');
        }
        for (AppEntry e : rest) sig.append(e.component.flattenToString()).append('|');
        if (!force && sig.toString().equals(signature)) return false;
        signature = sig.toString();

        activePins.clear();
        activePins.addAll(resolvedPins);
        pinned.clear();
        pinned.addAll(resolvedEntries);
        others.clear();
        others.addAll(rest);
        return true;
    }

    public void launch(AppEntry e, Runnable onSplashDemo) {
        if (e == null) {
            Toast.makeText(ctx, R.string.not_installed, Toast.LENGTH_SHORT).show();
            return;
        }
        if (SPLASH_DEMO.equals(e.pkg)) {
            if (onSplashDemo != null) onSplashDemo.run();
            return;
        }
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(e.component);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            ctx.startActivity(i);
            AnalyticsEvents.trackAppLaunch(e.pkg, "ui", true, 200);
        } catch (Exception ex) {
            AnalyticsEvents.trackAppLaunch(e.pkg, "ui", false, 500);
            Toast.makeText(ctx, R.string.launch_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void collect(PackageManager pm, String category, LinkedHashMap<String, ResolveInfo> out) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        for (ResolveInfo ri : list) {
            String p = ri.activityInfo.packageName;
            if (!p.equals(ctx.getPackageName()) && !out.containsKey(p)) out.put(p, ri);
        }
    }
}
