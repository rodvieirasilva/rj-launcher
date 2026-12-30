package custom.splash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import app.mibox.launcher.splash.SplashPlugin;

/**
 * Example runtime-loadable {@link SplashPlugin} for RJ Super Launcher.
 *
 * Compile with javac + Android d8 into a .dex/.jar and push locally to:
 *   /sdcard/Android/data/app.mibox.launcher/files/themes/plugins/starfield.dex
 *
 * See docs/plugins/README.md for exact compile, SHA-256 pinning, and activation commands.
 */
public final class StarfieldSplash implements SplashPlugin {

    private static final int STAR_COUNT = 64;

    private final Paint bgPaint = new Paint();
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] starX = new float[STAR_COUNT];
    private final float[] starY = new float[STAR_COUNT];
    private final float[] starZ = new float[STAR_COUNT];

    private int bgColor = 0xFF0A0F1D;
    private int accentColor = 0xFF6366F1;
    private int ringColor = 0xFF93C5FD;
    private String title = "";
    private String subtitle = "";

    @Override
    public void onInit(
            Context context,
            int bgColor,
            int accentColor,
            int ringColor,
            String title,
            String subtitle) {
        this.bgColor = bgColor;
        this.accentColor = accentColor;
        this.ringColor = ringColor;
        this.title = title != null ? title : "";
        this.subtitle = subtitle != null ? subtitle : "";

        bgPaint.setColor(this.bgColor);
        titlePaint.setColor(0xFFF5F7FB);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        subPaint.setColor(this.ringColor);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));

        // Deterministic starfield distribution (no Random allocation churn)
        int seed = 4201;
        for (int i = 0; i < STAR_COUNT; i++) {
            seed = seed * 1103515245 + 12345;
            starX[i] = (((seed >>> 16) & 0x7FFF) / 32767f) * 2f - 1f;
            seed = seed * 1103515245 + 12345;
            starY[i] = (((seed >>> 16) & 0x7FFF) / 32767f) * 2f - 1f;
            starZ[i] = 0.15f + (i / (float) STAR_COUNT) * 0.85f;
        }
    }

    @Override
    public void onDraw(Canvas canvas, int width, int height, long elapsedMs) {
        canvas.drawRect(0, 0, width, height, bgPaint);
        float cx = width / 2f;
        float cy = height / 2f;
        float unit = Math.min(width, height);
        float speed = 0.00028f;

        for (int i = 0; i < STAR_COUNT; i++) {
            float z = starZ[i] - (elapsedMs * speed);
            z = z - (float) Math.floor(z);
            if (z < 0.05f) z += 0.95f;
            float sx = cx + (starX[i] / z) * cx * 0.55f;
            float sy = cy + (starY[i] / z) * cy * 0.55f;
            if (sx < 0 || sx > width || sy < 0 || sy > height) continue;

            float radius = (1f - z) * unit * 0.0085f + 1.2f;
            int alpha = Math.max(40, Math.min(255, Math.round((1f - z) * 255f)));
            starPaint.setColor(i % 4 == 0 ? accentColor : ringColor);
            starPaint.setAlpha(alpha);
            canvas.drawCircle(sx, sy, radius, starPaint);
        }

        if (!title.isEmpty()) {
            titlePaint.setTextSize(unit * 0.11f);
            canvas.drawText(title, cx, cy, titlePaint);
        }
        if (!subtitle.isEmpty()) {
            subPaint.setTextSize(unit * 0.035f);
            canvas.drawText(subtitle, cx, cy + unit * 0.09f, subPaint);
        }
    }

    @Override
    public void onDestroy() {
        // Nothing to release
    }
}
