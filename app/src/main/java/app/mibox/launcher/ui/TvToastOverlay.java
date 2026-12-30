package app.mibox.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Non-intrusive TV notification banner shown in the bottom-right corner without stealing D-pad focus.
 */
public final class TvToastOverlay extends FrameLayout {

    private final LinearLayout card;
    private final View accentBar;
    private final TextView titleView;
    private final TextView messageView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideTask = this::hide;
    private final float scale;

    public TvToastOverlay(Context context, float scale) {
        super(context);
        this.scale = scale;
        setFocusable(false);
        setClickable(false);
        setVisibility(View.GONE);
        setAlpha(0f);

        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(px(16), px(14), px(20), px(14));

        accentBar = new View(context);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(px(4), px(42));
        barLp.rightMargin = px(14);
        card.addView(accentBar, barLp);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * scale);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView);

        messageView = new TextView(context);
        messageView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14 * scale);
        messageView.setMaxLines(2);
        messageView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = px(3);
        textCol.addView(messageView, msgLp);

        card.addView(textCol);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        clp.rightMargin = px(48);
        clp.bottomMargin = px(40);
        addView(card, clp);

        applyPalette(Palette.NAVY);
    }

    public void applyPalette(Palette p) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((p.raised & 0x00FFFFFF) | 0xEB000000);
        bg.setCornerRadius(px(Math.max(8f, p.panelRadiusDp - 4f)));
        bg.setStroke(Math.max(1, px(1.5f)), p.onEdge);
        card.setBackground(bg);

        GradientDrawable bar = new GradientDrawable();
        bar.setColor(p.ring);
        bar.setCornerRadius(px(2));
        accentBar.setBackground(bar);

        titleView.setTextColor(p.ink);
        messageView.setTextColor(p.inkDim);
        messageView.setMaxWidth(px(420));
    }

    public void show(String title, String message, int durationMs) {
        handler.removeCallbacks(hideTask);
        titleView.setText(title != null && !title.isEmpty() ? title : "RJ Super Launcher");
        messageView.setText(message != null ? message : "");

        setVisibility(View.VISIBLE);
        animate().cancel();
        setTranslationY(px(18));
        animate().alpha(1f).translationY(0f).setDuration(220).start();
        handler.postDelayed(hideTask, Math.max(1000, Math.min(15000, durationMs)));
    }

    public void hide() {
        handler.removeCallbacks(hideTask);
        animate().cancel();
        animate().alpha(0f).translationY(px(12)).setDuration(180)
                .withEndAction(() -> setVisibility(View.GONE)).start();
    }

    private int px(float v) {
        return Math.round(v * scale);
    }
}
