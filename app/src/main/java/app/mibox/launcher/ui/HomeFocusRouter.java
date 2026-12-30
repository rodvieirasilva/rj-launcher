package app.mibox.launcher.ui;

import android.content.Context;
import android.view.View;
import android.view.animation.PathInterpolator;

import java.util.List;

/**
 * Handles TV D-pad focus graph wiring across Featured cards, All Apps grid, navigation rail,
 * and header gear button, plus the animated multi-layer glow focus rings.
 */
final class HomeFocusRouter {

    private static final PathInterpolator OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    private static final PathInterpolator POP = new PathInterpolator(0.34f, 1.56f, 0.64f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(0.4f, 0f, 1f, 1f);

    static final class RingState {
        View view;
        boolean visible;
        int w;
        int h;
    }

    private HomeFocusRouter() {}

    static View createRing(Context ctx, Palette palette, float u, int cardW, int cardH, RingState rs) {
        float outset = 8 * u;
        float pad = 12 * u;
        rs.w = Math.round(cardW * palette.focusScale + 2 * outset + 2 * pad);
        rs.h = Math.round(cardH * palette.focusScale + 2 * outset + 2 * pad);
        View v = new View(ctx);
        v.setBackground(TvDrawables.makeFocusRingDrawable(palette, u, 36, 30, 24, 20, 0x66CFE3FF));
        v.setAlpha(0f);
        rs.view = v;
        rs.visible = false;
        return v;
    }

    static void showRing(RingState rs, AppCardView c) {
        View r = rs.view;
        if (r == null) return;
        float tx = c.x + c.w / 2f - rs.w / 2f;
        float ty = c.y + c.h / 2f - rs.h / 2f;
        r.animate().cancel();
        if (!rs.visible) {
            r.setTranslationX(tx);
            r.setTranslationY(ty);
            r.setScaleX(1.08f);
            r.setScaleY(1.08f);
            r.setAlpha(0f);
            r.animate().setStartDelay(0).alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(240).setInterpolator(POP).start();
            rs.visible = true;
        } else {
            r.animate().setStartDelay(0).alpha(1f).scaleX(1f).scaleY(1f).translationX(tx).translationY(ty)
                    .setDuration(300).setInterpolator(OUT).start();
        }
    }

    static void hideRing(RingState rs) {
        if (rs.view == null || !rs.visible) return;
        rs.visible = false;
        rs.view.animate().cancel();
        rs.view.animate().setStartDelay(0).alpha(0f).setDuration(150).setInterpolator(EXIT).start();
    }

    static void wireFocusGraph(
            List<AppCardView> featured,
            List<AppCardView> appCards,
            int cardColumns,
            int lastFeatured,
            HomeRailView rail,
            HomeHeaderView header) {
        int fn = featured.size();
        int n = appCards.size();
        int gearId = header.gearBtn.getId();

        for (int i = 0; i < fn; i++) {
            View v = featured.get(i).root;
            v.setNextFocusLeftId(i > 0 ? featured.get(i - 1).root.getId() : rail.railHome.getId());
            v.setNextFocusRightId(i < fn - 1 ? featured.get(i + 1).root.getId() : v.getId());
            v.setNextFocusUpId(gearId);
            v.setNextFocusDownId(n > 0 ? appCards.get(Math.min(i, n - 1)).root.getId() : v.getId());
        }

        for (int i = 0; i < n; i++) {
            View v = appCards.get(i).root;
            int r = i / cardColumns;
            int c = i % cardColumns;
            v.setNextFocusLeftId(c > 0 ? appCards.get(i - 1).root.getId() : rail.railApps.getId());
            v.setNextFocusRightId(c < cardColumns - 1 && i + 1 < n ? appCards.get(i + 1).root.getId() : v.getId());
            v.setNextFocusUpId(r > 0 ? appCards.get(i - cardColumns).root.getId()
                    : (fn > 0 ? featured.get(Math.min(c, fn - 1)).root.getId() : gearId));
            int down = i + cardColumns < n ? i + cardColumns : ((n - 1) / cardColumns > r ? n - 1 : i);
            v.setNextFocusDownId(appCards.get(down).root.getId());
        }

        int firstFeaturedId = fn > 0 ? featured.get(0).root.getId() : gearId;
        int activeFeaturedId = fn > 0
                ? featured.get(Math.max(0, Math.min(fn - 1, lastFeatured))).root.getId() : gearId;

        header.gearBtn.setNextFocusLeftId(gearId);
        header.gearBtn.setNextFocusRightId(gearId);
        header.gearBtn.setNextFocusUpId(gearId);
        header.gearBtn.setNextFocusDownId(activeFeaturedId);

        rail.railHome.setNextFocusLeftId(rail.railHome.getId());
        rail.railHome.setNextFocusUpId(gearId);
        rail.railHome.setNextFocusDownId(rail.railApps.getId());
        rail.railHome.setNextFocusRightId(firstFeaturedId);

        rail.railApps.setNextFocusLeftId(rail.railApps.getId());
        rail.railApps.setNextFocusUpId(rail.railHome.getId());
        rail.railApps.setNextFocusDownId(rail.railSuper.getId());
        rail.railApps.setNextFocusRightId(n > 0 ? appCards.get(0).root.getId() : firstFeaturedId);

        rail.railSuper.setNextFocusLeftId(rail.railSuper.getId());
        rail.railSuper.setNextFocusUpId(rail.railApps.getId());
        rail.railSuper.setNextFocusDownId(rail.railSuper.getId());
        rail.railSuper.setNextFocusRightId(firstFeaturedId);
    }
}
