package app.mibox.launcher.splash;

import android.content.Context;
import android.graphics.Canvas;

/**
 * Public plugin interface for opt-in local precompiled {@code .dex}/{@code .jar} custom splash screens
 * placed in {@code /sdcard/Android/data/app.mibox.launcher/files/themes/plugins/}.
 */
public interface SplashPlugin {
    void onInit(Context context, int bgColor, int accentColor, int ringColor, String title, String subtitle);

    void onDraw(Canvas canvas, int width, int height, long elapsedMs);

    void onDestroy();
}
