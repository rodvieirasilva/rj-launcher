package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Lightweight vector line icons drawn directly on Canvas (zero bitmaps). */
public final class Glyph extends View {
    public static final int GRID = 0;
    public static final int GEAR = 1;
    public static final int HOME = 2;
    public static final int CHEVRON = 3;
    public static final int PLAY = 4;
    public static final int HEART = 5;
    public static final int SLIDERS = 6;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    private final int kind;

    public Glyph(Context context, int kind, int color) {
        super(context);
        this.kind = kind;
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float u = getWidth() / 24f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * u);
        switch (kind) {
            case GRID: {
                float r = 2.2f * u;
                float[] xs = {3f, 13.5f};
                for (float y : xs) {
                    for (float x : xs) {
                        box.set(x * u, y * u, (x + 7.5f) * u, (y + 7.5f) * u);
                        canvas.drawRoundRect(box, r, r, paint);
                    }
                }
                break;
            }
            case GEAR: {
                float c = 12f * u;
                paint.setStrokeWidth(3.2f * u);
                canvas.drawCircle(c, c, 6f * u, paint);
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 8; i++) {
                    canvas.save();
                    canvas.rotate(i * 45f, c, c);
                    box.set(c - 1.8f * u, 0.5f * u, c + 1.8f * u, 5f * u);
                    canvas.drawRoundRect(box, 0.8f * u, 0.8f * u, paint);
                    canvas.restore();
                }
                break;
            }
            case HOME: {
                path.reset();
                path.moveTo(4f * u, 10f * u);
                path.lineTo(12f * u, 3.5f * u);
                path.lineTo(20f * u, 10f * u);
                path.lineTo(20f * u, 20f * u);
                path.lineTo(14.5f * u, 20f * u);
                path.lineTo(14.5f * u, 14f * u);
                path.lineTo(9.5f * u, 14f * u);
                path.lineTo(9.5f * u, 20f * u);
                path.lineTo(4f * u, 20f * u);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case CHEVRON: {
                paint.setStrokeWidth(2.6f * u);
                path.reset();
                path.moveTo(5f * u, 8.5f * u);
                path.lineTo(12f * u, 15.5f * u);
                path.lineTo(19f * u, 8.5f * u);
                canvas.drawPath(path, paint);
                break;
            }
            case HEART: {
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(12f * u, 21f * u);
                path.cubicTo(12f * u, 21f * u, 3f * u, 14.7f * u, 3f * u, 8.9f * u);
                path.cubicTo(3f * u, 5.6f * u, 5.6f * u, 3.5f * u, 8.1f * u, 3.5f * u);
                path.cubicTo(10f * u, 3.5f * u, 11.3f * u, 4.6f * u, 12f * u, 5.8f * u);
                path.cubicTo(12.7f * u, 4.6f * u, 14f * u, 3.5f * u, 15.9f * u, 3.5f * u);
                path.cubicTo(18.4f * u, 3.5f * u, 21f * u, 5.6f * u, 21f * u, 8.9f * u);
                path.cubicTo(21f * u, 14.7f * u, 12f * u, 21f * u, 12f * u, 21f * u);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case SLIDERS: {
                canvas.drawLine(4f * u, 7f * u, 20f * u, 7f * u, paint);
                canvas.drawLine(4f * u, 12f * u, 20f * u, 12f * u, paint);
                canvas.drawLine(4f * u, 17f * u, 20f * u, 17f * u, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(9f * u, 7f * u, 2.3f * u, paint);
                canvas.drawCircle(15f * u, 12f * u, 2.3f * u, paint);
                canvas.drawCircle(10f * u, 17f * u, 2.3f * u, paint);
                break;
            }
            default: {
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(7f * u, 4.5f * u);
                path.lineTo(7f * u, 19.5f * u);
                path.lineTo(19f * u, 12f * u);
                path.close();
                canvas.drawPath(path, paint);
            }
        }
    }
}
