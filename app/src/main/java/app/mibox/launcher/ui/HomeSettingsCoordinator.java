package app.mibox.launcher.ui;

import android.content.Context;
import android.os.Handler;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import app.mibox.launcher.R;
import app.mibox.launcher.config.ConfigStore;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.PermissionStatus;
import app.mibox.launcher.server.SuperLauncherService;
import app.mibox.launcher.theme.ThemeRegistry;

/**
 * Coordinates the {@link SuperSettingsOverlay} modal lifecycle, background focus blocking,
 * and asynchronous telemetry/update/theme action callbacks.
 */
public final class HomeSettingsCoordinator {

    public interface Host {
        LauncherConfig currentConfig();
        void setBackgroundFocusBlocked(boolean blocked);
        void onSettingsClosed();
    }

    private final Context ctx;
    private final Handler handler;
    private final ConfigStore configStore;
    private final ThemeRegistry themeRegistry;
    private final TvToastOverlay toastOverlay;
    private final AppActionsController appActions;
    private final Host host;
    private final SuperSettingsOverlay overlay;

    public HomeSettingsCoordinator(
            Context context, FrameLayout root, float s, Handler handler,
            BuildMetadata buildMetadata, ConfigStore configStore, ThemeRegistry themeRegistry,
            TvToastOverlay toastOverlay, AppActionsController appActions, Host host) {
        this.ctx = context;
        this.handler = handler;
        this.configStore = configStore;
        this.themeRegistry = themeRegistry;
        this.toastOverlay = toastOverlay;
        this.appActions = appActions;
        this.host = host;

        this.overlay = new SuperSettingsOverlay(context, s, buildMetadata, themeRegistry, buildCallbacks());
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public boolean isShowing() {
        return overlay.isShowing();
    }

    public void open() {
        host.setBackgroundFocusBlocked(true);
        overlay.show(host.currentConfig(),
                SuperLauncherService.getLiveTelemetryStatus(),
                SuperLauncherService.getLiveUpdateStatus());
    }

    public void close() {
        overlay.hide();
        host.setBackgroundFocusBlocked(false);
        host.onSettingsClosed();
    }

    public void toggle() {
        if (isShowing()) close();
        else open();
    }

    public void refreshIfOpen() {
        handler.post(this::refreshNow);
    }

    public void refreshNow() {
        if (overlay.isShowing()) {
            overlay.refresh(host.currentConfig(),
                    SuperLauncherService.getLiveTelemetryStatus(),
                    SuperLauncherService.getLiveUpdateStatus());
        }
    }

    private SuperSettingsOverlay.Callbacks buildCallbacks() {
        return new SuperSettingsOverlay.Callbacks() {
            @Override public void onUpdateConfig(LauncherConfig updated) { configStore.save(updated); }
            @Override public void onPushTelemetryNow() {
                toastOverlay.show(ctx.getString(R.string.overlay_title),
                        ctx.getString(R.string.overlay_telemetry_pushed), 2500);
                SuperLauncherService.triggerManualPushAsync(HomeSettingsCoordinator.this::refreshIfOpen);
            }
            @Override public void onCheckForUpdate() {
                toastOverlay.show(ctx.getString(R.string.overlay_title),
                        ctx.getString(R.string.overlay_update_checking), 2500);
                SuperLauncherService.triggerUpdateCheckAsync(HomeSettingsCoordinator.this::refreshIfOpen);
            }
            @Override public void onInstallUpdate(boolean force) {
                toastOverlay.show(ctx.getString(R.string.overlay_title),
                        ctx.getString(R.string.overlay_update_installing), 4000);
                SuperLauncherService.triggerUpdateInstallAsync(force, HomeSettingsCoordinator.this::refreshIfOpen);
            }
            @Override public void onReloadThemes() {
                int custom = themeRegistry.reloadFromDisk();
                toastOverlay.show(ctx.getString(R.string.overlay_title),
                        ctx.getString(R.string.overlay_themes_reloaded, themeRegistry.listThemes().size(), custom), 3000);
            }
            @Override public void onOpenPermission(PermissionStatus.Item item) {
                if (!PermissionInspector.openPermissionSettings(ctx, item.id)) {
                    toastOverlay.show(item.label, ctx.getString(R.string.perm_open_failed), 3000);
                }
            }
            @Override public void onRefreshPermissions() { refreshIfOpen(); }
            @Override public void onOpenAppPermissions() {
                if (!PermissionInspector.openAppDetails(ctx)) {
                    toastOverlay.show(ctx.getString(R.string.overlay_title), ctx.getString(R.string.perm_open_failed), 3000);
                }
            }
            @Override public void onOpenSystemSettings() { close(); appActions.openSystemSettings(); }
            @Override public void onClose() { close(); }
        };
    }
}
