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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.R;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.server.SuperLauncherService;
import app.mibox.launcher.telemetry.HostMetricsCollector;

/**
 * Unobtrusive, D-pad & mouse navigable RJ Super Launcher control panel showing:
 * - Embedded LAN REST API & MCP URL + running/auth status
 * - OpenObserve OTLP hostmetrics status + Push Now + Enable/Disable toggle
 * - Live UI appearance toggles (theme, splash, clock) & pin/hidden summary
 * - Build version, short Git SHA, and UTC timestamp
 */
public final class SuperSettingsOverlay extends FrameLayout {

    public interface Callbacks {
        void onUpdateConfig(LauncherConfig updated);
        void onPushTelemetryNow();
        void onOpenSystemSettings();
        void onClose();
    }

    private final float s;
    private final Callbacks callbacks;
    private final BuildMetadata build;

    private final LinearLayout panel;
    private final TextView serverStatusText;
    private final TextView telemetryStatusText;
    private final TextView pinsSummaryText;
    private final TextView buildInfoText;
    private final TextView btnPush;
    private final TextView btnTelemetryToggle;
    private final TextView btnTheme;
    private final TextView btnSplash;
    private final TextView btnClock;
    private final TextView btnSystemSettings;
    private final TextView btnClose;

    private Palette palette = Palette.NAVY;
    private LauncherConfig currentConfig;

    public SuperSettingsOverlay(Context context, float scale, BuildMetadata build, Callbacks callbacks) {
        super(context);
        this.s = scale;
        this.build = build;
        this.callbacks = callbacks;

        setBackgroundColor(0xB8040812);
        setClickable(true);
        setVisibility(View.GONE);

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(28), px(24), px(28), px(24));

        TextView title = text(context.getString(R.string.overlay_title), 26, true);
        TextView subtitle = text(context.getString(R.string.overlay_subtitle), 14, false);
        subtitle.setPadding(0, px(2), 0, px(14));
        panel.addView(title);
        panel.addView(subtitle);

        panel.addView(sectionHeader(context.getString(R.string.overlay_section_server)));
        serverStatusText = infoText("");
        panel.addView(serverStatusText);

        panel.addView(sectionHeader(context.getString(R.string.overlay_section_telemetry)));
        telemetryStatusText = infoText("");
        panel.addView(telemetryStatusText);

        LinearLayout telemetryRow = actionRow();
        btnPush = actionButton(context.getString(R.string.overlay_action_push), v -> callbacks.onPushTelemetryNow());
        btnTelemetryToggle = actionButton("", v -> toggleTelemetry());
        telemetryRow.addView(btnPush, rowItemLp(0));
        telemetryRow.addView(btnTelemetryToggle, rowItemLp(12));
        panel.addView(telemetryRow);

        panel.addView(sectionHeader(context.getString(R.string.overlay_section_appearance)));
        pinsSummaryText = infoText("");
        panel.addView(pinsSummaryText);

        LinearLayout appearanceRow = actionRow();
        btnTheme = actionButton("", v -> cycleTheme());
        btnSplash = actionButton("", v -> toggleSplash());
        btnClock = actionButton("", v -> toggleClock());
        appearanceRow.addView(btnTheme, rowItemLp(0));
        appearanceRow.addView(btnSplash, rowItemLp(12));
        appearanceRow.addView(btnClock, rowItemLp(12));
        panel.addView(appearanceRow);

        panel.addView(sectionHeader(context.getString(R.string.overlay_section_about)));
        buildInfoText = infoText(build.compactLabel() + "\n" + context.getString(R.string.app_menu_hint));
        panel.addView(buildInfoText);

        LinearLayout footerRow = actionRow();
        btnSystemSettings = actionButton(context.getString(R.string.overlay_action_system_settings),
                v -> callbacks.onOpenSystemSettings());
        btnClose = actionButton(context.getString(R.string.overlay_action_close), v -> callbacks.onClose());
        footerRow.addView(btnSystemSettings, rowItemLp(0));
        footerRow.addView(btnClose, rowItemLp(12));
        panel.addView(footerRow);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(760), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        addView(scroll, lp);
        applyPalette(Palette.NAVY);
    }

    public void show(LauncherConfig cfg, TelemetryStatus telemetry) {
        refresh(cfg, telemetry);
        setVisibility(View.VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(180).start();
        post(btnPush::requestFocus);
    }

    public void hide() {
        setVisibility(View.GONE);
    }

    public boolean isShowing() {
        return getVisibility() == View.VISIBLE;
    }

    public void refresh(LauncherConfig cfg, TelemetryStatus telemetry) {
        this.currentConfig = cfg;
        applyPalette(Palette.forTheme(cfg.theme));

        String ip = HostMetricsCollector.resolveLanIpv4();
        int port = SuperLauncherService.getActivePort();
        boolean running = SuperLauncherService.isServerRunning();
        String statusWord = getContext().getString(
                running ? R.string.overlay_status_running : R.string.overlay_status_stopped);
        String authWord = getContext().getString(
                cfg.hasApiAuth() ? R.string.overlay_auth_protected : R.string.overlay_auth_open);
        serverStatusText.setText(String.format(Locale.US,
                "%s  •  %s\nREST: http://%s:%d/api/v1   |   MCP: http://%s:%d/mcp",
                statusWord, authWord, ip, port, ip, port));

        String telState;
        if (telemetry == null || telemetry.lastPushEpochMs <= 0L) {
            telState = getContext().getString(R.string.overlay_status_never);
        } else if (telemetry.lastPushOk) {
            String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(telemetry.lastPushEpochMs));
            telState = getContext().getString(R.string.overlay_status_ok, telemetry.totalPushes) + " at " + time;
        } else {
            telState = getContext().getString(R.string.overlay_status_error, telemetry.lastError);
        }
        String endpointLabel = cfg.otlpEndpoint.isEmpty() ? "(not configured)" : cfg.otlpEndpoint;
        telemetryStatusText.setText(String.format(Locale.US,
                "Host: %s  •  Interval: %ds  •  %s\nEndpoint: %s",
                cfg.hostName, cfg.otlpIntervalSec, telState, endpointLabel));

        pinsSummaryText.setText(getContext().getString(
                R.string.overlay_pins_summary, cfg.pinnedPackages.size(), cfg.hiddenPackages.size()));

        btnTelemetryToggle.setText(getContext().getString(R.string.overlay_action_toggle_telemetry,
                getContext().getString(cfg.otlpEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));
        btnTheme.setText(getContext().getString(R.string.overlay_action_cycle_theme, cfg.theme));
        btnSplash.setText(getContext().getString(R.string.overlay_action_toggle_splash,
                getContext().getString(cfg.splashEnabled ? R.string.overlay_enabled : R.string.overlay_disabled)));
        btnClock.setText(getContext().getString(R.string.overlay_action_toggle_clock,
                getContext().getString(cfg.showClock ? R.string.overlay_enabled : R.string.overlay_disabled)));
    }

    public void applyPalette(Palette p) {
        this.palette = p;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((p.surface & 0x00FFFFFF) | 0xF5000000);
        bg.setCornerRadius(px(18));
        bg.setStroke(Math.max(1, px(1.5f)), p.onEdge);
        panel.setBackground(bg);

        serverStatusText.setTextColor(p.inkDim);
        telemetryStatusText.setTextColor(p.inkDim);
        pinsSummaryText.setTextColor(p.inkDim);
        buildInfoText.setTextColor(p.muted);

        styleButton(btnPush, btnPush.hasFocus());
        styleButton(btnTelemetryToggle, btnTelemetryToggle.hasFocus());
        styleButton(btnTheme, btnTheme.hasFocus());
        styleButton(btnSplash, btnSplash.hasFocus());
        styleButton(btnClock, btnClock.hasFocus());
        styleButton(btnSystemSettings, btnSystemSettings.hasFocus());
        styleButton(btnClose, btnClose.hasFocus());
    }

    private void cycleTheme() {
        if (currentConfig == null) return;
        List<String> themes = LauncherConfig.VALID_THEMES;
        int idx = themes.indexOf(currentConfig.theme);
        String next = themes.get((idx + 1) % themes.size());
        callbacks.onUpdateConfig(currentConfig.toBuilder().theme(next).build());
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

    private TextView sectionHeader(String label) {
        TextView tv = text(label.toUpperCase(Locale.US), 12, true);
        tv.setTextColor(palette.ring);
        tv.setLetterSpacing(0.08f);
        tv.setPadding(0, px(12), 0, px(4));
        return tv;
    }

    private TextView infoText(String value) {
        TextView tv = text(value, 14, false);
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
        btn.setPadding(px(16), px(10), px(16), px(10));
        btn.setOnClickListener(listener);
        btn.setOnFocusChangeListener((v, has) -> styleButton((TextView) v, has));
        styleButton(btn, false);
        return btn;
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
