package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;

import app.mibox.launcher.theme.ThemeTokens;

/**
 * Pure Canvas drawing helpers for built-in TV splash screen styles ({@code hearts}, {@code particles},
 * {@code glow}, {@code minimal}, and media title overlays).
 */
public final class SplashCanvasEffects {

    private static final long BEAT_MS = 1600;
    private static final long BUBBLE_MS = 3200;

    private static final float[][] HEARTS = {
            {0.06f, 0.016f, 11f, 0f}, {0.14f, 0.010f, 14f, 3f}, {0.23f, 0.021f, 9f, 6f},
            {0.33f, 0.013f, 13f, 1.5f}, {0.44f, 0.008f, 15f, 8f}, {0.52f, 0.018f, 10f, 4.5f},
            {0.63f, 0.011f, 12f, 0.8f}, {0.72f, 0.022f, 8.5f, 7f}, {0.81f, 0.014f, 13f, 2.2f},
            {0.90f, 0.010f, 11f, 5.5f}, {0.97f, 0.016f, 10f, 9f},
    };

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

    private final Paint deco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint logo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subtitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint overlayFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path heartPath = new Path();
    private final Palette palette;

    public SplashCanvasEffects(Context context, Palette palette) {
        this.palette = palette;
        float density = context.getResources().getDisplayMetrics().density;
        Typeface mono = Typeface.createFromAsset(context.getAssets(), "fonts/JetBrainsMonoNerdFont-Regular.ttf");

        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(palette.ring);
        stroke.setStrokeWidth(density);
        logo.setTypeface(mono);
        logo.setTextAlign(Paint.Align.CENTER);
        subtitlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subtitlePaint.setTextAlign(Paint.Align.CENTER);
        subtitlePaint.setColor(palette.inkDim);
        caption.setColor(palette.muted);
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
    }

    public void resetShaders() {
        logo.setShader(null);
    }

    public void drawBuiltIn(Canvas canvas, float w, float h, long t, String title, String subtitle) {
        boolean isHearts = ThemeTokens.SPLASH_HEARTS.equals(palette.splashStyle);
        boolean isParticles = ThemeTokens.SPLASH_PARTICLES.equals(palette.splashStyle);
        boolean isMinimal = ThemeTokens.SPLASH_MINIMAL.equals(palette.splashStyle);
        float cx = w / 2f;
        float cy = h / 2f;
        float unit = Math.min(w, h);

        if (isHearts) drawHearts(canvas, w, h, unit, t);
        else if (isParticles) drawParticles(canvas, w, h, unit, t);

        if (!isMinimal) {
            for (int i = 0; i < 3; i++) {
                float p = ((t + i * BUBBLE_MS / 3f) % BUBBLE_MS) / BUBBLE_MS;
                float r = unit * 0.10f * (0.35f + p * 1.75f);
                stroke.setAlpha((int) ((1f - p) * 0.7f * 255));
                canvas.drawCircle(cx, cy, r, stroke);
            }
        }

        if (!title.isEmpty()) drawTitle(canvas, cx, cy, unit, t, title, isHearts);
        if (!subtitle.isEmpty()) {
            subtitlePaint.setTextSize(unit * 0.032f);
            canvas.drawText(subtitle, cx, cy + unit * 0.14f, subtitlePaint);
        }
        caption.setTextSize(unit * 0.022f);
        String dots = t / 400 % 4 == 0 ? "" : t / 400 % 4 == 1 ? "." : t / 400 % 4 == 2 ? ".." : "...";
        canvas.drawText(dots, cx, cy + unit * 0.21f, caption);
    }

    public void drawMediaTitleOverlay(Canvas canvas, float w, float h, String title, String subtitle) {
        if (title.isEmpty() && subtitle.isEmpty()) return;
        float unit = Math.min(w, h);
        int bgRgb = palette.bg & 0x00FFFFFF;
        overlayFill.setShader(new LinearGradient(0, h * 0.65f, 0, h,
                new int[]{0x00000000 | bgRgb, 0xCC000000 | bgRgb},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, h * 0.65f, w, h, overlayFill);
        overlayFill.setShader(null);

        float cx = w / 2f;
        if (!title.isEmpty()) {
            logo.setShader(null);
            logo.setColor(palette.ink);
            logo.setTextSize(unit * 0.068f);
            canvas.drawText(title, cx, h * 0.86f, logo);
        }
        if (!subtitle.isEmpty()) {
            subtitlePaint.setTextSize(unit * 0.028f);
            canvas.drawText(subtitle, cx, h * 0.92f, subtitlePaint);
        }
    }

    private void drawHearts(Canvas canvas, float w, float h, float unit, long t) {
        for (int i = 0; i < HEARTS.length; i++) {
            float[] hSpec = HEARTS[i];
            float cycle = hSpec[2] * 1000f;
            float p = ((t + hSpec[3] * 1000f) % cycle) / cycle;
            float alpha = p < 0.12f ? p / 0.12f * 0.75f : p < 0.70f ? 0.55f : (1f - p) / 0.30f * 0.55f;
            if (alpha <= 0) continue;
            deco.setColor(i % 2 == 0 ? palette.accent : palette.ring);
            deco.setAlpha((int) (alpha * 255));
            float hs = unit * hSpec[1];
            canvas.save();
            canvas.translate(w * hSpec[0], h * (1.08f - p * 1.16f));
            canvas.scale(hs, hs);
            canvas.drawPath(heartPath, deco);
            canvas.restore();
        }
    }

    private void drawParticles(Canvas canvas, float w, float h, float unit, long t) {
        for (int i = 0; i < PARTICLES.length; i++) {
            float[] pSpec = PARTICLES[i];
            float cycle = pSpec[2] * 1000f;
            float p = ((t + pSpec[3] * 1000f) % cycle) / cycle;
            float twinkle = 0.55f + 0.45f * (float) Math.sin((t / 600.0) + i * 1.7);
            float env = p < 0.15f ? p / 0.15f : (p > 0.78f ? (1f - p) / 0.22f : 1f);
            float alpha = Math.max(0f, Math.min(0.85f, env * twinkle * 0.72f));
            if (alpha <= 0f) continue;
            deco.setColor(i % 3 == 0 ? palette.ring : palette.accent);
            deco.setAlpha((int) (alpha * 255));
            float drift = (float) Math.sin(p * Math.PI * 2.0 + i) * w * pSpec[4];
            canvas.drawCircle(w * pSpec[0] + drift, h * (1.06f - p * 1.12f), unit * pSpec[1], deco);
        }
    }

    private void drawTitle(Canvas canvas, float cx, float cy, float unit, long t, String title, boolean isHearts) {
        float textSize = title.length() <= 5 ? unit * 0.22f : title.length() <= 12 ? unit * 0.12f : unit * 0.085f;
        logo.setTextSize(textSize);
        if (logo.getShader() == null) {
            logo.setShader(new LinearGradient(cx - unit * 0.25f, cy - unit * 0.12f,
                    cx + unit * 0.25f, cy + unit * 0.12f, palette.ring, palette.accent, Shader.TileMode.CLAMP));
        }
        Paint.FontMetrics fm = logo.getFontMetrics();
        float base = cy - (fm.ascent + fm.descent) / 2f;
        int heartIdx = title.indexOf('♥');
        if (heartIdx < 0) {
            canvas.drawText(title, cx, base, logo);
            return;
        }
        String left = title.substring(0, heartIdx);
        String right = title.substring(heartIdx + 1);
        float lW = left.isEmpty() ? 0f : logo.measureText(left);
        float hW = logo.getTextSize() * 0.48f;
        float rW = right.isEmpty() ? 0f : logo.measureText(right);
        float gap = unit * 0.028f;
        float x = cx - (lW + hW + rW + (left.isEmpty() ? 0f : gap) + (right.isEmpty() ? 0f : gap)) / 2f;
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
        if (!right.isEmpty()) canvas.drawText(right, x + rW / 2f, base, logo);
    }

    private static float beatScale(float p) {
        if (p < 0.12f) return 1f + 0.18f * (p / 0.12f);
        if (p < 0.24f) return 1.18f - 0.18f * ((p - 0.12f) / 0.12f);
        if (p < 0.36f) return 1f + 0.10f * ((p - 0.24f) / 0.12f);
        if (p < 0.48f) return 1.10f - 0.10f * ((p - 0.36f) / 0.12f);
        return 1f;
    }
}
