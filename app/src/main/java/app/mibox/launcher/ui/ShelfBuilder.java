package app.mibox.launcher.ui;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.List;

/**
 * Populates {@link ShelfLayout} containers with {@link AppCardView} tiles and focus rings
 * for both the Featured shelf and the All Apps grid.
 */
final class ShelfBuilder {

    private ShelfBuilder() {}

    static void rebuildFeatured(
            Context ctx, Palette palette, float s, float u,
            HomeAppCatalog catalog, ShelfLayout shelf1,
            List<AppCardView> featured, HomeFocusRouter.RingState ring1,
            HomeShelvesController.Callbacks callbacks) {
        shelf1.removeAllViews();
        featured.clear();
        PackageManager pm = ctx.getPackageManager();
        int count = catalog.activePins.size();
        int cardW = px(count > 5 ? 160 : 200, s);
        int cardH = px(count > 5 ? 96 : 113, s);
        int stride = px(count > 5 ? 174 : 216, s);

        for (int i = 0; i < count; i++) {
            AppCardView c = new AppCardView(ctx, palette, s, cardW, cardH,
                    palette.cardRadiusDp, count > 5 ? 46 : 56, 14, 1, i, false);
            c.x = i * stride;
            c.bind(pm, catalog.pinned.get(i), catalog.activePins.get(i), true);
            if (i == 0 && Build.VERSION.SDK_INT >= 26) c.root.setFocusedByDefault(true);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(c.w, c.h);
            lp.leftMargin = c.x;
            shelf1.addView(c.root, lp);
            final AppCardView cc = c;
            c.root.setOnClickListener(v -> {
                if (cc.idx < catalog.pinned.size()) callbacks.onCardClick(catalog.pinned.get(cc.idx));
            });
            c.root.setOnLongClickListener(v -> {
                if (cc.idx < catalog.pinned.size()) callbacks.onCardLongClick(catalog.pinned.get(cc.idx), true);
                return true;
            });
            featured.add(c);
        }
        HomeFocusRouter.createRing(ctx, palette, u, cardW, cardH, ring1);
        shelf1.addView(ring1.view, new FrameLayout.LayoutParams(ring1.w, ring1.h));
        ViewGroup.LayoutParams slp = shelf1.getLayoutParams();
        slp.width = Math.max(stride, count * stride);
        slp.height = cardH;
        shelf1.setLayoutParams(slp);
    }

    static void rebuildApps(
            Context ctx, Palette palette, float s, float u,
            HomeAppCatalog catalog, ShelfLayout shelf2, FrameLayout page,
            List<AppCardView> appCards, HomeFocusRouter.RingState ring2,
            HomeShelvesController.Callbacks callbacks) {
        shelf2.removeAllViews();
        appCards.clear();
        PackageManager pm = ctx.getPackageManager();
        int cols = palette.cardColumns;
        int n = catalog.others.size();
        int rows = (n + cols - 1) / cols;
        int cellW = Math.round(1056f / cols);
        int cardW = Math.max(116, cellW - 16);
        int cardH = Math.round(cardW * 0.5625f);
        int rowStride = cardH + 16;

        for (int i = 0; i < n; i++) {
            AppCardView c = new AppCardView(ctx, palette, s, px(cardW, s), px(cardH, s),
                    palette.cardRadiusDp, 44, 13, 2, i, false);
            c.x = (i % cols) * px(cellW, s);
            c.y = (i / cols) * px(rowStride, s);
            c.bind(pm, catalog.others.get(i), null, false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(c.w, c.h);
            lp.leftMargin = c.x;
            lp.topMargin = c.y;
            shelf2.addView(c.root, lp);
            appCards.add(c);
            final AppCardView cc = c;
            c.root.setOnClickListener(v -> {
                if (cc.idx < catalog.others.size()) callbacks.onCardClick(catalog.others.get(cc.idx));
            });
            c.root.setOnLongClickListener(v -> {
                if (cc.idx < catalog.others.size()) callbacks.onCardLongClick(catalog.others.get(cc.idx), false);
                return true;
            });
        }
        HomeFocusRouter.createRing(ctx, palette, u, px(cardW, s), px(cardH, s), ring2);
        shelf2.addView(ring2.view, new FrameLayout.LayoutParams(ring2.w, ring2.h));
        ViewGroup.LayoutParams lp = shelf2.getLayoutParams();
        lp.width = px(cols * cellW, s);
        lp.height = px(Math.max(1, rows) * rowStride, s);
        shelf2.setLayoutParams(lp);
        page.getLayoutParams().height = px(Math.max(1410, 782 + Math.max(1, rows) * rowStride + 40), s);
        page.requestLayout();
    }

    private static int px(float v, float s) { return Math.round(v * s); }
}
