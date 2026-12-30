package app.mibox.launcher.theme;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure-JVM sandboxed file manager for the device {@code themes/} folders:
 * folder listing, raw file downloads, atomic uploads (images, animated GIF/WebP, JSON, opt-in DEX/JAR),
 * path-traversal guards, magic-header checks, and configurable byte limits.
 */
public final class ThemeAssetStore {

    public static final int MAX_ASSET_UPLOAD_BYTES = 8 * 1024 * 1024;
    public static final int MAX_PLUGIN_UPLOAD_BYTES = 2 * 1024 * 1024;
    private static final int MAX_THEME_FILE_BYTES = 64 * 1024;

    private static final Pattern SAFE_REL_PATH =
            Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}(?:/[A-Za-z0-9][A-Za-z0-9._-]{0,63}){0,2}$");
    private static final Pattern SAFE_DIR_PATH =
            Pattern.compile("^[A-Za-z0-9_-]{1,64}(?:/[A-Za-z0-9_-]{1,64}){0,2}$");

    private final List<File> themeDirs;
    private volatile int maxAssetUploadBytes = MAX_ASSET_UPLOAD_BYTES;
    private volatile int maxPluginUploadBytes = MAX_PLUGIN_UPLOAD_BYTES;

    public ThemeAssetStore(List<File> themeDirs) {
        this.themeDirs = themeDirs != null ? themeDirs : Collections.<File>emptyList();
    }

    public void applyLimits(int maxAssetBytes, int maxPluginBytes) {
        if (maxAssetBytes >= 64 * 1024) {
            this.maxAssetUploadBytes = maxAssetBytes;
        }
        if (maxPluginBytes >= 32 * 1024) {
            this.maxPluginUploadBytes = maxPluginBytes;
        }
    }

    public static boolean isValidDirPath(String relDir) {
        if (relDir == null) return true;
        String trimmed = normalizeRelDir(relDir);
        if (trimmed.isEmpty()) return true;
        return SAFE_DIR_PATH.matcher(trimmed).matches()
                && !trimmed.contains("..")
                && !trimmed.contains("//");
    }

    public static String normalizeRelDir(String relDir) {
        if (relDir == null) return "";
        String t = relDir.trim();
        while (t.startsWith("/")) t = t.substring(1);
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        return t;
    }

    public static boolean isValidMediaPath(String relPath) {
        if (relPath == null) return false;
        String trimmed = relPath.trim();
        if (!SAFE_REL_PATH.matcher(trimmed).matches() || trimmed.contains("..") || trimmed.contains("//")) return false;
        String lower = trimmed.toLowerCase(Locale.US);
        return lower.endsWith(".png")
                || lower.endsWith(".jpg")
                || lower.endsWith(".jpeg")
                || lower.endsWith(".webp")
                || lower.endsWith(".gif");
    }

    public static boolean isValidPluginPath(String relPath) {
        if (relPath == null) return false;
        String trimmed = relPath.trim();
        if (!SAFE_REL_PATH.matcher(trimmed).matches() || trimmed.contains("..") || trimmed.contains("//")) return false;
        String lower = trimmed.toLowerCase(Locale.US);
        return lower.endsWith(".dex") || lower.endsWith(".jar");
    }

    public static boolean isValidThemeJsonPath(String relPath) {
        if (relPath == null) return false;
        String trimmed = relPath.trim();
        if (!SAFE_REL_PATH.matcher(trimmed).matches() || trimmed.contains("..") || trimmed.contains("//")) return false;
        return trimmed.toLowerCase(Locale.US).endsWith(".json");
    }

    public static boolean isValidThemeFilePath(String relPath) {
        return isValidMediaPath(relPath) || isValidPluginPath(relPath) || isValidThemeJsonPath(relPath);
    }

    public static String detectContentType(String relPath) {
        if (relPath == null) return "application/octet-stream";
        String lower = relPath.toLowerCase(Locale.US);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }

    public File resolveAssetFile(String relPath) {
        if (relPath == null || relPath.trim().isEmpty()) return null;
        String clean = relPath.trim();
        if (!isValidThemeFilePath(clean)) return null;
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File dir = themeDirs.get(i);
            if (!dir.exists() || !dir.isDirectory()) continue;
            File candidate = new File(dir, clean);
            if (candidate.exists() && candidate.isFile() && isInsideDirectory(dir, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    public boolean isExistingDirectory(String relDir) {
        String clean = normalizeRelDir(relDir);
        if (!isValidDirPath(clean)) return false;
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File dir = themeDirs.get(i);
            if (!dir.exists() || !dir.isDirectory()) continue;
            File target = clean.isEmpty() ? dir : new File(dir, clean);
            if (target.exists() && target.isDirectory() && isInsideDirectory(dir, target)) {
                return true;
            }
        }
        return false;
    }

    public List<String> listAssetFiles() {
        Set<String> found = new LinkedHashSet<>();
        for (File dir : themeDirs) {
            if (!dir.exists() || !dir.isDirectory()) continue;
            scanAssets(dir, "", found, 0);
        }
        List<String> out = new ArrayList<>(found);
        Collections.sort(out);
        return out;
    }

    public JSONObject listFolderJson(String relDir, List<String> themeDirPaths, boolean allowLocalDexPlugins)
            throws JSONException {
        String cleanDir = normalizeRelDir(relDir);
        if (!isValidDirPath(cleanDir)) {
            throw new IllegalArgumentException("Invalid folder path: " + relDir);
        }
        boolean exists = cleanDir.isEmpty();
        LinkedHashMap<String, File> merged = new LinkedHashMap<>();
        for (File base : themeDirs) {
            if (!base.exists() || !base.isDirectory()) continue;
            File target = cleanDir.isEmpty() ? base : new File(base, cleanDir);
            if (!target.exists() || !target.isDirectory() || !isInsideDirectory(base, target)) continue;
            exists = true;
            File[] children = target.listFiles();
            if (children == null) continue;
            for (File child : children) {
                String name = child.getName();
                if (name.endsWith(".tmp") || name.startsWith(".")) continue;
                merged.put(name, child);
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
            if (f.isFile()) {
                entry.put("contentType", detectContentType(relPath));
            }
            entry.put("downloadUrl", "/api/v1/themes/assets/" + relPath);
            entries.put(entry);
        }

        JSONObject out = new JSONObject();
        out.put("dir", cleanDir);
        out.put("exists", exists);
        out.put("count", entries.length());
        out.put("entries", entries);
        out.put("assets", new JSONArray(listAssetFiles()));
        out.put("themeDirs", new JSONArray(themeDirPaths));
        out.put("maxUploadBytes", maxAssetUploadBytes);
        out.put("maxPluginUploadBytes", maxPluginUploadBytes);
        out.put("allowLocalDexPlugins", allowLocalDexPlugins);
        return out;
    }

    public ThemeRegistry.AssetFile readThemeFile(String relPath) throws IOException {
        if (relPath == null || relPath.trim().isEmpty()) {
            throw new IllegalArgumentException("File path is required");
        }
        String clean = relPath.trim();
        if (!SAFE_REL_PATH.matcher(clean).matches() || clean.contains("..") || clean.contains("//")) {
            throw new IllegalArgumentException("Invalid theme file path: " + relPath);
        }
        File found = null;
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File dir = themeDirs.get(i);
            if (!dir.exists() || !dir.isDirectory()) continue;
            File candidate = new File(dir, clean);
            if (candidate.exists() && candidate.isFile() && isInsideDirectory(dir, candidate)) {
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
        return new ThemeRegistry.AssetFile(clean, detectContentType(clean), data, found.lastModified());
    }

    public ThemeRegistry.AssetSaveResult saveThemeFile(
            File baseDir, String relPath, byte[] bytes, boolean allowLocalDexPlugins) throws IOException {
        String clean = relPath != null ? relPath.trim() : "";
        boolean isMedia = isValidMediaPath(clean);
        boolean isPlugin = isValidPluginPath(clean);
        boolean isJson = isValidThemeJsonPath(clean);
        if (!isMedia && !isPlugin && !isJson) {
            throw new IllegalArgumentException(
                    "Unsupported file path (allowed: .png, .jpg, .jpeg, .webp, .gif, .json, or opt-in .dex/.jar)");
        }
        if (isPlugin && !allowLocalDexPlugins) {
            throw new SecurityException(
                    "Uploading .dex/.jar splash plugins over HTTP requires allowLocalDexPlugins=true via PUT /api/v1/ui/config");
        }
        validatePayload(clean, bytes, isMedia, isPlugin);

        if (baseDir == null) {
            throw new IOException("No writable themes directory available");
        }
        File target = new File(baseDir, clean);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Failed to create asset subdirectory");
        }
        if (!isInsideDirectory(baseDir, target)) {
            throw new IllegalArgumentException("File path escapes themes directory");
        }
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(bytes);
            fos.getFD().sync();
        }
        if (!tmp.renameTo(target)) {
            if (!(target.exists() && target.delete() && tmp.renameTo(target))) {
                throw new IOException("Atomic rename failed for file " + clean);
            }
        }
        return new ThemeRegistry.AssetSaveResult(target, clean, target.length(), sha256Hex(bytes), detectContentType(clean));
    }

    public boolean deleteThemeFile(String relPath) throws IOException {
        String clean = relPath != null ? relPath.trim() : "";
        if (!isValidThemeFilePath(clean)) {
            throw new IllegalArgumentException("Invalid theme file path: " + relPath);
        }
        boolean deleted = false;
        for (File dir : themeDirs) {
            File target = new File(dir, clean);
            if (target.exists() && target.isFile() && isInsideDirectory(dir, target)) {
                if (!target.delete()) {
                    throw new IOException("Could not delete file: " + clean);
                }
                deleted = true;
            }
        }
        return deleted;
    }

    private void validatePayload(String clean, byte[] bytes, boolean isMedia, boolean isPlugin) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("File body is empty");
        }
        if (isMedia) {
            if (bytes.length < 12) throw new IllegalArgumentException("Media asset body is too small");
            if (bytes.length > maxAssetUploadBytes) {
                throw new IllegalArgumentException("Media asset exceeds max size (" + maxAssetUploadBytes + " bytes)");
            }
            if (!hasValidImageOrGifHeader(bytes)) {
                throw new IllegalArgumentException("Uploaded bytes do not match PNG, JPEG, GIF, or WebP magic header");
            }
        } else if (isPlugin) {
            if (bytes.length < 8) throw new IllegalArgumentException("Plugin binary is too small");
            if (bytes.length > maxPluginUploadBytes) {
                throw new IllegalArgumentException("Plugin binary exceeds max size (" + maxPluginUploadBytes + " bytes)");
            }
            if (!hasValidDexOrJarHeader(bytes, clean)) {
                throw new IllegalArgumentException("Uploaded bytes do not match DEX (dex\\n) or JAR (PK) magic header");
            }
        } else {
            if (bytes.length > MAX_THEME_FILE_BYTES) {
                throw new IllegalArgumentException("JSON file exceeds max size (" + MAX_THEME_FILE_BYTES + " bytes)");
            }
            try {
                new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            } catch (JSONException e) {
                throw new IllegalArgumentException("Invalid JSON file: " + e.getMessage());
            }
        }
    }

    private static void scanAssets(File dir, String prefix, Set<String> out, int depth) {
        if (depth > 2) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            String rel = prefix.isEmpty() ? c.getName() : prefix + "/" + c.getName();
            if (c.isDirectory()) {
                scanAssets(c, rel, out, depth + 1);
            } else if (c.isFile() && (isValidMediaPath(rel) || isValidPluginPath(rel))) {
                out.add(rel);
            }
        }
    }

    private static boolean isInsideDirectory(File baseDir, File candidate) {
        try {
            String baseCanon = baseDir.getCanonicalPath();
            String candCanon = candidate.getCanonicalPath();
            return candCanon.equals(baseCanon) || candCanon.startsWith(baseCanon + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean hasValidImageOrGifHeader(byte[] b) {
        if (b.length < 12) return false;
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return true;
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return true;
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return true;
        }
        return b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static boolean hasValidDexOrJarHeader(byte[] b, String relPath) {
        if (b.length < 4) return false;
        String lower = relPath.toLowerCase(Locale.US);
        if (lower.endsWith(".dex")) return b[0] == 'd' && b[1] == 'e' && b[2] == 'x' && b[3] == '\n';
        if (lower.endsWith(".jar")) return b[0] == 'P' && b[1] == 'K' && b[2] == 0x03 && b[3] == 0x04;
        return false;
    }

    private static String sha256Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }
}
