package app.mibox.launcher;

import android.animation.ArgbEvaluator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;

import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.server.SuperLauncherService;
import app.mibox.launcher.splash.SplashPlugin;
import app.mibox.launcher.splash.SplashPluginLoader;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeStore;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.ui.Glyph;
import app.mibox.launcher.ui.Palette;
import app.mibox.launcher.ui.RibbonBackdrop;
import app.mibox.launcher.ui.SuperSettingsOverlay;
import app.mibox.launcher.ui.TvToastOverlay;

/**
 * RJ Super Launcher home screen: left rail (Home / Apps / Super Launcher),
 * hero banner mirroring the focused featured app, dynamic Featured shelf,
 * All Apps grid, live TV toast overlay, and D-pad Super Launcher settings modal.
 */
public class MainActivity extends Activity implements SuperLauncherService.UiBridge {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final PathInterpolator OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    private static final PathInterpolator STD = new PathInterpolator(0.2f, 0.8f, 0.2f, 1f);
    private static final PathInterpolator INOUT = new PathInterpolator(0.87f, 0f, 0.13f, 1f);
    private static final PathInterpolator POP = new PathInterpolator(0.34f, 1.56f, 0.64f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(0.4f, 0f, 1f, 1f);

    private static final String SPLASH_DEMO = "app.mibox.launcher.splash.demo";

    private float s = 1f;
    private float u = 1f;
    private Palette palette = Palette.NAVY;

    private ConfigStore configStore;
    private ThemeRegistry themeRegistry;
    private LauncherConfig currentConfig;
    private BuildMetadata buildMetadata;

    // views
    private FrameLayout root;
    private RibbonBackdrop backdrop;
    private FrameLayout page;
    private FrameLayout railHome;
    private FrameLayout railApps;
    private FrameLayout railSuper;
    private FrameLayout gearBtn;
    private Glyph railHomeGlyph;
    private Glyph railAppsGlyph;
    private Glyph railSuperGlyph;
    private Glyph gearGlyph;
    private View railBox;
    private View railEdge;
    private final List<View> railRings = new ArrayList<>();
    private LinearLayout headerBox;
    private FrameLayout brandMark;
    private LinearLayout brandRow;
    private Typeface monoFace;
    private TextClock headerClock;
    private TvToastOverlay toastOverlay;
    private SuperSettingsOverlay settingsOverlay;

    private TextView heroTitle;
    private FrameLayout art;
    private ImageView artImg;
    private FrameLayout artIconBox;
    private ImageView artIcon;
    private TextView artMono;
    private Glyph artGlyph;
    private View artWash;
    private View[] heroViews;

    private ShelfLayout shelf1;
    private ShelfLayout shelf2;
    private TextView label2;
    private TextView count2;
    private final RingState ring1 = new RingState();
    private final RingState ring2 = new RingState();
    private final List<Card> featured = new ArrayList<>();
    private final List<Card> appCards = new ArrayList<>();

    // data
    private final List<Pins.Pin> activePins = new ArrayList<>();
    private final List<AppEntry> pinned = new ArrayList<>();
    private final List<AppEntry> others = new ArrayList<>();
    private String signature = "";

    // state
    private int curOffset = 0;
    private int lastFeatured = 0;
    private int lastApp = 0;
    private int heroIdx = -1;
    private boolean heroVisible = false;
    private int pendingHero = 0;
    private boolean coldStarting = false;
    private volatile boolean isResumed = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable heroRunnable = this::applyPendingHero;

    private final ConfigStore.Listener configListener = updated -> handler.post(() -> applyConfigLive(updated));
    private final ThemeRegistry.Listener themeListener = () -> handler.post(() -> applyConfigLive(configStore.get()));

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reload(false);
        }
    };

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .penaltyLog()
                    .build());
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build());
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        s = Math.min(dm.widthPixels / 1280f, dm.heightPixels / 720f);
        u = s / 1.5f;

        buildMetadata = new BuildMetadata(
                BuildConfig.VERSION_NAME,
                BuildConfig.VERSION_CODE,
                BuildConfig.GIT_SHA,
                BuildConfig.BUILD_TIME_UTC,
                BuildConfig.REPO_URL);
        configStore = ConfigStore.getInstance(this);
        themeRegistry = ThemeStore.getInstance(this);
        currentConfig = configStore.get();
        palette = Palette.fromTokens(themeRegistry.resolve(currentConfig.theme, currentConfig.parsedThemeOverrides()));

        SuperLauncherService.ensureStarted(this);

        buildUi();
        setContentView(root);
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(this::onFocusChanged);

        applyAppearance(currentConfig);
        reload(true);
        coldStart();
        if (currentConfig.splashEnabled
                && palette.splashEnabled
                && !ThemeTokens.SPLASH_NONE.equals(palette.splashStyle)
                && currentConfig.splashDurationMs > 0) {
            showSplash(currentConfig.splashDurationMs);
        }
    }

    private void showSplash(long durationMs) {
        if (activeSplash() != null) return;
        String title = !currentConfig.splashTitle.isEmpty() ? currentConfig.splashTitle : palette.splashTitle;
        String subtitle = !currentConfig.splashSubtitle.isEmpty()
                ? currentConfig.splashSubtitle : palette.splashSubtitle;
        File mediaFile = ThemeTokens.SPLASH_MEDIA.equals(palette.splashStyle)
                ? themeRegistry.resolveAssetFile(palette.splashMedia)
                : null;
        SplashPlugin plugin = null;
        if (ThemeTokens.SPLASH_PLUGIN.equals(palette.splashStyle) && currentConfig.allowLocalDexPlugins) {
            File dexFile = themeRegistry.resolveAssetFile(palette.splashPluginDex);
            plugin = SplashPluginLoader.load(
                    this, dexFile, palette.splashPluginClass, palette.splashPluginSha256,
                    true, currentConfig.maxPluginUploadBytes);
        }
        RjSplash splash = new RjSplash(this, palette, durationMs, title, subtitle, mediaFile, plugin,
                currentConfig.mediaMaxWidth, currentConfig.mediaMaxHeight);
        root.addView(splash, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private RjSplash activeSplash() {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof RjSplash) return (RjSplash) child;
        }
        return null;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        RjSplash splash = activeSplash();
        if (splash != null) {
            int code = event.getKeyCode();
            if (code != KeyEvent.KEYCODE_VOLUME_UP
                    && code != KeyEvent.KEYCODE_VOLUME_DOWN
                    && code != KeyEvent.KEYCODE_VOLUME_MUTE) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    splash.dismiss();
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onStart() {
        super.onStart();
        SuperLauncherService.attachUiBridge(this);
        configStore.addListener(configListener);
        themeRegistry.addListener(themeListener);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
        applyConfigLive(configStore.get());
    }

    @Override
    protected void onStop() {
        super.onStop();
        themeRegistry.removeListener(themeListener);
        configStore.removeListener(configListener);
        SuperLauncherService.detachUiBridge(this);
        try {
            unregisterReceiver(pkgReceiver);
        } catch (IllegalArgumentException ignored) {
            // not registered
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        if (!coldStarting && !settingsOverlay.isShowing() && getCurrentFocus() == null) {
            focusFeatured(lastFeatured);
        }
    }

    @Override
    protected void onPause() {
        isResumed = false;
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (settingsOverlay.isShowing()) {
            closeSuperSettings();
        }
        focusFeatured(0);
    }

    @Override
    public void onBackPressed() {
        if (settingsOverlay.isShowing()) {
            closeSuperSettings();
            return;
        }
        if (curOffset != 0) focusFeatured(lastFeatured);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            toggleSuperSettings();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_SETTINGS) {
            openSystemSettings();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ---------------------------------------------------------------- UiBridge

    @Override
    public void onShowTvNotification(final String title, final String message, final int durationMs) {
        handler.post(() -> toastOverlay.show(title, message, durationMs));
    }

    @Override
    public void onReturnHomeAndRefresh() {
        handler.post(() -> {
            if (settingsOverlay.isShowing()) closeSuperSettings();
            reload(true);
            focusFeatured(0);
        });
    }

    @Override
    public boolean isLauncherForeground() {
        return isResumed;
    }

    @Override
    public String getActiveScreenName() {
        if (!isResumed) return "background";
        if (settingsOverlay != null && settingsOverlay.isShowing()) return "super_settings";
        return curOffset == 0 ? "home" : "apps";
    }

    // ---------------------------------------------------------------- live config & settings

    private void applyConfigLive(LauncherConfig updated) {
        if (updated == null) return;
        currentConfig = updated;
        applyAppearance(updated);
        reload(true);
        if (settingsOverlay.isShowing()) {
            settingsOverlay.refresh(updated,
                    SuperLauncherService.getLiveTelemetryStatus(),
                    SuperLauncherService.getLiveUpdateStatus());
        }
    }

    private void applyAppearance(LauncherConfig cfg) {
        ThemeTokens resolved = themeRegistry.resolve(cfg.theme, cfg.parsedThemeOverrides());
        palette = Palette.fromTokens(resolved);
        root.setBackgroundColor(palette.bg);
        String effectiveWatermark = !cfg.watermarkText.isEmpty() ? cfg.watermarkText : palette.watermarkText;
        File backdropImageFile = themeRegistry.resolveAssetFile(palette.backdropImage);
        backdrop.applyStyle(palette, effectiveWatermark, backdropImageFile, cfg.mediaMaxWidth, cfg.mediaMaxHeight);
        toastOverlay.applyPalette(palette);

        if (railBox != null) {
            railBox.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{palette.railStart, palette.railEnd}));
        }
        if (railEdge != null) {
            railEdge.setBackgroundColor(palette.hair);
        }
        for (View rr : railRings) {
            rr.setBackground(makeRailRingDrawable());
        }
        renderHeaderBranding(cfg);
        if (headerClock != null) {
            headerClock.setTextColor(palette.ink);
            headerClock.setVisibility(cfg.showClock ? View.VISIBLE : View.GONE);
        }
        if (gearBtn != null) gearBtn.setBackground(gearBg(gearBtn.hasFocus()));
        if (gearGlyph != null) gearGlyph.setColor(palette.ink);
        if (heroTitle != null) heroTitle.setTextColor(palette.ink);
        if (art != null) {
            art.setForeground(rect(0x00000000, palette.heroRadiusDp, 1, palette.hair));
            roundClip(art, px(palette.heroRadiusDp));
        }
        if (label2 != null) {
            String effectiveAppsTitle = !cfg.appsTitle.isEmpty() ? cfg.appsTitle : palette.appsTitle;
            label2.setText(effectiveAppsTitle);
            label2.setTextColor(curOffset == 0 ? palette.muted : palette.ink);
        }
        if (count2 != null) count2.setTextColor(palette.muted);
        if (shelf1 != null) {
            shelf1.setScaleX(cfg.shelfScale);
            shelf1.setScaleY(cfg.shelfScale);
        }
        updateRailOn();
    }

    private void renderHeaderBranding(LauncherConfig cfg) {
        if (brandMark != null) {
            if (ThemeTokens.BADGE_NONE.equals(palette.brandBadgeIcon)) {
                brandMark.setVisibility(View.GONE);
            } else {
                brandMark.setVisibility(View.VISIBLE);
                GradientDrawable bm = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{palette.brandStart, palette.accent, palette.brandEnd});
                bm.setCornerRadius(px(7));
                brandMark.setBackground(bm);
                brandMark.removeAllViews();
                int glyphKind = ThemeTokens.BADGE_HEART.equals(palette.brandBadgeIcon) ? Glyph.HEART
                        : ThemeTokens.BADGE_GRID.equals(palette.brandBadgeIcon) ? Glyph.GRID
                        : Glyph.HOME;
                brandMark.addView(new Glyph(this, glyphKind, palette.badgeHeart),
                        new FrameLayout.LayoutParams(px(12), px(12), Gravity.CENTER));
            }
        }
        if (brandRow != null) {
            brandRow.removeAllViews();
            String effectiveTitle = !cfg.headerTitle.isEmpty() ? cfg.headerTitle : palette.headerTitle;
            if (effectiveTitle.isEmpty()) {
                brandRow.setVisibility(View.GONE);
            } else {
                brandRow.setVisibility(View.VISIBLE);
                brandRow.setContentDescription(effectiveTitle);
                int heartIdx = effectiveTitle.indexOf('♥');
                if (heartIdx >= 0) {
                    String left = effectiveTitle.substring(0, heartIdx);
                    String right = effectiveTitle.substring(heartIdx + 1);
                    if (!left.isEmpty()) {
                        TextView tvL = text(left, 20, palette.ink, false);
                        if (monoFace != null) tvL.setTypeface(monoFace);
                        brandRow.addView(tvL, new LinearLayout.LayoutParams(WRAP, WRAP));
                    }
                    Glyph heart = new Glyph(this, Glyph.HEART, palette.ring);
                    LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(px(11), px(11));
                    hlp.leftMargin = px(3);
                    hlp.rightMargin = px(3);
                    brandRow.addView(heart, hlp);
                    if (!right.isEmpty()) {
                        TextView tvR = text(right, 20, palette.ink, false);
                        if (monoFace != null) tvR.setTypeface(monoFace);
                        brandRow.addView(tvR, new LinearLayout.LayoutParams(WRAP, WRAP));
                    }
                } else {
                    TextView tv = text(effectiveTitle, 20, palette.ink, false);
                    if (monoFace != null) tv.setTypeface(monoFace);
                    brandRow.addView(tv, new LinearLayout.LayoutParams(WRAP, WRAP));
                }
            }
        }
    }

    private void toggleSuperSettings() {
        if (settingsOverlay.isShowing()) {
            closeSuperSettings();
        } else {
            openSuperSettings();
        }
    }

    private void openSuperSettings() {
        setBackgroundFocusBlocked(true);
        settingsOverlay.show(currentConfig,
                SuperLauncherService.getLiveTelemetryStatus(),
                SuperLauncherService.getLiveUpdateStatus());
    }

    private void closeSuperSettings() {
        settingsOverlay.hide();
        setBackgroundFocusBlocked(false);
        focusFeatured(lastFeatured);
    }

    private void setBackgroundFocusBlocked(boolean blocked) {
        int mode = blocked ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS;
        if (page != null) page.setDescendantFocusability(mode);
        if (headerBox != null) headerBox.setDescendantFocusability(mode);
        if (railHome != null) railHome.setFocusable(!blocked);
        if (railApps != null) railApps.setFocusable(!blocked);
        if (railSuper != null) railSuper.setFocusable(!blocked);
    }

    private void openSystemSettings() {
        Intent[] attempts = {
                new Intent(Settings.ACTION_SETTINGS),
                new Intent().setComponent(new ComponentName("com.android.tv.settings",
                        "com.android.tv.settings.MainSettings")),
        };
        for (Intent i : attempts) {
            try {
                startActivity(i);
                return;
            } catch (Exception ignored) {
                // try next
            }
        }
        Toast.makeText(this, R.string.settings_failed, Toast.LENGTH_SHORT).show();
    }

    private void showAppActionsDialog(final AppEntry entry, final boolean isPinnedCard) {
        if (entry == null || SPLASH_DEMO.equals(entry.pkg)) return;
        final boolean running = isPackageRunning(entry.pkg);
        final List<String> actions = new ArrayList<>();
        actions.add(getString(R.string.app_action_launch));
        actions.add(getString(isPinnedCard ? R.string.app_action_unpin : R.string.app_action_pin));
        actions.add(getString(R.string.app_action_settings));
        actions.add(getString(running ? R.string.app_action_force_stop_running : R.string.app_action_force_stop));
        actions.add(getString(R.string.app_action_hide));
        actions.add(getString(R.string.app_action_uninstall));
        actions.add(getString(R.string.app_action_cancel));

        new AlertDialog.Builder(this)
                .setTitle(entry.label)
                .setItems(actions.toArray(new String[0]), (dialog, which) -> {
                    LauncherState state = new LauncherState(currentConfig, configStore::save);
                    try {
                        if (which == 0) {
                            launch(entry);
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
                            startActivity(del);
                        }
                    } catch (Exception e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private boolean isPackageRunning(String packageName) {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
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
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, R.string.settings_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void forceStopApp(String packageName) {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                am.killBackgroundProcesses(packageName);
            }
        } catch (RuntimeException ignored) {
            // best effort
        }
        toastOverlay.show(getString(R.string.app_action_force_stop),
                getString(R.string.app_force_stop_hint), 3500);
        openAppSettings(packageName);
    }

    // ---------------------------------------------------------------- data

    private void reload(boolean force) {
        PackageManager pm = getPackageManager();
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
                    .setPackage(getPackageName()), 0);
            if (self != null) {
                String splashDemoLabel = !palette.splashTitle.isEmpty()
                        ? palette.splashTitle + " Splash"
                        : getString(R.string.splash_preview_tile);
                all.add(new AppEntry(splashDemoLabel, SPLASH_DEMO,
                        new ComponentName(SPLASH_DEMO, self.activityInfo.name), self));
            }
        }

        List<String> pinPkgs = currentConfig.pinnedPackages;
        List<Pins.Pin> resolvedPins = new ArrayList<>();
        List<AppEntry> resolvedEntries = new ArrayList<>();
        if (pinPkgs.isEmpty()) {
            for (Pins.Pin p : Pins.ALL) {
                resolvedPins.add(p);
                resolvedEntries.add(Pins.match(p, all));
            }
        } else {
            for (String pkg : pinPkgs) {
                Pins.Pin p = Pins.forPackage(pkg);
                resolvedPins.add(p);
                resolvedEntries.add(Pins.match(p, all));
            }
        }

        List<AppEntry> rest = new ArrayList<>();
        for (AppEntry e : all) {
            if (currentConfig.hiddenPackages.contains(e.pkg)) continue;
            boolean isPinned = false;
            for (AppEntry p : resolvedEntries) {
                if (p == e) isPinned = true;
            }
            if (!isPinned && rest.size() < currentConfig.maxApps) rest.add(e);
        }

        StringBuilder sig = new StringBuilder();
        sig.append(currentConfig.theme).append('|');
        for (int i = 0; i < resolvedPins.size(); i++) {
            AppEntry p = resolvedEntries.get(i);
            sig.append(resolvedPins.get(i).label).append('=')
                    .append(p == null ? "-" : p.component.flattenToString()).append('|');
        }
        for (AppEntry e : rest) sig.append(e.component.flattenToString()).append('|');
        if (!force && sig.toString().equals(signature)) return;
        signature = sig.toString();

        boolean focusWasInApps = false;
        View cf = getCurrentFocus();
        if (cf != null && cf.getTag() instanceof Card && ((Card) cf.getTag()).shelf == 2) focusWasInApps = true;

        activePins.clear();
        activePins.addAll(resolvedPins);
        pinned.clear();
        pinned.addAll(resolvedEntries);
        others.clear();
        others.addAll(rest);

        rebuildFeatured();
        rebuildApps();
        wireFocus();
        count2.setText(getString(R.string.shelf_all_count, others.size()));
        if (!featured.isEmpty()) {
            lastFeatured = Math.max(0, Math.min(lastFeatured, featured.size() - 1));
            bindHero(Math.max(0, Math.min(heroIdx < 0 ? 0 : heroIdx, featured.size() - 1)));
        }

        if (focusWasInApps && !appCards.isEmpty()) {
            final int idx = Math.min(lastApp, appCards.size() - 1);
            root.post(() -> appCards.get(idx).root.requestFocus());
        } else if (focusWasInApps) {
            root.post(() -> focusFeatured(lastFeatured));
        }
    }

    private void collect(PackageManager pm, String category, LinkedHashMap<String, ResolveInfo> out) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        for (ResolveInfo ri : list) {
            String p = ri.activityInfo.packageName;
            if (p.equals(getPackageName())) continue;
            if (!out.containsKey(p)) out.put(p, ri);
        }
    }

    private void launch(final AppEntry e) {
        if (e == null) {
            Toast.makeText(this, R.string.not_installed, Toast.LENGTH_SHORT).show();
            return;
        }
        if (SPLASH_DEMO.equals(e.pkg)) {
            showSplash(currentConfig.splashDurationMs > 0 ? currentConfig.splashDurationMs : 10000);
            return;
        }
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(e.component);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (Exception ex) {
            Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- UI construction

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(palette.bg);
        root.setClipChildren(false);
        backdrop = new RibbonBackdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(MATCH, MATCH));

        FrameLayout viewport = new FrameLayout(this);
        root.addView(viewport, new FrameLayout.LayoutParams(MATCH, MATCH));
        page = new FrameLayout(this);
        page.setClipChildren(false);
        page.setClipToPadding(false);
        viewport.addView(page, new FrameLayout.LayoutParams(MATCH, px(1410)));

        buildHero();

        shelf1 = new ShelfLayout(this);
        shelf1.setPivotX(0f);
        shelf1.setPivotY(0f);
        place(shelf1, 150, 448, px(5 * 216), px(113));

        label2 = label(R.string.shelf_all, 20, palette.muted, true, -0.02f);
        count2 = text("", 16, palette.muted, false);
        count2.setIncludeFontPadding(false);
        LinearLayout labelRow = new LinearLayout(this);
        labelRow.setGravity(Gravity.BOTTOM);
        labelRow.addView(label2, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        cntLp.leftMargin = px(12);
        count2.setPadding(0, 0, 0, px(2));
        labelRow.addView(count2, cntLp);
        place(labelRow, 150, 738, WRAP, WRAP);
        shelf2 = new ShelfLayout(this);
        place(shelf2, 150, 782, px(palette.cardColumns * 176), px(2 * 106));

        buildRail();
        buildHeader();

        toastOverlay = new TvToastOverlay(this, s);
        root.addView(toastOverlay, new FrameLayout.LayoutParams(MATCH, MATCH));

        settingsOverlay = new SuperSettingsOverlay(this, s, buildMetadata, themeRegistry,
                new SuperSettingsOverlay.Callbacks() {
            @Override
            public void onUpdateConfig(LauncherConfig updated) {
                configStore.save(updated);
            }

            @Override
            public void onPushTelemetryNow() {
                toastOverlay.show(getString(R.string.overlay_title),
                        getString(R.string.overlay_telemetry_pushed), 2500);
                SuperLauncherService.triggerManualPushAsync(() ->
                        handler.post(() -> {
                            if (settingsOverlay.isShowing()) {
                                settingsOverlay.refresh(currentConfig,
                                        SuperLauncherService.getLiveTelemetryStatus(),
                                        SuperLauncherService.getLiveUpdateStatus());
                            }
                        }));
            }

            @Override
            public void onCheckForUpdate() {
                toastOverlay.show(getString(R.string.overlay_title),
                        getString(R.string.overlay_update_checking), 2500);
                SuperLauncherService.triggerUpdateCheckAsync(() ->
                        handler.post(() -> {
                            if (settingsOverlay.isShowing()) {
                                settingsOverlay.refresh(currentConfig,
                                        SuperLauncherService.getLiveTelemetryStatus(),
                                        SuperLauncherService.getLiveUpdateStatus());
                            }
                        }));
            }

            @Override
            public void onInstallUpdate(boolean force) {
                toastOverlay.show(getString(R.string.overlay_title),
                        getString(R.string.overlay_update_installing), 4000);
                SuperLauncherService.triggerUpdateInstallAsync(force, () ->
                        handler.post(() -> {
                            if (settingsOverlay.isShowing()) {
                                settingsOverlay.refresh(currentConfig,
                                        SuperLauncherService.getLiveTelemetryStatus(),
                                        SuperLauncherService.getLiveUpdateStatus());
                            }
                        }));
            }

            @Override
            public void onReloadThemes() {
                int custom = themeRegistry.reloadFromDisk();
                toastOverlay.show(getString(R.string.overlay_title),
                        getString(R.string.overlay_themes_reloaded, themeRegistry.listThemes().size(), custom), 3000);
            }

            @Override
            public void onOpenSystemSettings() {
                closeSuperSettings();
                openSystemSettings();
            }

            @Override
            public void onClose() {
                closeSuperSettings();
            }
        });
        root.addView(settingsOverlay, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private void buildHero() {
        heroTitle = text("", 64, palette.ink, false);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setLetterSpacing(-0.04f);
        heroTitle.setIncludeFontPadding(false);
        heroTitle.setMaxWidth(px(590));
        heroTitle.setShadowLayer(px(12), 0, px(2), 0x80050A15);
        place(heroTitle, 150, 186, WRAP, WRAP);

        art = new FrameLayout(this);
        art.setBackground(rect(palette.raised, 16, 0, 0));
        art.setForeground(rect(0x00000000, 16, 1, palette.hair));
        roundClip(art, px(16));
        artWash = new View(this);
        art.addView(artWash, new FrameLayout.LayoutParams(MATCH, MATCH));
        artImg = new ImageView(this);
        artImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(artImg, new FrameLayout.LayoutParams(MATCH, MATCH));
        artIconBox = new FrameLayout(this);
        roundClip(artIconBox, Math.round(px(120) * 0.22f));
        artIcon = new ImageView(this);
        artIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artIconBox.addView(artIcon, new FrameLayout.LayoutParams(MATCH, MATCH));
        art.addView(artIconBox, new FrameLayout.LayoutParams(px(120), px(120), Gravity.CENTER));
        artMono = text("", 96, palette.ink, true);
        artMono.setGravity(Gravity.CENTER);
        art.addView(artMono, new FrameLayout.LayoutParams(MATCH, MATCH));
        artGlyph = new Glyph(this, Glyph.GRID, palette.onText);
        art.addView(artGlyph, new FrameLayout.LayoutParams(px(96), px(96), Gravity.CENTER));
        place(art, 770, 96, px(448), px(252));

        heroViews = new View[]{heroTitle, art};
    }

    private void buildRail() {
        railBox = new FrameLayout(this);
        root.addView(railBox, new FrameLayout.LayoutParams(px(104), MATCH));
        GradientDrawable rb = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{palette.railStart, palette.railEnd});
        railBox.setBackground(rb);
        railEdge = new View(this);
        railEdge.setBackgroundColor(palette.hair);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(1, MATCH);
        elp.leftMargin = px(104) - 1;
        root.addView(railEdge, elp);

        railHomeGlyph = new Glyph(this, Glyph.HOME, palette.muted);
        railAppsGlyph = new Glyph(this, Glyph.GRID, palette.muted);
        railSuperGlyph = new Glyph(this, Glyph.SLIDERS, palette.muted);
        railHome = railTile(railHomeGlyph, 148, R.string.rail_home);
        railApps = railTile(railAppsGlyph, 206, R.string.rail_apps);
        railSuper = railTile(railSuperGlyph, 264, R.string.rail_super);

        railHome.setOnClickListener(v -> focusFeatured(lastFeatured));
        railApps.setOnClickListener(v -> focusApp(lastApp));
        railSuper.setOnClickListener(v -> openSuperSettings());

        railHome.setOnKeyListener((v, k, e) -> railRight(k, e, true));
        railApps.setOnKeyListener((v, k, e) -> railRight(k, e, false));
        railSuper.setOnKeyListener((v, k, e) -> railRight(k, e, true));
        updateRailOn();
    }

    private boolean railRight(int keyCode, KeyEvent e, boolean toFeatured) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (toFeatured) focusFeatured(lastFeatured);
            else focusApp(lastApp);
            return true;
        }
        return false;
    }

    private FrameLayout railTile(Glyph glyph, float topDp, int desc) {
        FrameLayout t = new FrameLayout(this);
        t.setFocusable(true);
        t.setClickable(true);
        t.setId(View.generateViewId());
        hoverFocus(t);
        t.setContentDescription(getString(desc));
        if (Build.VERSION.SDK_INT >= 26) t.setDefaultFocusHighlightEnabled(false);
        t.addView(glyph, new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(40), px(40));
        lp.leftMargin = px(40);
        lp.topMargin = px(topDp);
        root.addView(t, lp);

        final View rr = new View(this);
        rr.setBackground(makeRailRingDrawable());
        rr.setAlpha(0f);
        railRings.add(rr);
        int rs = Math.round(96 * u);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(rs, rs);
        rlp.leftMargin = lp.leftMargin + px(20) - rs / 2;
        rlp.topMargin = lp.topMargin + px(20) - rs / 2;
        root.addView(rr, rlp);

        t.setOnFocusChangeListener((v, has) -> {
            rr.animate().cancel();
            rr.animate().setStartDelay(0).alpha(has ? 1f : 0f).setDuration(has ? 160 : 120).start();
            v.animate().cancel();
            v.animate().setStartDelay(0).scaleX(has ? 1.10f : 1f).scaleY(has ? 1.10f : 1f)
                    .setDuration(160).setInterpolator(OUT).start();
            updateRailOn();
            if (has && v == railApps && !appCards.isEmpty()) {
                scrollTo(clampOffset(px(690)));
                hideHero();
            } else if (has && v == railHome) {
                scrollTo(0);
                showHero(lastFeatured);
            }
        });
        return t;
    }

    private LayerDrawable makeRailRingDrawable() {
        int accRgb = palette.accent & 0x00FFFFFF;
        GradientDrawable r0 = ringLayer(12, 0x26000000 | accRgb, 33);
        GradientDrawable r1 = ringLayer(10, 0x4D000000 | accRgb, 27);
        GradientDrawable r2 = ringLayer(4, palette.ring, 21);
        GradientDrawable r3 = ringLayer(1, 0x66000000 | (palette.onText & 0x00FFFFFF), 17);
        LayerDrawable rd = new LayerDrawable(new Drawable[]{r0, r1, r2, r3});
        rd.setLayerInset(1, Math.round(6 * u), Math.round(6 * u), Math.round(6 * u), Math.round(6 * u));
        rd.setLayerInset(2, Math.round(12 * u), Math.round(12 * u), Math.round(12 * u), Math.round(12 * u));
        rd.setLayerInset(3, Math.round(16 * u), Math.round(16 * u), Math.round(16 * u), Math.round(16 * u));
        return rd;
    }

    private void updateRailOn() {
        if (railHome == null) return;
        styleRail(railHome, railHomeGlyph, curOffset == 0);
        styleRail(railApps, railAppsGlyph, curOffset != 0);
        styleRail(railSuper, railSuperGlyph, settingsOverlay != null && settingsOverlay.isShowing());
    }

    private void styleRail(FrameLayout tile, Glyph glyph, boolean on) {
        boolean focused = tile.hasFocus();
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(11));
        if (on) {
            d.setColor(palette.onFill);
            d.setStroke(1, palette.onEdge);
        } else {
            d.setColor(0x00000000);
        }
        tile.setBackground(d);
        glyph.setColor(on || focused ? palette.onText : palette.muted);
    }

    private GradientDrawable gearBg(boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(focused ? 0x33FFFFFF : palette.glass);
        d.setStroke(focused ? Math.max(2, Math.round(4 * u)) : 1, focused ? palette.ring : palette.hair);
        return d;
    }

    private void buildHeader() {
        headerBox = new LinearLayout(this);
        headerBox.setGravity(Gravity.CENTER_VERTICAL);

        brandMark = new FrameLayout(this);
        headerBox.addView(brandMark, new LinearLayout.LayoutParams(px(24), px(24)));

        monoFace = Typeface.createFromAsset(getAssets(), "fonts/JetBrainsMonoNerdFont-Regular.ttf");
        brandRow = new LinearLayout(this);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WRAP, WRAP);
        blp.leftMargin = px(8);
        headerBox.addView(brandRow, blp);
        renderHeaderBranding(currentConfig);

        headerClock = new TextClock(this);
        headerClock.setFormat12Hour("h:mm a");
        headerClock.setFormat24Hour("HH:mm");
        headerClock.setTextColor(palette.ink);
        headerClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(20));
        headerClock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        headerClock.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(WRAP, WRAP);
        clp.leftMargin = px(24);
        headerBox.addView(headerClock, clp);

        gearBtn = new FrameLayout(this);
        gearBtn.setId(View.generateViewId());
        hoverFocus(gearBtn);
        gearBtn.setFocusable(true);
        gearBtn.setClickable(true);
        gearBtn.setContentDescription(getString(R.string.settings));
        if (Build.VERSION.SDK_INT >= 26) gearBtn.setDefaultFocusHighlightEnabled(false);
        gearBtn.setBackground(gearBg(false));
        gearGlyph = new Glyph(this, Glyph.GEAR, palette.ink);
        gearBtn.addView(gearGlyph, new FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER));
        gearBtn.setOnClickListener(v -> openSystemSettings());
        gearBtn.setOnLongClickListener(v -> {
            openSuperSettings();
            return true;
        });
        gearBtn.setOnFocusChangeListener((v, has) -> {
            v.setBackground(gearBg(has));
            v.animate().cancel();
            v.animate().setStartDelay(0).scaleX(has ? 1.12f : 1f).scaleY(has ? 1.12f : 1f)
                    .setDuration(200).setInterpolator(OUT).start();
        });
        gearBtn.setOnKeyListener((v, k, e) -> {
            if (e.getAction() == KeyEvent.ACTION_DOWN && k == KeyEvent.KEYCODE_DPAD_DOWN && !featured.isEmpty()) {
                featured.get(Math.max(0, Math.min(featured.size() - 1, lastFeatured))).root.requestFocus();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(px(40), px(40));
        glp.leftMargin = px(20);
        headerBox.addView(gearBtn, glp);
        headerBox.setClipChildren(false);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.RIGHT);
        lp.rightMargin = px(62);
        lp.topMargin = px(28);
        root.addView(headerBox, lp);
    }

    // ---------------------------------------------------------------- cards

    private final class Card {
        final FrameLayout root;
        final View wash;
        final ImageView banner;
        final FrameLayout iconBox;
        final ImageView icon;
        final TextView mono;
        final Glyph glyph;
        final TextView label;
        final int w;
        final int h;
        final int shelf;
        final int idx;
        int x;
        int y;

        Card(int w, int h, float radiusDp, float iconDp, float labelDp, int shelf, int idx, boolean isOther) {
            this.w = w;
            this.h = h;
            this.shelf = shelf;
            this.idx = idx;
            root = new FrameLayout(MainActivity.this);
            root.setFocusable(true);
            root.setClickable(true);
            root.setLongClickable(true);
            root.setId(View.generateViewId());
            root.setTag(this);
            hoverFocus(root);
            if (Build.VERSION.SDK_INT >= 26) root.setDefaultFocusHighlightEnabled(false);
            root.setClipChildren(true);
            root.setBackground(rect(isOther ? palette.surface : palette.raised, radiusDp, 0, 0));
            root.setForeground(rect(0x00000000, radiusDp, 1, isOther ? 0x2EFFFFFF : palette.hair));
            roundClip(root, px(radiusDp));

            wash = new View(MainActivity.this);
            root.addView(wash, new FrameLayout.LayoutParams(MATCH, MATCH));
            banner = new ImageView(MainActivity.this);
            banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
            banner.setVisibility(View.GONE);
            root.addView(banner, new FrameLayout.LayoutParams(MATCH, MATCH));

            int iconPx = px(iconDp);
            iconBox = new FrameLayout(MainActivity.this);
            roundClip(iconBox, Math.round(iconPx * 0.22f));
            icon = new ImageView(MainActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconBox.addView(icon, new FrameLayout.LayoutParams(MATCH, MATCH));
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER_HORIZONTAL);
            ilp.topMargin = Math.round(h * 0.42f - iconPx / 2f);
            root.addView(iconBox, ilp);

            mono = text("", iconDp * 0.55f, palette.ink, true);
            mono.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER_HORIZONTAL);
            mlp.topMargin = ilp.topMargin;
            mono.setVisibility(View.GONE);
            root.addView(mono, mlp);

            glyph = new Glyph(MainActivity.this, Glyph.GRID, palette.onText);
            glyph.setVisibility(isOther ? View.VISIBLE : View.GONE);
            int gp = px(iconDp * 0.5f);
            FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(gp, gp, Gravity.CENTER_HORIZONTAL);
            glp.topMargin = Math.round(h * 0.42f - gp / 2f);
            root.addView(glyph, glp);

            View labelBg = new View(MainActivity.this);
            labelBg.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000 | (palette.cardGradientEnd & 0x00FFFFFF), palette.cardGradientEnd}));
            root.addView(labelBg, new FrameLayout.LayoutParams(MATCH, Math.round(h * 0.4f), Gravity.BOTTOM));
            label = text("", labelDp, palette.ink, false);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setIncludeFontPadding(false);
            label.setGravity(Gravity.LEFT);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
            llp.leftMargin = px(12);
            llp.rightMargin = px(12);
            llp.bottomMargin = px(9);
            root.addView(label, llp);
        }

        void bind(AppEntry e, Pins.Pin pin, boolean useBanner) {
            PackageManager pm = getPackageManager();
            banner.setVisibility(View.GONE);
            iconBox.setVisibility(View.GONE);
            mono.setVisibility(View.GONE);
            if (e == null) {
                label.setText(pin != null ? pin.label : "");
                label.setTextColor(palette.muted);
                root.setBackground(rect(pin != null ? pin.tint : palette.raised, 12, 0, 0));
                wash.setBackground(null);
                if (pin != null) {
                    mono.setText(pin.monogram);
                    mono.setVisibility(View.VISIBLE);
                }
                return;
            }
            label.setText(pin != null && Pins.presetForPackage(e.pkg) != null ? pin.label : e.label);
            label.setTextColor(palette.ink);
            Drawable b = useBanner ? loadBanner(e, pm) : null;
            if (b != null) {
                root.setBackground(rect(palette.raised, 12, 0, 0));
                wash.setBackground(null);
                banner.setImageDrawable(b);
                banner.setVisibility(View.VISIBLE);
                return;
            }
            Drawable ic = e.info.loadIcon(pm);
            int dom = dominantColor(ic, palette.accent);
            root.setBackground(rect(blend(dom, palette.raised, 0.22f), 12, 0, 0));
            wash.setBackground(radial(dom, 0.5f, 0.35f, w * 0.75f));
            icon.setImageDrawable(e.info.loadIcon(pm));
            iconBox.setVisibility(View.VISIBLE);
        }
    }

    private Drawable loadBanner(AppEntry e, PackageManager pm) {
        Drawable b = e.info.activityInfo.loadBanner(pm);
        if (b == null) b = e.info.activityInfo.applicationInfo.loadBanner(pm);
        return b;
    }

    private void rebuildFeatured() {
        shelf1.removeAllViews();
        featured.clear();
        int count = activePins.size();
        int cardW = count > 5 ? px(160) : px(200);
        int cardH = count > 5 ? px(96) : px(113);
        int stride = count > 5 ? px(174) : px(216);

        for (int i = 0; i < count; i++) {
            Card c = new Card(cardW, cardH, palette.cardRadiusDp, count > 5 ? 46 : 56, 14, 1, i, false);
            c.x = i * stride;
            c.bind(pinned.get(i), activePins.get(i), true);
            if (i == 0 && Build.VERSION.SDK_INT >= 26) c.root.setFocusedByDefault(true);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(c.w, c.h);
            lp.leftMargin = c.x;
            shelf1.addView(c.root, lp);
            final Card cc = c;
            c.root.setOnClickListener(v -> onCardClick(cc));
            c.root.setOnLongClickListener(v -> {
                if (cc.idx < pinned.size()) showAppActionsDialog(pinned.get(cc.idx), true);
                return true;
            });
            featured.add(c);
        }
        ring1.view = makeRing(cardW, cardH, ring1);
        ring1.visible = false;
        shelf1.addView(ring1.view, new FrameLayout.LayoutParams(ring1.w, ring1.h));
        ViewGroup.LayoutParams slp = shelf1.getLayoutParams();
        slp.width = Math.max(stride, count * stride);
        slp.height = cardH;
        shelf1.setLayoutParams(slp);
    }

    private void rebuildApps() {
        shelf2.removeAllViews();
        appCards.clear();
        int cols = palette.cardColumns;
        int n = others.size();
        int rows = (n + cols - 1) / cols;
        int cellW = Math.round(1056f / cols);
        int cardW = Math.max(116, cellW - 16);
        int cardH = Math.round(cardW * 0.5625f);
        int rowStride = cardH + 16;
        for (int i = 0; i < n; i++) {
            Card c = new Card(px(cardW), px(cardH), palette.cardRadiusDp, 44, 13, 2, i, false);
            c.x = (i % cols) * px(cellW);
            c.y = (i / cols) * px(rowStride);
            c.bind(others.get(i), null, false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(c.w, c.h);
            lp.leftMargin = c.x;
            lp.topMargin = c.y;
            shelf2.addView(c.root, lp);
            appCards.add(c);
            final Card cc = c;
            c.root.setOnClickListener(v -> onCardClick(cc));
            c.root.setOnLongClickListener(v -> {
                if (cc.idx < others.size()) showAppActionsDialog(others.get(cc.idx), false);
                return true;
            });
        }
        ring2.view = makeRing(px(cardW), px(cardH), ring2);
        ring2.visible = false;
        shelf2.addView(ring2.view, new FrameLayout.LayoutParams(ring2.w, ring2.h));
        ViewGroup.LayoutParams lp = shelf2.getLayoutParams();
        lp.width = px(cols * cellW);
        lp.height = px(Math.max(1, rows) * rowStride);
        shelf2.setLayoutParams(lp);
        page.getLayoutParams().height = px(Math.max(1410, 782 + Math.max(1, rows) * rowStride + 40));
        page.requestLayout();
    }

    private void onCardClick(final Card c) {
        if (c.shelf == 1 && c.idx < pinned.size()) {
            launch(pinned.get(c.idx));
        } else if (c.shelf == 2 && c.idx < others.size()) {
            launch(others.get(c.idx));
        }
    }

    // ---------------------------------------------------------------- focus wiring

    private void wireFocus() {
        int fn = featured.size();
        int n = appCards.size();
        for (int i = 0; i < fn; i++) {
            View v = featured.get(i).root;
            v.setNextFocusLeftId(i > 0 ? featured.get(i - 1).root.getId() : railHome.getId());
            v.setNextFocusRightId(i < fn - 1 ? featured.get(i + 1).root.getId() : v.getId());
            v.setNextFocusUpId(gearBtn.getId());
            v.setNextFocusDownId(n > 0 ? appCards.get(Math.min(i, n - 1)).root.getId() : v.getId());
        }
        int cols = palette.cardColumns;
        for (int i = 0; i < n; i++) {
            View v = appCards.get(i).root;
            int r = i / cols;
            int c = i % cols;
            v.setNextFocusLeftId(c > 0 ? appCards.get(i - 1).root.getId() : railApps.getId());
            v.setNextFocusRightId(c < cols - 1 && i + 1 < n ? appCards.get(i + 1).root.getId() : v.getId());
            v.setNextFocusUpId(r > 0 ? appCards.get(i - cols).root.getId()
                    : (fn > 0 ? featured.get(Math.min(c, fn - 1)).root.getId() : gearBtn.getId()));
            int down = i + cols < n ? i + cols : ((n - 1) / cols > r ? n - 1 : i);
            v.setNextFocusDownId(appCards.get(down).root.getId());
        }
        int firstFeaturedId = fn > 0 ? featured.get(0).root.getId() : gearBtn.getId();
        int activeFeaturedId = fn > 0 ? featured.get(Math.max(0, Math.min(fn - 1, lastFeatured))).root.getId() : gearBtn.getId();

        gearBtn.setNextFocusLeftId(gearBtn.getId());
        gearBtn.setNextFocusRightId(gearBtn.getId());
        gearBtn.setNextFocusUpId(gearBtn.getId());
        gearBtn.setNextFocusDownId(activeFeaturedId);
        railHome.setNextFocusLeftId(railHome.getId());
        railHome.setNextFocusUpId(gearBtn.getId());
        railHome.setNextFocusDownId(railApps.getId());
        railHome.setNextFocusRightId(firstFeaturedId);
        railApps.setNextFocusLeftId(railApps.getId());
        railApps.setNextFocusUpId(railHome.getId());
        railApps.setNextFocusDownId(railSuper.getId());
        railApps.setNextFocusRightId(n > 0 ? appCards.get(0).root.getId() : firstFeaturedId);
        railSuper.setNextFocusLeftId(railSuper.getId());
        railSuper.setNextFocusUpId(railApps.getId());
        railSuper.setNextFocusDownId(railSuper.getId());
        railSuper.setNextFocusRightId(firstFeaturedId);
    }

    private static void hoverFocus(View v) {
        v.setFocusableInTouchMode(true);
        v.setOnHoverListener((view, ev) -> {
            int a = ev.getActionMasked();
            if ((a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE) && !view.hasFocus()) {
                view.requestFocus();
            }
            return false;
        });
    }

    private void focusFeatured(final int i) {
        root.post(() -> {
            if (!featured.isEmpty()) {
                featured.get(Math.max(0, Math.min(featured.size() - 1, i))).root.requestFocus();
            }
        });
    }

    private void focusApp(final int i) {
        root.post(() -> {
            if (appCards.isEmpty()) {
                focusFeatured(lastFeatured);
            } else {
                appCards.get(Math.max(0, Math.min(appCards.size() - 1, i))).root.requestFocus();
            }
        });
    }

    private void onFocusChanged(View oldF, View newF) {
        if (oldF != null && oldF.getTag() instanceof Card) {
            oldF.animate().cancel();
            oldF.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(STD).start();
        }
        if (newF == null) return;
        if (newF.getTag() instanceof Card) {
            Card c = (Card) newF.getTag();
            if (!coldStarting) {
                newF.animate().cancel();
                newF.setAlpha(1f);
                newF.setTranslationY(0f);
            }
            newF.animate().setStartDelay(0).scaleX(palette.focusScale).scaleY(palette.focusScale).setDuration(260)
                    .setInterpolator(OUT).start();
            if (c.shelf == 1) {
                lastFeatured = c.idx;
                shelf1.setFocusedChild(shelf1.indexOfChild(newF));
                hideRing(ring2);
                showRing(ring1, c);
                scrollTo(0);
                showHero(c.idx);
            } else {
                lastApp = c.idx;
                shelf2.setFocusedChild(shelf2.indexOfChild(newF));
                hideRing(ring1);
                showRing(ring2, c);
                int row = c.idx / palette.cardColumns;
                scrollTo(clampOffset(row <= 4 ? px(690) : px(690 + (row - 4) * 106)));
                hideHero();
            }
        } else {
            hideRing(ring1);
            hideRing(ring2);
        }
    }

    // ---------------------------------------------------------------- ring

    private final class RingState {
        View view;
        boolean visible;
        int w;
        int h;
    }

    private View makeRing(int cardW, int cardH, RingState rs) {
        float outset = 8 * u;
        float pad = 12 * u;
        rs.w = Math.round(cardW * palette.focusScale + 2 * outset + 2 * pad);
        rs.h = Math.round(cardH * palette.focusScale + 2 * outset + 2 * pad);
        View v = new View(this);
        int accRgb = palette.accent & 0x00FFFFFF;
        GradientDrawable l0 = ringLayer(12, 0x26000000 | accRgb, 36);
        GradientDrawable l1 = ringLayer(10, 0x4D000000 | accRgb, 30);
        GradientDrawable l2 = ringLayer(4, palette.ring, 24);
        GradientDrawable l3 = ringLayer(1, 0x66CFE3FF, 20);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{l0, l1, l2, l3});
        ld.setLayerInset(1, Math.round(6 * u), Math.round(6 * u), Math.round(6 * u), Math.round(6 * u));
        ld.setLayerInset(2, Math.round(12 * u), Math.round(12 * u), Math.round(12 * u), Math.round(12 * u));
        ld.setLayerInset(3, Math.round(16 * u), Math.round(16 * u), Math.round(16 * u), Math.round(16 * u));
        v.setBackground(ld);
        v.setAlpha(0f);
        return v;
    }

    private GradientDrawable ringLayer(float stroke, int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x00000000);
        d.setCornerRadius(Math.round(radius * u));
        d.setStroke(Math.max(1, Math.round(stroke * u)), color);
        return d;
    }

    private void showRing(RingState rs, Card c) {
        View r = rs.view;
        if (r == null) return;
        float tx = c.x + c.w / 2f - rs.w / 2f;
        float ty = c.y + c.h / 2f - rs.h / 2f;
        r.animate().cancel();
        if (!rs.visible) {
            r.setTranslationX(tx);
            r.setTranslationY(ty);
            r.setScaleX(1.08f);
            r.setScaleY(1.08f);
            r.setAlpha(0f);
            r.animate().setStartDelay(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(POP).start();
            rs.visible = true;
        } else {
            r.animate().setStartDelay(0).alpha(1f).scaleX(1f).scaleY(1f).translationX(tx).translationY(ty)
                    .setDuration(300).setInterpolator(OUT).start();
        }
    }

    private void hideRing(RingState rs) {
        if (rs.view == null || !rs.visible) return;
        rs.visible = false;
        rs.view.animate().cancel();
        rs.view.animate().setStartDelay(0).alpha(0f).setDuration(150).setInterpolator(EXIT).start();
    }

    // ---------------------------------------------------------------- page scroll + hero

    private int clampOffset(int target) {
        int viewportH = root.getHeight() > 0 ? root.getHeight() : px(720);
        int maxOff = Math.max(0, page.getLayoutParams().height - viewportH);
        return Math.min(target, maxOff);
    }

    private void scrollTo(int offsetPx) {
        if (offsetPx == curOffset && (page.getTranslationY() == -offsetPx || offsetPx != 0)) {
            return;
        }
        boolean wasTop = curOffset == 0;
        curOffset = offsetPx;
        page.animate().cancel();
        page.animate().setStartDelay(0).translationY(-offsetPx).setDuration(coldStarting ? 0 : 480)
                .setInterpolator(INOUT).start();
        handler.postDelayed(() -> {
            updateRailOn();
            label2.setTextColor(curOffset == 0 ? palette.muted : palette.ink);
        }, 240);
        if (wasTop != (offsetPx == 0)) updateRailOn();
    }

    private void hideHero() {
        handler.removeCallbacks(heroRunnable);
        if (!heroVisible && heroViews[0].getAlpha() == 0f) return;
        heroVisible = false;
        for (View v : heroViews) {
            v.animate().cancel();
            v.animate().setStartDelay(0).alpha(0f).setDuration(180).setInterpolator(EXIT).start();
        }
    }

    private void showHero(int idx) {
        pendingHero = idx;
        handler.removeCallbacks(heroRunnable);
        if (heroVisible && heroIdx == idx) return;
        handler.postDelayed(heroRunnable, heroVisible ? 120 : 0);
    }

    private void applyPendingHero() {
        final int idx = pendingHero;
        if (!heroVisible) {
            bindHero(idx);
            heroVisible = true;
            heroIn(200);
            return;
        }
        for (int i = 0; i < heroViews.length; i++) {
            final View v = heroViews[i];
            v.animate().cancel();
            v.animate().setStartDelay(0).alpha(0f).translationY(-px(8)).setDuration(120).setInterpolator(EXIT)
                    .withEndAction(i == heroViews.length - 1 ? () -> {
                        bindHero(idx);
                        heroIn(0);
                    } : null).start();
        }
    }

    private void heroIn(int baseDelay) {
        for (int i = 0; i < heroViews.length; i++) {
            View v = heroViews[i];
            v.animate().cancel();
            v.setAlpha(0f);
            v.setTranslationY(px(12));
            v.animate().setStartDelay(baseDelay + i * 35).alpha(1f).translationY(0f)
                    .setDuration(300).setInterpolator(OUT).start();
        }
    }

    private void bindHero(int idx) {
        if (idx < 0 || idx >= activePins.size()) return;
        heroIdx = idx;
        PackageManager pm = getPackageManager();
        artImg.setVisibility(View.GONE);
        artIconBox.setVisibility(View.GONE);
        artMono.setVisibility(View.GONE);
        artGlyph.setVisibility(View.GONE);
        artWash.setBackground(null);

        Pins.Pin pin = activePins.get(idx);
        AppEntry e = pinned.get(idx);
        art.setForeground(rect(0x00000000, palette.heroRadiusDp, 1, palette.hair));
        heroTitle.setText(e != null && Pins.presetForPackage(e.pkg) == null ? e.label : pin.label);
        if (e == null) {
            art.setBackground(rect(pin.tint, palette.heroRadiusDp, 0, 0));
            artMono.setText(pin.monogram);
            artMono.setVisibility(View.VISIBLE);
            return;
        }
        Drawable b = loadBanner(e, pm);
        if (b != null) {
            art.setBackground(rect(palette.raised, palette.heroRadiusDp, 0, 0));
            artImg.setImageDrawable(b);
            artImg.setVisibility(View.VISIBLE);
        } else {
            int dom = dominantColor(e.info.loadIcon(pm), palette.accent);
            art.setBackground(rect(blend(dom, palette.raised, 0.22f), palette.heroRadiusDp, 0, 0));
            artWash.setBackground(radial(dom, 0.5f, 0.4f, px(260)));
            artIcon.setImageDrawable(e.info.loadIcon(pm));
            artIconBox.setVisibility(View.VISIBLE);
        }
    }

    private void coldStart() {
        coldStarting = true;
        if (!featured.isEmpty()) bindHero(0);
        heroVisible = true;
        railBox.setAlpha(0f);
        railBox.setTranslationX(-px(20));
        railBox.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(OUT).start();
        for (int i = 0; i < heroViews.length; i++) {
            View v = heroViews[i];
            v.setAlpha(0f);
            v.setTranslationY(px(18));
            v.animate().setStartDelay(100 + i * 50).alpha(1f).translationY(0f).setDuration(420)
                    .setInterpolator(OUT).start();
        }
        for (int i = 0; i < featured.size(); i++) {
            View v = featured.get(i).root;
            v.setAlpha(0f);
            v.setTranslationY(px(60));
            v.animate().setStartDelay(200 + i * 40).alpha(1f).translationY(0f).setDuration(540)
                    .setInterpolator(OUT).start();
        }
        focusFeatured(0);
        handler.postDelayed(() -> coldStarting = false, 950);
    }

    // ---------------------------------------------------------------- helpers

    private int px(float v) {
        return Math.round(v * s);
    }

    private void place(View v, float xDp, float yDp, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = px(xDp);
        lp.topMargin = px(yDp);
        page.addView(v, lp);
    }

    private TextView text(String str, float sizeDp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(str);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeDp * s);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView label(int res, float sizeDp, int color, boolean medium, float spacing) {
        TextView t = text(getString(res), sizeDp, color, false);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(spacing);
        t.setIncludeFontPadding(false);
        return t;
    }

    private GradientDrawable rect(int fill, float radiusDp, float strokePx, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(px(radiusDp));
        if (strokePx > 0) d.setStroke(Math.max(1, Math.round(strokePx)), strokeColor);
        return d;
    }

    private GradientDrawable radial(int color, float cx, float cy, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        d.setGradientRadius(radiusPx);
        d.setGradientCenter(cx, cy);
        d.setColors(new int[]{withAlpha(color, 0x40), withAlpha(color, 0x00)});
        return d;
    }

    private static void roundClip(View v, final int radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static int blend(int top, int bottom, float amount) {
        return (Integer) new ArgbEvaluator().evaluate(amount, bottom, top);
    }

    private static int dominantColor(Drawable d, int fallback) {
        if (d == null) return fallback;
        try {
            Bitmap bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, 24, 24);
            d.draw(c);
            float r = 0, g = 0, b = 0, w = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 24; x++) {
                    int p = bmp.getPixel(x, y);
                    float a = Color.alpha(p) / 255f;
                    Color.colorToHSV(p, hsv);
                    float weight = a * hsv[1] * hsv[2];
                    r += Color.red(p) * weight;
                    g += Color.green(p) * weight;
                    b += Color.blue(p) * weight;
                    w += weight;
                }
            }
            bmp.recycle();
            if (w < 8f) return fallback;
            int avg = Color.rgb(Math.round(r / w), Math.round(g / w), Math.round(b / w));
            Color.colorToHSV(avg, hsv);
            hsv[1] = Math.max(hsv[1], 0.55f);
            hsv[2] = Math.max(0.65f, Math.min(hsv[2], 0.95f));
            return Color.HSVToColor(hsv);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static final class ShelfLayout extends FrameLayout {
        private int focused = -1;

        ShelfLayout(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
            setChildrenDrawingOrderEnabled(true);
        }

        void setFocusedChild(int viewIndex) {
            focused = viewIndex;
            invalidate();
        }

        @Override
        protected int getChildDrawingOrder(int count, int i) {
            int ringIdx = count - 1;
            int f = focused;
            if (f < 0 || f >= ringIdx || count < 3) return i;
            if (i == ringIdx) return ringIdx;
            if (i == ringIdx - 1) return f;
            return i < f ? i : i + 1;
        }
    }
}
