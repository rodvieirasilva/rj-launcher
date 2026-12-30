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
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import app.mibox.launcher.R;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Top-right TV home header: optional brand badge, configurable header title (with optional vector heart),
 * live clock, and system/super settings gear pill.
 */
public final class HomeHeaderView {

    public interface Callbacks {
        void onGearClick();
        void onGearLongClick();
        boolean onGearDown();
    }

    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final PathInterpolator OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);

    private final Context ctx;
    private final float s;
    private final float u;
    private final Typeface monoFace;

    public final LinearLayout root;
    public final FrameLayout gearBtn;
    private final FrameLayout brandMark;
    private final LinearLayout brandRow;
    private final TextClock clock;
    private final Glyph gearGlyph;
    private Palette palette = Palette.NAVY;

    public HomeHeaderView(Context context, float s, float u, Palette initialPalette, Callbacks callbacks) {
        this.ctx = context;
        this.s = s;
        this.u = u;
        this.palette = initialPalette;
        this.monoFace = Typeface.createFromAsset(context.getAssets(), "fonts/JetBrainsMonoNerdFont-Regular.ttf");

        root = new LinearLayout(context);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setClipChildren(false);

        brandMark = new FrameLayout(context);
        root.addView(brandMark, new LinearLayout.LayoutParams(px(24), px(24)));

        brandRow = new LinearLayout(context);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WRAP, WRAP);
        blp.leftMargin = px(8);
        root.addView(brandRow, blp);

        clock = new TextClock(context);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(palette.ink);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(20));
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clock.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(WRAP, WRAP);
        clp.leftMargin = px(24);
        root.addView(clock, clp);

        gearBtn = new FrameLayout(context);
        gearBtn.setId(View.generateViewId());
        TvDrawables.hoverFocus(gearBtn);
        gearBtn.setFocusable(true);
        gearBtn.setClickable(true);
        gearBtn.setContentDescription(context.getString(R.string.settings));
        if (Build.VERSION.SDK_INT >= 26) gearBtn.setDefaultFocusHighlightEnabled(false);
        gearBtn.setBackground(gearBg(false));
        gearGlyph = new Glyph(context, Glyph.GEAR, palette.ink);
        gearBtn.addView(gearGlyph, new FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER));
        gearBtn.setOnClickListener(v -> callbacks.onGearClick());
        gearBtn.setOnLongClickListener(v -> {
            callbacks.onGearLongClick();
            return true;
        });
        gearBtn.setOnFocusChangeListener((v, has) -> {
            v.setBackground(gearBg(has));
            v.animate().cancel();
            v.animate().setStartDelay(0).scaleX(has ? 1.12f : 1f).scaleY(has ? 1.12f : 1f)
                    .setDuration(200).setInterpolator(OUT).start();
        });
        gearBtn.setOnKeyListener((v, k, e) ->
                e.getAction() == KeyEvent.ACTION_DOWN && k == KeyEvent.KEYCODE_DPAD_DOWN && callbacks.onGearDown());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(px(40), px(40));
        glp.leftMargin = px(20);
        root.addView(gearBtn, glp);
    }

    public void attachTo(FrameLayout parent) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.END);
        lp.rightMargin = px(62);
        lp.topMargin = px(28);
        parent.addView(root, lp);
    }

    public void applyAppearance(Palette p, LauncherConfig cfg) {
        this.palette = p;
        renderBranding(cfg);
        clock.setTextColor(p.ink);
        clock.setVisibility(cfg.showClock ? View.VISIBLE : View.GONE);
        gearBtn.setBackground(gearBg(gearBtn.hasFocus()));
        gearGlyph.setColor(p.ink);
    }

    public void setFocusBlocked(boolean blocked) {
        root.setDescendantFocusability(
                blocked ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS);
    }

    private void renderBranding(LauncherConfig cfg) {
        if (ThemeTokens.BADGE_NONE.equals(palette.brandBadgeIcon)) {
            brandMark.setVisibility(View.GONE);
        } else {
            brandMark.setVisibility(View.VISIBLE);
            GradientDrawable bm = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{palette.brandStart, palette.accent, palette.brandEnd});
            bm.setCornerRadius(px(7));
            brandMark.setBackground(bm);
            brandMark.removeAllViews();
            int kind = ThemeTokens.BADGE_HEART.equals(palette.brandBadgeIcon) ? Glyph.HEART
                    : ThemeTokens.BADGE_GRID.equals(palette.brandBadgeIcon) ? Glyph.GRID : Glyph.HOME;
            brandMark.addView(new Glyph(ctx, kind, palette.badgeHeart),
                    new FrameLayout.LayoutParams(px(12), px(12), Gravity.CENTER));
        }

        brandRow.removeAllViews();
        String effectiveTitle = !cfg.headerTitle.isEmpty() ? cfg.headerTitle : palette.headerTitle;
        if (effectiveTitle.isEmpty()) {
            brandRow.setVisibility(View.GONE);
            return;
        }
        brandRow.setVisibility(View.VISIBLE);
        brandRow.setContentDescription(effectiveTitle);
        int heartIdx = effectiveTitle.indexOf('♥');
        if (heartIdx >= 0) {
            String left = effectiveTitle.substring(0, heartIdx);
            String right = effectiveTitle.substring(heartIdx + 1);
            if (!left.isEmpty()) brandRow.addView(monoText(left), new LinearLayout.LayoutParams(WRAP, WRAP));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(px(11), px(11));
            hlp.leftMargin = px(3);
            hlp.rightMargin = px(3);
            brandRow.addView(new Glyph(ctx, Glyph.HEART, palette.ring), hlp);
            if (!right.isEmpty()) brandRow.addView(monoText(right), new LinearLayout.LayoutParams(WRAP, WRAP));
        } else {
            brandRow.addView(monoText(effectiveTitle), new LinearLayout.LayoutParams(WRAP, WRAP));
        }
    }

    private TextView monoText(String str) {
        TextView tv = new TextView(ctx);
        tv.setText(str);
        tv.setTextColor(palette.ink);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20 * s);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setTypeface(monoFace);
        return tv;
    }

    private GradientDrawable gearBg(boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(focused ? 0x33FFFFFF : palette.glass);
        d.setStroke(focused ? Math.max(2, Math.round(4 * u)) : 1, focused ? palette.ring : palette.hair);
        return d;
    }

    private int px(float v) { return Math.round(v * s); }
}
