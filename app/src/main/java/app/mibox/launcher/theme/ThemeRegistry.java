package app.mibox.launcher.theme;

import org.json.JSONArray;
import org.json.JSONException;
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
import java.util.concurrent.CopyOnWriteArrayList;

import app.mibox.launcher.core.AppLogger;

/**
 * Pure-JVM extensible theme registry supporting:
 * - Curated built-in Design System themes
 * - Custom JSON theme files loaded from ordered device folders (with {@code extends} inheritance)
 * - Atomic runtime CRUD via REST API / MCP + live hot-reload listener broadcasts
 */
public final class ThemeRegistry {

    public interface Listener {
        void onThemesReloaded();
    }

    private static final String TAG = "ThemeRegistry";
    private static final int MAX_THEME_FILE_BYTES = 64 * 1024;
    private static final int MAX_FOLDER_THEMES = 64;
    public static final int MAX_ASSET_UPLOAD_BYTES = 8 * 1024 * 1024;
    public static final int MAX_PLUGIN_UPLOAD_BYTES = 2 * 1024 * 1024;
    private static final java.util.regex.Pattern SAFE_REL_PATH =
            java.util.regex.Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}(?:/[A-Za-z0-9][A-Za-z0-9._-]{0,63}){0,2}$");
    private static final java.util.regex.Pattern SAFE_DIR_PATH =
            java.util.regex.Pattern.compile("^[A-Za-z0-9_-]{1,64}(?:/[A-Za-z0-9_-]{1,64}){0,2}$");

    /** Immutable downloaded file payload from the device themes/ folder. */
    public static final class AssetFile {
        public final String path;
        public final String contentType;
        public final byte[] bytes;
        public final long modifiedAtMs;

        public AssetFile(String path, String contentType, byte[] bytes, long modifiedAtMs) {
            this.path = path;
            this.contentType = contentType;
            this.bytes = bytes;
            this.modifiedAtMs = modifiedAtMs;
        }
    }

    /** Metadata returned after saving a file into the device themes/ folder. */
    public static final class AssetSaveResult {
        public final File file;
        public final String path;
        public final long bytes;
        public final String sha256;
        public final String contentType;

        public AssetSaveResult(File file, String path, long bytes, String sha256, String contentType) {
            this.file = file;
            this.path = path;
            this.bytes = bytes;
            this.sha256 = sha256;
            this.contentType = contentType;
        }
    }

    private final List<File> themeDirs;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile Map<String, ThemeTokens> themes = BuiltInThemes.all();
    private volatile List<String> lastLoadErrors = Collections.emptyList();
    private volatile int maxAssetUploadBytes = MAX_ASSET_UPLOAD_BYTES;
    private volatile int maxPluginUploadBytes = MAX_PLUGIN_UPLOAD_BYTES;

    public void applyLimits(int maxAssetBytes, int maxPluginBytes) {
        if (maxAssetBytes >= 64 * 1024) {
            this.maxAssetUploadBytes = maxAssetBytes;
        }
        if (maxPluginBytes >= 32 * 1024) {
            this.maxPluginUploadBytes = maxPluginBytes;
        }
    }

    public ThemeRegistry(List<File> dirs) {
        List<File> cleaned = new ArrayList<>();
        if (dirs != null) {
            for (File d : dirs) {
                if (d != null && !cleaned.contains(d)) {
                    cleaned.add(d);
                }
            }
        }
        this.themeDirs = Collections.unmodifiableList(cleaned);
        ensureDirectoriesAndSample();
        reloadFromDisk();
    }

    public List<File> getThemeDirs() {
        return themeDirs;
    }

    public List<String> getThemeDirPaths() {
        List<String> paths = new ArrayList<>();
        for (File d : themeDirs) {
            paths.add(d.getAbsolutePath());
        }
        return paths;
    }

    public List<String> getLastLoadErrors() {
        return lastLoadErrors;
    }

    public void addListener(Listener listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public List<ThemeTokens> listThemes() {
        return new ArrayList<>(themes.values());
    }

    public boolean hasTheme(String id) {
        return id != null && themes.containsKey(id.trim().toLowerCase(Locale.US));
    }

    public ThemeTokens getTheme(String id) {
        if (id == null) return null;
        return themes.get(id.trim().toLowerCase(Locale.US));
    }

    /** Resolves a theme by ID (falling back to RJ Navy) and applies optional inline token overrides. */
    public ThemeTokens resolve(String themeId, JSONObject overrides) {
        ThemeTokens base = getTheme(themeId);
        if (base == null) {
            base = BuiltInThemes.NAVY;
        }
        if (overrides == null || overrides.length() == 0) {
            return base;
        }
        try {
            return base.withOverrides(overrides);
        } catch (IllegalArgumentException e) {
            AppLogger.warn(TAG, "Ignoring invalid inline themeOverrides: " + e.getMessage());
            return base;
        }
    }

    public String nextThemeId(String currentId) {
        List<String> ids = new ArrayList<>(themes.keySet());
        if (ids.isEmpty()) return BuiltInThemes.NAVY.id;
        String cur = currentId != null ? currentId.trim().toLowerCase(Locale.US) : "";
        int idx = ids.indexOf(cur);
        return ids.get((idx + 1) % ids.size());
    }

    /** Re-scans all configured device theme folders and broadcasts a hot-reload event. */
    public synchronized int reloadFromDisk() {
        Map<String, ThemeTokens> next = new LinkedHashMap<>(BuiltInThemes.all());
        List<String> errors = new ArrayList<>();
        Map<String, JSONObject> pendingFiles = new LinkedHashMap<>();

        for (File dir : themeDirs) {
            if (!dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.US).endsWith(".json"));
            if (files == null) continue;
            Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File f : files) {
                if (pendingFiles.size() >= MAX_FOLDER_THEMES) break;
                String baseName = stripExtension(f.getName()).toLowerCase(Locale.US);
                if (!ThemeTokens.isValidId(baseName)) {
                    errors.add("Skipped invalid filename: " + f.getName());
                    continue;
                }
                try {
                    String raw = readSmallFile(f);
                    JSONObject obj = new JSONObject(raw);
                    String id = obj.optString("id", baseName).trim().toLowerCase(Locale.US);
                    if (!ThemeTokens.isValidId(id)) {
                        errors.add("Skipped " + f.getName() + ": invalid id " + id);
                        continue;
                    }
                    pendingFiles.put(id, obj);
                } catch (Exception e) {
                    errors.add("Failed to parse " + f.getName() + ": " + e.getMessage());
                }
            }
        }

        // Pass 1: themes extending built-ins (or no extends), Pass 2: themes extending custom folder themes
        for (int pass = 0; pass < 2; pass++) {
            for (Map.Entry<String, JSONObject> entry : pendingFiles.entrySet()) {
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

        this.themes = Collections.unmodifiableMap(next);
        this.lastLoadErrors = Collections.unmodifiableList(errors);
        int customCount = pendingFiles.size();
        AppLogger.info(TAG, "Loaded themes total=" + next.size() + " custom=" + customCount);
        notifyListeners();
        return customCount;
    }

    /** Validates and persists a custom theme JSON file into the primary writable theme folder, then hot-reloads. */
    public synchronized ThemeTokens saveCustomTheme(String idParam, JSONObject json) throws IOException {
        if (json == null) {
            throw new IllegalArgumentException("Theme JSON payload is required");
        }
        String id = (idParam != null && !idParam.trim().isEmpty())
                ? idParam.trim().toLowerCase(Locale.US)
                : json.optString("id", "").trim().toLowerCase(Locale.US);
        if (!ThemeTokens.isValidId(id)) {
            throw new IllegalArgumentException("Invalid theme id (lowercase a-z, 0-9, -, _): " + id);
        }
        String ext = json.optString("extends", BuiltInThemes.NAVY.id).trim().toLowerCase(Locale.US);
        ThemeTokens parent = themes.get(ext);
        if (parent == null) {
            throw new IllegalArgumentException("Unknown parent theme in extends: " + ext);
        }

        // Validate full token schema before touching disk
        ThemeTokens validated = ThemeTokens.fromJson(id, json, parent, ThemeTokens.SOURCE_FOLDER);
        File targetDir = primaryWritableDir();
        if (targetDir == null) {
            throw new IOException("No writable themes folder configured");
        }
        try {
            JSONObject toStore = validated.toJson();
            writeAtomicFile(new File(targetDir, id + ".json"), toStore.toString(2) + "\n");
        } catch (JSONException e) {
            throw new IOException("Failed to serialize theme JSON", e);
        }
        reloadFromDisk();
        return getTheme(id);
    }

    /** Deletes a custom folder theme JSON file and hot-reloads. Built-in themes cannot be removed. */
    public synchronized boolean deleteCustomTheme(String idParam) throws IOException {
        if (!ThemeTokens.isValidId(idParam)) {
            throw new IllegalArgumentException("Invalid theme id: " + idParam);
        }
        String id = idParam.trim().toLowerCase(Locale.US);
        boolean deletedAny = false;
        for (File dir : themeDirs) {
            File f = new File(dir, id + ".json");
            if (f.exists() && f.isFile()) {
                if (!f.delete()) {
                    throw new IOException("Could not delete theme file: " + f.getName());
                }
                deletedAny = true;
            }
        }
        if (!deletedAny) {
            if (BuiltInThemes.byId(id) != null) {
                throw new IllegalArgumentException("Cannot delete built-in theme: " + id);
            }
            return false;
        }
        reloadFromDisk();
        return true;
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

    /** Safely resolves a media, plugin, or JSON file inside the ordered device themes/ directories. */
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

    /** Returns true if {@code relDir} exists as a directory inside any configured themes/ folder. */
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

    /** Lists all image/GIF/plugin assets available in the configured device themes/ directories. */
    public List<String> listAssetFiles() {
        java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
        for (File dir : themeDirs) {
            if (!dir.exists() || !dir.isDirectory()) continue;
            scanAssets(dir, "", found, 0);
        }
        List<String> out = new ArrayList<>(found);
        java.util.Collections.sort(out);
        return out;
    }

    /** Lists files and subdirectories inside root {@code themes/} or any relative subfolder. */
    public JSONObject listFolderJson(String relDir, boolean allowLocalDexPlugins) throws JSONException {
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
        java.util.Collections.sort(sorted, (a, b) -> {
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

        List<String> flatAssets = listAssetFiles();
        JSONObject out = new JSONObject();
        out.put("dir", cleanDir);
        out.put("exists", exists);
        out.put("count", entries.length());
        out.put("entries", entries);
        out.put("assets", new JSONArray(flatAssets));
        out.put("themeDirs", new JSONArray(getThemeDirPaths()));
        out.put("maxUploadBytes", maxAssetUploadBytes);
        out.put("maxPluginUploadBytes", maxPluginUploadBytes);
        out.put("allowLocalDexPlugins", allowLocalDexPlugins);
        return out;
    }

    /** Reads a file from the device themes/ directory for HTTP download (bounded by MAX_ASSET_UPLOAD_BYTES). */
    public AssetFile readThemeFile(String relPath) throws IOException {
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
        return new AssetFile(clean, detectContentType(clean), data, found.lastModified());
    }

    /**
     * Saves an uploaded wallpaper/GIF media asset, JSON theme file, or (when {@code allowLocalDexPlugins}
     * is explicitly enabled) a compiled {@code .dex}/{@code .jar} splash plugin atomically inside the
     * primary writable device {@code themes/} folder, triggering live hot-reload.
     */
    public synchronized AssetSaveResult saveThemeFile(String relPath, byte[] bytes, boolean allowLocalDexPlugins)
            throws IOException {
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
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("File body is empty");
        }
        if (isMedia) {
            if (bytes.length < 12) {
                throw new IllegalArgumentException("Media asset body is too small");
            }
            if (bytes.length > maxAssetUploadBytes) {
                throw new IllegalArgumentException("Media asset exceeds max size (" + maxAssetUploadBytes + " bytes)");
            }
            if (!hasValidImageOrGifHeader(bytes)) {
                throw new IllegalArgumentException("Uploaded bytes do not match PNG, JPEG, GIF, or WebP magic header");
            }
        } else if (isPlugin) {
            if (bytes.length < 8) {
                throw new IllegalArgumentException("Plugin binary is too small");
            }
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

        File baseDir = primaryWritableDir();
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
        if (isJson) {
            reloadFromDisk();
        } else {
            notifyListeners();
        }
        return new AssetSaveResult(target, clean, target.length(), sha256Hex(bytes), detectContentType(clean));
    }

    /** Backwards-compatible media-only helper delegating to {@link #saveThemeFile}. */
    public synchronized File saveMediaAsset(String relPath, byte[] bytes) throws IOException {
        if (!isValidMediaPath(relPath)) {
            throw new IllegalArgumentException(
                    "Invalid media asset path (use relative .png/.jpg/.jpeg/.webp/.gif)");
        }
        return saveThemeFile(relPath, bytes, false).file;
    }

    public synchronized boolean deleteThemeFile(String relPath) throws IOException {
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
        if (deleted) {
            if (isValidThemeJsonPath(clean)) {
                reloadFromDisk();
            } else {
                notifyListeners();
            }
        }
        return deleted;
    }

    public synchronized boolean deleteMediaAsset(String relPath) throws IOException {
        if (!isValidMediaPath(relPath)) {
            throw new IllegalArgumentException("Invalid media asset path: " + relPath);
        }
        return deleteThemeFile(relPath);
    }

    public JSONObject toCatalogJson(String activeThemeId, JSONObject activeOverrides) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("activeTheme", activeThemeId != null ? activeThemeId : BuiltInThemes.NAVY.id);
        o.put("resolved", resolve(activeThemeId, activeOverrides).toJson());
        o.put("themeDirs", new JSONArray(getThemeDirPaths()));
        o.put("assets", new JSONArray(listAssetFiles()));
        o.put("loadErrors", new JSONArray(lastLoadErrors));

        JSONArray arr = new JSONArray();
        for (ThemeTokens t : listThemes()) {
            arr.put(t.toSummaryJson());
        }
        o.put("count", arr.length());
        o.put("themes", arr);
        return o;
    }

    public JSONObject toCurrentThemeJson(String activeThemeId, JSONObject activeOverrides) throws JSONException {
        String id = activeThemeId != null && !activeThemeId.isEmpty() ? activeThemeId : BuiltInThemes.NAVY.id;
        ThemeTokens resolved = resolve(id, activeOverrides);
        JSONObject o = new JSONObject();
        o.put("activeTheme", id);
        o.put("overrides", activeOverrides != null ? activeOverrides : new JSONObject());
        o.put("resolved", resolved.toJson());
        o.put("availableThemeIds", new JSONArray(new ArrayList<>(themes.keySet())));
        o.put("themeDirs", new JSONArray(getThemeDirPaths()));
        return o;
    }

    /**
     * AI-friendly discovery payload returning the active theme, every editable Design System token
     * with its type, allowed range/enum, current value, description, and ready-to-use edit examples.
     */
    public JSONObject toAiThemeSchemaJson(String activeThemeId, JSONObject activeOverrides) throws JSONException {
        String id = activeThemeId != null && !activeThemeId.isEmpty() ? activeThemeId : BuiltInThemes.NAVY.id;
        ThemeTokens cur = resolve(id, activeOverrides);

        JSONObject root = new JSONObject();
        root.put("activeTheme", id);
        root.put("currentOverrides", activeOverrides != null ? activeOverrides : new JSONObject());
        root.put("currentResolved", cur.toJson());
        root.put("availableThemeIds", new JSONArray(new ArrayList<>(themes.keySet())));
        root.put("availableAssets", new JSONArray(listAssetFiles()));
        root.put("themeDirs", new JSONArray(getThemeDirPaths()));

        JSONObject colors = new JSONObject();
        colors.put("bg", colorOpt(cur.bg, "Primary backdrop top background (#RRGGBB)"));
        colors.put("bgMid", colorOpt(cur.bgMid, "Backdrop vertical gradient midpoint (#RRGGBB)"));
        colors.put("bgDeep", colorOpt(cur.bgDeep, "Backdrop vertical gradient bottom (#RRGGBB)"));
        colors.put("surface", colorOpt(cur.surface, "Modal & overlay panel surface (#RRGGBB)"));
        colors.put("raised", colorOpt(cur.raised, "Elevated app card & button fill (#RRGGBB)"));
        colors.put("hair", colorOpt(cur.hair, "Subtle 1px divider & card border (#AARRGGBB)"));
        colors.put("ink", colorOpt(cur.ink, "Primary high-contrast text (#RRGGBB)"));
        colors.put("inkDim", colorOpt(cur.inkDim, "Secondary label & body text (#RRGGBB)"));
        colors.put("muted", colorOpt(cur.muted, "Tertiary hints & inactive icons (#RRGGBB)"));
        colors.put("accent", colorOpt(cur.accent, "Primary brand accent & backdrop glow (#RRGGBB)"));
        colors.put("ring", colorOpt(cur.ring, "TV D-pad focus ring & active accent (#RRGGBB)"));
        colors.put("onText", colorOpt(cur.onText, "Active rail icon & selected tab text (#RRGGBB)"));
        colors.put("onFill", colorOpt(cur.onFill, "Active pill & focused button fill (#AARRGGBB)"));
        colors.put("onEdge", colorOpt(cur.onEdge, "Active border & modal outline (#AARRGGBB)"));
        colors.put("glass", colorOpt(cur.glass, "Header gear pill translucent fill (#AARRGGBB)"));
        colors.put("railStart", colorOpt(cur.railStart, "Left navigation rail gradient left (#AARRGGBB)"));
        colors.put("railEnd", colorOpt(cur.railEnd, "Left navigation rail gradient right (#AARRGGBB)"));
        colors.put("scrim", colorOpt(cur.scrim, "Settings modal dim backdrop (#AARRGGBB)"));
        colors.put("cardGradientEnd", colorOpt(cur.cardGradientEnd, "Card bottom label fade (#AARRGGBB)"));
        colors.put("brandStart", colorOpt(cur.brandStart, "Header brand badge gradient start (#RRGGBB)"));
        colors.put("brandEnd", colorOpt(cur.brandEnd, "Header brand badge gradient end (#RRGGBB)"));
        colors.put("badgeHeart", colorOpt(cur.badgeHeart, "Header brand badge icon color (#RRGGBB)"));

        JSONObject layout = new JSONObject();
        layout.put("cardRadiusDp", numOpt("number", 0, 28, cur.cardRadiusDp, "App card corner radius in dp"));
        layout.put("heroRadiusDp", numOpt("number", 0, 32, cur.heroRadiusDp, "Hero art corner radius in dp"));
        layout.put("panelRadiusDp", numOpt("number", 0, 32, cur.panelRadiusDp, "Settings panel corner radius in dp"));
        layout.put("focusScale", numOpt("number", 1.0, 1.14, cur.focusScale, "Focused app card zoom scale"));
        layout.put("cardColumns", numOpt("integer", 4, 8, cur.cardColumns, "Columns in All Apps grid (4..8)"));

        JSONObject backdrop = new JSONObject();
        backdrop.put("style", new JSONObject()
                .put("type", "string")
                .put("enum", new JSONArray(Arrays.asList(
                        ThemeTokens.BACKDROP_RIBBON,
                        ThemeTokens.BACKDROP_AURORA,
                        ThemeTokens.BACKDROP_MINIMAL,
                        ThemeTokens.BACKDROP_SOLID)))
                .put("current", cur.backdropStyle)
                .put("description", "Background canvas rendering style"));
        backdrop.put("showHearts", new JSONObject()
                .put("type", "boolean")
                .put("current", cur.showHearts)
                .put("description", "Render subtle floating hearts on the backdrop"));
        backdrop.put("ribbonIntensity", numOpt("number", 0.0, 1.5, cur.ribbonIntensity,
                "Backdrop glow/ribbon opacity multiplier (0.0..1.5)"));
        backdrop.put("watermarkAlpha", numOpt("number", 0.0, 0.4, cur.watermarkAlpha,
                "Bottom-right watermark opacity (0.0 hides watermark)"));
        backdrop.put("image", strOpt(cur.backdropImage, 160,
                "Optional relative path to custom wallpaper image (.png/.jpg/.webp/.gif) inside themes/ folder"));
        backdrop.put("imageOpacity", numOpt("number", 0.0, 1.0, cur.backdropImageOpacity,
                "Opacity of custom backdrop image blended over gradient (0.0..1.0)"));
        backdrop.put("imageScaleType", new JSONObject()
                .put("type", "string")
                .put("enum", new JSONArray(Arrays.asList(ThemeTokens.SCALE_CROP, ThemeTokens.SCALE_FIT)))
                .put("current", cur.backdropImageScaleType)
                .put("description", "Custom backdrop image scaling (crop | fit)"));

        JSONObject branding = new JSONObject();
        branding.put("headerTitle", strOpt(cur.headerTitle, 32,
                "Top-right header title text (empty string hides header title; 'R♥J' renders vector heart)"));
        branding.put("appsTitle", strOpt(cur.appsTitle, 32, "Heading label for the All Apps shelf"));
        branding.put("settingsTitle", strOpt(cur.settingsTitle, 40, "Heading title for the Settings modal"));
        branding.put("watermarkText", strOpt(cur.watermarkText, 32,
                "Optional bottom-right backdrop watermark text (empty string hides watermark)"));
        branding.put("badgeIcon", new JSONObject()
                .put("type", "string")
                .put("enum", new JSONArray(Arrays.asList(
                        ThemeTokens.BADGE_HEART,
                        ThemeTokens.BADGE_HOME,
                        ThemeTokens.BADGE_GRID,
                        ThemeTokens.BADGE_NONE)))
                .put("current", cur.brandBadgeIcon)
                .put("description", "Header badge icon ('none' hides the badge completely)"));

        JSONObject splash = new JSONObject();
        splash.put("enabled", new JSONObject()
                .put("type", "boolean")
                .put("current", cur.splashEnabled)
                .put("description", "Enable or disable the startup splash screen for this theme"));
        splash.put("style", new JSONObject()
                .put("type", "string")
                .put("enum", new JSONArray(Arrays.asList(
                        ThemeTokens.SPLASH_HEARTS,
                        ThemeTokens.SPLASH_GLOW,
                        ThemeTokens.SPLASH_MINIMAL,
                        ThemeTokens.SPLASH_PARTICLES,
                        ThemeTokens.SPLASH_MEDIA,
                        ThemeTokens.SPLASH_PLUGIN,
                        ThemeTokens.SPLASH_NONE)))
                .put("current", cur.splashStyle)
                .put("description", "Splash animation style (hearts|glow|minimal|particles|media|plugin|none)"));
        splash.put("title", strOpt(cur.splashTitle, 32, "Main title rendered on the startup splash screen"));
        splash.put("subtitle", strOpt(cur.splashSubtitle, 48, "Optional subtitle under the splash screen title"));
        splash.put("showDemoTile", new JSONObject()
                .put("type", "boolean")
                .put("current", cur.showSplashDemoTile)
                .put("description", "Show a Splash preview tile in the All Apps grid"));
        splash.put("media", strOpt(cur.splashMedia, 160,
                "Optional relative path to animated GIF, WebP, PNG, or JPG inside themes/ folder"));
        splash.put("mediaScaleType", new JSONObject()
                .put("type", "string")
                .put("enum", new JSONArray(Arrays.asList(ThemeTokens.SCALE_FIT, ThemeTokens.SCALE_CROP)))
                .put("current", cur.splashMediaScaleType)
                .put("description", "Splash media scaling (fit | crop)"));
        splash.put("pluginDex", strOpt(cur.splashPluginDex, 160,
                "Optional local precompiled .dex/.jar SplashPlugin inside themes/plugins/ (requires allowLocalDexPlugins=true)"));
        splash.put("pluginClass", strOpt(cur.splashPluginClass, 255,
                "Fully-qualified Java class implementing app.mibox.launcher.splash.SplashPlugin"));
        splash.put("pluginSha256", strOpt(cur.splashPluginSha256, 64,
                "Optional 64-hex SHA-256 digest pinning the local .dex/.jar plugin"));

        JSONObject options = new JSONObject();
        options.put("colors", colors);
        options.put("layout", layout);
        options.put("backdrop", backdrop);
        options.put("branding", branding);
        options.put("splash", splash);
        root.put("options", options);

        JSONObject examples = new JSONObject();
        examples.put("editCurrentLive", new JSONObject()
                .put("endpoint", "PATCH /api/v1/themes/current")
                .put("mcpTool", "edit_current_theme")
                .put("body", new JSONObject()
                        .put("colors", new JSONObject().put("accent", "#FF7A59").put("ring", "#FFD166"))
                        .put("backdrop", new JSONObject().put("style", "aurora").put("showHearts", false))));
        examples.put("saveAsCustomFolderTheme", new JSONObject()
                .put("endpoint", "PATCH /api/v1/themes/current")
                .put("mcpTool", "edit_current_theme")
                .put("body", new JSONObject()
                        .put("saveAs", "my-custom-theme")
                        .put("name", "My Custom Theme")
                        .put("colors", new JSONObject().put("accent", "#00F5D4"))));
        examples.put("createNewThemeFile", new JSONObject()
                .put("endpoint", "PUT /api/v1/themes/{id}")
                .put("mcpTool", "upsert_custom_theme")
                .put("body", new JSONObject()
                        .put("name", "Cyber Pink")
                        .put("extends", "tokyo-night")
                        .put("colors", new JSONObject().put("accent", "#FF2E97").put("ring", "#00F5D4"))
                        .put("activate", true)));
        root.put("examples", examples);
        return root;
    }

    /** Deep-merges partial {colors, layout, backdrop, branding, splash} overrides onto an existing override object. */
    public static JSONObject mergeOverrides(JSONObject existing, JSONObject delta) throws JSONException {
        JSONObject out = existing != null ? new JSONObject(existing.toString()) : new JSONObject();
        if (delta == null) return out;
        for (String section : new String[]{"colors", "layout", "backdrop", "branding", "splash"}) {
            JSONObject dSec = delta.optJSONObject(section);
            if (dSec == null) continue;
            JSONObject baseSec = out.optJSONObject(section);
            if (baseSec == null) {
                baseSec = new JSONObject();
                out.put(section, baseSec);
            }
            JSONArray names = dSec.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String key = names.getString(i);
                    baseSec.put(key, dSec.get(key));
                }
            }
        }
        return out;
    }

    private static JSONObject strOpt(String current, int maxLen, String desc) throws JSONException {
        return new JSONObject()
                .put("type", "string")
                .put("maxLength", maxLen)
                .put("current", current != null ? current : "")
                .put("description", desc);
    }

    private static JSONObject colorOpt(int argb, String desc) throws JSONException {
        return new JSONObject()
                .put("type", "string")
                .put("format", "#RRGGBB or #AARRGGBB")
                .put("current", ThemeTokens.formatColorHex(argb))
                .put("description", desc);
    }

    private static JSONObject numOpt(String type, double min, double max, double current, String desc)
            throws JSONException {
        return new JSONObject()
                .put("type", type)
                .put("min", min)
                .put("max", max)
                .put("current", current)
                .put("description", desc);
    }

    private File primaryWritableDir() {
        // Prefer the last configured dir (external app files dir on Android) when writable so users can inspect it.
        for (int i = themeDirs.size() - 1; i >= 0; i--) {
            File d = themeDirs.get(i);
            if ((d.exists() || d.mkdirs()) && d.canWrite()) {
                return d;
            }
        }
        return null;
    }

    private void ensureDirectoriesAndSample() {
        File writable = primaryWritableDir();
        if (writable == null) return;
        File sample = new File(writable, "sample-theme.json.example");
        if (!sample.exists()) {
            String content = "{\n"
                    + "  \"id\": \"sunset-glow\",\n"
                    + "  \"name\": \"Sunset Glow\",\n"
                    + "  \"description\": \"Custom theme loaded from device themes/ folder\",\n"
                    + "  \"extends\": \"navy\",\n"
                    + "  \"colors\": {\n"
                    + "    \"bg\": \"#1A0B14\",\n"
                    + "    \"bgMid\": \"#26101D\",\n"
                    + "    \"bgDeep\": \"#321625\",\n"
                    + "    \"accent\": \"#FF7A59\",\n"
                    + "    \"ring\": \"#FFD166\"\n"
                    + "  },\n"
                    + "  \"layout\": {\n"
                    + "    \"cardRadiusDp\": 16,\n"
                    + "    \"focusScale\": 1.07,\n"
                    + "    \"cardColumns\": 6\n"
                    + "  },\n"
                    + "  \"backdrop\": {\n"
                    + "    \"style\": \"aurora\",\n"
                    + "    \"showHearts\": false,\n"
                    + "    \"ribbonIntensity\": 1.0\n"
                    + "  }\n"
                    + "}\n";
            try {
                writeAtomicFile(sample, content);
            } catch (IOException ignored) {
                // best effort
            }
        }
    }

    private void notifyListeners() {
        for (Listener l : listeners) {
            try {
                l.onThemesReloaded();
            } catch (RuntimeException e) {
                AppLogger.error(TAG, "Theme listener threw", e);
            }
        }
    }

    private static void scanAssets(File dir, String prefix, java.util.Set<String> out, int depth) {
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
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return true;
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return true;
        // GIF87a / GIF89a
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8' && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return true;
        }
        // WebP: RIFF....WEBP
        return b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static boolean hasValidDexOrJarHeader(byte[] b, String relPath) {
        if (b.length < 4) return false;
        String lower = relPath.toLowerCase(Locale.US);
        if (lower.endsWith(".dex")) {
            return b[0] == 'd' && b[1] == 'e' && b[2] == 'x' && b[3] == '\n';
        }
        if (lower.endsWith(".jar")) {
            return b[0] == 'P' && b[1] == 'K' && b[2] == 0x03 && b[3] == 0x04;
        }
        return false;
    }

    private static String sha256Hex(byte[] data) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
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

    private static void writeAtomicFile(File target, String content) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        }
        if (!tmp.renameTo(target)) {
            if (target.exists() && target.delete() && tmp.renameTo(target)) {
                return;
            }
            throw new IOException("Atomic rename failed for " + target.getName());
        }
    }
}
