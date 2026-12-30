package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.R;
import app.mibox.launcher.domain.PermissionStatus;

/**
 * D-pad navigable permissions checklist rendered inside {@link SuperSettingsOverlay}.
 * Preserves focus across refreshes and wires explicit up/down/left/right D-pad navigation.
 */
final class PermissionsPanelView extends LinearLayout {

    interface OnSelectPermission {
        void onSelect(PermissionStatus.Item item);
    }

    private static final int OK_FILL = 0x2622C55E;
    private static final int OK_STROKE = 0x9922C55E;
    private static final int OK_TEXT = 0xFF4ADE80;
    private static final int WARN_FILL = 0x2BF59E0B;
    private static final int WARN_STROKE = 0xCCF59E0B;
    private static final int WARN_TEXT = 0xFFFBBF24;
    private static final int REQ_FILL = 0x2BEF4444;
    private static final int REQ_STROKE = 0xCCEF4444;
    private static final int REQ_TEXT = 0xFFF87171;

    private final float s;
    private final OnSelectPermission onSelect;
    private final TextView summaryBanner;
    private final LinearLayout rowsContainer;
    private final List<LinearLayout> rowViews = new ArrayList<>();
    private Palette palette = Palette.NAVY;
    private String pendingFocusPermId;
    private int upTargetId = View.NO_ID;
    private int downTargetId = View.NO_ID;

    PermissionsPanelView(Context context, float scale, OnSelectPermission onSelect) {
        super(context);
        this.s = scale;
        this.onSelect = onSelect;
        setOrientation(VERTICAL);

        summaryBanner = new TextView(context);
        summaryBanner.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13 * s);
        summaryBanner.setTypeface(Typeface.DEFAULT_BOLD);
        summaryBanner.setPadding(px(14), px(9), px(14), px(9));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = px(8);
        addView(summaryBanner, slp);

        rowsContainer = new LinearLayout(context);
        rowsContainer.setOrientation(VERTICAL);
        addView(rowsContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void setBoundaryTargets(int upId, int downId) {
        this.upTargetId = upId;
        this.downTargetId = downId;
        wireFocusGraph();
    }

    int getFirstRowId() { return rowViews.isEmpty() ? View.NO_ID : rowViews.get(0).getId(); }
    int getLastRowId() { return rowViews.isEmpty() ? View.NO_ID : rowViews.get(rowViews.size() - 1).getId(); }

    void render(PermissionStatus status, Palette p) {
        this.palette = p;
        Context ctx = getContext();

        View focused = findFocus();
        String restoreId = pendingFocusPermId;
        if (restoreId == null && focused != null && focused.getTag() instanceof String) {
            restoreId = (String) focused.getTag();
        }
        pendingFocusPermId = null;

        if (status.allGranted) {
            summaryBanner.setText(ctx.getString(R.string.perm_summary_all_ok, status.totalCount));
            summaryBanner.setTextColor(OK_TEXT);
            summaryBanner.setBackground(pill(OK_FILL, OK_STROKE, 10, 1));
        } else {
            summaryBanner.setText(ctx.getString(
                    R.string.perm_summary_missing, status.grantedCount, status.totalCount));
            boolean hasReqMissing = !status.allRequiredGranted;
            summaryBanner.setTextColor(hasReqMissing ? REQ_TEXT : WARN_TEXT);
            summaryBanner.setBackground(pill(
                    hasReqMissing ? REQ_FILL : WARN_FILL,
                    hasReqMissing ? REQ_STROKE : WARN_STROKE, 10, 1));
        }

        rowsContainer.removeAllViews();
        rowViews.clear();
        LinearLayout focusTarget = null;
        for (PermissionStatus.Item item : status.items) {
            LinearLayout row = buildRow(item);
            rowsContainer.addView(row, rowLayoutParams());
            rowViews.add(row);
            if (restoreId != null && restoreId.equals(item.id)) focusTarget = row;
        }
        wireFocusGraph();

        if (focusTarget != null) {
            final View target = focusTarget;
            target.requestFocus();
            post(() -> {
                if (isShown() && !target.hasFocus()) target.requestFocus();
            });
        }
    }

    private void wireFocusGraph() {
        int n = rowViews.size();
        for (int i = 0; i < n; i++) {
            View v = rowViews.get(i);
            int id = v.getId();
            v.setNextFocusLeftId(id);
            v.setNextFocusRightId(id);
            v.setNextFocusUpId(i > 0 ? rowViews.get(i - 1).getId()
                    : (upTargetId != View.NO_ID ? upTargetId : id));
            v.setNextFocusDownId(i < n - 1 ? rowViews.get(i + 1).getId()
                    : (downTargetId != View.NO_ID ? downTargetId : id));
        }
    }

    private LinearLayout buildRow(final PermissionStatus.Item item) {
        Context ctx = getContext();
        LinearLayout row = new LinearLayout(ctx);
        row.setId(View.generateViewId());
        row.setTag(item.id);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        row.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) row.setDefaultFocusHighlightEnabled(false);
        row.setPadding(px(14), px(8), px(14), px(8));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(VERTICAL);
        TextView title = new TextView(ctx);
        title.setText(item.label);
        title.setTextColor(palette.ink);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14 * s);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(title);

        TextView desc = new TextView(ctx);
        desc.setText(item.description);
        desc.setTextColor(palette.muted);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_PX, 11.5f * s);
        desc.setPadding(0, px(2), 0, 0);
        textCol.addView(desc);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = new TextView(ctx);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12 * s);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setPadding(px(10), px(5), px(10), px(5));
        if (item.granted) {
            badge.setText(ctx.getString(R.string.perm_badge_allowed));
            badge.setTextColor(OK_TEXT);
            badge.setBackground(pill(OK_FILL, OK_STROKE, 8, 1));
        } else {
            badge.setText(ctx.getString(R.string.perm_badge_enable));
            badge.setTextColor(item.required ? REQ_TEXT : WARN_TEXT);
            badge.setBackground(pill(
                    item.required ? REQ_FILL : WARN_FILL,
                    item.required ? REQ_STROKE : WARN_STROKE, 8, 1));
        }
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = px(12);
        row.addView(badge, blp);

        styleRow(row, item, false);
        row.setOnFocusChangeListener((v, has) -> styleRow(row, item, has));
        row.setOnClickListener(v -> {
            pendingFocusPermId = item.id;
            onSelect.onSelect(item);
        });
        return row;
    }

    private void styleRow(LinearLayout row, PermissionStatus.Item item, boolean focused) {
        int strokeColor = focused ? palette.ring
                : (item.granted ? palette.hair : (item.required ? REQ_STROKE : WARN_STROKE));
        int fillColor = focused ? palette.onFill : palette.raised;
        row.setBackground(pill(fillColor, strokeColor, 10, focused ? Math.max(2, px(2)) : 1));
    }

    private GradientDrawable pill(int fill, int stroke, int radiusDp, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(px(radiusDp));
        d.setStroke(strokePx, stroke);
        return d;
    }

    private LinearLayout.LayoutParams rowLayoutParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(6);
        return lp;
    }

    private int px(float v) { return Math.round(v * s); }
}
