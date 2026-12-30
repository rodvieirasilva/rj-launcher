package app.mibox.launcher.ui;

import android.animation.ArgbEvaluator;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;

import app.mibox.launcher.AppEntry;

/**
 * Shared TV rendering primitives: rounded rects, radial icon washes, focus ring layers,
 * rounded view clipping, pointer hover-to-focus, and dominant app icon color extraction.
 */
public final class TvDrawables {

    private TvDrawables() {}

    public static GradientDrawable rect(int fill, int radiusPx, float strokePx, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0) d.setStroke(Math.max(1, Math.round(strokePx)), strokeColor);
        return d;
    }

    public static GradientDrawable radial(int color, float cx, float cy, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        d.setGradientRadius(radiusPx);
        d.setGradientCenter(cx, cy);
        d.setColors(new int[]{withAlpha(color, 0x40), withAlpha(color, 0x00)});
        return d;
    }

    public static GradientDrawable ringLayer(float stroke, int color, float radius, float u) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x00000000);
        d.setCornerRadius(Math.round(radius * u));
        d.setStroke(Math.max(1, Math.round(stroke * u)), color);
        return d;
    }

    public static LayerDrawable makeFocusRingDrawable(
            Palette palette, float u, float r0, float r1, float r2, float r3, int innerColor) {
        int accRgb = palette.accent & 0x00FFFFFF;
        GradientDrawable l0 = ringLayer(12, 0x26000000 | accRgb, r0, u);
        GradientDrawable l1 = ringLayer(10, 0x4D000000 | accRgb, r1, u);
        GradientDrawable l2 = ringLayer(4, palette.ring, r2, u);
        GradientDrawable l3 = ringLayer(1, innerColor, r3, u);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{l0, l1, l2, l3});
        ld.setLayerInset(1, Math.round(6 * u), Math.round(6 * u), Math.round(6 * u), Math.round(6 * u));
        ld.setLayerInset(2, Math.round(12 * u), Math.round(12 * u), Math.round(12 * u), Math.round(12 * u));
        ld.setLayerInset(3, Math.round(16 * u), Math.round(16 * u), Math.round(16 * u), Math.round(16 * u));
        return ld;
    }

    public static void roundClip(View v, final int radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    public static void hoverFocus(View v) {
        v.setFocusableInTouchMode(true);
        v.setOnHoverListener((view, ev) -> {
            int a = ev.getActionMasked();
            if ((a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE) && !view.hasFocus()) {
                view.requestFocus();
            }
            return false;
        });
    }

    public static Drawable loadBanner(AppEntry e, PackageManager pm) {
        Drawable b = e.info.activityInfo.loadBanner(pm);
        if (b == null) b = e.info.activityInfo.applicationInfo.loadBanner(pm);
        return b;
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    public static int blend(int top, int bottom, float amount) {
        return (Integer) new ArgbEvaluator().evaluate(amount, bottom, top);
    }

    public static int dominantColor(Drawable d, int fallback) {
        if (d == null) return fallback;
        try {
            Bitmap bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, 24, 24);
            d.draw(c);
            float r = 0, g = 0, b = 0, w = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 24; x++) {
                    int p = bmp.getPixel(x, y);
                    float a = Color.alpha(p) / 255f;
                    Color.colorToHSV(p, hsv);
                    float weight = a * hsv[1] * hsv[2];
                    r += Color.red(p) * weight;
                    g += Color.green(p) * weight;
                    b += Color.blue(p) * weight;
                    w += weight;
                }
            }
            bmp.recycle();
            if (w < 8f) return fallback;
            int avg = Color.rgb(Math.round(r / w), Math.round(g / w), Math.round(b / w));
            Color.colorToHSV(avg, hsv);
            hsv[1] = Math.max(hsv[1], 0.55f);
            hsv[2] = Math.max(0.65f, Math.min(hsv[2], 0.95f));
            return Color.HSVToColor(hsv);
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
