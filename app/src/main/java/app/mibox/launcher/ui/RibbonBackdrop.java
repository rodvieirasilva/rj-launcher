package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import java.io.File;

import app.mibox.launcher.theme.ThemeTokens;

/**
 * Multi-style Design System TV backdrop supporting {@code ribbon}, {@code aurora},
 * {@code minimal}, and {@code solid} styles, optional custom wallpaper image ({@code PNG}/{@code JPG}/{@code WebP}),
 * optional floating hearts, and configurable watermark.
 */
public final class RibbonBackdrop extends View {

    private static final float[][] HEARTS = {
            {0.48f, 0.16f, 0.022f, 0.10f},
            {0.58f, 0.42f, 0.016f, 0.12f},
            {0.66f, 0.72f, 0.026f, 0.09f},
            {0.76f, 0.60f, 0.018f, 0.11f},
            {0.89f, 0.56f, 0.020f, 0.08f},
            {0.93f, 0.74f, 0.014f, 0.12f},
            {0.72f, 0.88f, 0.015f, 0.10f},
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint markPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ribbon = new Path();
    private final Path shifted = new Path();
    private final Path heartPath = new Path();
    private final Rect srcRect = new Rect();
    private final RectF dstRect = new RectF();
    private Palette palette = Palette.NAVY;
    private String watermarkText = "";
    private File imageFile;
    private int maxImageWidth = 1920;
    private int maxImageHeight = 1080;
    private String cachedImageKey = "";
    private Bitmap cachedBitmap;
    private float w;
    private float h;

    public RibbonBackdrop(Context context) {
        super(context);
        setWillNotDraw(false);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        markPaint.setTypeface(Typeface.createFromAsset(context.getAssets(), "fonts/JetBrainsMonoNerdFont-Regular.ttf"));
        markPaint.setTextAlign(Paint.Align.CENTER);

        heartPath.moveTo(0f, 0.45f);
        heartPath.cubicTo(0f, 0.45f, -0.50f, 0.12f, -0.50f, -0.18f);
        heartPath.cubicTo(-0.50f, -0.36f, -0.36f, -0.48f, -0.22f, -0.48f);
        heartPath.cubicTo(-0.11f, -0.48f, -0.04f, -0.42f, 0f, -0.35f);
        heartPath.cubicTo(0.04f, -0.42f, 0.11f, -0.48f, 0.22f, -0.48f);
        heartPath.cubicTo(0.36f, -0.48f, 0.50f, -0.36f, 0.50f, -0.18f);
        heartPath.cubicTo(0.50f, 0.12f, 0f, 0.45f, 0f, 0.45f);
        heartPath.close();
    }

    public void applyStyle(Palette palette, String watermark) {
        applyStyle(palette, watermark, null, 1920, 1080);
    }

    public void applyStyle(Palette palette, String watermark, File backdropImageFile) {
        applyStyle(palette, watermark, backdropImageFile, 1920, 1080);
    }

    public void applyStyle(Palette palette, String watermark, File backdropImageFile, int maxW, int maxH) {
        this.palette = palette != null ? palette : Palette.NAVY;
        this.watermarkText = watermark != null ? watermark : "";
        this.imageFile = backdropImageFile;
        this.maxImageWidth = maxW >= 320 ? maxW : 1920;
        this.maxImageHeight = maxH >= 180 ? maxH : 1080;
        syncBitmapCache();
        invalidate();
    }

    private void syncBitmapCache() {
        if (imageFile == null || !imageFile.exists() || !imageFile.isFile()) {
            releaseCachedBitmap();
            return;
        }
        String key = imageFile.getAbsolutePath() + "|" + imageFile.lastModified() + "|" + imageFile.length()
                + "|" + maxImageWidth + "x" + maxImageHeight;
        if (key.equals(cachedImageKey) && cachedBitmap != null && !cachedBitmap.isRecycled()) {
            return;
        }
        releaseCachedBitmap();
        int targetW = w > 0 ? Math.round(w) : 1280;
        int targetH = h > 0 ? Math.round(h) : 720;
        cachedBitmap = MediaDrawableLoader.loadScaledBitmap(
                imageFile, targetW, targetH, maxImageWidth, maxImageHeight);
        cachedImageKey = cachedBitmap != null ? key : "";
    }

    private void releaseCachedBitmap() {
        if (cachedBitmap != null && !cachedBitmap.isRecycled()) {
            cachedBitmap.recycle();
        }
        cachedBitmap = null;
        cachedImageKey = "";
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseCachedBitmap();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (imageFile != null && (cachedBitmap == null || cachedBitmap.isRecycled())) {
            syncBitmapCache();
        }
    }

    private void drawBackdropImage(Canvas canvas) {
        if (imageFile != null && (cachedBitmap == null || cachedBitmap.isRecycled())) {
            syncBitmapCache();
        }
        if (cachedBitmap == null || cachedBitmap.isRecycled()) return;
        float opacity = palette.backdropImageOpacity;
        if (opacity <= 0f) return;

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

        bitmapPaint.setAlpha(Math.max(0, Math.min(255, Math.round(opacity * 255))));
        canvas.drawBitmap(cachedBitmap, srcRect, dstRect, bitmapPaint);
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        ribbon.reset();
        ribbon.moveTo(-0.10f * w, 0.98f * h);
        ribbon.cubicTo(0.30f * w, 0.80f * h, 0.38f * w, 0.02f * h, 1.10f * w, 0.05f * h);
    }

    private void band(Canvas c, float dy, float width, int c0, int c1, int c2) {
        shifted.set(ribbon);
        shifted.offset(0f, dy * h);
        paint.setStrokeWidth(width * h);
        paint.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{c0, c1, c2}, new float[]{0.15f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(shifted, paint);
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int scaled = Math.max(0, Math.min(255, Math.round(a * factor)));
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (w <= 0 || h <= 0) return;
        int acc = palette.accent & 0x00FFFFFF;
        int rng = palette.ring & 0x00FFFFFF;
        int bgRgb = palette.bg & 0x00FFFFFF;
        float intensity = palette.ribbonIntensity;
        String style = palette.backdropStyle;

        paint.setStyle(Paint.Style.FILL);
        if (ThemeTokens.BACKDROP_SOLID.equals(style)) {
            paint.setShader(null);
            paint.setColor(palette.bg);
            canvas.drawRect(0, 0, w, h, paint);
            drawBackdropImage(canvas);
            if (cachedBitmap != null && !cachedBitmap.isRecycled() && palette.backdropImageOpacity > 0f) {
                paint.setShader(new LinearGradient(0, 0, w, 0,
                        new int[]{0xE8000000 | bgRgb, 0xA8000000 | bgRgb, 0x18000000 | bgRgb, 0x00000000 | bgRgb},
                        new float[]{0f, 0.40f, 0.78f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
            }
        } else {
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{palette.bg, palette.bgMid, palette.bgDeep},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            drawBackdropImage(canvas);

            if (ThemeTokens.BACKDROP_AURORA.equals(style)) {
                paint.setShader(new RadialGradient(0.78f * w, 0.18f * h, 0.62f * w,
                        new int[]{scaleAlpha(0x52000000 | rng, intensity), 0x00000000},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, paint);
                paint.setShader(new RadialGradient(0.58f * w, 0.96f * h, 0.68f * w,
                        new int[]{scaleAlpha(0x46000000 | acc, intensity), 0x00000000},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, paint);
                paint.setStyle(Paint.Style.STROKE);
                band(canvas, -0.04f, 0.16f,
                        scaleAlpha(0x20000000 | acc, intensity),
                        scaleAlpha(0x55000000 | rng, intensity),
                        scaleAlpha(0x28000000 | acc, intensity));
            } else if (ThemeTokens.BACKDROP_MINIMAL.equals(style)) {
                paint.setShader(new RadialGradient(0.80f * w, 0.95f * h, 0.58f * w,
                        new int[]{scaleAlpha(0x36000000 | acc, intensity), 0x00000000},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, paint);
            } else {
                // Default: luminous glass ribbon
                paint.setShader(new RadialGradient(0.72f * w, 1.05f * h, 0.65f * w,
                        new int[]{scaleAlpha(0x4A000000 | acc, intensity), 0x00000000},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, paint);

                paint.setStyle(Paint.Style.STROKE);
                band(canvas, 0f, 0.30f, scaleAlpha(0x14000000 | acc, intensity),
                        scaleAlpha(0x2A000000 | rng, intensity), scaleAlpha(0x1A000000 | acc, intensity));
                band(canvas, 0f, 0.19f, scaleAlpha(0x26000000 | acc, intensity),
                        scaleAlpha(0x47000000 | rng, intensity), scaleAlpha(0x33000000 | acc, intensity));
                band(canvas, 0f, 0.095f, scaleAlpha(0x66000000 | acc, intensity),
                        scaleAlpha(0xB0000000 | rng, intensity), scaleAlpha(0x80000000 | acc, intensity));
                band(canvas, -0.02f, 0.012f, 0x00FFFFFF,
                        scaleAlpha(0x99000000 | rng, intensity), scaleAlpha(0x66000000 | rng, intensity));
                band(canvas, 0.012f, 0.004f, 0x00FFFFFF,
                        scaleAlpha(0x66FFFFFF, intensity), scaleAlpha(0x33FFFFFF, intensity));
                band(canvas, 0.085f, 0.03f, scaleAlpha(0x33000000 | acc, intensity),
                        scaleAlpha(0x80000000 | rng, intensity), scaleAlpha(0x66000000 | acc, intensity));
                band(canvas, 0.077f, 0.003f, 0x00FFFFFF,
                        scaleAlpha(0x55000000 | rng, intensity), scaleAlpha(0x44000000 | rng, intensity));
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0xF0000000 | bgRgb, 0xB8000000 | bgRgb, 0x14000000 | bgRgb, 0x00000000 | bgRgb},
                    new float[]{0f, 0.40f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }

        if (palette.showHearts) {
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < HEARTS.length; i++) {
                float[] hs = HEARTS[i];
                paint.setColor(i % 2 == 0 ? palette.accent : palette.ring);
                paint.setAlpha(Math.round(hs[3] * 255));
                float sz = hs[2] * h;
                canvas.save();
                canvas.translate(hs[0] * w, hs[1] * h);
                canvas.scale(sz, sz);
                canvas.drawPath(heartPath, paint);
                canvas.restore();
            }
        }

        if (watermarkText.isEmpty() || palette.watermarkAlpha <= 0f) return;
        float wmY = 0.87f * h;
        float wmX = 0.87f * w;
        markPaint.setTextSize(0.068f * h);
        markPaint.setColor(palette.ring);
        markPaint.setAlpha(Math.max(1, Math.min(110, Math.round(palette.watermarkAlpha * 255))));
        Paint.FontMetrics fm = markPaint.getFontMetrics();
        float base = wmY - (fm.ascent + fm.descent) / 2f;

        if ("R♥J".equals(watermarkText)) {
            float rW = markPaint.measureText("R");
            float hW = markPaint.getTextSize() * 0.46f;
            float jW = markPaint.measureText("J");
            float gap = 0.012f * h;
            float x = wmX - (rW + hW + jW + gap * 2f) / 2f;
            canvas.drawText("R", x + rW / 2f, base, markPaint);
            x += rW + gap;
            canvas.save();
            canvas.translate(x + hW / 2f, wmY);
            canvas.scale(hW, hW);
            canvas.drawPath(heartPath, markPaint);
            canvas.restore();
            x += hW + gap;
            canvas.drawText("J", x + jW / 2f, base, markPaint);
        } else {
            markPaint.setTextSize(0.048f * h);
            canvas.drawText(watermarkText, wmX, base, markPaint);
        }
    }
}
