package app.mibox.launcher.theme;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import app.mibox.launcher.core.AppLogger;

/**
 * Pure-JVM extensible theme registry managing built-in & custom folder themes and hot-reload listeners.
 * Disk loading lives in {@link ThemeDiskLoader}; file/asset operations in {@link ThemeAssetStore};
 * AI schema generation in {@link ThemeSchemaBuilder}.
 */
public final class ThemeRegistry {

    public interface Listener {
        void onThemesReloaded();
    }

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

    private static final String TAG = "ThemeRegistry";
    public static final int MAX_ASSET_UPLOAD_BYTES = ThemeAssetStore.MAX_ASSET_UPLOAD_BYTES;
    public static final int MAX_PLUGIN_UPLOAD_BYTES = ThemeAssetStore.MAX_PLUGIN_UPLOAD_BYTES;

    private final List<File> themeDirs;
    private final ThemeAssetStore assetStore;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile Map<String, ThemeTokens> themes = BuiltInThemes.all();
    private volatile List<String> lastLoadErrors = Collections.emptyList();

    public ThemeRegistry(List<File> dirs) {
        List<File> cleaned = new ArrayList<>();
        if (dirs != null) {
            for (File d : dirs) {
                if (d != null && !cleaned.contains(d)) cleaned.add(d);
            }
        }
        this.themeDirs = Collections.unmodifiableList(cleaned);
        this.assetStore = new ThemeAssetStore(this.themeDirs);
        ThemeDiskLoader.ensureSampleFile(this.themeDirs);
        reloadFromDisk();
    }

    public void applyLimits(int maxAssetBytes, int maxPluginBytes) {
        assetStore.applyLimits(maxAssetBytes, maxPluginBytes);
    }

    public List<File> getThemeDirs() { return themeDirs; }

    public List<String> getThemeDirPaths() {
        List<String> paths = new ArrayList<>();
        for (File d : themeDirs) paths.add(d.getAbsolutePath());
        return paths;
    }

    public List<String> getLastLoadErrors() { return lastLoadErrors; }
    public void addListener(Listener listener) { if (listener != null) listeners.add(listener); }
    public void removeListener(Listener listener) { listeners.remove(listener); }
    public List<ThemeTokens> listThemes() { return new ArrayList<>(themes.values()); }

    public boolean hasTheme(String id) {
        return id != null && themes.containsKey(id.trim().toLowerCase(Locale.US));
    }

    public ThemeTokens getTheme(String id) {
        return id == null ? null : themes.get(id.trim().toLowerCase(Locale.US));
    }

    public ThemeTokens resolve(String themeId, JSONObject overrides) {
        ThemeTokens base = getTheme(themeId);
        if (base == null) base = BuiltInThemes.NAVY;
        if (overrides == null || overrides.length() == 0) return base;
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
        return ids.get((ids.indexOf(cur) + 1) % ids.size());
    }

    public synchronized int reloadFromDisk() {
        ThemeDiskLoader.LoadResult res = ThemeDiskLoader.loadAll(themeDirs);
        this.themes = res.themes;
        this.lastLoadErrors = res.errors;
        AppLogger.info(TAG, "Loaded themes total=" + res.themes.size() + " custom=" + res.customCount);
        notifyListeners();
        return res.customCount;
    }

    public synchronized ThemeTokens saveCustomTheme(String idParam, JSONObject json) throws IOException {
        if (json == null) throw new IllegalArgumentException("Theme JSON payload is required");
        String id = (idParam != null && !idParam.trim().isEmpty())
                ? idParam.trim().toLowerCase(Locale.US)
                : json.optString("id", "").trim().toLowerCase(Locale.US);
        if (!ThemeTokens.isValidId(id)) {
            throw new IllegalArgumentException("Invalid theme id (use lowercase a-z, 0-9, -, _): " + id);
        }
        String extId = json.optString("extends", BuiltInThemes.NAVY.id).trim().toLowerCase(Locale.US);
        ThemeTokens parent = getTheme(extId);
        if (parent == null) parent = BuiltInThemes.NAVY;
        ThemeTokens validated = ThemeTokens.fromJson(id, json, parent, ThemeTokens.SOURCE_FOLDER);

        File targetDir = ThemeDiskLoader.primaryWritableDir(themeDirs);
        if (targetDir == null) throw new IOException("No writable themes directory available");
        try {
            ThemeDiskLoader.writeAtomicFile(new File(targetDir, id + ".json"), validated.toJson().toString(2) + "\n");
        } catch (JSONException e) {
            throw new IOException("Failed to serialize theme JSON", e);
        }
        reloadFromDisk();
        ThemeTokens reloaded = getTheme(id);
        return reloaded != null ? reloaded : validated;
    }

    public synchronized boolean deleteCustomTheme(String idRaw) throws IOException {
        if (idRaw == null || !ThemeTokens.isValidId(idRaw.trim().toLowerCase(Locale.US))) {
            throw new IllegalArgumentException("Invalid theme id: " + idRaw);
        }
        String id = idRaw.trim().toLowerCase(Locale.US);
        boolean deletedAny = false;
        for (File dir : themeDirs) {
            File target = new File(dir, id + ".json");
            if (target.exists() && target.isFile()) {
                if (!target.delete()) throw new IOException("Could not delete custom theme file: " + target.getName());
                deletedAny = true;
            }
        }
        if (!deletedAny) {
            if (BuiltInThemes.byId(id) != null) throw new IllegalArgumentException("Cannot delete built-in theme: " + id);
            return false;
        }
        reloadFromDisk();
        return true;
    }

    public static boolean isValidMediaPath(String relPath) { return ThemeAssetStore.isValidMediaPath(relPath); }
    public static boolean isValidPluginPath(String relPath) { return ThemeAssetStore.isValidPluginPath(relPath); }
    public File resolveAssetFile(String relPath) { return assetStore.resolveAssetFile(relPath); }
    public boolean isExistingDirectory(String relDir) { return assetStore.isExistingDirectory(relDir); }
    public List<String> listAssetFiles() { return assetStore.listAssetFiles(); }

    public JSONObject listFolderJson(String relDir, boolean allowLocalDexPlugins) throws JSONException {
        return assetStore.listFolderJson(relDir, getThemeDirPaths(), allowLocalDexPlugins);
    }

    public AssetFile readThemeFile(String relPath) throws IOException { return assetStore.readThemeFile(relPath); }

    public synchronized AssetSaveResult saveThemeFile(String relPath, byte[] bytes, boolean allowLocalDexPlugins)
            throws IOException {
        AssetSaveResult result = assetStore.saveThemeFile(
                ThemeDiskLoader.primaryWritableDir(themeDirs), relPath, bytes, allowLocalDexPlugins);
        if (ThemeAssetStore.isValidThemeJsonPath(result.path)) reloadFromDisk();
        else notifyListeners();
        return result;
    }

    public synchronized File saveMediaAsset(String relPath, byte[] bytes) throws IOException {
        if (!ThemeAssetStore.isValidMediaPath(relPath)) {
            throw new IllegalArgumentException("Invalid media asset path (use relative .png/.jpg/.jpeg/.webp/.gif)");
        }
        return saveThemeFile(relPath, bytes, false).file;
    }

    public synchronized boolean deleteThemeFile(String relPath) throws IOException {
        boolean deleted = assetStore.deleteThemeFile(relPath);
        if (deleted) {
            if (ThemeAssetStore.isValidThemeJsonPath(relPath)) reloadFromDisk();
            else notifyListeners();
        }
        return deleted;
    }

    public synchronized boolean deleteMediaAsset(String relPath) throws IOException {
        if (!ThemeAssetStore.isValidMediaPath(relPath)) {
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
        for (ThemeTokens t : listThemes()) arr.put(t.toSummaryJson());
        o.put("count", arr.length());
        o.put("themes", arr);
        return o;
    }

    public JSONObject toCurrentThemeJson(String activeThemeId, JSONObject activeOverrides) throws JSONException {
        String id = activeThemeId != null && !activeThemeId.isEmpty() ? activeThemeId : BuiltInThemes.NAVY.id;
        return new JSONObject()
                .put("activeTheme", id)
                .put("overrides", activeOverrides != null ? activeOverrides : new JSONObject())
                .put("resolved", resolve(id, activeOverrides).toJson())
                .put("availableThemeIds", new JSONArray(new ArrayList<>(themes.keySet())))
                .put("themeDirs", new JSONArray(getThemeDirPaths()));
    }

    public JSONObject toAiThemeSchemaJson(String activeThemeId, JSONObject activeOverrides) throws JSONException {
        String id = activeThemeId != null && !activeThemeId.isEmpty() ? activeThemeId : BuiltInThemes.NAVY.id;
        return ThemeSchemaBuilder.buildSchema(
                id, resolve(id, activeOverrides), activeOverrides,
                new ArrayList<>(themes.keySet()), listAssetFiles(), getThemeDirPaths());
    }

    public static JSONObject mergeOverrides(JSONObject existing, JSONObject delta) throws JSONException {
        return ThemeSchemaBuilder.mergeOverrides(existing, delta);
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
}
