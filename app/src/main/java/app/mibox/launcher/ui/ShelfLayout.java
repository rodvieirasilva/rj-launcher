package app.mibox.launcher.ui;

import android.content.Context;
import android.widget.FrameLayout;

/**
 * Custom TV shelf container that draws the focused card above siblings
 * and the floating focus ring on top of all cards.
 */
public final class ShelfLayout extends FrameLayout {

    private int focused = -1;

    public ShelfLayout(Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        setChildrenDrawingOrderEnabled(true);
    }

    public void setFocusedChild(int viewIndex) {
        focused = viewIndex;
        invalidate();
    }

    @Override
    protected int getChildDrawingOrder(int count, int i) {
        int ringIdx = count - 1;
        int f = focused;
        if (f < 0 || f >= ringIdx || count < 3) return i;
        if (i == ringIdx) return ringIdx;
        if (i == ringIdx - 1) return f;
        return i < f ? i : i + 1;
    }
}
