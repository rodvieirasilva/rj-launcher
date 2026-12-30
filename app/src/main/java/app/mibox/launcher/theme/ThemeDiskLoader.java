package app.mibox.launcher.theme;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-JVM disk loader and atomic writer for custom JSON theme files in device {@code themes/} folders.
 */
final class ThemeDiskLoader {

    static final class LoadResult {
        final Map<String, ThemeTokens> themes;
        final List<String> errors;
        final int customCount;

        LoadResult(Map<String, ThemeTokens> themes, List<String> errors, int customCount) {
            this.themes = Collections.unmodifiableMap(themes);
            this.errors = Collections.unmodifiableList(errors);
            this.customCount = customCount;
        }
    }

    private static final int MAX_THEME_FILE_BYTES = 64 * 1024;
    private static final int MAX_FOLDER_THEMES = 64;

    private ThemeDiskLoader() {}

    static LoadResult loadAll(List<File> themeDirs) {
        Map<String, ThemeTokens> next = new LinkedHashMap<>(BuiltInThemes.all());
        List<String> errors = new ArrayList<>();
        Map<String, JSONObject> pending = new LinkedHashMap<>();

        for (File dir : themeDirs) {
            if (!dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.US).endsWith(".json"));
            if (files == null) continue;
            Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File f : files) {
                if (pending.size() >= MAX_FOLDER_THEMES) break;
                String baseName = stripExtension(f.getName()).toLowerCase(Locale.US);
                if (!ThemeTokens.isValidId(baseName)) {
                    errors.add("Skipped invalid filename: " + f.getName());
                    continue;
                }
                try {
                    JSONObject obj = new JSONObject(readSmallFile(f));
                    String id = obj.optString("id", baseName).trim().toLowerCase(Locale.US);
                    if (!ThemeTokens.isValidId(id)) {
                        errors.add("Skipped " + f.getName() + ": invalid id " + id);
                        continue;
                    }
                    pending.put(id, obj);
                } catch (Exception e) {
                    errors.add("Failed to parse " + f.getName() + ": " + e.getMessage());
                }
            }
        }

        // Pass 1: themes extending built-ins; Pass 2: themes extending custom folder themes
        for (int pass = 0; pass < 2; pass++) {
            for (Map.Entry<String, JSONObject> entry : pending.entrySet()) {
                String id = entry.getKey();
                JSONObject obj = entry.getValue();
                String ext = obj.optString("extends", BuiltInThemes.NAVY.id).trim().toLowerCase(Locale.US);
                ThemeTokens parent = next.get(ext);
                if (parent == null) {
                    if (pass == 0) continue;
                    parent = BuiltInThemes.NAVY;
                }
                try {
                    ThemeTokens parsed = ThemeTokens.fromJson(id, obj, parent, ThemeTokens.SOURCE_FOLDER);
                    next.put(parsed.id, parsed);
                } catch (Exception e) {
                    errors.add("Theme " + id + ": " + e.getMessage());
                }
            }
        }
        return new LoadResult(next, errors, pending.size());
    }

    static File primaryWritableDir(List<File> themeDirs) {
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File d = themeDirs.get(i);
            if ((d.exists() || d.mkdirs()) && d.canWrite()) return d;
        }
        return null;
    }

    static void ensureSampleFile(List<File> themeDirs) {
        File writable = primaryWritableDir(themeDirs);
        if (writable == null) return;
        File sample = new File(writable, "sample-theme.json.example");
        if (sample.exists()) return;
        String content = "{\n"
                + "  \"id\": \"sunset-glow\",\n"
                + "  \"name\": \"Sunset Glow\",\n"
                + "  \"extends\": \"navy\",\n"
                + "  \"colors\": { \"bg\": \"#1A0B14\", \"accent\": \"#FF7A59\", \"ring\": \"#FFD166\" },\n"
                + "  \"backdrop\": { \"style\": \"aurora\", \"showHearts\": false }\n"
                + "}\n";
        try {
            writeAtomicFile(sample, content);
        } catch (IOException ignored) {
            // best effort
        }
    }

    static void writeAtomicFile(File target, String content) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        }
        if (!tmp.renameTo(target) && !(target.exists() && target.delete() && tmp.renameTo(target))) {
            throw new IOException("Atomic rename failed for " + target.getName());
        }
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String readSmallFile(File f) throws IOException {
        if (f.length() > MAX_THEME_FILE_BYTES) {
            throw new IOException("Theme file exceeds " + MAX_THEME_FILE_BYTES + " bytes");
        }
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int read = 0;
            while (read < buf.length) {
                int n = fis.read(buf, read, buf.length - read);
                if (n < 0) break;
                read += n;
            }
            return new String(buf, 0, read, StandardCharsets.UTF_8);
        }
    }
}
