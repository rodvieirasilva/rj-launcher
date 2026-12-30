package app.mibox.launcher.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.io.File;

import app.mibox.launcher.theme.ThemeTokens;

/**
 * Memory-safe cached wallpaper bitmap layer for {@link RibbonBackdrop} supporting {@code crop} and {@code fit}
 * scaling, configurable opacity, and automatic cache invalidation on file changes or detach.
 */
final class BackdropImageLayer {

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect srcRect = new Rect();
    private final RectF dstRect = new RectF();

    private File imageFile;
    private int maxImageWidth = 1920;
    private int maxImageHeight = 1080;
    private String cachedImageKey = "";
    private Bitmap cachedBitmap;

    void configure(File file, int maxW, int maxH, int targetW, int targetH) {
        this.imageFile = file;
        this.maxImageWidth = maxW >= 320 ? maxW : 1920;
        this.maxImageHeight = maxH >= 180 ? maxH : 1080;
        syncCache(targetW, targetH);
    }

    void onAttached(int targetW, int targetH) {
        if (imageFile != null && (cachedBitmap == null || cachedBitmap.isRecycled())) {
            syncCache(targetW, targetH);
        }
    }

    void release() {
        if (cachedBitmap != null && !cachedBitmap.isRecycled()) {
            cachedBitmap.recycle();
        }
        cachedBitmap = null;
        cachedImageKey = "";
    }

    boolean hasActiveBitmap() {
        return cachedBitmap != null && !cachedBitmap.isRecycled();
    }

    void draw(Canvas canvas, float w, float h, Palette palette) {
        if (imageFile != null && !hasActiveBitmap()) {
            syncCache(Math.round(w), Math.round(h));
        }
        if (!hasActiveBitmap() || palette.backdropImageOpacity <= 0f) return;

        int bw = cachedBitmap.getWidth();
        int bh = cachedBitmap.getHeight();
        if (bw <= 0 || bh <= 0) return;

        srcRect.set(0, 0, bw, bh);
        boolean isFit = ThemeTokens.SCALE_FIT.equals(palette.backdropImageScaleType);
        float scale = isFit ? Math.min(w / bw, h / bh) : Math.max(w / bw, h / bh);
        float dw = bw * scale;
        float dh = bh * scale;
        float left = (w - dw) / 2f;
        float top = (h - dh) / 2f;
        dstRect.set(left, top, left + dw, top + dh);

        bitmapPaint.setAlpha(Math.max(0, Math.min(255, Math.round(palette.backdropImageOpacity * 255))));
        canvas.drawBitmap(cachedBitmap, srcRect, dstRect, bitmapPaint);
    }

    private void syncCache(int targetW, int targetH) {
        if (imageFile == null || !imageFile.exists() || !imageFile.isFile()) {
            release();
            return;
        }
        String key = imageFile.getAbsolutePath() + "|" + imageFile.lastModified() + "|" + imageFile.length()
                + "|" + maxImageWidth + "x" + maxImageHeight;
        if (key.equals(cachedImageKey) && hasActiveBitmap()) return;
        release();
        cachedBitmap = MediaDrawableLoader.loadScaledBitmap(
                imageFile, targetW > 0 ? targetW : 1280, targetH > 0 ? targetH : 720,
                maxImageWidth, maxImageHeight);
        cachedImageKey = cachedBitmap != null ? key : "";
    }
}
