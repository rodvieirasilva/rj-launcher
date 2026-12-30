package app.mibox.launcher.ui;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import app.mibox.launcher.AppEntry;
import app.mibox.launcher.Pins;

/**
 * Focusable TV app tile displaying either an Android TV Leanback banner,
 * dominant-color radial wash + app icon, or a styled monogram placeholder.
 */
public final class AppCardView {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    public final FrameLayout root;
    public final int w;
    public final int h;
    public final int shelf;
    public final int idx;
    public int x;
    public int y;

    private final View wash;
    private final ImageView banner;
    private final FrameLayout iconBox;
    private final ImageView icon;
    private final TextView mono;
    private final TextView label;
    private final float scale;
    private final Palette palette;
    private boolean handledLongKey;

    public AppCardView(
            Context context,
            Palette palette,
            float scale,
            int w,
            int h,
            float radiusDp,
            float iconDp,
            float labelDp,
            int shelf,
            int idx,
            boolean isOther) {
        this.palette = palette;
        this.scale = scale;
        this.w = w;
        this.h = h;
        this.shelf = shelf;
        this.idx = idx;

        int radiusPx = px(radiusDp);
        root = new FrameLayout(context);
        root.setFocusable(true);
        root.setClickable(true);
        root.setLongClickable(true);
        root.setId(View.generateViewId());
        root.setTag(this);
        root.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    handledLongKey = false;
                    event.startTracking();
                    return false;
                }
                if (!handledLongKey && (event.isLongPress() || event.getRepeatCount() >= 1)) {
                    handledLongKey = true;
                    return v.performLongClick();
                }
                return handledLongKey;
            }
            if (event.getAction() == KeyEvent.ACTION_UP && handledLongKey) {
                handledLongKey = false;
                return true;
            }
            return false;
        });
        TvDrawables.hoverFocus(root);
        if (Build.VERSION.SDK_INT >= 26) root.setDefaultFocusHighlightEnabled(false);
        root.setClipChildren(true);
        root.setBackground(TvDrawables.rect(isOther ? palette.surface : palette.raised, radiusPx, 0, 0));
        root.setForeground(TvDrawables.rect(0x00000000, radiusPx, 1, isOther ? 0x2EFFFFFF : palette.hair));
        TvDrawables.roundClip(root, radiusPx);

        wash = new View(context);
        root.addView(wash, new FrameLayout.LayoutParams(MATCH, MATCH));
        banner = new ImageView(context);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.setVisibility(View.GONE);
        root.addView(banner, new FrameLayout.LayoutParams(MATCH, MATCH));

        int iconPx = px(iconDp);
        iconBox = new FrameLayout(context);
        TvDrawables.roundClip(iconBox, Math.round(iconPx * 0.22f));
        icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconBox.addView(icon, new FrameLayout.LayoutParams(MATCH, MATCH));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER_HORIZONTAL);
        ilp.topMargin = Math.round(h * 0.42f - iconPx / 2f);
        root.addView(iconBox, ilp);

        mono = new TextView(context);
        mono.setTextColor(palette.ink);
        mono.setTextSize(TypedValue.COMPLEX_UNIT_PX, iconDp * 0.55f * scale);
        mono.setSingleLine(true);
        mono.setTypeface(Typeface.DEFAULT_BOLD);
        mono.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER_HORIZONTAL);
        mlp.topMargin = ilp.topMargin;
        mono.setVisibility(View.GONE);
        root.addView(mono, mlp);

        Glyph glyph = new Glyph(context, Glyph.GRID, palette.onText);
        glyph.setVisibility(isOther ? View.VISIBLE : View.GONE);
        int gp = px(iconDp * 0.5f);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(gp, gp, Gravity.CENTER_HORIZONTAL);
        glp.topMargin = Math.round(h * 0.42f - gp / 2f);
        root.addView(glyph, glp);

        View labelBg = new View(context);
        labelBg.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000 | (palette.cardGradientEnd & 0x00FFFFFF), palette.cardGradientEnd}));
        root.addView(labelBg, new FrameLayout.LayoutParams(MATCH, Math.round(h * 0.4f), Gravity.BOTTOM));

        label = new TextView(context);
        label.setTextColor(palette.ink);
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, labelDp * scale);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setIncludeFontPadding(false);
        label.setGravity(Gravity.START);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        llp.leftMargin = px(12);
        llp.rightMargin = px(12);
        llp.bottomMargin = px(9);
        root.addView(label, llp);
    }

    public void bind(PackageManager pm, AppEntry e, Pins.Pin pin, boolean useBanner) {
        banner.setVisibility(View.GONE);
        iconBox.setVisibility(View.GONE);
        mono.setVisibility(View.GONE);
        int rPx = px(12);
        if (e == null) {
            label.setText(pin != null ? pin.label : "");
            label.setTextColor(palette.muted);
            root.setBackground(TvDrawables.rect(pin != null ? pin.tint : palette.raised, rPx, 0, 0));
            wash.setBackground(null);
            if (pin != null) {
                mono.setText(pin.monogram);
                mono.setVisibility(View.VISIBLE);
            }
            return;
        }
        label.setText(pin != null && Pins.presetForPackage(e.pkg) != null ? pin.label : e.label);
        label.setTextColor(palette.ink);
        Drawable b = useBanner ? TvDrawables.loadBanner(e, pm) : null;
        if (b != null) {
            root.setBackground(TvDrawables.rect(palette.raised, rPx, 0, 0));
            wash.setBackground(null);
            banner.setImageDrawable(b);
            banner.setVisibility(View.VISIBLE);
            return;
        }
        Drawable ic = e.info.loadIcon(pm);
        int dom = TvDrawables.dominantColor(ic, palette.accent);
        root.setBackground(TvDrawables.rect(TvDrawables.blend(dom, palette.raised, 0.22f), rPx, 0, 0));
        wash.setBackground(TvDrawables.radial(dom, 0.5f, 0.35f, w * 0.75f));
        icon.setImageDrawable(ic);
        iconBox.setVisibility(View.VISIBLE);
    }

    private int px(float dp) {
        return Math.round(dp * scale);
    }
}
