package app.mibox.launcher.splash;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

import app.mibox.launcher.core.AppLogger;
import dalvik.system.DexClassLoader;

/**
 * Opt-in local {@link DexClassLoader} loader for user-compiled {@code .dex}/{@code .jar}
 * {@link SplashPlugin} animations placed in the device themes folder.
 * Enforces explicit opt-in ({@code allowLocalDexPlugins}), optional SHA-256 pinning,
 * read-only code cache copy (Android 14+ safe), and safe fallback on any failure.
 */
public final class SplashPluginLoader {

    private static final String TAG = "SplashPluginLoader";
    private static final long MAX_PLUGIN_BYTES = 2L * 1024L * 1024L;

    private SplashPluginLoader() {}

    public static SplashPlugin load(
            Context context,
            File pluginFile,
            String className,
            String expectedSha256,
            boolean allowLocalDexPlugins) {
        return load(context, pluginFile, className, expectedSha256, allowLocalDexPlugins, MAX_PLUGIN_BYTES);
    }

    public static SplashPlugin load(
            Context context,
            File pluginFile,
            String className,
            String expectedSha256,
            boolean allowLocalDexPlugins,
            long maxPluginBytes) {
        if (!allowLocalDexPlugins) {
            AppLogger.warn(TAG, "Refusing to load splash plugin: allowLocalDexPlugins is false");
            return null;
        }
        if (context == null || pluginFile == null || !pluginFile.exists() || !pluginFile.isFile()) {
            return null;
        }
        if (className == null || className.trim().isEmpty()) {
            return null;
        }
        long cap = maxPluginBytes > 0 ? maxPluginBytes : MAX_PLUGIN_BYTES;
        if (pluginFile.length() <= 0 || pluginFile.length() > cap) {
            AppLogger.warn(TAG, "Splash plugin size out of bounds: " + pluginFile.length());
            return null;
        }

        try {
            if (expectedSha256 != null && !expectedSha256.trim().isEmpty()) {
                String actual = sha256File(pluginFile);
                if (!expectedSha256.trim().toLowerCase(Locale.US).equals(actual)) {
                    AppLogger.warn(TAG, "Splash plugin SHA-256 mismatch for " + pluginFile.getName());
                    return null;
                }
            }

            File codeCacheDir = new File(context.getCodeCacheDir(), "splash_plugins");
            if (!codeCacheDir.exists() && !codeCacheDir.mkdirs()) {
                return null;
            }
            File optDir = new File(codeCacheDir, "odex");
            if (!optDir.exists() && !optDir.mkdirs()) {
                return null;
            }

            // Copy to app-private codeCache and mark read-only (required on Android 14+ and prevents mid-load mutation)
            File privateCopy = new File(codeCacheDir, pluginFile.getName() + "." + pluginFile.lastModified());
            if (!privateCopy.exists()) {
                copyFile(pluginFile, privateCopy);
                //noinspection ResultOfMethodCallIgnored
                privateCopy.setWritable(false);
            }

            DexClassLoader loader = new DexClassLoader(
                    privateCopy.getAbsolutePath(),
                    optDir.getAbsolutePath(),
                    null,
                    context.getClassLoader());
            Class<?> loaded = loader.loadClass(className.trim());
            if (!SplashPlugin.class.isAssignableFrom(loaded)) {
                AppLogger.warn(TAG, "Class does not implement SplashPlugin: " + className);
                return null;
            }
            return (SplashPlugin) loaded.getDeclaredConstructor().newInstance();
        } catch (Throwable t) {
            AppLogger.error(TAG, "Failed to load local splash plugin " + className, t);
            return null;
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
    }

    private static String sha256File(File file) throws IOException, NoSuchAlgorithmException {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
        }
        byte[] digest = md.digest();
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
