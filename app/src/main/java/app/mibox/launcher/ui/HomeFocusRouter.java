package app.mibox.launcher.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

import java.util.List;

import app.mibox.launcher.domain.FocusGrid;

/**
 * Handles TV D-pad focus graph wiring across Featured cards, All Apps grid, navigation rail,
 * and header gear button, plus the animated multi-layer glow focus rings.
 */
public final class HomeFocusRouter {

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
            int id = v.getId();
            int l = FocusGrid.left(i, cardColumns);
            int r = FocusGrid.right(i, n, cardColumns);
            int u = FocusGrid.up(i, cardColumns);
            int d = FocusGrid.down(i, n, cardColumns);
            int col = i % cardColumns;
            v.setNextFocusLeftId(l != FocusGrid.NONE ? appCards.get(l).root.getId() : rail.railApps.getId());
            v.setNextFocusRightId(r != FocusGrid.NONE ? appCards.get(r).root.getId() : id);
            v.setNextFocusUpId(u != FocusGrid.NONE ? appCards.get(u).root.getId()
                    : (fn > 0 ? featured.get(Math.min(col, fn - 1)).root.getId() : gearId));
            v.setNextFocusDownId(d != FocusGrid.NONE ? appCards.get(d).root.getId() : id);
        }

        int firstFeaturedId = fn > 0 ? featured.get(0).root.getId() : gearId;
        int activeFeaturedId = fn > 0
                ? featured.get(Math.max(0, Math.min(fn - 1, lastFeatured))).root.getId() : gearId;

        header.gearBtn.setNextFocusLeftId(rail.railHome.getId());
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

    /** Produces a concise, deterministic focus descriptor for live telemetry & TV remote E2E verification. */
    public static String describeFocus(View v) {
        if (v == null) return "";
        StringBuilder sb = new StringBuilder();
        if (v.getTag() instanceof AppCardView) {
            AppCardView c = (AppCardView) v.getTag();
            sb.append("card:shelf").append(c.shelf).append(':').append(c.idx);
        } else if (v.getTag() instanceof String && !((String) v.getTag()).isEmpty()) {
            sb.append(v.getTag());
        }
        CharSequence desc = v.getContentDescription();
        if (desc != null && desc.length() > 0) {
            if (sb.length() > 0) sb.append(" / ");
            sb.append(desc);
        }
        String text = extractFirstText(v);
        if (!text.isEmpty() && sb.indexOf(text) < 0) {
            if (sb.length() > 0) sb.append(" / ");
            sb.append(text);
        }
        return sb.length() > 0 ? sb.toString() : v.getClass().getSimpleName();
    }

    private static String extractFirstText(View v) {
        if (v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            if (cs != null && cs.length() > 0) return cs.toString().trim();
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                String t = extractFirstText(vg.getChildAt(i));
                if (!t.isEmpty()) return t;
            }
        }
        return "";
    }
}
