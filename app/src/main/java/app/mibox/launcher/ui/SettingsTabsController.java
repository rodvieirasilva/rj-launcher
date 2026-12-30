package app.mibox.launcher.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.R;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.PermissionStatus;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.server.SuperLauncherService;
import app.mibox.launcher.telemetry.HostMetricsCollector;
import app.mibox.launcher.theme.ThemeRegistry;

/**
 * Builds, refreshes, styles, and D-pad-wires the 5 tab pages inside {@link SuperSettingsOverlay}.
 */
final class SettingsTabsController {

    static final int TAB_THEMES = 0;
    static final int TAB_NETWORK = 1;
    static final int TAB_FAVORITES = 2;
    static final int TAB_PERMISSIONS = 3;
    static final int TAB_SYSTEM = 4;

    private final Context ctx;
    private final float s;
    private final BuildMetadata build;
    private final ThemeRegistry themeRegistry;
    private final SuperSettingsOverlay.Callbacks callbacks;

    final LinearLayout[] pages = new LinearLayout[5];
    private final List<TextView> sectionHeaders = new ArrayList<>();
    private final List<TextView> actionButtons = new ArrayList<>();

    private final ThemeCardGrid themeGrid;
    private final TextView themeFolderInfo;
    private final TextView btnReloadThemes;
    private final TextView btnSplash;
    private final TextView btnClock;

    private final TextView serverStatusText;
    private final TextView telemetryStatusText;
    private final TextView btnPushTelemetry;
    private final TextView btnTelemetryToggle;

    private final TextView pinsSummaryText;
    private final TextView favoritesHintText;
    private final TextView btnResetPins;
    private final TextView btnUnhideAll;

    private final PermissionsPanelView permissionsPanel;
    private final TextView btnRefreshPerms;
    private final TextView btnAppPerms;

    private final TextView updateStatusText;
    private final TextView buildInfoText;
    private final TextView btnCheckUpdate;
    private final TextView btnInstallUpdate;
    private final TextView btnAutoUpdateToggle;
    private final TextView btnSystemSettings;

    private Palette palette = Palette.NAVY;
    private LauncherConfig currentConfig;
    private UpdateStatus currentUpdate;
    private TextView[] tabButtons;

    SettingsTabsController(
            Context context, float scale, BuildMetadata build,
            ThemeRegistry themeRegistry, SuperSettingsOverlay.Callbacks callbacks) {
        this.ctx = context;
        this.s = scale;
        this.build = build;
        this.themeRegistry = themeRegistry;
        this.callbacks = callbacks;

        pages[TAB_THEMES] = createPage();
        themeFolderInfo = infoText("");
        pages[TAB_THEMES].addView(themeFolderInfo);
        themeGrid = new ThemeCardGrid(ctx, s, theme -> {
            if (currentConfig != null) {
                callbacks.onUpdateConfig(currentConfig.toBuilder().theme(theme.id).themeOverridesJson("").build());
            }
        });
        pages[TAB_THEMES].addView(themeGrid);
        LinearLayout themeActions = actionRow();
        themeActions.setPadding(0, px(10), 0, px(4));
        btnReloadThemes = actionButton(ctx.getString(R.string.overlay_action_reload_themes), v -> callbacks.onReloadThemes());
        btnSplash = actionButton("", v -> toggleSplash());
        btnClock = actionButton("", v -> toggleClock());
        themeActions.addView(btnReloadThemes, rowItemLp(0));
        themeActions.addView(btnSplash, rowItemLp(10));
        themeActions.addView(btnClock, rowItemLp(10));
        pages[TAB_THEMES].addView(themeActions);

        pages[TAB_NETWORK] = createPage();
        pages[TAB_NETWORK].addView(sectionHeader(ctx.getString(R.string.overlay_section_server)));
        serverStatusText = infoText("");
        pages[TAB_NETWORK].addView(serverStatusText);
        pages[TAB_NETWORK].addView(sectionHeader(ctx.getString(R.string.overlay_section_telemetry)));
        telemetryStatusText = infoText("");
        pages[TAB_NETWORK].addView(telemetryStatusText);
        LinearLayout telRow = actionRow();
        btnPushTelemetry = actionButton(ctx.getString(R.string.overlay_action_push), v -> callbacks.onPushTelemetryNow());
        btnTelemetryToggle = actionButton("", v -> toggleTelemetry());
        telRow.addView(btnPushTelemetry, rowItemLp(0));
        telRow.addView(btnTelemetryToggle, rowItemLp(12));
        pages[TAB_NETWORK].addView(telRow);

        pages[TAB_FAVORITES] = createPage();
        pages[TAB_FAVORITES].addView(sectionHeader(ctx.getString(R.string.overlay_section_appearance)));
        pinsSummaryText = infoText("");
        pages[TAB_FAVORITES].addView(pinsSummaryText);
        favoritesHintText = infoText(ctx.getString(R.string.app_menu_hint));
        pages[TAB_FAVORITES].addView(favoritesHintText);
        LinearLayout favRow = actionRow();
        btnResetPins = actionButton(ctx.getString(R.string.overlay_action_reset_pins), v -> resetPins());
        btnUnhideAll = actionButton(ctx.getString(R.string.overlay_action_unhide_all), v -> unhideAll());
        favRow.addView(btnResetPins, rowItemLp(0));
        favRow.addView(btnUnhideAll, rowItemLp(12));
        pages[TAB_FAVORITES].addView(favRow);

        pages[TAB_PERMISSIONS] = createPage();
        permissionsPanel = new PermissionsPanelView(ctx, s, callbacks::onOpenPermission);
        pages[TAB_PERMISSIONS].addView(permissionsPanel);
        LinearLayout permRow = actionRow();
        btnRefreshPerms = actionButton(ctx.getString(R.string.perm_action_refresh), v -> callbacks.onRefreshPermissions());
        btnAppPerms = actionButton(ctx.getString(R.string.perm_action_app_info), v -> callbacks.onOpenAppPermissions());
        permRow.addView(btnRefreshPerms, rowItemLp(0));
        permRow.addView(btnAppPerms, rowItemLp(12));
        pages[TAB_PERMISSIONS].addView(permRow);

        pages[TAB_SYSTEM] = createPage();
        pages[TAB_SYSTEM].addView(sectionHeader(ctx.getString(R.string.overlay_section_updates)));
        updateStatusText = infoText("");
        pages[TAB_SYSTEM].addView(updateStatusText);
        LinearLayout updRow = actionRow();
        btnCheckUpdate = actionButton(ctx.getString(R.string.overlay_action_check_update), v -> callbacks.onCheckForUpdate());
        btnInstallUpdate = actionButton(ctx.getString(R.string.overlay_action_install_update),
                v -> callbacks.onInstallUpdate(currentUpdate == null || !currentUpdate.updateAvailable));
        btnAutoUpdateToggle = actionButton("", v -> toggleAutoUpdate());
        updRow.addView(btnCheckUpdate, rowItemLp(0));
        updRow.addView(btnInstallUpdate, rowItemLp(12));
        updRow.addView(btnAutoUpdateToggle, rowItemLp(12));
        pages[TAB_SYSTEM].addView(updRow);

        pages[TAB_SYSTEM].addView(sectionHeader(ctx.getString(R.string.overlay_section_about)));
        buildInfoText = infoText(ctx.getString(
                R.string.overlay_build_info, build.compactLabel(), ctx.getString(R.string.app_menu_hint)));
        pages[TAB_SYSTEM].addView(buildInfoText);
        LinearLayout sysRow = actionRow();
        btnSystemSettings = actionButton(ctx.getString(R.string.overlay_action_system_settings), v -> callbacks.onOpenSystemSettings());
        sysRow.addView(btnSystemSettings, rowItemLp(0));
        pages[TAB_SYSTEM].addView(sysRow);
    }

    void bindTabButtons(TextView[] tabs) {
        this.tabButtons = tabs;
        wireFocusGraph();
    }

    int getFirstFocusableIdForTab(int tabIdx) {
        switch (tabIdx) {
            case TAB_THEMES:
                int id = themeGrid.getFirstCardId();
                return id != View.NO_ID ? id : btnReloadThemes.getId();
            case TAB_NETWORK: return btnPushTelemetry.getId();
            case TAB_FAVORITES: return btnResetPins.getId();
            case TAB_PERMISSIONS:
                int pid = permissionsPanel.getFirstRowId();
                return pid != View.NO_ID ? pid : btnRefreshPerms.getId();
            case TAB_SYSTEM: return btnCheckUpdate.getId();
            default: return View.NO_ID;
        }
    }

    void wireFocusGraph() {
        if (tabButtons == null || tabButtons.length < 5) return;
        themeGrid.setBoundaryTargets(tabButtons[TAB_THEMES].getId(), btnReloadThemes.getId());
        int themeRowUp = themeGrid.getLastRowCardId() != View.NO_ID
                ? themeGrid.getLastRowCardId() : tabButtons[TAB_THEMES].getId();
        SettingsUiWidgets.wireHorizontalRow(new View[]{btnReloadThemes, btnSplash, btnClock}, themeRowUp, View.NO_ID);
        SettingsUiWidgets.wireHorizontalRow(new View[]{btnPushTelemetry, btnTelemetryToggle}, tabButtons[TAB_NETWORK].getId(), View.NO_ID);
        SettingsUiWidgets.wireHorizontalRow(new View[]{btnResetPins, btnUnhideAll}, tabButtons[TAB_FAVORITES].getId(), View.NO_ID);
        permissionsPanel.setBoundaryTargets(tabButtons[TAB_PERMISSIONS].getId(), btnRefreshPerms.getId());
        int permRowUp = permissionsPanel.getLastRowId() != View.NO_ID
                ? permissionsPanel.getLastRowId() : tabButtons[TAB_PERMISSIONS].getId();
        SettingsUiWidgets.wireHorizontalRow(new View[]{btnRefreshPerms, btnAppPerms}, permRowUp, View.NO_ID);
        SettingsUiWidgets.wireHorizontalRow(new View[]{btnCheckUpdate, btnInstallUpdate, btnAutoUpdateToggle},
                tabButtons[TAB_SYSTEM].getId(), btnSystemSettings.getId());
        SettingsUiWidgets.wireHorizontalRow(new View[]{btnSystemSettings}, btnCheckUpdate.getId(), View.NO_ID);
    }

    PermissionStatus refresh(LauncherConfig cfg, TelemetryStatus telemetry, UpdateStatus update, Palette p) {
        this.currentConfig = cfg;
        this.currentUpdate = update;
        this.palette = p;
        PermissionStatus permStatus = PermissionInspector.inspect(ctx, themeRegistry);
        permissionsPanel.render(permStatus, p);

        List<String> dirs = themeRegistry.getThemeDirPaths();
        String folderPath = dirs.isEmpty() ? "" : dirs.get(dirs.size() - 1);
        themeFolderInfo.setText(ctx.getString(R.string.overlay_themes_folder_info, themeRegistry.listThemes().size(), folderPath));
        themeGrid.render(themeRegistry.listThemes(), cfg.theme, p);
        btnSplash.setText(ctx.getString(R.string.overlay_action_toggle_splash, ctx.getString(cfg.splashEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));
        btnClock.setText(ctx.getString(R.string.overlay_action_toggle_clock, ctx.getString(cfg.showClock ? R.string.overlay_enabled : R.string.overlay_disabled)));

        String ip = HostMetricsCollector.resolveLanIpv4();
        int port = SuperLauncherService.getActivePort();
        String statusWord = ctx.getString(SuperLauncherService.isServerRunning() ? R.string.overlay_status_running : R.string.overlay_status_stopped);
        String authWord = ctx.getString(cfg.hasApiAuth() ? R.string.overlay_auth_protected : R.string.overlay_auth_open);
        serverStatusText.setText(ctx.getString(R.string.overlay_server_info, statusWord, authWord, ip, port));

        String telState = (telemetry == null || telemetry.lastPushEpochMs <= 0L) ? ctx.getString(R.string.overlay_status_never)
                : (telemetry.lastPushOk ? ctx.getString(R.string.overlay_status_ok, telemetry.totalPushes) + " (" + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(telemetry.lastPushEpochMs)) + ")"
                : ctx.getString(R.string.overlay_status_error, telemetry.lastError));
        String ep = cfg.otlpEndpoint.isEmpty() ? ctx.getString(R.string.overlay_not_configured) : cfg.otlpEndpoint;
        telemetryStatusText.setText(ctx.getString(R.string.overlay_telemetry_info, cfg.hostName, cfg.otlpIntervalSec, telState, ep));
        btnTelemetryToggle.setText(ctx.getString(R.string.overlay_action_toggle_telemetry, ctx.getString(cfg.otlpEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));
        pinsSummaryText.setText(ctx.getString(R.string.overlay_pins_summary, cfg.pinnedPackages.size(), cfg.hiddenPackages.size()));

        updateStatusText.setText(ctx.getString(R.string.overlay_update_info, cfg.autoUpdateRepo, cfg.autoUpdateCheckIntervalHours, formatUpdateState(update)));
        btnInstallUpdate.setText(update != null && update.updateAvailable
                ? ctx.getString(R.string.overlay_action_install_version, update.tagName)
                : ctx.getString(R.string.overlay_action_install_update));
        btnAutoUpdateToggle.setText(ctx.getString(R.string.overlay_action_toggle_autoupdate, ctx.getString(cfg.autoUpdateEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));
        wireFocusGraph();
        return permStatus;
    }

    private String formatUpdateState(UpdateStatus u) {
        if (u == null || (u.lastCheckedEpochMs <= 0L && u.lastError.isEmpty())) return ctx.getString(R.string.overlay_update_never);
        if (u.installing) return ctx.getString(R.string.overlay_update_in_progress, u.tagName);
        if (!u.lastError.isEmpty()) return ctx.getString(R.string.overlay_status_error, u.lastError);
        if (u.updateAvailable) return ctx.getString(R.string.overlay_update_available, u.tagName);
        return ctx.getString(R.string.overlay_update_up_to_date, build.versionName);
    }

    void applyPalette(Palette p) {
        this.palette = p;
        for (TextView h : sectionHeaders) h.setTextColor(p.ring);
        themeFolderInfo.setTextColor(p.muted);
        serverStatusText.setTextColor(p.inkDim);
        telemetryStatusText.setTextColor(p.inkDim);
        updateStatusText.setTextColor(p.inkDim);
        pinsSummaryText.setTextColor(p.inkDim);
        favoritesHintText.setTextColor(p.muted);
        buildInfoText.setTextColor(p.muted);
        for (TextView btn : actionButtons) SettingsUiWidgets.styleButton(btn, s, p, btn.hasFocus());
    }

    private void toggleSplash() { if (currentConfig != null) callbacks.onUpdateConfig(currentConfig.toBuilder().splashEnabled(!currentConfig.splashEnabled).build()); }
    private void toggleClock() { if (currentConfig != null) callbacks.onUpdateConfig(currentConfig.toBuilder().showClock(!currentConfig.showClock).build()); }
    private void toggleTelemetry() { if (currentConfig != null) callbacks.onUpdateConfig(currentConfig.toBuilder().otlpEnabled(!currentConfig.otlpEnabled).build()); }
    private void toggleAutoUpdate() { if (currentConfig != null) callbacks.onUpdateConfig(currentConfig.toBuilder().autoUpdateEnabled(!currentConfig.autoUpdateEnabled).build()); }
    private void resetPins() { if (currentConfig != null) callbacks.onUpdateConfig(currentConfig.toBuilder().pinnedPackages(LauncherConfig.DEFAULT_PINS).build()); }
    private void unhideAll() { if (currentConfig != null) callbacks.onUpdateConfig(currentConfig.toBuilder().hiddenPackages(new ArrayList<String>()).build()); }

    private LinearLayout createPage() { LinearLayout ll = new LinearLayout(ctx); ll.setOrientation(LinearLayout.VERTICAL); ll.setVisibility(View.GONE); return ll; }
    private TextView sectionHeader(String label) { TextView tv = SettingsUiWidgets.text(ctx, s, palette, label.toUpperCase(Locale.US), 12, true); tv.setTextColor(palette.ring); tv.setLetterSpacing(0.08f); tv.setPadding(0, px(10), 0, px(4)); sectionHeaders.add(tv); return tv; }
    private TextView infoText(String value) { TextView tv = SettingsUiWidgets.text(ctx, s, palette, value, 13, false); tv.setLineSpacing(px(3), 1f); tv.setPadding(0, 0, 0, px(8)); return tv; }
    private LinearLayout actionRow() { LinearLayout row = new LinearLayout(ctx); row.setOrientation(LinearLayout.HORIZONTAL); row.setPadding(0, px(2), 0, px(6)); return row; }
    private LinearLayout.LayoutParams rowItemLp(int leftDp) { return SettingsUiWidgets.rowItemLp(s, leftDp); }

    private TextView actionButton(String label, View.OnClickListener listener) {
        TextView btn = SettingsUiWidgets.actionButton(ctx, s, palette, label, listener,
                (v, has) -> SettingsUiWidgets.styleButton((TextView) v, s, palette, has));
        actionButtons.add(btn);
        return btn;
    }

    private int px(float v) { return Math.round(v * s); }
}
