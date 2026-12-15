package app.mibox.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

/**
 * RJ romantic splash: the R♥J logo in a blue gradient with a beating heart,
 * expanding bubbles and hearts drifting upward - the smooth-iptv loading
 * screen drawn with plain Canvas (no libraries, cheap on a 2 GB TV box).
 *
 * Only drawn shapes and alpha change per frame; there is a single animation
 * clock ({@link SystemClock#uptimeMillis()}) and no allocation in onDraw.
 */
final class RjSplash extends View {

    static final int BG = 0xFF080F21;      // RJ navy
    static final int SAPPHIRE = 0xFF7AA2F7;
    static final int SKY = 0xFF7DCFFF;
    private static final int MUTED = 0xFF565F89;

    private static final long BEAT_MS = 1600;   // heart cycle
    private static final long BUBBLE_MS = 3200; // bubble cycle
    private static final long SHOW_MS = 2200;   // visible time before fading out

    // Hearts drifting upward: x fraction, size fraction, cycle seconds, delay seconds.
    private static final float[][] HEARTS = {
            {0.06f, 0.016f, 11f, 0f}, {0.14f, 0.010f, 14f, 3f}, {0.23f, 0.021f, 9f, 6f},
            {0.33f, 0.013f, 13f, 1.5f}, {0.44f, 0.008f, 15f, 8f}, {0.52f, 0.018f, 10f, 4.5f},
            {0.63f, 0.011f, 12f, 0.8f}, {0.72f, 0.022f, 8.5f, 7f}, {0.81f, 0.014f, 13f, 2.2f},
            {0.90f, 0.010f, 11f, 5.5f}, {0.97f, 0.016f, 10f, 9f},
    };

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint deco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint heart = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint logo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface script = Typeface.create("cursive", Typeface.NORMAL);

    private long start;
    private boolean started;

    RjSplash(Context context) {
        super(context);
        fill.setColor(BG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(SKY);
        stroke.setStrokeWidth(dp(1));
        logo.setTypeface(script);
        logo.setTextAlign(Paint.Align.CENTER);
        caption.setColor(MUTED);
        caption.setTextAlign(Paint.Align.CENTER);
        caption.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        caption.setLetterSpacing(0.28f);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // The box can take seconds to show its first frame: start the clock
        // (and the fade-out) only once the splash is actually visible.
        if (!started) {
            started = true;
            start = SystemClock.uptimeMillis();
            postDelayed(this::dismiss, SHOW_MS);
        }
        long t = SystemClock.uptimeMillis() - start;
        float w = getWidth();
        float h = getHeight();
        canvas.drawRect(0, 0, w, h, fill);

        float cx = w / 2f;
        float cy = h / 2f;
        float unit = Math.min(w, h);

        // Hearts drifting upward behind the logo.
        deco.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < HEARTS.length; i++) {
            float[] heart = HEARTS[i];
            float cycle = heart[2] * 1000f;
            float p = ((t + heart[3] * 1000f) % cycle) / cycle;
            float alpha = p < 0.12f ? p / 0.12f * 0.75f
                    : p < 0.70f ? 0.55f
                    : (1f - p) / 0.30f * 0.55f;
            if (alpha <= 0) continue;
            deco.setColor(i % 2 == 0 ? SAPPHIRE : SKY);
            deco.setAlpha((int) (alpha * 255));
            deco.setTextSize(unit * heart[1]);
            float y = h * (1.08f - p * 1.16f);
            canvas.drawText("\u2665", w * heart[0], y, deco);
        }

        // Expanding bubbles around the heart.
        for (int i = 0; i < 3; i++) {
            float p = ((t + i * BUBBLE_MS / 3f) % BUBBLE_MS) / BUBBLE_MS;
            float r = unit * 0.10f * (0.35f + p * 1.75f);
            stroke.setAlpha((int) ((1f - p) * 0.7f * 255));
            canvas.drawCircle(cx, cy, r, stroke);
        }

        // R ♥ J logo: the heart is half the letter size and beats.
        logo.setTextSize(unit * 0.22f);
        if (logo.getShader() == null) {
            logo.setShader(new LinearGradient(cx - unit * 0.2f, cy - unit * 0.12f,
                    cx + unit * 0.2f, cy + unit * 0.12f, SKY, SAPPHIRE, Shader.TileMode.CLAMP));
        }
        heart.set(logo);
        heart.setTextSize(logo.getTextSize() * 0.5f);
        Paint.FontMetrics fm = logo.getFontMetrics();
        float base = cy - (fm.ascent + fm.descent) / 2f;
        Paint.FontMetrics hfm = heart.getFontMetrics();
        float heartBase = cy - (hfm.ascent + hfm.descent) / 2f;
        float rW = logo.measureText("R");
        float hW = heart.measureText("\u2665");
        float jW = logo.measureText("J");
        float gap = unit * 0.02f;
        float total = rW + hW + jW + gap * 4;
        float x = cx - total / 2f;
        canvas.drawText("R", x + rW / 2f, base, logo);
        x += rW + gap;

        float beat = beatScale(t % BEAT_MS / (float) BEAT_MS);
        canvas.save();
        canvas.scale(beat, beat, x + hW / 2f, cy);
        canvas.drawText("\u2665", x + hW / 2f, heartBase, heart);
        canvas.restore();
        x += hW + gap;
        canvas.drawText("J", x + jW / 2f, base, logo);

        // Caption with animated dots.
        caption.setTextSize(unit * 0.016f);
        String dots = t / 400 % 4 == 0 ? "" : t / 400 % 4 == 1 ? "." : t / 400 % 4 == 2 ? ".." : "...";
        canvas.drawText("RJ LAUNCHER", cx, cy + unit * 0.20f, caption);
        canvas.drawText(dots, cx, cy + unit * 0.24f, caption);

        postInvalidateOnAnimation();
    }

    private void dismiss() {
        animate().alpha(0f).setDuration(450).withEndAction(() -> {
            if (getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).removeView(this);
            }
        }).start();
    }

    /** 1 → 1.18 → 1 → 1.1 → 1 over the cycle, like the CSS keyframes. */
    private static float beatScale(float p) {
        if (p < 0.12f) return 1f + 0.18f * (p / 0.12f);
        if (p < 0.24f) return 1.18f - 0.18f * ((p - 0.12f) / 0.12f);
        if (p < 0.36f) return 1f + 0.10f * ((p - 0.24f) / 0.12f);
        if (p < 0.48f) return 1.10f - 0.10f * ((p - 0.36f) / 0.12f);
        return 1f;
    }
}
