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
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.R;
import app.mibox.launcher.domain.FocusGrid;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * 3-column D-pad navigable visual theme switcher grid with live 3-color swatches,
 * explicit focus graph wiring, and focus preservation across live theme hot-reloads.
 */
final class ThemeCardGrid extends LinearLayout {

    interface OnThemeSelected {
        void onSelect(ThemeTokens theme);
    }

    private static final int COLS = 3;

    private final float s;
    private final OnThemeSelected listener;
    private final List<LinearLayout> cards = new ArrayList<>();
    private Palette palette = Palette.NAVY;
    private String pendingFocusThemeId;
    private int upTargetId = View.NO_ID;
    private int downTargetId = View.NO_ID;

    ThemeCardGrid(Context context, float scale, OnThemeSelected listener) {
        super(context);
        this.s = scale;
        this.listener = listener;
        setOrientation(VERTICAL);
    }

    void setBoundaryTargets(int upId, int downId) {
        this.upTargetId = upId;
        this.downTargetId = downId;
        wireFocusGraph();
    }

    int getFirstCardId() {
        return cards.isEmpty() ? View.NO_ID : cards.get(0).getId();
    }

    int getLastRowCardId() {
        if (cards.isEmpty()) return View.NO_ID;
        int lastRowStart = ((cards.size() - 1) / COLS) * COLS;
        return cards.get(lastRowStart).getId();
    }

    void render(List<ThemeTokens> themes, String activeThemeId, Palette activePalette) {
        this.palette = activePalette != null ? activePalette : Palette.NAVY;

        View currentFocused = findFocus();
        String restoreId = pendingFocusThemeId;
        if (restoreId == null && currentFocused != null && currentFocused.getTag() instanceof String) {
            restoreId = (String) currentFocused.getTag();
        }
        pendingFocusThemeId = null;

        removeAllViews();
        cards.clear();

        LinearLayout row = null;
        LinearLayout focusTarget = null;
        for (int i = 0; i < themes.size(); i++) {
            if (i % COLS == 0) {
                row = new LinearLayout(getContext());
                row.setOrientation(HORIZONTAL);
                LayoutParams rlp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = px(8);
                addView(row, rlp);
            }
            ThemeTokens t = themes.get(i);
            boolean isActive = t.id.equals(activeThemeId);
            LinearLayout card = buildThemeCard(t, isActive);
            LayoutParams clp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % COLS != 0) clp.leftMargin = px(10);
            row.addView(card, clp);
            cards.add(card);
            if (restoreId != null && restoreId.equals(t.id)) {
                focusTarget = card;
            }
        }
        if (row != null) {
            int rem = themes.size() % COLS;
            if (rem != 0) {
                for (int j = rem; j < COLS; j++) {
                    View spacer = new View(getContext());
                    LayoutParams slp = new LayoutParams(0, 1, 1f);
                    slp.leftMargin = px(10);
                    row.addView(spacer, slp);
                }
            }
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
        int n = cards.size();
        for (int i = 0; i < n; i++) {
            View v = cards.get(i);
            int id = v.getId();
            int l = FocusGrid.left(i, COLS);
            int r = FocusGrid.right(i, n, COLS);
            int u = FocusGrid.up(i, COLS);
            int d = FocusGrid.down(i, n, COLS);

            v.setNextFocusLeftId(l != FocusGrid.NONE ? cards.get(l).getId() : id);
            v.setNextFocusRightId(r != FocusGrid.NONE ? cards.get(r).getId() : id);
            v.setNextFocusUpId(u != FocusGrid.NONE ? cards.get(u).getId()
                    : (upTargetId != View.NO_ID ? upTargetId : id));
            v.setNextFocusDownId(d != FocusGrid.NONE ? cards.get(d).getId()
                    : (downTargetId != View.NO_ID ? downTargetId : id));
        }
    }

    private LinearLayout buildThemeCard(final ThemeTokens theme, final boolean isActive) {
        LinearLayout card = new LinearLayout(getContext());
        card.setId(View.generateViewId());
        card.setTag(theme.id);
        card.setOrientation(HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(px(12), px(10), px(12), px(10));
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        if (Build.VERSION.SDK_INT >= 26) card.setDefaultFocusHighlightEnabled(false);

        LinearLayout swatches = new LinearLayout(getContext());
        swatches.setOrientation(HORIZONTAL);
        swatches.addView(colorDot(theme.bg), swatchLp(0));
        swatches.addView(colorDot(theme.accent), swatchLp(4));
        swatches.addView(colorDot(theme.ring), swatchLp(4));
        card.addView(swatches);

        LinearLayout info = new LinearLayout(getContext());
        info.setOrientation(VERTICAL);
        LayoutParams ilp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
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
            pendingFocusThemeId = theme.id;
            if (listener != null) listener.onSelect(theme);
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

    private LayoutParams swatchLp(int leftDp) {
        LayoutParams lp = new LayoutParams(px(14), px(14));
        lp.leftMargin = px(leftDp);
        return lp;
    }

    private TextView text(String str, float sizeDp, boolean bold) {
        TextView tv = new TextView(getContext());
        tv.setText(str);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeDp * s);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private int px(float v) { return Math.round(v * s); }
}
