package app.mibox.launcher.ui;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.io.File;

import app.mibox.launcher.RjSplash;
import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.splash.SplashPlugin;
import app.mibox.launcher.splash.SplashPluginLoader;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Manages presenting and dismissing {@link RjSplash} overlays (including media GIF/WebP
 * and opt-in local DEX splash plugins) on top of the launcher root container.
 */
public final class HomeSplashHost {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    private final Context ctx;
    private final FrameLayout root;
    private final ThemeRegistry themeRegistry;

    public HomeSplashHost(Context context, FrameLayout root, ThemeRegistry themeRegistry) {
        this.ctx = context;
        this.root = root;
        this.themeRegistry = themeRegistry;
    }

    public void showIfEnabled(LauncherConfig cfg, Palette palette) {
        if (cfg.splashEnabled
                && palette.splashEnabled
                && !ThemeTokens.SPLASH_NONE.equals(palette.splashStyle)
                && cfg.splashDurationMs > 0) {
            show(cfg, palette, cfg.splashDurationMs);
        }
    }

    public void show(LauncherConfig cfg, Palette palette, long durationMs) {
        if (activeSplash() != null) return;
        String title = !cfg.splashTitle.isEmpty() ? cfg.splashTitle : palette.splashTitle;
        String subtitle = !cfg.splashSubtitle.isEmpty() ? cfg.splashSubtitle : palette.splashSubtitle;
        File mediaFile = ThemeTokens.SPLASH_MEDIA.equals(palette.splashStyle)
                ? themeRegistry.resolveAssetFile(palette.splashMedia) : null;
        SplashPlugin plugin = null;
        if (ThemeTokens.SPLASH_PLUGIN.equals(palette.splashStyle) && cfg.allowLocalDexPlugins) {
            File dexFile = themeRegistry.resolveAssetFile(palette.splashPluginDex);
            plugin = SplashPluginLoader.load(
                    ctx, dexFile, palette.splashPluginClass, palette.splashPluginSha256,
                    true, cfg.maxPluginUploadBytes);
        }
        RjSplash splash = new RjSplash(ctx, palette, durationMs, title, subtitle, mediaFile, plugin,
                cfg.mediaMaxWidth, cfg.mediaMaxHeight);
        root.addView(splash, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    public boolean interceptKeyEvent(KeyEvent event) {
        RjSplash splash = activeSplash();
        if (splash == null) return false;
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) splash.dismiss();
        return true;
    }

    private RjSplash activeSplash() {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof RjSplash) return (RjSplash) child;
        }
        return null;
    }
}
