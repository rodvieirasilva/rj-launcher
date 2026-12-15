package app.mibox.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
    private static final long SHOW_MS = 10000;  // visible time before fading out

    // Hearts drifting upward: x fraction, size fraction, cycle seconds, delay seconds.
    private static final float[][] HEARTS = {
            {0.06f, 0.016f, 11f, 0f}, {0.14f, 0.010f, 14f, 3f}, {0.23f, 0.021f, 9f, 6f},
            {0.33f, 0.013f, 13f, 1.5f}, {0.44f, 0.008f, 15f, 8f}, {0.52f, 0.018f, 10f, 4.5f},
            {0.63f, 0.011f, 12f, 0.8f}, {0.72f, 0.022f, 8.5f, 7f}, {0.81f, 0.014f, 13f, 2.2f},
            {0.90f, 0.010f, 11f, 5.5f}, {0.97f, 0.016f, 10f, 9f},
    };

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint deco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint logo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path heartPath = new Path();
    private final Typeface script;

    private long start;
    private boolean started;
    private boolean dismissing;
    private final Runnable dismissTask = this::dismiss;
    private Shader bgShader;
    private Shader glowShader;

    RjSplash(Context context) {
        super(context);
        // Omarchy's shell font, same as the setup-asus configs use.
        script = Typeface.createFromAsset(context.getAssets(), "fonts/JetBrainsMonoNerdFont-Regular.ttf");
        fill.setColor(BG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(SKY);
        stroke.setStrokeWidth(dp(1));
        logo.setTypeface(script);
        logo.setTextAlign(Paint.Align.CENTER);
        caption.setColor(MUTED);
        caption.setTextAlign(Paint.Align.CENTER);
        caption.setTypeface(script);
        // Unit heart centered at (0, 0), bounds roughly [-0.5, 0.5] in x and y.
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
    protected void onDetachedFromWindow() {
        removeCallbacks(dismissTask);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postInvalidateOnAnimation();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        float w = nw;
        float h = nh;
        float unit = Math.min(w, h);
        // Same navy as the launcher backdrop, with a soft RJ glow behind the logo.
        bgShader = new LinearGradient(0, 0, 0, h,
                new int[]{0xFF0A142B, 0xFF080F21, 0xFF050A15},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        glowShader = new RadialGradient(w / 2f, h / 2f, unit * 0.55f,
                new int[]{0x337DCFFF, 0x117AA2F7, 0x00000000},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // The box can take seconds to show its first frame: start the clock
        // (and the fade-out) only once the splash is actually visible.
        if (!started) {
            started = true;
            start = SystemClock.uptimeMillis();
            postDelayed(dismissTask, SHOW_MS);
        }
        long t = SystemClock.uptimeMillis() - start;
        float w = getWidth();
        float h = getHeight();
        fill.setShader(bgShader);
        canvas.drawRect(0, 0, w, h, fill);
        fill.setShader(glowShader);
        canvas.drawRect(0, 0, w, h, fill);
        fill.setShader(null);

        float cx = w / 2f;
        float cy = h / 2f;
        float unit = Math.min(w, h);

        // Hearts drifting upward behind the logo (vector Path so they stay blue, never color emoji).
        for (int i = 0; i < HEARTS.length; i++) {
            float[] hSpec = HEARTS[i];
            float cycle = hSpec[2] * 1000f;
            float p = ((t + hSpec[3] * 1000f) % cycle) / cycle;
            float alpha = p < 0.12f ? p / 0.12f * 0.75f
                    : p < 0.70f ? 0.55f
                    : (1f - p) / 0.30f * 0.55f;
            if (alpha <= 0) continue;
            deco.setColor(i % 2 == 0 ? SAPPHIRE : SKY);
            deco.setAlpha((int) (alpha * 255));
            float hs = unit * hSpec[1];
            float y = h * (1.08f - p * 1.16f);
            canvas.save();
            canvas.translate(w * hSpec[0], y);
            canvas.scale(hs, hs);
            canvas.drawPath(heartPath, deco);
            canvas.restore();
        }

        // Expanding bubbles around the heart.
        for (int i = 0; i < 3; i++) {
            float p = ((t + i * BUBBLE_MS / 3f) % BUBBLE_MS) / BUBBLE_MS;
            float r = unit * 0.10f * (0.35f + p * 1.75f);
            stroke.setAlpha((int) ((1f - p) * 0.7f * 255));
            canvas.drawCircle(cx, cy, r, stroke);
        }

        // R ♥ J logo: vector heart at half the letter size, beating symmetrically.
        logo.setTextSize(unit * 0.22f);
        if (logo.getShader() == null) {
            logo.setShader(new LinearGradient(cx - unit * 0.2f, cy - unit * 0.12f,
                    cx + unit * 0.2f, cy + unit * 0.12f, SKY, SAPPHIRE, Shader.TileMode.CLAMP));
        }
        Paint.FontMetrics fm = logo.getFontMetrics();
        float base = cy - (fm.ascent + fm.descent) / 2f;
        float rW = logo.measureText("R");
        float hW = logo.getTextSize() * 0.48f;
        float jW = logo.measureText("J");
        float gap = unit * 0.028f;
        float total = rW + hW + jW + gap * 2f;
        float x = cx - total / 2f;
        canvas.drawText("R", x + rW / 2f, base, logo);
        x += rW + gap;

        float beat = beatScale(t % BEAT_MS / (float) BEAT_MS);
        canvas.save();
        canvas.translate(x + hW / 2f, cy);
        canvas.scale(hW * beat, hW * beat);
        canvas.drawPath(heartPath, logo);
        canvas.restore();
        x += hW + gap;
        canvas.drawText("J", x + jW / 2f, base, logo);

        // Just the animated loading dots under the logo.
        caption.setTextSize(unit * 0.022f);
        String dots = t / 400 % 4 == 0 ? "" : t / 400 % 4 == 1 ? "." : t / 400 % 4 == 2 ? ".." : "...";
        canvas.drawText(dots, cx, cy + unit * 0.20f, caption);

        postInvalidateOnAnimation();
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

    /** 1 → 1.18 → 1 → 1.1 → 1 over the cycle, like the CSS keyframes. */
    private static float beatScale(float p) {
        if (p < 0.12f) return 1f + 0.18f * (p / 0.12f);
        if (p < 0.24f) return 1.18f - 0.18f * ((p - 0.12f) / 0.12f);
        if (p < 0.36f) return 1f + 0.10f * ((p - 0.24f) / 0.12f);
        if (p < 0.48f) return 1.10f - 0.10f * ((p - 0.36f) / 0.12f);
        return 1f;
    }
}
