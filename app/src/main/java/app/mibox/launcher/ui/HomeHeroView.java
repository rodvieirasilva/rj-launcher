package app.mibox.launcher.ui;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

import app.mibox.launcher.AppEntry;
import app.mibox.launcher.Pins;

/**
 * TV Home hero banner mirroring the currently focused featured app (title + banner/icon art card)
 * with smooth staggered entrance and exit animations.
 */
public final class HomeHeroView {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final PathInterpolator OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(0.4f, 0f, 1f, 1f);

    private final Context ctx;
    private final float s;
    private final Handler handler;

    private final TextView heroTitle;
    private final FrameLayout art;
    private final ImageView artImg;
    private final FrameLayout artIconBox;
    private final ImageView artIcon;
    private final TextView artMono;
    private final Glyph artGlyph;
    private final View artWash;
    private final View[] heroViews;

    private Palette palette;
    private List<Pins.Pin> activePins;
    private List<AppEntry> pinned;
    private int heroIdx = -1;
    private int pendingHero = 0;
    private boolean heroVisible = false;
    private final Runnable heroRunnable = this::applyPendingHero;

    public HomeHeroView(Context context, FrameLayout page, float s, Palette palette, Handler handler) {
        this.ctx = context;
        this.s = s;
        this.palette = palette;
        this.handler = handler;

        heroTitle = new TextView(context);
        heroTitle.setTextColor(palette.ink);
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, 64 * s);
        heroTitle.setSingleLine(true);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setLetterSpacing(-0.04f);
        heroTitle.setIncludeFontPadding(false);
        heroTitle.setMaxWidth(px(590));
        heroTitle.setShadowLayer(px(12), 0, px(2), 0x80050A15);
        place(page, heroTitle, 150, 186, WRAP, WRAP);

        art = new FrameLayout(context);
        art.setBackground(TvDrawables.rect(palette.raised, px(16), 0, 0));
        art.setForeground(TvDrawables.rect(0x00000000, px(16), 1, palette.hair));
        TvDrawables.roundClip(art, px(16));

        artWash = new View(context);
        art.addView(artWash, new FrameLayout.LayoutParams(MATCH, MATCH));
        artImg = new ImageView(context);
        artImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(artImg, new FrameLayout.LayoutParams(MATCH, MATCH));

        artIconBox = new FrameLayout(context);
        TvDrawables.roundClip(artIconBox, Math.round(px(120) * 0.22f));
        artIcon = new ImageView(context);
        artIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artIconBox.addView(artIcon, new FrameLayout.LayoutParams(MATCH, MATCH));
        art.addView(artIconBox, new FrameLayout.LayoutParams(px(120), px(120), Gravity.CENTER));

        artMono = new TextView(context);
        artMono.setTextColor(palette.ink);
        artMono.setTextSize(TypedValue.COMPLEX_UNIT_PX, 96 * s);
        artMono.setTypeface(Typeface.DEFAULT_BOLD);
        artMono.setGravity(Gravity.CENTER);
        art.addView(artMono, new FrameLayout.LayoutParams(MATCH, MATCH));

        artGlyph = new Glyph(context, Glyph.GRID, palette.onText);
        art.addView(artGlyph, new FrameLayout.LayoutParams(px(96), px(96), Gravity.CENTER));
        place(page, art, 770, 96, px(448), px(252));

        heroViews = new View[]{heroTitle, art};
    }

    public void setData(List<Pins.Pin> activePins, List<AppEntry> pinned) {
        this.activePins = activePins;
        this.pinned = pinned;
        if (activePins != null && !activePins.isEmpty()) {
            bind(Math.max(0, Math.min(heroIdx < 0 ? 0 : heroIdx, activePins.size() - 1)));
        }
    }

    public void applyAppearance(Palette p) {
        this.palette = p;
        heroTitle.setTextColor(p.ink);
        art.setForeground(TvDrawables.rect(0x00000000, px(p.heroRadiusDp), 1, p.hair));
        TvDrawables.roundClip(art, px(p.heroRadiusDp));
    }

    public void hide() {
        handler.removeCallbacks(heroRunnable);
        if (!heroVisible && heroViews[0].getAlpha() == 0f) return;
        heroVisible = false;
        for (View v : heroViews) {
            v.animate().cancel();
            v.animate().setStartDelay(0).alpha(0f).setDuration(180).setInterpolator(EXIT).start();
        }
    }

    public void show(int idx) {
        pendingHero = idx;
        handler.removeCallbacks(heroRunnable);
        if (heroVisible && heroIdx == idx) return;
        handler.postDelayed(heroRunnable, heroVisible ? 120 : 0);
    }

    public void animateColdStart() {
        if (activePins != null && !activePins.isEmpty()) bind(0);
        heroVisible = true;
        for (int i = 0; i < heroViews.length; i++) {
            View v = heroViews[i];
            v.setAlpha(0f);
            v.setTranslationY(px(18));
            v.animate().setStartDelay(100 + i * 50).alpha(1f).translationY(0f).setDuration(420)
                    .setInterpolator(OUT).start();
        }
    }

    private void applyPendingHero() {
        final int idx = pendingHero;
        if (!heroVisible) {
            bind(idx);
            heroVisible = true;
            heroIn(200);
            return;
        }
        for (int i = 0; i < heroViews.length; i++) {
            final View v = heroViews[i];
            v.animate().cancel();
            v.animate().setStartDelay(0).alpha(0f).translationY(-px(8)).setDuration(120).setInterpolator(EXIT)
                    .withEndAction(i == heroViews.length - 1 ? () -> { bind(idx); heroIn(0); } : null).start();
        }
    }

    private void heroIn(int baseDelay) {
        for (int i = 0; i < heroViews.length; i++) {
            View v = heroViews[i];
            v.animate().cancel();
            v.setAlpha(0f);
            v.setTranslationY(px(12));
            v.animate().setStartDelay(baseDelay + i * 35).alpha(1f).translationY(0f)
                    .setDuration(300).setInterpolator(OUT).start();
        }
    }

    private void bind(int idx) {
        if (activePins == null || pinned == null || idx < 0 || idx >= activePins.size()) return;
        heroIdx = idx;
        PackageManager pm = ctx.getPackageManager();
        artImg.setVisibility(View.GONE);
        artIconBox.setVisibility(View.GONE);
        artMono.setVisibility(View.GONE);
        artGlyph.setVisibility(View.GONE);
        artWash.setBackground(null);

        Pins.Pin pin = activePins.get(idx);
        AppEntry e = pinned.get(idx);
        int heroRadiusPx = px(palette.heroRadiusDp);
        art.setForeground(TvDrawables.rect(0x00000000, heroRadiusPx, 1, palette.hair));
        heroTitle.setText(e != null && Pins.presetForPackage(e.pkg) == null ? e.label : pin.label);
        if (e == null) {
            art.setBackground(TvDrawables.rect(pin.tint, heroRadiusPx, 0, 0));
            artMono.setText(pin.monogram);
            artMono.setVisibility(View.VISIBLE);
            return;
        }
        Drawable b = TvDrawables.loadBanner(e, pm);
        if (b != null) {
            art.setBackground(TvDrawables.rect(palette.raised, heroRadiusPx, 0, 0));
            artImg.setImageDrawable(b);
            artImg.setVisibility(View.VISIBLE);
        } else {
            int dom = TvDrawables.dominantColor(e.info.loadIcon(pm), palette.accent);
            art.setBackground(TvDrawables.rect(TvDrawables.blend(dom, palette.raised, 0.22f), heroRadiusPx, 0, 0));
            artWash.setBackground(TvDrawables.radial(dom, 0.5f, 0.4f, px(260)));
            artIcon.setImageDrawable(e.info.loadIcon(pm));
            artIconBox.setVisibility(View.VISIBLE);
        }
    }

    private void place(FrameLayout page, View v, float xDp, float yDp, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = px(xDp);
        lp.topMargin = px(yDp);
        page.addView(v, lp);
    }

    private int px(float v) { return Math.round(v * s); }
}
