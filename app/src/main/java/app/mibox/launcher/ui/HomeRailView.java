package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.R;

/**
 * Left vertical TV navigation rail ({@code Home}, {@code Apps}, {@code Super Launcher})
 * with animated glow rings and D-pad focus choreography.
 */
public final class HomeRailView {

    public interface Callbacks {
        void onSelectHome();
        void onSelectApps();
        void onOpenSuperSettings();
        void onFocusHomeTile();
        void onFocusAppsTile();
        boolean isAtTop();
        boolean isSettingsShowing();
    }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final PathInterpolator OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);

    private final Context ctx;
    private final float s;
    private final float u;
    private final Callbacks callbacks;

    public final FrameLayout railBox;
    private final View railEdge;
    public final FrameLayout railHome;
    public final FrameLayout railApps;
    public final FrameLayout railSuper;
    private final Glyph railHomeGlyph;
    private final Glyph railAppsGlyph;
    private final Glyph railSuperGlyph;
    private final List<View> railRings = new ArrayList<>();
    private Palette palette;

    public HomeRailView(Context context, FrameLayout root, float s, float u, Palette palette, Callbacks callbacks) {
        this.ctx = context;
        this.s = s;
        this.u = u;
        this.palette = palette;
        this.callbacks = callbacks;

        railBox = new FrameLayout(context);
        root.addView(railBox, new FrameLayout.LayoutParams(px(104), MATCH));
        railEdge = new View(context);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(1, MATCH);
        elp.leftMargin = px(104) - 1;
        root.addView(railEdge, elp);

        railHomeGlyph = new Glyph(context, Glyph.HOME, palette.muted);
        railAppsGlyph = new Glyph(context, Glyph.GRID, palette.muted);
        railSuperGlyph = new Glyph(context, Glyph.SLIDERS, palette.muted);

        railHome = railTile(root, railHomeGlyph, 148, R.string.rail_home);
        railApps = railTile(root, railAppsGlyph, 206, R.string.rail_apps);
        railSuper = railTile(root, railSuperGlyph, 264, R.string.rail_super);

        railHome.setOnClickListener(v -> callbacks.onSelectHome());
        railApps.setOnClickListener(v -> callbacks.onSelectApps());
        railSuper.setOnClickListener(v -> callbacks.onOpenSuperSettings());

        railHome.setOnKeyListener((v, k, e) -> onRight(k, e, true));
        railApps.setOnKeyListener((v, k, e) -> onRight(k, e, false));
        railSuper.setOnKeyListener((v, k, e) -> onRight(k, e, true));

        applyAppearance(palette);
    }

    public void applyAppearance(Palette p) {
        this.palette = p;
        railBox.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{p.railStart, p.railEnd}));
        railEdge.setBackgroundColor(p.hair);
        for (View rr : railRings) {
            rr.setBackground(TvDrawables.makeFocusRingDrawable(
                    p, u, 33, 27, 21, 17, 0x66000000 | (p.onText & 0x00FFFFFF)));
        }
        updateActiveState();
    }

    public void updateActiveState() {
        boolean atTop = callbacks.isAtTop();
        styleTile(railHome, railHomeGlyph, atTop);
        styleTile(railApps, railAppsGlyph, !atTop);
        styleTile(railSuper, railSuperGlyph, callbacks.isSettingsShowing());
    }

    public void setFocusBlocked(boolean blocked) {
        railHome.setFocusable(!blocked);
        railApps.setFocusable(!blocked);
        railSuper.setFocusable(!blocked);
    }

    public void animateColdStart() {
        railBox.setAlpha(0f);
        railBox.setTranslationX(-px(20));
        railBox.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(OUT).start();
    }

    private boolean onRight(int keyCode, KeyEvent e, boolean toFeatured) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (toFeatured) callbacks.onSelectHome();
            else callbacks.onSelectApps();
            return true;
        }
        return false;
    }

    private FrameLayout railTile(FrameLayout root, Glyph glyph, float topDp, int desc) {
        FrameLayout t = new FrameLayout(ctx);
        t.setFocusable(true);
        t.setClickable(true);
        t.setId(View.generateViewId());
        TvDrawables.hoverFocus(t);
        t.setContentDescription(ctx.getString(desc));
        if (Build.VERSION.SDK_INT >= 26) t.setDefaultFocusHighlightEnabled(false);
        t.addView(glyph, new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(40), px(40));
        lp.leftMargin = px(40);
        lp.topMargin = px(topDp);
        root.addView(t, lp);

        final View rr = new View(ctx);
        rr.setAlpha(0f);
        railRings.add(rr);
        int rs = Math.round(96 * u);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(rs, rs);
        rlp.leftMargin = lp.leftMargin + px(20) - rs / 2;
        rlp.topMargin = lp.topMargin + px(20) - rs / 2;
        root.addView(rr, rlp);

        t.setOnFocusChangeListener((v, has) -> {
            rr.animate().cancel();
            rr.animate().setStartDelay(0).alpha(has ? 1f : 0f).setDuration(has ? 160 : 120).start();
            v.animate().cancel();
            v.animate().setStartDelay(0).scaleX(has ? 1.10f : 1f).scaleY(has ? 1.10f : 1f)
                    .setDuration(160).setInterpolator(OUT).start();
            updateActiveState();
            if (has && v == railApps) callbacks.onFocusAppsTile();
            else if (has && v == railHome) callbacks.onFocusHomeTile();
        });
        return t;
    }

    private void styleTile(FrameLayout tile, Glyph glyph, boolean on) {
        boolean focused = tile.hasFocus();
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(px(11));
        if (on) {
            d.setColor(palette.onFill);
            d.setStroke(1, palette.onEdge);
        } else {
            d.setColor(0x00000000);
        }
        tile.setBackground(d);
        glyph.setColor(on || focused ? palette.onText : palette.muted);
    }

    private int px(float v) { return Math.round(v * s); }
}
