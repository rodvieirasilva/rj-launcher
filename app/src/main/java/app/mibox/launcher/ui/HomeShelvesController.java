package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import app.mibox.launcher.AppEntry;
import app.mibox.launcher.R;
import app.mibox.launcher.config.LauncherConfig;

/**
 * Manages the Featured shelf, All Apps grid, smooth vertical page scrolling,
 * and cold-start shelf animations (delegating tile building to {@link ShelfBuilder}
 * and focus rings/wiring to {@link HomeFocusRouter}).
 */
public final class HomeShelvesController {

    public interface Callbacks {
        void onCardClick(AppEntry entry);
        void onCardLongClick(AppEntry entry, boolean isPinned);
        void onScrollChanged();
    }

    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final PathInterpolator OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    private static final PathInterpolator STD = new PathInterpolator(0.2f, 0.8f, 0.2f, 1f);
    private static final PathInterpolator INOUT = new PathInterpolator(0.87f, 0f, 0.13f, 1f);

    private final Context ctx;
    private final FrameLayout root;
    private final FrameLayout page;
    private final float s;
    private final float u;
    private final Handler handler;
    private final HomeHeroView hero;
    private final Callbacks callbacks;

    private final ShelfLayout shelf1;
    private final ShelfLayout shelf2;
    private final TextView label2;
    private final TextView count2;
    private final HomeFocusRouter.RingState ring1 = new HomeFocusRouter.RingState();
    private final HomeFocusRouter.RingState ring2 = new HomeFocusRouter.RingState();
    private final List<AppCardView> featured = new ArrayList<>();
    private final List<AppCardView> appCards = new ArrayList<>();

    private Palette palette;
    private int curOffset = 0;
    private int lastFeatured = 0;
    private int lastApp = 0;
    private boolean coldStarting = false;

    public HomeShelvesController(
            Context context, FrameLayout root, FrameLayout page,
            float s, float u, Palette palette, Handler handler,
            HomeHeroView hero, Callbacks callbacks) {
        this.ctx = context;
        this.root = root;
        this.page = page;
        this.s = s;
        this.u = u;
        this.palette = palette;
        this.handler = handler;
        this.hero = hero;
        this.callbacks = callbacks;

        shelf1 = new ShelfLayout(context);
        shelf1.setPivotX(0f);
        shelf1.setPivotY(0f);
        place(shelf1, 150, 448, px(5 * 216), px(113));

        label2 = new TextView(context);
        label2.setText(R.string.shelf_all);
        label2.setTextColor(palette.muted);
        label2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20 * s);
        label2.setSingleLine(true);
        label2.setEllipsize(TextUtils.TruncateAt.END);
        label2.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label2.setLetterSpacing(-0.02f);
        label2.setIncludeFontPadding(false);

        count2 = new TextView(context);
        count2.setTextColor(palette.muted);
        count2.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * s);
        count2.setIncludeFontPadding(false);
        count2.setPadding(0, 0, 0, px(2));

        LinearLayout labelRow = new LinearLayout(context);
        labelRow.setGravity(Gravity.BOTTOM);
        labelRow.addView(label2, new LinearLayout.LayoutParams(WRAP, WRAP));
        LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        cntLp.leftMargin = px(12);
        labelRow.addView(count2, cntLp);
        place(labelRow, 150, 738, WRAP, WRAP);

        shelf2 = new ShelfLayout(context);
        place(shelf2, 150, 782, px(palette.cardColumns * 176), px(2 * 106));
    }

    public boolean isAtTop() { return curOffset == 0; }
    public boolean isColdStarting() { return coldStarting; }
    public int getLastFeatured() { return lastFeatured; }
    public int getLastApp() { return lastApp; }

    public boolean focusLastFeaturedDirect() {
        if (featured.isEmpty()) return false;
        featured.get(Math.max(0, Math.min(featured.size() - 1, lastFeatured))).root.requestFocus();
        return true;
    }

    public void applyAppearance(Palette p, LauncherConfig cfg) {
        this.palette = p;
        String effectiveAppsTitle = !cfg.appsTitle.isEmpty() ? cfg.appsTitle : p.appsTitle;
        label2.setText(effectiveAppsTitle);
        label2.setTextColor(curOffset == 0 ? p.muted : p.ink);
        count2.setTextColor(p.muted);
        shelf1.setScaleX(cfg.shelfScale);
        shelf1.setScaleY(cfg.shelfScale);
    }

    public void rebuild(HomeAppCatalog catalog, HomeRailView rail, HomeHeaderView header, View currentFocus) {
        boolean focusWasInApps = currentFocus != null
                && currentFocus.getTag() instanceof AppCardView
                && ((AppCardView) currentFocus.getTag()).shelf == 2;

        ShelfBuilder.rebuildFeatured(ctx, palette, s, u, catalog, shelf1, featured, ring1, callbacks);
        ShelfBuilder.rebuildApps(ctx, palette, s, u, catalog, shelf2, page, appCards, ring2, callbacks);
        HomeFocusRouter.wireFocusGraph(featured, appCards, palette.cardColumns, lastFeatured, rail, header);
        count2.setText(ctx.getString(R.string.shelf_all_count, catalog.others.size()));
        if (!featured.isEmpty()) {
            lastFeatured = Math.max(0, Math.min(lastFeatured, featured.size() - 1));
        }
        hero.setData(catalog.activePins, catalog.pinned);

        if (focusWasInApps && !appCards.isEmpty()) {
            final int idx = Math.min(lastApp, appCards.size() - 1);
            root.post(() -> appCards.get(idx).root.requestFocus());
        } else if (focusWasInApps) {
            root.post(() -> focusFeatured(lastFeatured));
        }
    }

    public void focusFeatured(int i) {
        root.post(() -> {
            if (!featured.isEmpty()) {
                featured.get(Math.max(0, Math.min(featured.size() - 1, i))).root.requestFocus();
            }
        });
    }

    public void focusApp(int i) {
        root.post(() -> {
            if (appCards.isEmpty()) focusFeatured(lastFeatured);
            else appCards.get(Math.max(0, Math.min(appCards.size() - 1, i))).root.requestFocus();
        });
    }

    public void scrollToAppsPreview() {
        if (!appCards.isEmpty()) {
            scrollTo(clampOffset(px(690)));
            hero.hide();
        }
    }

    public void scrollToTop() {
        scrollTo(0);
        hero.show(lastFeatured);
    }

    public void animateColdStart() {
        coldStarting = true;
        for (int i = 0; i < featured.size(); i++) {
            View v = featured.get(i).root;
            v.setAlpha(0f);
            v.setTranslationY(px(60));
            v.animate().setStartDelay(200 + i * 40).alpha(1f).translationY(0f).setDuration(540)
                    .setInterpolator(OUT).start();
        }
        focusFeatured(0);
        handler.postDelayed(() -> coldStarting = false, 950);
    }

    public void onGlobalFocusChanged(View oldF, View newF) {
        if (oldF != null && oldF.getTag() instanceof AppCardView) {
            oldF.animate().cancel();
            oldF.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(STD).start();
        }
        if (newF == null) return;
        if (newF.getTag() instanceof AppCardView) {
            AppCardView c = (AppCardView) newF.getTag();
            if (!coldStarting) {
                newF.animate().cancel();
                newF.setAlpha(1f);
                newF.setTranslationY(0f);
            }
            newF.animate().setStartDelay(0).scaleX(palette.focusScale).scaleY(palette.focusScale).setDuration(260)
                    .setInterpolator(OUT).start();
            if (c.shelf == 1) {
                lastFeatured = c.idx;
                shelf1.setFocusedChild(shelf1.indexOfChild(newF));
                HomeFocusRouter.hideRing(ring2);
                HomeFocusRouter.showRing(ring1, c);
                scrollTo(0);
                hero.show(c.idx);
            } else {
                lastApp = c.idx;
                shelf2.setFocusedChild(shelf2.indexOfChild(newF));
                HomeFocusRouter.hideRing(ring1);
                HomeFocusRouter.showRing(ring2, c);
                int row = c.idx / palette.cardColumns;
                scrollTo(clampOffset(row <= 4 ? px(690) : px(690 + (row - 4) * 106)));
                hero.hide();
            }
        } else {
            HomeFocusRouter.hideRing(ring1);
            HomeFocusRouter.hideRing(ring2);
        }
    }

    private int clampOffset(int target) {
        int viewportH = root.getHeight() > 0 ? root.getHeight() : px(720);
        return Math.min(target, Math.max(0, page.getLayoutParams().height - viewportH));
    }

    private void scrollTo(int offsetPx) {
        if (offsetPx == curOffset && (page.getTranslationY() == -offsetPx || offsetPx != 0)) return;
        boolean wasTop = curOffset == 0;
        curOffset = offsetPx;
        page.animate().cancel();
        page.animate().setStartDelay(0).translationY(-offsetPx).setDuration(coldStarting ? 0 : 480)
                .setInterpolator(INOUT).start();
        handler.postDelayed(() -> {
            callbacks.onScrollChanged();
            label2.setTextColor(curOffset == 0 ? palette.muted : palette.ink);
        }, 240);
        if (wasTop != (offsetPx == 0)) callbacks.onScrollChanged();
    }

    private void place(View v, float xDp, float yDp, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.leftMargin = px(xDp);
        lp.topMargin = px(yDp);
        page.addView(v, lp);
    }

    private int px(float v) { return Math.round(v * s); }
}
