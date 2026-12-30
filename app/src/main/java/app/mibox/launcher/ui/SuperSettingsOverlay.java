package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.R;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.server.SuperLauncherService;
import app.mibox.launcher.telemetry.HostMetricsCollector;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Tabbed, D-pad navigable RJ Super Launcher Settings overlay:
 * - Tab 0 (Themes): Visual Design System theme switcher grid (built-in + device folder themes) + live hot-reload
 * - Tab 1 (Network & API): Embedded NanoHTTPD REST/MCP status + OpenObserve OTLP controls
 * - Tab 2 (Favorites): Pinned favorites & hidden apps summary + quick reset/unhide actions
 * - Tab 3 (System & Updates): GitHub Releases self-updater, build metadata & Android System Settings
 */
public final class SuperSettingsOverlay extends FrameLayout {

    public interface Callbacks {
        void onUpdateConfig(LauncherConfig updated);
        void onPushTelemetryNow();
        void onCheckForUpdate();
        void onInstallUpdate(boolean force);
        void onReloadThemes();
        void onOpenSystemSettings();
        void onClose();
    }

    private static final int TAB_THEMES = 0;
    private static final int TAB_NETWORK = 1;
    private static final int TAB_FAVORITES = 2;
    private static final int TAB_SYSTEM = 3;

    private final float s;
    private final Callbacks callbacks;
    private final BuildMetadata build;
    private final ThemeRegistry themeRegistry;

    private final LinearLayout panel;
    private final List<TextView> sectionHeaders = new ArrayList<>();
    private final TextView titleView;
    private final TextView subtitleView;
    private final TextView btnClose;

    private final TextView[] tabButtons = new TextView[4];
    private final LinearLayout[] tabPages = new LinearLayout[4];
    private int activeTab = TAB_THEMES;

    // Tab 0: Themes
    private final LinearLayout themeGrid;
    private final TextView themeFolderInfo;
    private final TextView btnReloadThemes;
    private final TextView btnSplash;
    private final TextView btnClock;

    // Tab 1: Network & API
    private final TextView serverStatusText;
    private final TextView telemetryStatusText;
    private final TextView btnPush;
    private final TextView btnTelemetryToggle;

    // Tab 2: Favorites
    private final TextView pinsSummaryText;
    private final TextView favoritesHintText;
    private final TextView btnResetPins;
    private final TextView btnUnhideAll;

    // Tab 3: System & Updates
    private final TextView updateStatusText;
    private final TextView buildInfoText;
    private final TextView btnCheckUpdate;
    private final TextView btnInstallUpdate;
    private final TextView btnAutoUpdateToggle;
    private final TextView btnSystemSettings;

    private Palette palette = Palette.NAVY;
    private LauncherConfig currentConfig;
    private UpdateStatus currentUpdate;

    public SuperSettingsOverlay(
            Context context,
            float scale,
            BuildMetadata build,
            ThemeRegistry themeRegistry,
            Callbacks callbacks) {
        super(context);
        this.s = scale;
        this.build = build;
        this.themeRegistry = themeRegistry;
        this.callbacks = callbacks;

        setBackgroundColor(palette.scrim);
        setClickable(true);
        setVisibility(View.GONE);

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(28), px(22), px(28), px(22));

        // Header bar with Close button
        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(context);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleView = text(context.getString(R.string.overlay_title), 24, true);
        subtitleView = text(context.getString(R.string.overlay_subtitle), 13, false);
        subtitleView.setPadding(0, px(2), 0, 0);
        titleCol.addView(titleView);
        titleCol.addView(subtitleView);

        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headerRow.addView(titleCol, titleLp);

        btnClose = actionButton(context.getString(R.string.overlay_action_close), v -> callbacks.onClose());
        headerRow.addView(btnClose, rowItemLp(12));
        panel.addView(headerRow);

        // Navigation Tab Bar
        LinearLayout tabBar = actionRow();
        tabBar.setPadding(0, px(14), 0, px(10));
        int[] tabLabels = {
                R.string.overlay_tab_themes,
                R.string.overlay_tab_network,
                R.string.overlay_tab_apps,
                R.string.overlay_tab_system
        };
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView tab = actionButton(context.getString(tabLabels[i]), v -> selectTab(idx));
            tab.setOnFocusChangeListener((v, has) -> {
                if (has && activeTab != idx) {
                    selectTab(idx);
                } else {
                    styleTab(tab, idx == activeTab, has);
                }
            });
            tabButtons[i] = tab;
            tabBar.addView(tab, rowItemLp(i == 0 ? 0 : 10));
        }
        panel.addView(tabBar);

        // Tab 0: Themes & Appearance
        tabPages[TAB_THEMES] = createPage(context);
        themeFolderInfo = infoText("");
        tabPages[TAB_THEMES].addView(themeFolderInfo);
        themeGrid = new LinearLayout(context);
        themeGrid.setOrientation(LinearLayout.VERTICAL);
        tabPages[TAB_THEMES].addView(themeGrid);

        LinearLayout themeActions = actionRow();
        themeActions.setPadding(0, px(10), 0, px(4));
        btnReloadThemes = actionButton(context.getString(R.string.overlay_action_reload_themes),
                v -> callbacks.onReloadThemes());
        btnSplash = actionButton("", v -> toggleSplash());
        btnClock = actionButton("", v -> toggleClock());
        themeActions.addView(btnReloadThemes, rowItemLp(0));
        themeActions.addView(btnSplash, rowItemLp(10));
        themeActions.addView(btnClock, rowItemLp(10));
        tabPages[TAB_THEMES].addView(themeActions);

        // Tab 1: Network, API & Telemetry
        tabPages[TAB_NETWORK] = createPage(context);
        tabPages[TAB_NETWORK].addView(sectionHeader(context.getString(R.string.overlay_section_server)));
        serverStatusText = infoText("");
        tabPages[TAB_NETWORK].addView(serverStatusText);
        tabPages[TAB_NETWORK].addView(sectionHeader(context.getString(R.string.overlay_section_telemetry)));
        telemetryStatusText = infoText("");
        tabPages[TAB_NETWORK].addView(telemetryStatusText);
        LinearLayout telemetryRow = actionRow();
        btnPush = actionButton(context.getString(R.string.overlay_action_push), v -> callbacks.onPushTelemetryNow());
        btnTelemetryToggle = actionButton("", v -> toggleTelemetry());
        telemetryRow.addView(btnPush, rowItemLp(0));
        telemetryRow.addView(btnTelemetryToggle, rowItemLp(12));
        tabPages[TAB_NETWORK].addView(telemetryRow);

        // Tab 2: Favorites & Hidden Apps
        tabPages[TAB_FAVORITES] = createPage(context);
        tabPages[TAB_FAVORITES].addView(sectionHeader(context.getString(R.string.overlay_section_appearance)));
        pinsSummaryText = infoText("");
        tabPages[TAB_FAVORITES].addView(pinsSummaryText);
        favoritesHintText = infoText(context.getString(R.string.app_menu_hint));
        tabPages[TAB_FAVORITES].addView(favoritesHintText);
        LinearLayout favRow = actionRow();
        btnResetPins = actionButton(context.getString(R.string.overlay_action_reset_pins), v -> resetPins());
        btnUnhideAll = actionButton(context.getString(R.string.overlay_action_unhide_all), v -> unhideAll());
        favRow.addView(btnResetPins, rowItemLp(0));
        favRow.addView(btnUnhideAll, rowItemLp(12));
        tabPages[TAB_FAVORITES].addView(favRow);

        // Tab 3: System & Updates
        tabPages[TAB_SYSTEM] = createPage(context);
        tabPages[TAB_SYSTEM].addView(sectionHeader(context.getString(R.string.overlay_section_updates)));
        updateStatusText = infoText("");
        tabPages[TAB_SYSTEM].addView(updateStatusText);
        LinearLayout updateRow = actionRow();
        btnCheckUpdate = actionButton(context.getString(R.string.overlay_action_check_update),
                v -> callbacks.onCheckForUpdate());
        btnInstallUpdate = actionButton(context.getString(R.string.overlay_action_install_update),
                v -> callbacks.onInstallUpdate(currentUpdate == null || !currentUpdate.updateAvailable));
        btnAutoUpdateToggle = actionButton("", v -> toggleAutoUpdate());
        updateRow.addView(btnCheckUpdate, rowItemLp(0));
        updateRow.addView(btnInstallUpdate, rowItemLp(12));
        updateRow.addView(btnAutoUpdateToggle, rowItemLp(12));
        tabPages[TAB_SYSTEM].addView(updateRow);

        tabPages[TAB_SYSTEM].addView(sectionHeader(context.getString(R.string.overlay_section_about)));
        buildInfoText = infoText(context.getString(
                R.string.overlay_build_info, build.compactLabel(), context.getString(R.string.app_menu_hint)));
        tabPages[TAB_SYSTEM].addView(buildInfoText);
        LinearLayout sysRow = actionRow();
        btnSystemSettings = actionButton(context.getString(R.string.overlay_action_system_settings),
                v -> callbacks.onOpenSystemSettings());
        sysRow.addView(btnSystemSettings, rowItemLp(0));
        tabPages[TAB_SYSTEM].addView(sysRow);

        for (LinearLayout page : tabPages) {
            panel.addView(page);
        }

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                px(860), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        addView(scroll, lp);
        selectTab(TAB_THEMES);
        applyPalette(Palette.NAVY);
    }

    public void show(LauncherConfig cfg, TelemetryStatus telemetry, UpdateStatus update) {
        if (update != null && update.updateAvailable) {
            selectTab(TAB_SYSTEM);
        }
        refresh(cfg, telemetry, update);
        setVisibility(View.VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(180).start();
        post(() -> tabButtons[activeTab].requestFocus());
    }

    public void hide() {
        setVisibility(View.GONE);
    }

    public boolean isShowing() {
        return getVisibility() == View.VISIBLE;
    }

    public void refresh(LauncherConfig cfg, TelemetryStatus telemetry, UpdateStatus update) {
        this.currentConfig = cfg;
        this.currentUpdate = update;
        ThemeTokens resolved = themeRegistry.resolve(cfg.theme, cfg.parsedThemeOverrides());
        applyPalette(Palette.fromTokens(resolved));
        String effectiveSettingsTitle = !cfg.settingsTitle.isEmpty() ? cfg.settingsTitle : resolved.settingsTitle;
        titleView.setText(effectiveSettingsTitle);

        // Tab 0: Themes
        List<String> dirs = themeRegistry.getThemeDirPaths();
        String folderPath = dirs.isEmpty() ? "" : dirs.get(dirs.size() - 1);
        themeFolderInfo.setText(getContext().getString(
                R.string.overlay_themes_folder_info, themeRegistry.listThemes().size(), folderPath));
        rebuildThemeGrid(cfg.theme);
        btnSplash.setText(getContext().getString(R.string.overlay_action_toggle_splash,
                getContext().getString(cfg.splashEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));
        btnClock.setText(getContext().getString(R.string.overlay_action_toggle_clock,
                getContext().getString(cfg.showClock ? R.string.overlay_enabled : R.string.overlay_disabled)));

        // Tab 1: Network & Telemetry
        String ip = HostMetricsCollector.resolveLanIpv4();
        int port = SuperLauncherService.getActivePort();
        boolean running = SuperLauncherService.isServerRunning();
        String statusWord = getContext().getString(
                running ? R.string.overlay_status_running : R.string.overlay_status_stopped);
        String authWord = getContext().getString(
                cfg.hasApiAuth() ? R.string.overlay_auth_protected : R.string.overlay_auth_open);
        serverStatusText.setText(getContext().getString(
                R.string.overlay_server_info, statusWord, authWord, ip, port));

        String telState;
        if (telemetry == null || telemetry.lastPushEpochMs <= 0L) {
            telState = getContext().getString(R.string.overlay_status_never);
        } else if (telemetry.lastPushOk) {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(telemetry.lastPushEpochMs));
            telState = getContext().getString(R.string.overlay_status_ok, telemetry.totalPushes) + " (" + time + ")";
        } else {
            telState = getContext().getString(R.string.overlay_status_error, telemetry.lastError);
        }
        String endpointLabel = cfg.otlpEndpoint.isEmpty()
                ? getContext().getString(R.string.overlay_not_configured)
                : cfg.otlpEndpoint;
        telemetryStatusText.setText(getContext().getString(
                R.string.overlay_telemetry_info, cfg.hostName, cfg.otlpIntervalSec, telState, endpointLabel));
        btnTelemetryToggle.setText(getContext().getString(R.string.overlay_action_toggle_telemetry,
                getContext().getString(cfg.otlpEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));

        // Tab 2: Favorites
        pinsSummaryText.setText(getContext().getString(
                R.string.overlay_pins_summary, cfg.pinnedPackages.size(), cfg.hiddenPackages.size()));

        // Tab 3: System & Updates
        String updState;
        if (update == null || (update.lastCheckedEpochMs <= 0L && update.lastError.isEmpty())) {
            updState = getContext().getString(R.string.overlay_update_never);
        } else if (update.installing) {
            updState = getContext().getString(R.string.overlay_update_in_progress, update.tagName);
        } else if (!update.lastError.isEmpty()) {
            updState = getContext().getString(R.string.overlay_status_error, update.lastError);
        } else if (update.updateAvailable) {
            updState = getContext().getString(R.string.overlay_update_available, update.tagName);
        } else {
            updState = getContext().getString(R.string.overlay_update_up_to_date, build.versionName);
        }
        updateStatusText.setText(getContext().getString(
                R.string.overlay_update_info, cfg.autoUpdateRepo, cfg.autoUpdateCheckIntervalHours, updState));
        btnInstallUpdate.setText(update != null && update.updateAvailable
                ? getContext().getString(R.string.overlay_action_install_version, update.tagName)
                : getContext().getString(R.string.overlay_action_install_update));
        btnAutoUpdateToggle.setText(getContext().getString(R.string.overlay_action_toggle_autoupdate,
                getContext().getString(cfg.autoUpdateEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));
    }

    public void applyPalette(Palette p) {
        this.palette = p;
        setBackgroundColor(p.scrim);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((p.surface & 0x00FFFFFF) | 0xF5000000);
        bg.setCornerRadius(px(p.panelRadiusDp));
        bg.setStroke(Math.max(1, px(1.5f)), p.onEdge);
        panel.setBackground(bg);

        titleView.setTextColor(p.ink);
        subtitleView.setTextColor(p.inkDim);
        for (TextView h : sectionHeaders) {
            h.setTextColor(p.ring);
        }

        themeFolderInfo.setTextColor(p.muted);
        serverStatusText.setTextColor(p.inkDim);
        telemetryStatusText.setTextColor(p.inkDim);
        updateStatusText.setTextColor(p.inkDim);
        pinsSummaryText.setTextColor(p.inkDim);
        favoritesHintText.setTextColor(p.muted);
        buildInfoText.setTextColor(p.muted);

        for (int i = 0; i < tabButtons.length; i++) {
            styleTab(tabButtons[i], i == activeTab, tabButtons[i].hasFocus());
        }
        styleButton(btnClose, btnClose.hasFocus());
        styleButton(btnReloadThemes, btnReloadThemes.hasFocus());
        styleButton(btnSplash, btnSplash.hasFocus());
        styleButton(btnClock, btnClock.hasFocus());
        styleButton(btnPush, btnPush.hasFocus());
        styleButton(btnTelemetryToggle, btnTelemetryToggle.hasFocus());
        styleButton(btnResetPins, btnResetPins.hasFocus());
        styleButton(btnUnhideAll, btnUnhideAll.hasFocus());
        styleButton(btnCheckUpdate, btnCheckUpdate.hasFocus());
        styleButton(btnInstallUpdate, btnInstallUpdate.hasFocus());
        styleButton(btnAutoUpdateToggle, btnAutoUpdateToggle.hasFocus());
        styleButton(btnSystemSettings, btnSystemSettings.hasFocus());
    }

    private void selectTab(int idx) {
        activeTab = Math.max(0, Math.min(tabPages.length - 1, idx));
        for (int i = 0; i < tabPages.length; i++) {
            tabPages[i].setVisibility(i == activeTab ? View.VISIBLE : View.GONE);
            styleTab(tabButtons[i], i == activeTab, tabButtons[i].hasFocus());
        }
    }

    private void rebuildThemeGrid(String activeThemeId) {
        themeGrid.removeAllViews();
        List<ThemeTokens> all = themeRegistry.listThemes();
        int cols = 3;
        LinearLayout row = null;
        for (int i = 0; i < all.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = px(8);
                themeGrid.addView(row, rlp);
            }
            ThemeTokens t = all.get(i);
            boolean isActive = t.id.equals(activeThemeId);
            LinearLayout card = buildThemeCard(t, isActive);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % cols != 0) clp.leftMargin = px(10);
            row.addView(card, clp);
        }
        // Pad partial final row so cards keep uniform width
        if (row != null) {
            int rem = all.size() % cols;
            if (rem != 0) {
                for (int j = rem; j < cols; j++) {
                    View spacer = new View(getContext());
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
                    slp.leftMargin = px(10);
                    row.addView(spacer, slp);
                }
            }
        }
    }

    private LinearLayout buildThemeCard(final ThemeTokens theme, final boolean isActive) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(px(12), px(10), px(12), px(10));
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) card.setDefaultFocusHighlightEnabled(false);

        // 3-color live swatch stack (bg, accent, ring)
        LinearLayout swatches = new LinearLayout(getContext());
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        swatches.addView(colorDot(theme.bg), swatchLp(0));
        swatches.addView(colorDot(theme.accent), swatchLp(4));
        swatches.addView(colorDot(theme.ring), swatchLp(4));
        card.addView(swatches);

        LinearLayout info = new LinearLayout(getContext());
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = px(10);

        TextView name = text(theme.name, 14, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTextColor(palette.ink);
        info.addView(name);

        String srcLabel = ThemeTokens.SOURCE_FOLDER.equals(theme.source)
                ? getContext().getString(R.string.overlay_theme_source_folder)
                : getContext().getString(R.string.overlay_theme_source_builtin);
        String metaStr = isActive
                ? getContext().getString(R.string.overlay_theme_card_meta,
                        srcLabel, getContext().getString(R.string.overlay_theme_active))
                : srcLabel;
        TextView meta = text(metaStr, 11, false);
        meta.setTextColor(isActive ? palette.ring : palette.muted);
        info.addView(meta);
        card.addView(info, ilp);

        styleThemeCard(card, isActive, false);
        card.setOnFocusChangeListener((v, has) -> styleThemeCard(card, isActive, has));
        card.setOnClickListener(v -> {
            if (currentConfig != null) {
                callbacks.onUpdateConfig(currentConfig.toBuilder()
                        .theme(theme.id)
                        .themeOverridesJson("")
                        .build());
            }
        });
        return card;
    }

    private void styleThemeCard(LinearLayout card, boolean isActive, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(12));
        if (focused) {
            d.setColor(palette.onFill);
            d.setStroke(Math.max(2, px(2)), palette.ring);
        } else if (isActive) {
            d.setColor(palette.raised);
            d.setStroke(Math.max(2, px(1.5f)), palette.onEdge);
        } else {
            d.setColor(palette.raised);
            d.setStroke(1, palette.hair);
        }
        card.setBackground(d);
    }

    private View colorDot(int color) {
        View v = new View(getContext());
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        d.setStroke(1, 0x44FFFFFF);
        v.setBackground(d);
        return v;
    }

    private LinearLayout.LayoutParams swatchLp(int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(14), px(14));
        lp.leftMargin = px(leftDp);
        return lp;
    }

    private void toggleSplash() {
        if (currentConfig == null) return;
        callbacks.onUpdateConfig(currentConfig.toBuilder().splashEnabled(!currentConfig.splashEnabled).build());
    }

    private void toggleClock() {
        if (currentConfig == null) return;
        callbacks.onUpdateConfig(currentConfig.toBuilder().showClock(!currentConfig.showClock).build());
    }

    private void toggleTelemetry() {
        if (currentConfig == null) return;
        callbacks.onUpdateConfig(currentConfig.toBuilder().otlpEnabled(!currentConfig.otlpEnabled).build());
    }

    private void toggleAutoUpdate() {
        if (currentConfig == null) return;
        callbacks.onUpdateConfig(
                currentConfig.toBuilder().autoUpdateEnabled(!currentConfig.autoUpdateEnabled).build());
    }

    private void resetPins() {
        if (currentConfig == null) return;
        callbacks.onUpdateConfig(currentConfig.toBuilder().pinnedPackages(LauncherConfig.DEFAULT_PINS).build());
    }

    private void unhideAll() {
        if (currentConfig == null) return;
        callbacks.onUpdateConfig(currentConfig.toBuilder().hiddenPackages(new ArrayList<String>()).build());
    }

    private LinearLayout createPage(Context context) {
        LinearLayout ll = new LinearLayout(context);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setVisibility(View.GONE);
        return ll;
    }

    private TextView sectionHeader(String label) {
        TextView tv = text(label.toUpperCase(Locale.US), 12, true);
        tv.setTextColor(palette.ring);
        tv.setLetterSpacing(0.08f);
        tv.setPadding(0, px(10), 0, px(4));
        sectionHeaders.add(tv);
        return tv;
    }

    private TextView infoText(String value) {
        TextView tv = text(value, 13, false);
        tv.setLineSpacing(px(3), 1f);
        tv.setPadding(0, 0, 0, px(8));
        return tv;
    }

    private LinearLayout actionRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, px(2), 0, px(6));
        return row;
    }

    private LinearLayout.LayoutParams rowItemLp(int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(leftDp);
        return lp;
    }

    private TextView actionButton(String label, OnClickListener listener) {
        TextView btn = text(label, 14, true);
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) btn.setDefaultFocusHighlightEnabled(false);
        btn.setPadding(px(16), px(9), px(16), px(9));
        btn.setOnClickListener(listener);
        btn.setOnFocusChangeListener((v, has) -> styleButton((TextView) v, has));
        styleButton(btn, false);
        return btn;
    }

    private void styleTab(TextView tab, boolean selected, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(10));
        if (focused) {
            d.setColor(palette.onFill);
            d.setStroke(Math.max(2, px(2)), palette.ring);
            tab.setTextColor(palette.ink);
        } else if (selected) {
            d.setColor(palette.onFill);
            d.setStroke(1, palette.onEdge);
            tab.setTextColor(palette.onText);
        } else {
            d.setColor(0x00000000);
            d.setStroke(1, palette.hair);
            tab.setTextColor(palette.muted);
        }
        tab.setBackground(d);
    }

    private void styleButton(TextView btn, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(10));
        if (focused) {
            d.setColor(palette.onFill);
            d.setStroke(Math.max(2, px(2)), palette.ring);
            btn.setTextColor(palette.ink);
        } else {
            d.setColor(palette.raised);
            d.setStroke(1, palette.hair);
            btn.setTextColor(palette.inkDim);
        }
        btn.setBackground(d);
    }

    private TextView text(String str, float sizeDp, boolean bold) {
        TextView tv = new TextView(getContext());
        tv.setText(str);
        tv.setTextColor(palette.ink);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeDp * s);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private int px(float v) {
        return Math.round(v * s);
    }
}
