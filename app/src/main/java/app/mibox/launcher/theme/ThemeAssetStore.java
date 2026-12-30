package app.mibox.launcher.theme;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure-JVM sandboxed file manager for the device {@code themes/} folders.
 * Validation, MIME detection, and magic-header guards live in {@link ThemeAssetValidator}.
 */
public final class ThemeAssetStore {

    public static final int MAX_ASSET_UPLOAD_BYTES = 8 * 1024 * 1024;
    public static final int MAX_PLUGIN_UPLOAD_BYTES = 2 * 1024 * 1024;

    private final List<File> themeDirs;
    private volatile int maxAssetUploadBytes = MAX_ASSET_UPLOAD_BYTES;
    private volatile int maxPluginUploadBytes = MAX_PLUGIN_UPLOAD_BYTES;

    public ThemeAssetStore(List<File> themeDirs) {
        this.themeDirs = themeDirs != null ? themeDirs : Collections.<File>emptyList();
    }

    public void applyLimits(int maxAssetBytes, int maxPluginBytes) {
        if (maxAssetBytes >= 64 * 1024) this.maxAssetUploadBytes = maxAssetBytes;
        if (maxPluginBytes >= 32 * 1024) this.maxPluginUploadBytes = maxPluginBytes;
    }

    public static boolean isValidMediaPath(String p) { return ThemeAssetValidator.isValidMediaPath(p); }
    public static boolean isValidPluginPath(String p) { return ThemeAssetValidator.isValidPluginPath(p); }
    public static boolean isValidThemeJsonPath(String p) { return ThemeAssetValidator.isValidThemeJsonPath(p); }

    public File resolveAssetFile(String relPath) {
        if (relPath == null || relPath.trim().isEmpty()) return null;
        String clean = relPath.trim();
        if (!ThemeAssetValidator.isValidThemeFilePath(clean)) return null;
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File dir = themeDirs.get(i);
            if (!dir.exists() || !dir.isDirectory()) continue;
            File candidate = new File(dir, clean);
            if (candidate.exists() && candidate.isFile() && ThemeAssetValidator.isInsideDirectory(dir, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    public boolean isExistingDirectory(String relDir) {
        String clean = ThemeAssetValidator.normalizeRelDir(relDir);
        if (!ThemeAssetValidator.isValidDirPath(clean)) return false;
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File dir = themeDirs.get(i);
            if (!dir.exists() || !dir.isDirectory()) continue;
            File target = clean.isEmpty() ? dir : new File(dir, clean);
            if (target.exists() && target.isDirectory() && ThemeAssetValidator.isInsideDirectory(dir, target)) {
                return true;
            }
        }
        return false;
    }

    public List<String> listAssetFiles() {
        Set<String> found = new LinkedHashSet<>();
        for (File dir : themeDirs) {
            if (dir.exists() && dir.isDirectory()) scanAssets(dir, "", found, 0);
        }
        List<String> out = new ArrayList<>(found);
        Collections.sort(out);
        return out;
    }

    public JSONObject listFolderJson(String relDir, List<String> themeDirPaths, boolean allowLocalDexPlugins)
            throws JSONException {
        String cleanDir = ThemeAssetValidator.normalizeRelDir(relDir);
        if (!ThemeAssetValidator.isValidDirPath(cleanDir)) {
            throw new IllegalArgumentException("Invalid folder path: " + relDir);
        }
        boolean exists = cleanDir.isEmpty();
        LinkedHashMap<String, File> merged = new LinkedHashMap<>();
        for (File base : themeDirs) {
            if (!base.exists() || !base.isDirectory()) continue;
            File target = cleanDir.isEmpty() ? base : new File(base, cleanDir);
            if (!target.exists() || !target.isDirectory() || !ThemeAssetValidator.isInsideDirectory(base, target)) continue;
            exists = true;
            File[] children = target.listFiles();
            if (children == null) continue;
            for (File child : children) {
                String name = child.getName();
                if (!name.endsWith(".tmp") && !name.startsWith(".")) merged.put(name, child);
            }
        }

        List<File> sorted = new ArrayList<>(merged.values());
        Collections.sort(sorted, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });

        JSONArray entries = new JSONArray();
        for (File f : sorted) {
            String relPath = cleanDir.isEmpty() ? f.getName() : cleanDir + "/" + f.getName();
            JSONObject entry = new JSONObject();
            entry.put("name", f.getName());
            entry.put("path", relPath);
            entry.put("type", f.isDirectory() ? "dir" : "file");
            entry.put("sizeBytes", f.isDirectory() ? 0L : f.length());
            entry.put("modifiedAtMs", f.lastModified());
            if (f.isFile()) entry.put("contentType", ThemeAssetValidator.detectContentType(relPath));
            entry.put("downloadUrl", "/api/v1/themes/assets/" + relPath);
            entries.put(entry);
        }

        return new JSONObject()
                .put("dir", cleanDir)
                .put("exists", exists)
                .put("count", entries.length())
                .put("entries", entries)
                .put("assets", new JSONArray(listAssetFiles()))
                .put("themeDirs", new JSONArray(themeDirPaths))
                .put("maxUploadBytes", maxAssetUploadBytes)
                .put("maxPluginUploadBytes", maxPluginUploadBytes)
                .put("allowLocalDexPlugins", allowLocalDexPlugins);
    }

    public ThemeRegistry.AssetFile readThemeFile(String relPath) throws IOException {
        if (relPath == null || relPath.trim().isEmpty()) throw new IllegalArgumentException("File path is required");
        String clean = relPath.trim();
        if (!ThemeAssetValidator.isSafeRelPath(clean)) throw new IllegalArgumentException("Invalid theme file path: " + relPath);
        File found = null;
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File dir = themeDirs.get(i);
            if (!dir.exists() || !dir.isDirectory()) continue;
            File candidate = new File(dir, clean);
            if (candidate.exists() && candidate.isFile() && ThemeAssetValidator.isInsideDirectory(dir, candidate)) {
                found = candidate;
                break;
            }
        }
        if (found == null) return null;
        if (found.length() > maxAssetUploadBytes) {
            throw new IOException("File exceeds maximum readable size (" + maxAssetUploadBytes + " bytes)");
        }
        byte[] data = new byte[(int) found.length()];
        try (FileInputStream fis = new FileInputStream(found)) {
            int offset = 0;
            while (offset < data.length) {
                int n = fis.read(data, offset, data.length - offset);
                if (n < 0) break;
                offset += n;
            }
            if (offset != data.length) {
                byte[] trimmed = new byte[offset];
                System.arraycopy(data, 0, trimmed, 0, offset);
                data = trimmed;
            }
        }
        return new ThemeRegistry.AssetFile(clean, ThemeAssetValidator.detectContentType(clean), data, found.lastModified());
    }

    public ThemeRegistry.AssetSaveResult saveThemeFile(
            File baseDir, String relPath, byte[] bytes, boolean allowLocalDexPlugins) throws IOException {
        String clean = relPath != null ? relPath.trim() : "";
        boolean isMedia = ThemeAssetValidator.isValidMediaPath(clean);
        boolean isPlugin = ThemeAssetValidator.isValidPluginPath(clean);
        boolean isJson = ThemeAssetValidator.isValidThemeJsonPath(clean);
        if (!isMedia && !isPlugin && !isJson) {
            throw new IllegalArgumentException(
                    "Unsupported file path (allowed: .png, .jpg, .jpeg, .webp, .gif, .json, or opt-in .dex/.jar)");
        }
        if (isPlugin && !allowLocalDexPlugins) {
            throw new SecurityException(
                    "Uploading .dex/.jar splash plugins over HTTP requires allowLocalDexPlugins=true via PUT /api/v1/ui/config");
        }
        ThemeAssetValidator.validatePayload(clean, bytes, isMedia, isPlugin, maxAssetUploadBytes, maxPluginUploadBytes);
        if (baseDir == null) throw new IOException("No writable themes directory available");

        File target = new File(baseDir, clean);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Failed to create asset subdirectory");
        }
        if (!ThemeAssetValidator.isInsideDirectory(baseDir, target)) {
            throw new IllegalArgumentException("File path escapes themes directory");
        }
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(bytes);
            fos.getFD().sync();
        }
        if (!tmp.renameTo(target) && !(target.exists() && target.delete() && tmp.renameTo(target))) {
            throw new IOException("Atomic rename failed for file " + clean);
        }
        return new ThemeRegistry.AssetSaveResult(
                target, clean, target.length(), ThemeAssetValidator.sha256Hex(bytes),
                ThemeAssetValidator.detectContentType(clean));
    }

    public boolean deleteThemeFile(String relPath) throws IOException {
        String clean = relPath != null ? relPath.trim() : "";
        if (!ThemeAssetValidator.isValidThemeFilePath(clean)) {
            throw new IllegalArgumentException("Invalid theme file path: " + relPath);
        }
        boolean deleted = false;
        for (File dir : themeDirs) {
            File target = new File(dir, clean);
            if (target.exists() && target.isFile() && ThemeAssetValidator.isInsideDirectory(dir, target)) {
                if (!target.delete()) throw new IOException("Could not delete file: " + clean);
                deleted = true;
            }
        }
        return deleted;
    }

    private static void scanAssets(File dir, String prefix, Set<String> out, int depth) {
        if (depth > 2) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            String rel = prefix.isEmpty() ? c.getName() : prefix + "/" + c.getName();
            if (c.isDirectory()) scanAssets(c, rel, out, depth + 1);
            else if (c.isFile() && (ThemeAssetValidator.isValidMediaPath(rel) || ThemeAssetValidator.isValidPluginPath(rel))) {
                out.add(rel);
            }
        }
    }
}
