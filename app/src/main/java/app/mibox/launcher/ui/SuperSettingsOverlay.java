package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.mibox.launcher.R;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.PermissionStatus;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Tabbed, D-pad navigable RJ Super Launcher Settings modal frame with strict focus trapping
 * and focus preservation across live theme & permission refreshes.
 */
public final class SuperSettingsOverlay extends FrameLayout {

    public interface Callbacks {
        void onUpdateConfig(LauncherConfig updated);
        void onPushTelemetryNow();
        void onCheckForUpdate();
        void onInstallUpdate(boolean force);
        void onReloadThemes();
        void onOpenPermission(PermissionStatus.Item item);
        void onRefreshPermissions();
        void onOpenAppPermissions();
        void onOpenSystemSettings();
        void onClose();
    }

    private final float s;
    private final ThemeRegistry themeRegistry;
    private final LinearLayout panel;
    private final TextView titleView;
    private final TextView subtitleView;
    private final TextView btnClose;
    private final TextView[] tabButtons = new TextView[5];
    private final SettingsTabsController tabs;

    private int activeTab = SettingsTabsController.TAB_THEMES;
    private Palette palette = Palette.NAVY;

    public SuperSettingsOverlay(
            Context context, float scale, BuildMetadata build,
            ThemeRegistry themeRegistry, Callbacks callbacks) {
        super(context);
        this.s = scale;
        this.themeRegistry = themeRegistry;

        setBackgroundColor(palette.scrim);
        setClickable(true);
        setVisibility(View.GONE);

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(28), px(20), px(28), px(20));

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
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnClose = actionButton(context.getString(R.string.overlay_action_close), v -> callbacks.onClose());
        headerRow.addView(btnClose, rowItemLp(12));
        panel.addView(headerRow);

        LinearLayout tabBar = new LinearLayout(context);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setPadding(0, px(14), 0, px(10));
        int[] tabLabels = {
                R.string.overlay_tab_themes, R.string.overlay_tab_network,
                R.string.overlay_tab_apps, R.string.overlay_tab_permissions, R.string.overlay_tab_system
        };
        for (int i = 0; i < tabButtons.length; i++) {
            final int idx = i;
            TextView tab = actionButton(context.getString(tabLabels[i]), v -> selectTab(idx));
            tab.setPadding(px(13), px(8), px(13), px(8));
            tab.setOnFocusChangeListener((v, has) -> {
                if (has && activeTab != idx) selectTab(idx);
                else styleTab(tab, idx == activeTab, has);
            });
            tabButtons[i] = tab;
            tabBar.addView(tab, rowItemLp(i == 0 ? 0 : 8));
        }
        panel.addView(tabBar);

        tabs = new SettingsTabsController(context, scale, build, themeRegistry, callbacks);
        for (LinearLayout page : tabs.pages) panel.addView(page);
        tabs.bindTabButtons(tabButtons);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new FrameLayout.LayoutParams(px(920), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        selectTab(SettingsTabsController.TAB_THEMES);
        applyPalette(Palette.NAVY);
    }

    public void show(LauncherConfig cfg, TelemetryStatus telemetry, UpdateStatus update) {
        if (update != null && update.updateAvailable) selectTab(SettingsTabsController.TAB_SYSTEM);
        refresh(cfg, telemetry, update);
        setVisibility(View.VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(180).start();
        post(() -> tabButtons[activeTab].requestFocus());
    }

    public void hide() { setVisibility(View.GONE); }
    public boolean isShowing() { return getVisibility() == View.VISIBLE; }

    public void refresh(LauncherConfig cfg, TelemetryStatus telemetry, UpdateStatus update) {
        boolean hadFocus = isShowing() && findFocus() != null;
        ThemeTokens resolved = themeRegistry.resolve(cfg.theme, cfg.parsedThemeOverrides());
        applyPalette(Palette.fromTokens(resolved));
        titleView.setText(!cfg.settingsTitle.isEmpty() ? cfg.settingsTitle : resolved.settingsTitle);
        PermissionStatus perms = tabs.refresh(cfg, telemetry, update, palette);
        tabButtons[SettingsTabsController.TAB_PERMISSIONS].setText(perms.allGranted
                ? getContext().getString(R.string.overlay_tab_permissions_ok)
                : getContext().getString(R.string.overlay_tab_permissions_count, perms.grantedCount, perms.totalCount));
        wireHeaderAndTabFocus();
        if (hadFocus && findFocus() == null) {
            tabButtons[activeTab].requestFocus();
        }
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
        for (int i = 0; i < tabButtons.length; i++) styleTab(tabButtons[i], i == activeTab, tabButtons[i].hasFocus());
        styleButton(btnClose, btnClose.hasFocus());
        tabs.applyPalette(p);
    }

    private void selectTab(int idx) {
        activeTab = Math.max(0, Math.min(tabs.pages.length - 1, idx));
        for (int i = 0; i < tabs.pages.length; i++) {
            tabs.pages[i].setVisibility(i == activeTab ? View.VISIBLE : View.GONE);
            styleTab(tabButtons[i], i == activeTab, tabButtons[i].hasFocus());
        }
        wireHeaderAndTabFocus();
    }

    private void wireHeaderAndTabFocus() {
        int closeId = btnClose.getId();
        int activeTabId = tabButtons[activeTab].getId();
        btnClose.setNextFocusLeftId(closeId);
        btnClose.setNextFocusRightId(closeId);
        btnClose.setNextFocusUpId(closeId);
        btnClose.setNextFocusDownId(activeTabId);

        int firstInPage = tabs.getFirstFocusableIdForTab(activeTab);
        for (int i = 0; i < tabButtons.length; i++) {
            TextView tab = tabButtons[i];
            int id = tab.getId();
            tab.setNextFocusUpId(closeId);
            tab.setNextFocusLeftId(i > 0 ? tabButtons[i - 1].getId() : id);
            tab.setNextFocusRightId(i < tabButtons.length - 1 ? tabButtons[i + 1].getId() : id);
            tab.setNextFocusDownId(firstInPage != View.NO_ID ? firstInPage : id);
        }
    }

    private LinearLayout.LayoutParams rowItemLp(int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(leftDp);
        return lp;
    }

    private TextView actionButton(String label, OnClickListener listener) {
        TextView btn = text(label, 14, true);
        btn.setId(View.generateViewId());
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
        d.setColor(focused ? palette.onFill : palette.raised);
        d.setStroke(focused ? Math.max(2, px(2)) : 1, focused ? palette.ring : palette.hair);
        btn.setTextColor(focused ? palette.ink : palette.inkDim);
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

    private int px(float v) { return Math.round(v * s); }
}
