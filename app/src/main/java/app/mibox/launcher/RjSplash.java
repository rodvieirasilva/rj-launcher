package app.mibox.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import java.io.File;

import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.splash.SplashPlugin;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.ui.MediaDrawableLoader;
import app.mibox.launcher.ui.Palette;

/**
 * Theme-driven TV startup splash screen supporting {@code hearts}, {@code glow}, {@code minimal},
 * {@code particles}, {@code media} (static PNG/JPG/WebP or animated GIF/WebP), and opt-in local
 * {@code plugin} ({@link SplashPlugin} loaded via {@code DexClassLoader}) styles.
 */
final class RjSplash extends View {

    private static final String TAG = "RjSplash";
    private static final long BEAT_MS = 1600;
    private static final long BUBBLE_MS = 3200;
    private static final long DEFAULT_SHOW_MS = 10000;

    private static final float[][] HEARTS = {
            {0.06f, 0.016f, 11f, 0f}, {0.14f, 0.010f, 14f, 3f}, {0.23f, 0.021f, 9f, 6f},
            {0.33f, 0.013f, 13f, 1.5f}, {0.44f, 0.008f, 15f, 8f}, {0.52f, 0.018f, 10f, 4.5f},
            {0.63f, 0.011f, 12f, 0.8f}, {0.72f, 0.022f, 8.5f, 7f}, {0.81f, 0.014f, 13f, 2.2f},
            {0.90f, 0.010f, 11f, 5.5f}, {0.97f, 0.016f, 10f, 9f},
    };

    // {xFrac, radiusFrac, cycleSec, phaseSec, driftAmpFrac}
    private static final float[][] PARTICLES = {
            {0.08f, 0.006f, 9.5f, 0.4f, 0.020f}, {0.16f, 0.004f, 13.0f, 3.1f, 0.015f},
            {0.24f, 0.008f, 8.5f, 5.2f, 0.025f}, {0.31f, 0.005f, 11.2f, 1.7f, 0.018f},
            {0.39f, 0.003f, 14.5f, 7.6f, 0.012f}, {0.47f, 0.007f, 10.0f, 4.3f, 0.022f},
            {0.55f, 0.004f, 12.6f, 0.9f, 0.016f}, {0.63f, 0.009f, 9.0f, 6.4f, 0.024f},
            {0.71f, 0.005f, 11.8f, 2.8f, 0.019f}, {0.79f, 0.003f, 15.0f, 8.1f, 0.014f},
            {0.86f, 0.007f, 10.4f, 5.0f, 0.021f}, {0.93f, 0.005f, 12.2f, 1.3f, 0.017f},
            {0.19f, 0.004f, 10.8f, 6.8f, 0.015f}, {0.58f, 0.006f, 8.8f, 3.7f, 0.020f},
            {0.82f, 0.004f, 13.4f, 0.2f, 0.016f},
    };

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint deco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint logo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subtitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path heartPath = new Path();
    private final Palette palette;
    private final String splashTitle;
    private final String splashSubtitle;
    private final long showMs;
    private final Drawable splashDrawable;
    private SplashPlugin plugin;
    private boolean pluginInitialized;

    private long start;
    private boolean started;
    private boolean dismissing;
    private final Runnable dismissTask = this::dismiss;
    private Shader bgShader;
    private Shader glowShader;

    RjSplash(Context context, Palette palette, long showMs, String title, String subtitle) {
        this(context, palette, showMs, title, subtitle, null, null);
    }

    RjSplash(
            Context context,
            Palette palette,
            long showMs,
            String title,
            String subtitle,
            File splashMediaFile,
            SplashPlugin splashPlugin) {
        this(context, palette, showMs, title, subtitle, splashMediaFile, splashPlugin, 1920, 1080);
    }

    RjSplash(
            Context context,
            Palette palette,
            long showMs,
            String title,
            String subtitle,
            File splashMediaFile,
            SplashPlugin splashPlugin,
            int maxMediaWidth,
            int maxMediaHeight) {
        super(context);
        this.palette = palette != null ? palette : Palette.NAVY;
        this.showMs = showMs > 0 ? showMs : DEFAULT_SHOW_MS;
        this.splashTitle = title != null ? title.trim() : "";
        this.splashSubtitle = subtitle != null ? subtitle.trim() : "";
        this.plugin = splashPlugin;

        Drawable loadedDrawable = null;
        if (splashMediaFile != null && splashMediaFile.exists()) {
            loadedDrawable = MediaDrawableLoader.loadSplashDrawable(
                    context.getResources(), splashMediaFile, maxMediaWidth, maxMediaHeight);
            if (loadedDrawable != null) {
                loadedDrawable.setCallback(this);
            }
        }
        this.splashDrawable = loadedDrawable;

        if (this.plugin != null) {
            try {
                this.plugin.onInit(context, this.palette.bg, this.palette.accent, this.palette.ring,
                        this.splashTitle, this.splashSubtitle);
                this.pluginInitialized = true;
            } catch (Throwable t) {
                AppLogger.error(TAG, "SplashPlugin.onInit failed; falling back to built-in splash", t);
                this.plugin = null;
            }
        }

        Typeface mono = Typeface.createFromAsset(context.getAssets(), "fonts/JetBrainsMonoNerdFont-Regular.ttf");
        fill.setColor(this.palette.bg);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(this.palette.ring);
        stroke.setStrokeWidth(dp(1));
        logo.setTypeface(mono);
        logo.setTextAlign(Paint.Align.CENTER);
        subtitlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subtitlePaint.setTextAlign(Paint.Align.CENTER);
        subtitlePaint.setColor(this.palette.inkDim);
        caption.setColor(this.palette.muted);
        caption.setTextAlign(Paint.Align.CENTER);
        caption.setTypeface(mono);

        heartPath.moveTo(0f, 0.45f);
        heartPath.cubicTo(0f, 0.45f, -0.50f, 0.12f, -0.50f, -0.18f);
        heartPath.cubicTo(-0.50f, -0.36f, -0.36f, -0.48f, -0.22f, -0.48f);
        heartPath.cubicTo(-0.11f, -0.48f, -0.04f, -0.42f, 0f, -0.35f);
        heartPath.cubicTo(0.04f, -0.42f, 0.11f, -0.48f, 0.22f, -0.48f);
        heartPath.cubicTo(0.36f, -0.48f, 0.50f, -0.36f, 0.50f, -0.18f);
        heartPath.cubicTo(0.50f, 0.12f, 0f, 0.45f, 0f, 0.45f);
        heartPath.close();
        setClickable(true);
        setOnClickListener(v -> dismiss());
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == splashDrawable || super.verifyDrawable(who);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(dismissTask);
        if (splashDrawable instanceof Animatable) {
            ((Animatable) splashDrawable).stop();
        }
        if (plugin != null && pluginInitialized) {
            try {
                plugin.onDestroy();
            } catch (Throwable t) {
                AppLogger.warn(TAG, "SplashPlugin.onDestroy threw: " + t.getMessage());
            }
            plugin = null;
            pluginInitialized = false;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (splashDrawable instanceof Animatable) {
            ((Animatable) splashDrawable).start();
        }
        postInvalidateOnAnimation();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        float w = nw;
        float h = nh;
        float unit = Math.min(w, h);
        int rng = palette.ring & 0x00FFFFFF;
        int acc = palette.accent & 0x00FFFFFF;
        bgShader = new LinearGradient(0, 0, 0, h,
                new int[]{palette.bgMid, palette.bg, palette.bgDeep},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        glowShader = new RadialGradient(w / 2f, h / 2f, unit * 0.55f,
                new int[]{0x33000000 | rng, 0x11000000 | acc, 0x00000000},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        logo.setShader(null);
        updateDrawableBounds(nw, nh);
    }

    private void updateDrawableBounds(int w, int h) {
        if (splashDrawable == null || w <= 0 || h <= 0) return;
        int iw = splashDrawable.getIntrinsicWidth();
        int ih = splashDrawable.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) {
            splashDrawable.setBounds(0, 0, w, h);
            return;
        }
        boolean isCrop = ThemeTokens.SCALE_CROP.equals(palette.splashMediaScaleType);
        float scale = isCrop ? Math.max((float) w / iw, (float) h / ih)
                : Math.min((float) w / iw, (float) h / ih);
        int dw = Math.max(1, Math.round(iw * scale));
        int dh = Math.max(1, Math.round(ih * scale));
        int left = (w - dw) / 2;
        int top = (h - dh) / 2;
        splashDrawable.setBounds(left, top, left + dw, top + dh);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!started) {
            started = true;
            start = SystemClock.uptimeMillis();
            postDelayed(dismissTask, showMs);
        }
        long t = SystemClock.uptimeMillis() - start;
        int iw = getWidth();
        int ih = getHeight();
        float w = iw;
        float h = ih;

        // 1. Local DexClassLoader plugin takes full Canvas ownership when active
        if (plugin != null && pluginInitialized && ThemeTokens.SPLASH_PLUGIN.equals(palette.splashStyle)) {
            try {
                plugin.onDraw(canvas, iw, ih, t);
                postInvalidateOnAnimation();
                return;
            } catch (Throwable err) {
                AppLogger.error(TAG, "SplashPlugin.onDraw failed; falling back to glow", err);
                try {
                    plugin.onDestroy();
                } catch (Throwable ignored) {
                    // best effort cleanup
                }
                plugin = null;
                pluginInitialized = false;
            }
        }

        // 2. Custom static image or animated GIF/WebP splash
        if (splashDrawable != null && ThemeTokens.SPLASH_MEDIA.equals(palette.splashStyle)) {
            fill.setShader(bgShader);
            canvas.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
            splashDrawable.draw(canvas);
            drawMediaTitleOverlay(canvas, w, h);
            postInvalidateOnAnimation();
            return;
        }

        boolean isHearts = ThemeTokens.SPLASH_HEARTS.equals(palette.splashStyle);
        boolean isParticles = ThemeTokens.SPLASH_PARTICLES.equals(palette.splashStyle);
        boolean isMinimal = ThemeTokens.SPLASH_MINIMAL.equals(palette.splashStyle);

        fill.setShader(bgShader);
        canvas.drawRect(0, 0, w, h, fill);
        if (!isMinimal) {
            fill.setShader(glowShader);
            canvas.drawRect(0, 0, w, h, fill);
        }
        fill.setShader(null);

        float cx = w / 2f;
        float cy = h / 2f;
        float unit = Math.min(w, h);

        if (isHearts) {
            for (int i = 0; i < HEARTS.length; i++) {
                float[] hSpec = HEARTS[i];
                float cycle = hSpec[2] * 1000f;
                float p = ((t + hSpec[3] * 1000f) % cycle) / cycle;
                float alpha = p < 0.12f ? p / 0.12f * 0.75f
                        : p < 0.70f ? 0.55f
                        : (1f - p) / 0.30f * 0.55f;
                if (alpha <= 0) continue;
                deco.setColor(i % 2 == 0 ? palette.accent : palette.ring);
                deco.setAlpha((int) (alpha * 255));
                float hs = unit * hSpec[1];
                float y = h * (1.08f - p * 1.16f);
                canvas.save();
                canvas.translate(w * hSpec[0], y);
                canvas.scale(hs, hs);
                canvas.drawPath(heartPath, deco);
                canvas.restore();
            }
        } else if (isParticles) {
            for (int i = 0; i < PARTICLES.length; i++) {
                float[] pSpec = PARTICLES[i];
                float cycle = pSpec[2] * 1000f;
                float p = ((t + pSpec[3] * 1000f) % cycle) / cycle;
                float twinkle = 0.55f + 0.45f * (float) Math.sin((t / 600.0) + i * 1.7);
                float envelope = p < 0.15f ? p / 0.15f : (p > 0.78f ? (1f - p) / 0.22f : 1f);
                float alpha = Math.max(0f, Math.min(0.85f, envelope * twinkle * 0.72f));
                if (alpha <= 0f) continue;
                deco.setColor(i % 3 == 0 ? palette.ring : palette.accent);
                deco.setAlpha((int) (alpha * 255));
                float drift = (float) Math.sin(p * Math.PI * 2.0 + i) * w * pSpec[4];
                float px = w * pSpec[0] + drift;
                float py = h * (1.06f - p * 1.12f);
                float radius = unit * pSpec[1];
                canvas.drawCircle(px, py, radius, deco);
            }
        }

        if (!isMinimal) {
            for (int i = 0; i < 3; i++) {
                float p = ((t + i * BUBBLE_MS / 3f) % BUBBLE_MS) / BUBBLE_MS;
                float r = unit * 0.10f * (0.35f + p * 1.75f);
                stroke.setAlpha((int) ((1f - p) * 0.7f * 255));
                canvas.drawCircle(cx, cy, r, stroke);
            }
        }

        if (!splashTitle.isEmpty()) {
            float textSize = splashTitle.length() <= 5 ? unit * 0.22f
                    : splashTitle.length() <= 12 ? unit * 0.12f
                    : unit * 0.085f;
            logo.setTextSize(textSize);
            if (logo.getShader() == null) {
                logo.setShader(new LinearGradient(cx - unit * 0.25f, cy - unit * 0.12f,
                        cx + unit * 0.25f, cy + unit * 0.12f, palette.ring, palette.accent, Shader.TileMode.CLAMP));
            }
            Paint.FontMetrics fm = logo.getFontMetrics();
            float base = cy - (fm.ascent + fm.descent) / 2f;

            int heartIdx = splashTitle.indexOf('♥');
            if (heartIdx >= 0) {
                String left = splashTitle.substring(0, heartIdx);
                String right = splashTitle.substring(heartIdx + 1);
                float lW = left.isEmpty() ? 0f : logo.measureText(left);
                float hW = logo.getTextSize() * 0.48f;
                float rW = right.isEmpty() ? 0f : logo.measureText(right);
                float gap = unit * 0.028f;
                float total = lW + hW + rW + (left.isEmpty() ? 0f : gap) + (right.isEmpty() ? 0f : gap);
                float x = cx - total / 2f;
                if (!left.isEmpty()) {
                    canvas.drawText(left, x + lW / 2f, base, logo);
                    x += lW + gap;
                }
                float beat = isHearts ? beatScale(t % BEAT_MS / (float) BEAT_MS) : 1f;
                canvas.save();
                canvas.translate(x + hW / 2f, cy);
                canvas.scale(hW * beat, hW * beat);
                canvas.drawPath(heartPath, logo);
                canvas.restore();
                x += hW + gap;
                if (!right.isEmpty()) {
                    canvas.drawText(right, x + rW / 2f, base, logo);
                }
            } else {
                canvas.drawText(splashTitle, cx, base, logo);
            }
        }

        if (!splashSubtitle.isEmpty()) {
            subtitlePaint.setTextSize(unit * 0.032f);
            canvas.drawText(splashSubtitle, cx, cy + unit * 0.14f, subtitlePaint);
        }

        caption.setTextSize(unit * 0.022f);
        String dots = t / 400 % 4 == 0 ? "" : t / 400 % 4 == 1 ? "." : t / 400 % 4 == 2 ? ".." : "...";
        canvas.drawText(dots, cx, cy + unit * 0.21f, caption);

        postInvalidateOnAnimation();
    }

    private void drawMediaTitleOverlay(Canvas canvas, float w, float h) {
        if (splashTitle.isEmpty() && splashSubtitle.isEmpty()) return;
        float unit = Math.min(w, h);
        int bgRgb = palette.bg & 0x00FFFFFF;
        fill.setShader(new LinearGradient(0, h * 0.65f, 0, h,
                new int[]{0x00000000 | bgRgb, 0xCC000000 | bgRgb},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, h * 0.65f, w, h, fill);
        fill.setShader(null);

        float cx = w / 2f;
        if (!splashTitle.isEmpty()) {
            logo.setShader(null);
            logo.setColor(palette.ink);
            logo.setTextSize(unit * 0.068f);
            canvas.drawText(splashTitle, cx, h * 0.86f, logo);
        }
        if (!splashSubtitle.isEmpty()) {
            subtitlePaint.setTextSize(unit * 0.028f);
            canvas.drawText(splashSubtitle, cx, h * 0.92f, subtitlePaint);
        }
    }

    void dismiss() {
        if (dismissing) return;
        dismissing = true;
        removeCallbacks(dismissTask);
        animate().alpha(0f).setDuration(450).withEndAction(() -> {
            if (getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).removeView(this);
            }
        }).start();
    }

    private static float beatScale(float p) {
        if (p < 0.12f) return 1f + 0.18f * (p / 0.12f);
        if (p < 0.24f) return 1.18f - 0.18f * ((p - 0.12f) / 0.12f);
        if (p < 0.36f) return 1f + 0.10f * ((p - 0.24f) / 0.12f);
        if (p < 0.48f) return 1.10f - 0.10f * ((p - 0.36f) / 0.12f);
        return 1f;
    }
}
