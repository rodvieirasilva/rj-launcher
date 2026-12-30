package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Shared TV Settings UI primitives (D-pad focusable buttons, horizontal focus row wiring,
 * styled pills) used by {@link SuperSettingsOverlay} and {@link SettingsTabsController}.
 */
final class SettingsUiWidgets {

    private SettingsUiWidgets() {}

    static TextView text(Context ctx, float s, Palette palette, String str, float sizeDp, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(str);
        tv.setTextColor(palette.ink);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeDp * s);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    static TextView actionButton(
            Context ctx, float s, Palette palette, String label,
            View.OnClickListener listener, View.OnFocusChangeListener focusListener) {
        TextView btn = text(ctx, s, palette, label, 14, true);
        btn.setId(View.generateViewId());
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) btn.setDefaultFocusHighlightEnabled(false);
        btn.setPadding(Math.round(16 * s), Math.round(9 * s), Math.round(16 * s), Math.round(9 * s));
        btn.setOnClickListener(listener);
        btn.setOnFocusChangeListener(focusListener);
        styleButton(btn, s, palette, false);
        return btn;
    }

    static void styleButton(TextView btn, float s, Palette palette, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(Math.round(10 * s));
        d.setColor(focused ? palette.onFill : palette.raised);
        d.setStroke(focused ? Math.max(2, Math.round(2 * s)) : 1, focused ? palette.ring : palette.hair);
        btn.setTextColor(focused ? palette.ink : palette.inkDim);
        btn.setBackground(d);
    }

    static void styleTab(TextView tab, float s, Palette palette, boolean selected, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(Math.round(10 * s));
        if (focused) {
            d.setColor(palette.onFill);
            d.setStroke(Math.max(2, Math.round(2 * s)), palette.ring);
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

    static LinearLayout.LayoutParams rowItemLp(float s, int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Math.round(leftDp * s);
        return lp;
    }

    static void wireHorizontalRow(View[] row, int upId, int downId) {
        for (int i = 0; i < row.length; i++) {
            int id = row[i].getId();
            row[i].setNextFocusLeftId(i > 0 ? row[i - 1].getId() : id);
            row[i].setNextFocusRightId(i < row.length - 1 ? row[i + 1].getId() : id);
            row[i].setNextFocusUpId(upId != View.NO_ID ? upId : id);
            row[i].setNextFocusDownId(downId != View.NO_ID ? downId : id);
        }
    }
}
