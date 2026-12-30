package app.mibox.launcher.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.content.res.Resources;

import java.io.File;
import java.io.IOException;

import app.mibox.launcher.core.AppLogger;

/**
 * Memory-safe, zero-dependency media loader for custom TV wallpapers and animated GIF/WebP splashes.
 * Uses Android 9+ {@link ImageDecoder} (supporting {@code AnimatedImageDrawable}) and downsampled
 * {@link BitmapFactory} so large images never exhaust Mi Box 4's 2 GB RAM.
 */
public final class MediaDrawableLoader {

    private static final String TAG = "MediaDrawableLoader";
    private static final int MAX_WIDTH = 1920;
    private static final int MAX_HEIGHT = 1080;

    private MediaDrawableLoader() {}

    public static Bitmap loadScaledBitmap(File file, int targetW, int targetH) {
        return loadScaledBitmap(file, targetW, targetH, MAX_WIDTH, MAX_HEIGHT);
    }

    public static Bitmap loadScaledBitmap(File file, int targetW, int targetH, int maxW, int maxH) {
        if (file == null || !file.exists() || !file.isFile()) return null;
        int capW = maxW >= 320 ? maxW : MAX_WIDTH;
        int capH = maxH >= 180 ? maxH : MAX_HEIGHT;
        int reqW = Math.min(capW, Math.max(320, targetW));
        int reqH = Math.min(capH, Math.max(180, targetH));
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH);
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        } catch (Throwable t) {
            AppLogger.warn(TAG, "Failed to decode backdrop image " + file.getName() + ": " + t.getMessage());
            return null;
        }
    }

    /** Loads a static image or hardware-accelerated animated GIF/WebP Drawable (API 28+). */
    public static Drawable loadSplashDrawable(Resources resources, File file) {
        return loadSplashDrawable(resources, file, MAX_WIDTH, MAX_HEIGHT);
    }

    public static Drawable loadSplashDrawable(Resources resources, File file, int maxW, int maxH) {
        if (file == null || !file.exists() || !file.isFile()) return null;
        final int capW = maxW >= 320 ? maxW : MAX_WIDTH;
        final int capH = maxH >= 180 ? maxH : MAX_HEIGHT;
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(file);
                return ImageDecoder.decodeDrawable(src, (decoder, info, source) -> {
                    int w = info.getSize().getWidth();
                    int h = info.getSize().getHeight();
                    if (w > capW || h > capH) {
                        float scale = Math.min((float) capW / w, (float) capH / h);
                        decoder.setTargetSize(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)));
                    }
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
            } catch (IOException | RuntimeException e) {
                AppLogger.warn(TAG, "ImageDecoder failed for " + file.getName() + ": " + e.getMessage());
            }
        }
        Bitmap bmp = loadScaledBitmap(file, capW, capH, capW, capH);
        return bmp != null ? new BitmapDrawable(resources, bmp) : null;
    }

    private static int computeInSampleSize(int rawW, int rawH, int reqW, int reqH) {
        int inSampleSize = 1;
        while ((rawW / inSampleSize) > reqW * 2 || (rawH / inSampleSize) > reqH * 2) {
            inSampleSize *= 2;
        }
        return inSampleSize;
    }
}
