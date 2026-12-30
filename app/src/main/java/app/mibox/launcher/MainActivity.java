package app.mibox.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.server.SuperLauncherService;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeStore;
import app.mibox.launcher.ui.AppActionsController;
import app.mibox.launcher.ui.AppActionsOverlay;
import app.mibox.launcher.ui.HomeAppCatalog;
import app.mibox.launcher.ui.HomeFocusRouter;
import app.mibox.launcher.ui.HomeHeaderView;
import app.mibox.launcher.ui.HomeHeroView;
import app.mibox.launcher.ui.HomeRailView;
import app.mibox.launcher.ui.HomeSettingsCoordinator;
import app.mibox.launcher.ui.HomeShelvesController;
import app.mibox.launcher.ui.HomeSplashHost;
import app.mibox.launcher.ui.Palette;
import app.mibox.launcher.ui.RibbonBackdrop;
import app.mibox.launcher.ui.TvToastOverlay;

/**
 * RJ Super Launcher home screen coordinator wiring the backdrop, hero, shelves, rail, header,
 * splash host, live TV notifications, and Super Launcher settings modal.
 */
public class MainActivity extends Activity implements SuperLauncherService.UiBridge {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    private float s = 1f;
    private float u = 1f;
    private Palette palette = Palette.NAVY;

    private ConfigStore configStore;
    private ThemeRegistry themeRegistry;
    private LauncherConfig currentConfig;
    private BuildMetadata buildMetadata;

    private FrameLayout root;
    private RibbonBackdrop backdrop;
    private FrameLayout page;
    private HomeAppCatalog catalog;
    private HomeHeaderView header;
    private HomeRailView rail;
    private HomeHeroView hero;
    private HomeShelvesController shelves;
    private HomeSplashHost splashHost;
    private TvToastOverlay toastOverlay;
    private AppActionsController appActions;
    private HomeSettingsCoordinator settings;
    private boolean lastActionsFromAppsShelf = false;

    private volatile boolean isResumed = false;
    private volatile String focusedControl = "";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ConfigStore.Listener configListener = updated -> handler.post(() -> applyConfigLive(updated));
    private final ThemeRegistry.Listener themeListener = () -> handler.post(() -> applyConfigLive(configStore.get()));

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { reload(false); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder().detectNetwork().penaltyLog().build());
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build());
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        s = Math.min(dm.widthPixels / 1280f, dm.heightPixels / 720f);
        u = s / 1.5f;

        buildMetadata = new BuildMetadata(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.GIT_SHA, BuildConfig.BUILD_TIME_UTC, BuildConfig.REPO_URL);
        configStore = ConfigStore.getInstance(this);
        themeRegistry = ThemeStore.getInstance(this);
        currentConfig = configStore.get();
        palette = Palette.fromTokens(themeRegistry.resolve(currentConfig.theme, currentConfig.parsedThemeOverrides()));
        catalog = new HomeAppCatalog(this);

        SuperLauncherService.ensureStarted(this);
        buildUi();
        setContentView(root);
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((o, n) -> {
            focusedControl = HomeFocusRouter.describeFocus(n);
            shelves.onGlobalFocusChanged(o, n);
        });

        applyAppearance(currentConfig);
        reload(true);
        rail.animateColdStart();
        hero.animateColdStart();
        shelves.animateColdStart();
        splashHost.showIfEnabled(currentConfig, palette);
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
        try { unregisterReceiver(pkgReceiver); } catch (IllegalArgumentException ignored) { /* not registered */ }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        if (settings.isShowing()) settings.refreshNow();
        else if (!appActions.isShowing() && !shelves.isColdStarting() && getCurrentFocus() == null) {
            shelves.focusFeatured(shelves.getLastFeatured());
        }
    }

    @Override
    protected void onPause() { isResumed = false; super.onPause(); }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (appActions.isShowing()) appActions.dismiss();
        if (settings.isShowing()) settings.close();
        shelves.focusFeatured(0);
    }

    @Override
    public void onBackPressed() {
        if (appActions.isShowing()) appActions.dismiss();
        else if (settings.isShowing()) settings.close();
        else if (!shelves.isAtTop()) shelves.focusFeatured(shelves.getLastFeatured());
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (appActions.isShowing()) appActions.dismiss();
            settings.toggle();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_SETTINGS) { appActions.openSystemSettings(); return true; }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) { return splashHost.interceptKeyEvent(event) || super.dispatchKeyEvent(event); }

    @Override
    public void onShowTvNotification(String title, String message, int durationMs) { handler.post(() -> toastOverlay.show(title, message, durationMs)); }

    @Override
    public void onReturnHomeAndRefresh() {
        handler.post(() -> {
            if (appActions.isShowing()) appActions.dismiss();
            if (settings.isShowing()) settings.close();
            reload(true);
            shelves.focusFeatured(0);
        });
    }

    @Override
    public boolean isLauncherForeground() { return isResumed; }

    @Override
    public String getActiveScreenName() {
        if (!isResumed) return "background";
        if (appActions != null && appActions.isShowing()) return "app_actions";
        if (settings != null && settings.isShowing()) return "super_settings";
        return shelves.isAtTop() ? "home" : "apps";
    }

    @Override
    public String getFocusedControl() { return focusedControl; }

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
        viewport.addView(page, new FrameLayout.LayoutParams(MATCH, Math.round(1410 * s)));

        hero = new HomeHeroView(this, page, s, palette, handler);
        shelves = new HomeShelvesController(this, root, page, s, u, palette, handler, hero, new HomeShelvesController.Callbacks() {
            @Override public void onCardClick(AppEntry entry) { launchEntry(entry); }
            @Override public void onCardLongClick(AppEntry entry, boolean isPinned) {
                if (entry != null && !HomeAppCatalog.SPLASH_DEMO.equals(entry.pkg)) {
                    lastActionsFromAppsShelf = !isPinned;
                    appActions.showDialog(entry, isPinned, currentConfig, palette, MainActivity.this::launchEntry);
                }
            }
            @Override public void onScrollChanged() { rail.updateActiveState(); }
        });
        rail = new HomeRailView(this, root, s, u, palette, new HomeRailView.Callbacks() {
            @Override public void onSelectHome() { shelves.focusFeatured(shelves.getLastFeatured()); }
            @Override public void onSelectApps() { shelves.focusApp(shelves.getLastApp()); }
            @Override public void onOpenSuperSettings() { settings.open(); }
            @Override public void onFocusHomeTile() { shelves.scrollToTop(); }
            @Override public void onFocusAppsTile() { shelves.scrollToAppsPreview(); }
            @Override public boolean isAtTop() { return shelves.isAtTop(); }
            @Override public boolean isSettingsShowing() { return settings != null && settings.isShowing(); }
        });
        header = new HomeHeaderView(this, s, u, palette, new HomeHeaderView.Callbacks() {
            @Override public void onGearClick() { appActions.openSystemSettings(); }
            @Override public void onGearLongClick() { settings.open(); }
            @Override public boolean onGearDown() { return shelves.focusLastFeaturedDirect(); }
        });
        header.attachTo(root);

        toastOverlay = new TvToastOverlay(this, s);
        root.addView(toastOverlay, new FrameLayout.LayoutParams(MATCH, MATCH));
        appActions = new AppActionsController(this, root, s, configStore, toastOverlay, new AppActionsOverlay.Host() {
            @Override public void onActionsOpened() { setBackgroundFocusBlocked(true); }
            @Override public void onActionsClosed() {
                setBackgroundFocusBlocked(false);
                if (lastActionsFromAppsShelf) shelves.focusApp(shelves.getLastApp());
                else shelves.focusFeatured(shelves.getLastFeatured());
            }
        });
        splashHost = new HomeSplashHost(this, root, themeRegistry);
        settings = new HomeSettingsCoordinator(this, root, s, handler, buildMetadata, configStore, themeRegistry, toastOverlay, appActions,
                new HomeSettingsCoordinator.Host() {
                    @Override public LauncherConfig currentConfig() { return currentConfig; }
                    @Override public void setBackgroundFocusBlocked(boolean b) { MainActivity.this.setBackgroundFocusBlocked(b); }
                    @Override public void onSettingsClosed() { shelves.focusFeatured(shelves.getLastFeatured()); }
                });
    }

    private void setBackgroundFocusBlocked(boolean blocked) {
        page.setDescendantFocusability(blocked ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS);
        header.setFocusBlocked(blocked);
        rail.setFocusBlocked(blocked);
    }

    private void applyConfigLive(LauncherConfig updated) {
        if (updated == null) return;
        currentConfig = updated;
        applyAppearance(updated);
        reload(true);
        settings.refreshNow();
    }

    private void applyAppearance(LauncherConfig cfg) {
        palette = Palette.fromTokens(themeRegistry.resolve(cfg.theme, cfg.parsedThemeOverrides()));
        root.setBackgroundColor(palette.bg);
        String effectiveWatermark = !cfg.watermarkText.isEmpty() ? cfg.watermarkText : palette.watermarkText;
        backdrop.applyStyle(palette, effectiveWatermark, themeRegistry.resolveAssetFile(palette.backdropImage), cfg.mediaMaxWidth, cfg.mediaMaxHeight);
        toastOverlay.applyPalette(palette);
        appActions.applyPalette(palette);
        rail.applyAppearance(palette);
        header.applyAppearance(palette, cfg);
        hero.applyAppearance(palette);
        shelves.applyAppearance(palette, cfg);
    }

    private void reload(boolean force) { if (catalog.reload(currentConfig, palette, force)) shelves.rebuild(catalog, rail, header, getCurrentFocus()); }

    private void launchEntry(AppEntry entry) { catalog.launch(entry, () -> splashHost.show(currentConfig, palette, currentConfig.splashDurationMs > 0 ? currentConfig.splashDurationMs : 10000)); }
}
