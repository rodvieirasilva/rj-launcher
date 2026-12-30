package app.mibox.launcher.theme;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Android singleton wiring {@link ThemeRegistry} to both app-private storage
 * ({@code filesDir/themes}) and external app-scoped storage
 * ({@code /sdcard/Android/data/app.mibox.launcher/files/themes}, zero storage permissions required).
 * Seeds ready-to-use example themes on first launch when the folder has no custom JSON files yet.
 */
public final class ThemeStore {

    private static volatile ThemeRegistry instance;

    private ThemeStore() {}

    public static ThemeRegistry getInstance(Context context) {
        if (instance == null) {
            synchronized (ThemeStore.class) {
                if (instance == null) {
                    Context appCtx = context.getApplicationContext();
                    List<File> dirs = new ArrayList<>();
                    File internal = new File(appCtx.getFilesDir(), "themes");
                    dirs.add(internal);
                    File ext = appCtx.getExternalFilesDir("themes");
                    if (ext != null) {
                        dirs.add(ext);
                    }
                    seedExampleThemes(ext != null ? ext : internal);
                    instance = new ThemeRegistry(dirs);
                }
            }
        }
        return instance;
    }

    private static void seedExampleThemes(File dir) {
        if (dir == null || (!dir.exists() && !dir.mkdirs()) || !dir.canWrite()) {
            return;
        }
        File[] existing = dir.listFiles((d, name) -> name.endsWith(".json"));
        if (existing != null && existing.length > 0) {
            return;
        }
        writeIfAbsent(new File(dir, "sunset-glow.json"),
                "{\n"
                        + "  \"id\": \"sunset-glow\",\n"
                        + "  \"name\": \"Sunset Glow\",\n"
                        + "  \"description\": \"Warm twilight plum with coral-amber aurora wave\",\n"
                        + "  \"extends\": \"aurora\",\n"
                        + "  \"colors\": {\n"
                        + "    \"bg\": \"#1A0B14\", \"bgMid\": \"#26101D\", \"bgDeep\": \"#321625\",\n"
                        + "    \"surface\": \"#220E19\", \"raised\": \"#311626\",\n"
                        + "    \"accent\": \"#FF7A59\", \"ring\": \"#FFD166\", \"onText\": \"#FFE8D6\",\n"
                        + "    \"brandStart\": \"#FFD166\", \"brandEnd\": \"#D94E4E\"\n"
                        + "  },\n"
                        + "  \"layout\": { \"cardRadiusDp\": 16, \"focusScale\": 1.07, \"cardColumns\": 6 },\n"
                        + "  \"backdrop\": { \"style\": \"aurora\", \"showHearts\": false, \"ribbonIntensity\": 1.05, \"watermarkAlpha\": 0.0 },\n"
                        + "  \"branding\": { \"headerTitle\": \"Sunset\", \"appsTitle\": \"All apps\", \"settingsTitle\": \"Launcher Settings\", \"watermarkText\": \"\", \"badgeIcon\": \"home\" },\n"
                        + "  \"splash\": { \"enabled\": true, \"style\": \"glow\", \"title\": \"Sunset\", \"subtitle\": \"\", \"showDemoTile\": false }\n"
                        + "}\n");
        writeIfAbsent(new File(dir, "nord-frost.json"),
                "{\n"
                        + "  \"id\": \"nord-frost\",\n"
                        + "  \"name\": \"Nord Frost\",\n"
                        + "  \"description\": \"Polar night blue-grey with Arctic frost cyan focus rings\",\n"
                        + "  \"extends\": \"midnight\",\n"
                        + "  \"colors\": {\n"
                        + "    \"bg\": \"#1D222C\", \"bgMid\": \"#242A36\", \"bgDeep\": \"#2E3440\",\n"
                        + "    \"surface\": \"#272D39\", \"raised\": \"#323A49\",\n"
                        + "    \"ink\": \"#ECEFF4\", \"inkDim\": \"#D8DEE9\", \"muted\": \"#8F9BB3\",\n"
                        + "    \"accent\": \"#81A1C1\", \"ring\": \"#88C0D0\", \"onText\": \"#ECEFF4\"\n"
                        + "  },\n"
                        + "  \"layout\": { \"cardRadiusDp\": 12, \"focusScale\": 1.06, \"cardColumns\": 6 },\n"
                        + "  \"backdrop\": { \"style\": \"minimal\", \"showHearts\": false, \"ribbonIntensity\": 0.85, \"watermarkAlpha\": 0.0 },\n"
                        + "  \"branding\": { \"headerTitle\": \"Nord\", \"appsTitle\": \"Apps\", \"settingsTitle\": \"Settings\", \"watermarkText\": \"\", \"badgeIcon\": \"none\" },\n"
                        + "  \"splash\": { \"enabled\": true, \"style\": \"minimal\", \"title\": \"Nord\", \"subtitle\": \"\", \"showDemoTile\": false }\n"
                        + "}\n");
    }

    private static void writeIfAbsent(File file, String content) {
        if (file.exists()) return;
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // best effort seed
        }
    }
}
