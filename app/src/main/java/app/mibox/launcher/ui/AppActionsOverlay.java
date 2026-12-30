package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Fully themed TV D-pad modal overlay for long-press app actions (Launch, Favorites,
 * App Settings, Force Stop, Hide, Uninstall, Cancel). Replaces unthemed system AlertDialog
 * and strictly traps D-pad focus inside the dialog until dismissed.
 */
public final class AppActionsOverlay extends FrameLayout {

    public static final class ActionItem {
        public final String label;
        public final boolean destructive;
        public final Runnable onSelect;

        public ActionItem(String label, boolean destructive, Runnable onSelect) {
            this.label = label;
            this.destructive = destructive;
            this.onSelect = onSelect;
        }
    }

    public interface Host {
        void onActionsOpened();
        void onActionsClosed();
    }

    private static final int DESTRUCTIVE_TEXT = 0xFFF87171;
    private static final int DESTRUCTIVE_STROKE = 0xCCF87171;

    private final float s;
    private final Host host;
    private final LinearLayout panel;
    private final TextView titleView;
    private final TextView subtitleView;
    private final LinearLayout listContainer;
    private final List<TextView> rowViews = new ArrayList<>();
    private final List<Boolean> rowDestructive = new ArrayList<>();
    private Palette palette = Palette.NAVY;

    public AppActionsOverlay(Context context, float scale, Host host) {
        super(context);
        this.s = scale;
        this.host = host;

        setClickable(true);
        setVisibility(View.GONE);

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(26), px(22), px(26), px(20));

        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 22 * s);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(titleView);

        subtitleView = new TextView(context);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12.5f * s);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        subtitleView.setPadding(0, px(2), 0, px(14));
        panel.addView(subtitleView);

        listContainer = new LinearLayout(context);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        panel.addView(listContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addView(panel, new FrameLayout.LayoutParams(px(460), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        applyPalette(Palette.NAVY);
    }

    public boolean isShowing() {
        return getVisibility() == View.VISIBLE;
    }

    public void show(String title, String subtitle, List<ActionItem> items, Palette activePalette) {
        this.palette = activePalette != null ? activePalette : Palette.NAVY;
        titleView.setText(title);
        subtitleView.setText(subtitle);
        subtitleView.setVisibility(subtitle != null && !subtitle.isEmpty() ? View.VISIBLE : View.GONE);

        listContainer.removeAllViews();
        rowViews.clear();
        rowDestructive.clear();

        for (int i = 0; i < items.size(); i++) {
            final ActionItem item = items.get(i);
            TextView row = buildRow(item);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = px(7);
            listContainer.addView(row, lp);
            rowViews.add(row);
            rowDestructive.add(item.destructive);
        }

        // Trap D-pad focus cleanly inside the action list (wrap top <-> bottom, block left/right).
        int n = rowViews.size();
        for (int i = 0; i < n; i++) {
            TextView row = rowViews.get(i);
            int id = row.getId();
            row.setNextFocusLeftId(id);
            row.setNextFocusRightId(id);
            row.setNextFocusUpId(rowViews.get((i - 1 + n) % n).getId());
            row.setNextFocusDownId(rowViews.get((i + 1) % n).getId());
        }

        applyPalette(this.palette);
        host.onActionsOpened();
        setVisibility(View.VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(150).start();
        if (!rowViews.isEmpty()) {
            post(() -> rowViews.get(0).requestFocus());
        }
    }

    public void dismiss() {
        if (!isShowing()) return;
        setVisibility(View.GONE);
        host.onActionsClosed();
    }

    public void applyPalette(Palette p) {
        this.palette = p != null ? p : Palette.NAVY;
        setBackgroundColor(palette.scrim);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((palette.surface & 0x00FFFFFF) | 0xF5000000);
        bg.setCornerRadius(px(palette.panelRadiusDp));
        bg.setStroke(Math.max(1, px(1.5f)), palette.onEdge);
        panel.setBackground(bg);

        titleView.setTextColor(palette.ink);
        subtitleView.setTextColor(palette.muted);
        for (int i = 0; i < rowViews.size(); i++) {
            styleRow(rowViews.get(i), rowDestructive.get(i), rowViews.get(i).hasFocus());
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (isShowing() && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) dismiss();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private TextView buildRow(final ActionItem item) {
        TextView btn = new TextView(getContext());
        btn.setId(View.generateViewId());
        btn.setText(item.label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * s);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(px(16), px(11), px(16), px(11));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) btn.setDefaultFocusHighlightEnabled(false);
        btn.setOnFocusChangeListener((v, has) -> styleRow(btn, item.destructive, has));
        btn.setOnClickListener(v -> {
            dismiss();
            if (item.onSelect != null) item.onSelect.run();
        });
        styleRow(btn, item.destructive, false);
        return btn;
    }

    private void styleRow(TextView btn, boolean destructive, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(10));
        d.setColor(focused ? palette.onFill : palette.raised);
        int strokeColor = focused ? (destructive ? DESTRUCTIVE_STROKE : palette.ring) : palette.hair;
        d.setStroke(focused ? Math.max(2, px(2)) : 1, strokeColor);
        btn.setTextColor(destructive ? DESTRUCTIVE_TEXT : (focused ? palette.ink : palette.inkDim));
        btn.setBackground(d);
    }

    private int px(float v) { return Math.round(v * s); }
}
