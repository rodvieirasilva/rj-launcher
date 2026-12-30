package app.mibox.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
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
import app.mibox.launcher.ui.SplashCanvasEffects;

/**
 * Theme-driven TV startup splash screen coordinating {@code plugin} ({@link SplashPlugin}),
 * {@code media} (static PNG/JPG/WebP or animated GIF/WebP), and built-in Canvas styles ({@link SplashCanvasEffects}).
 */
public final class RjSplash extends View {

    private static final String TAG = "RjSplash";
    private static final long DEFAULT_SHOW_MS = 10000;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Palette palette;
    private final String splashTitle;
    private final String splashSubtitle;
    private final long showMs;
    private final Drawable splashDrawable;
    private final SplashCanvasEffects effects;
    private SplashPlugin plugin;
    private boolean pluginInitialized;

    private long start;
    private boolean started;
    private boolean dismissing;
    private final Runnable dismissTask = this::dismiss;
    private Shader bgShader;
    private Shader glowShader;

    public RjSplash(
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
        this.effects = new SplashCanvasEffects(context, this.palette);
        fill.setColor(this.palette.bg);

        Drawable loadedDrawable = null;
        if (splashMediaFile != null && splashMediaFile.exists()) {
            loadedDrawable = MediaDrawableLoader.loadSplashDrawable(
                    context.getResources(), splashMediaFile, maxMediaWidth, maxMediaHeight);
            if (loadedDrawable != null) loadedDrawable.setCallback(this);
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
        setClickable(true);
        setOnClickListener(v -> dismiss());
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == splashDrawable || super.verifyDrawable(who);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(dismissTask);
        if (splashDrawable instanceof Animatable) ((Animatable) splashDrawable).stop();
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
        if (splashDrawable instanceof Animatable) ((Animatable) splashDrawable).start();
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
        effects.resetShaders();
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
        splashDrawable.setBounds((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2);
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

        if (plugin != null && pluginInitialized && ThemeTokens.SPLASH_PLUGIN.equals(palette.splashStyle)) {
            try {
                plugin.onDraw(canvas, iw, ih, t);
                postInvalidateOnAnimation();
                return;
            } catch (Throwable err) {
                AppLogger.error(TAG, "SplashPlugin.onDraw failed; falling back to glow", err);
                try { plugin.onDestroy(); } catch (Throwable ignored) { /* best effort */ }
                plugin = null;
                pluginInitialized = false;
            }
        }

        if (splashDrawable != null && ThemeTokens.SPLASH_MEDIA.equals(palette.splashStyle)) {
            fill.setShader(bgShader);
            canvas.drawRect(0, 0, iw, ih, fill);
            fill.setShader(null);
            splashDrawable.draw(canvas);
            effects.drawMediaTitleOverlay(canvas, iw, ih, splashTitle, splashSubtitle);
            postInvalidateOnAnimation();
            return;
        }

        fill.setShader(bgShader);
        canvas.drawRect(0, 0, iw, ih, fill);
        if (!ThemeTokens.SPLASH_MINIMAL.equals(palette.splashStyle)) {
            fill.setShader(glowShader);
            canvas.drawRect(0, 0, iw, ih, fill);
        }
        fill.setShader(null);
        effects.drawBuiltIn(canvas, iw, ih, t, splashTitle, splashSubtitle);
        postInvalidateOnAnimation();
    }

    public void dismiss() {
        if (dismissing) return;
        dismissing = true;
        removeCallbacks(dismissTask);
        animate().alpha(0f).setDuration(450).withEndAction(() -> {
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        }).start();
    }
}
