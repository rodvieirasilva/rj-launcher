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

    private final List<File> themeDirs;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile Map<String, ThemeTokens> themes = BuiltInThemes.all();
    private volatile List<String> lastLoadErrors = Collections.emptyList();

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

    public JSONObject toCatalogJson(String activeThemeId, JSONObject activeOverrides) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("activeTheme", activeThemeId != null ? activeThemeId : BuiltInThemes.NAVY.id);
        o.put("resolved", resolve(activeThemeId, activeOverrides).toJson());
        o.put("themeDirs", new JSONArray(getThemeDirPaths()));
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

        JSONObject options = new JSONObject();
        options.put("colors", colors);
        options.put("layout", layout);
        options.put("backdrop", backdrop);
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

    /** Deep-merges partial {colors, layout, backdrop} overrides onto an existing override object. */
    public static JSONObject mergeOverrides(JSONObject existing, JSONObject delta) throws JSONException {
        JSONObject out = existing != null ? new JSONObject(existing.toString()) : new JSONObject();
        if (delta == null) return out;
        for (String section : new String[]{"colors", "layout", "backdrop"}) {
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
