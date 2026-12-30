package app.mibox.launcher.server;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLDecoder;
import java.util.Locale;

import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Focused REST handler for {@code /api/v1/themes/*} and {@code /api/v1/themes/assets/*},
 * plus shared live theme edit logic reused by {@link McpHandler}.
 */
final class ThemeApiHandler {

    private final LauncherState state;
    private final LauncherController controller;

    ThemeApiHandler(LauncherState state, LauncherController controller) {
        this.state = state;
        this.controller = controller;
    }

    /** Handles theme & asset routes, returning {@code null} if {@code req.path} is not a theme route. */
    HttpResponse handle(HttpRequest req) throws JSONException, IOException {
        String p = req.path;
        String m = req.method;

        if ("GET".equals(m) && "/api/v1/themes".equals(p)) {
            return HttpResponse.json(200, controller.getThemesCatalog());
        }
        if ("GET".equals(m) && "/api/v1/themes/schema".equals(p)) {
            return HttpResponse.json(200, controller.getThemeSchema());
        }
        if ("GET".equals(m) && "/api/v1/themes/current".equals(p)) {
            return HttpResponse.json(200, controller.getCurrentTheme());
        }
        if (("PATCH".equals(m) && "/api/v1/themes/current".equals(p))
                || ("POST".equals(m) && "/api/v1/themes/current/edit".equals(p))) {
            return HttpResponse.json(200, applyLiveThemeEdit(state, controller, parseJsonBody(req)));
        }
        if ("POST".equals(m) && "/api/v1/themes/reload".equals(p)) {
            int customCount = controller.reloadThemes();
            JSONObject catalog = controller.getThemesCatalog();
            catalog.put("reloadedCustomCount", customCount);
            return HttpResponse.json(200, catalog);
        }
        if ("GET".equals(m) && "/api/v1/themes/assets".equals(p)) {
            String dir = req.query.containsKey("dir") ? req.query.get("dir") : req.query.get("path");
            return HttpResponse.json(200, controller.listThemeAssets(dir));
        }
        if (p.startsWith("/api/v1/themes/assets/")) {
            return handleAssetPath(req, decodeAssetPath(p.substring("/api/v1/themes/assets/".length())));
        }
        if (p.startsWith("/api/v1/themes/")) {
            return handleThemeById(req, decodeSegment(p.substring("/api/v1/themes/".length())));
        }
        return null;
    }

    private HttpResponse handleAssetPath(HttpRequest req, String relPath) throws JSONException, IOException {
        String m = req.method;
        if ("GET".equals(m)) {
            ThemeRegistry.AssetFile asset = controller.readThemeAsset(relPath);
            if (asset != null) {
                String fileName = relPath.contains("/")
                        ? relPath.substring(relPath.lastIndexOf('/') + 1)
                        : relPath;
                return HttpResponse.bytes(200, asset.contentType, asset.bytes)
                        .withHeader("Content-Disposition", "inline; filename=\"" + fileName + "\"");
            }
            if (controller.isThemeAssetDir(relPath)) {
                return HttpResponse.json(200, controller.listThemeAssets(relPath));
            }
            return HttpResponse.problem(404, "asset_not_found", "Asset Not Found",
                    "No file or folder found at: " + relPath);
        }
        if ("PUT".equals(m)) {
            return HttpResponse.json(200, controller.saveThemeAsset(
                    relPath, req.rawBody, state.getConfig().allowLocalDexPlugins));
        }
        if ("DELETE".equals(m)) {
            boolean deleted = controller.deleteThemeAsset(relPath);
            if (!deleted) {
                return HttpResponse.problem(404, "asset_not_found", "Asset Not Found",
                        "No file found at: " + relPath);
            }
            return HttpResponse.json(200, new JSONObject().put("ok", true).put("deleted", relPath));
        }
        return HttpResponse.problem(405, "method_not_allowed", "Method Not Allowed",
                "Use GET, PUT, or DELETE on /api/v1/themes/assets/{path}");
    }

    private HttpResponse handleThemeById(HttpRequest req, String id) throws JSONException, IOException {
        String m = req.method;
        if ("GET".equals(m)) {
            ThemeTokens tokens = controller.getTheme(id);
            if (tokens == null) {
                return HttpResponse.problem(404, "theme_not_found", "Theme Not Found", "Unknown theme: " + id);
            }
            return HttpResponse.json(200, tokens.toJson());
        }
        if ("PUT".equals(m)) {
            JSONObject body = parseJsonBody(req);
            boolean activate = body.optBoolean("activate", false);
            ThemeTokens saved = controller.saveCustomTheme(id, body, activate);
            if (activate) {
                state.applyConfigPatch(new JSONObject().put("theme", saved.id));
            }
            return HttpResponse.json(200, saved.toJson());
        }
        if ("DELETE".equals(m)) {
            boolean deleted = controller.deleteCustomTheme(id);
            if (!deleted) {
                return HttpResponse.problem(404, "theme_not_found", "Theme Not Found", "No custom theme: " + id);
            }
            if (id.equals(state.getConfig().theme) && controller.getTheme(id) == null) {
                state.applyConfigPatch(new JSONObject().put("theme", "navy"));
            }
            return HttpResponse.json(200, new JSONObject().put("ok", true).put("deleted", id));
        }
        return null;
    }

    /** Shared live-edit helper used by both REST {@code PATCH /api/v1/themes/current} and MCP {@code edit_current_theme}. */
    static JSONObject applyLiveThemeEdit(
            LauncherState state, LauncherController controller, JSONObject body)
            throws JSONException, IOException {
        boolean reset = body.optBoolean("resetOverrides", false);
        String baseThemeId = body.has("theme")
                ? body.optString("theme", "").trim().toLowerCase(Locale.US)
                : state.getConfig().theme;
        if (controller.getTheme(baseThemeId) == null) {
            throw new IllegalArgumentException("Unknown theme: " + baseThemeId);
        }
        JSONObject baseOverrides = reset ? new JSONObject() : state.getConfig().parsedThemeOverrides();
        JSONObject merged = ThemeRegistry.mergeOverrides(baseOverrides, body);

        String saveAs = body.optString("saveAs", "").trim().toLowerCase(Locale.US);
        if (!saveAs.isEmpty()) {
            JSONObject def = new JSONObject();
            def.put("id", saveAs);
            def.put("extends", baseThemeId);
            if (body.has("name")) def.put("name", body.optString("name", saveAs));
            if (body.has("description")) def.put("description", body.optString("description", ""));
            for (String sec : new String[]{"colors", "layout", "backdrop", "branding", "splash"}) {
                if (merged.has(sec)) def.put(sec, merged.getJSONObject(sec));
            }
            ThemeTokens saved = controller.saveCustomTheme(saveAs, def, true);
            state.applyConfigPatch(new JSONObject()
                    .put("theme", saved.id)
                    .put("themeOverrides", JSONObject.NULL));
        } else {
            state.applyConfigPatch(new JSONObject()
                    .put("theme", baseThemeId)
                    .put("themeOverrides", merged.length() == 0 ? JSONObject.NULL : merged));
        }
        return controller.getCurrentTheme();
    }

    private static JSONObject parseJsonBody(HttpRequest req) throws JSONException {
        String trimmed = req.body.trim();
        if (trimmed.isEmpty()) throw new IllegalArgumentException("JSON request body is required");
        return new JSONObject(trimmed);
    }

    private static String decodeSegment(String raw) {
        try {
            return URLDecoder.decode(raw, "UTF-8");
        } catch (Exception e) {
            return raw;
        }
    }

    private static String decodeAssetPath(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String[] parts = raw.split("/", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(decodeSegment(parts[i]));
        }
        return sb.toString();
    }
}
