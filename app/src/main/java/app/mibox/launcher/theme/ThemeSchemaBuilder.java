package app.mibox.launcher.theme;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;

/**
 * Pure-JVM AI-friendly Design System schema handbook builder and partial override deep-merger.
 */
final class ThemeSchemaBuilder {

    private ThemeSchemaBuilder() {}

    static JSONObject buildSchema(
            String activeId,
            ThemeTokens cur,
            JSONObject activeOverrides,
            List<String> availableThemeIds,
            List<String> availableAssets,
            List<String> themeDirs) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("activeTheme", activeId);
        root.put("currentOverrides", activeOverrides != null ? activeOverrides : new JSONObject());
        root.put("currentResolved", cur.toJson());
        root.put("availableThemeIds", new JSONArray(availableThemeIds));
        root.put("availableAssets", new JSONArray(availableAssets));
        root.put("themeDirs", new JSONArray(themeDirs));

        JSONObject options = new JSONObject();
        options.put("colors", buildColorOptions(cur));
        options.put("layout", buildLayoutOptions(cur));
        options.put("backdrop", buildBackdropOptions(cur));
        options.put("branding", buildBrandingOptions(cur));
        options.put("splash", buildSplashOptions(cur));
        root.put("options", options);
        root.put("examples", buildExamples());
        return root;
    }

    static JSONObject mergeOverrides(JSONObject existing, JSONObject delta) throws JSONException {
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

    private static JSONObject buildColorOptions(ThemeTokens cur) throws JSONException {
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
        return colors;
    }

    private static JSONObject buildLayoutOptions(ThemeTokens cur) throws JSONException {
        JSONObject layout = new JSONObject();
        layout.put("cardRadiusDp", numOpt("number", 0, 28, cur.cardRadiusDp, "App card corner radius in dp"));
        layout.put("heroRadiusDp", numOpt("number", 0, 32, cur.heroRadiusDp, "Hero art corner radius in dp"));
        layout.put("panelRadiusDp", numOpt("number", 0, 32, cur.panelRadiusDp, "Settings panel corner radius in dp"));
        layout.put("focusScale", numOpt("number", 1.0, 1.14, cur.focusScale, "Focused app card zoom scale"));
        layout.put("cardColumns", numOpt("integer", 4, 8, cur.cardColumns, "Columns in All Apps grid (4..8)"));
        return layout;
    }

    private static JSONObject buildBackdropOptions(ThemeTokens cur) throws JSONException {
        JSONObject backdrop = new JSONObject();
        backdrop.put("style", enumOpt(Arrays.asList(
                ThemeTokens.BACKDROP_RIBBON, ThemeTokens.BACKDROP_AURORA,
                ThemeTokens.BACKDROP_MINIMAL, ThemeTokens.BACKDROP_SOLID),
                cur.backdropStyle, "Background canvas rendering style"));
        backdrop.put("showHearts", boolOpt(cur.showHearts, "Render subtle floating hearts on the backdrop"));
        backdrop.put("ribbonIntensity", numOpt("number", 0.0, 1.5, cur.ribbonIntensity,
                "Backdrop glow/ribbon opacity multiplier (0.0..1.5)"));
        backdrop.put("watermarkAlpha", numOpt("number", 0.0, 0.4, cur.watermarkAlpha,
                "Bottom-right watermark opacity (0.0 hides watermark)"));
        backdrop.put("image", strOpt(cur.backdropImage, 160,
                "Optional relative path to custom wallpaper image (.png/.jpg/.webp/.gif) inside themes/ folder"));
        backdrop.put("imageOpacity", numOpt("number", 0.0, 1.0, cur.backdropImageOpacity,
                "Opacity of custom backdrop image blended over gradient (0.0..1.0)"));
        backdrop.put("imageScaleType", enumOpt(Arrays.asList(ThemeTokens.SCALE_CROP, ThemeTokens.SCALE_FIT),
                cur.backdropImageScaleType, "Custom backdrop image scaling (crop | fit)"));
        return backdrop;
    }

    private static JSONObject buildBrandingOptions(ThemeTokens cur) throws JSONException {
        JSONObject branding = new JSONObject();
        branding.put("headerTitle", strOpt(cur.headerTitle, 32,
                "Top-right header title text (empty string hides header title; 'R♥J' renders vector heart)"));
        branding.put("appsTitle", strOpt(cur.appsTitle, 32, "Heading label for the All Apps shelf"));
        branding.put("settingsTitle", strOpt(cur.settingsTitle, 40, "Heading title for the Settings modal"));
        branding.put("watermarkText", strOpt(cur.watermarkText, 32,
                "Optional bottom-right backdrop watermark text (empty string hides watermark)"));
        branding.put("badgeIcon", enumOpt(Arrays.asList(
                ThemeTokens.BADGE_HEART, ThemeTokens.BADGE_HOME,
                ThemeTokens.BADGE_GRID, ThemeTokens.BADGE_NONE),
                cur.brandBadgeIcon, "Header badge icon ('none' hides the badge completely)"));
        return branding;
    }

    private static JSONObject buildSplashOptions(ThemeTokens cur) throws JSONException {
        JSONObject splash = new JSONObject();
        splash.put("enabled", boolOpt(cur.splashEnabled, "Enable or disable the startup splash screen for this theme"));
        splash.put("style", enumOpt(Arrays.asList(
                ThemeTokens.SPLASH_HEARTS, ThemeTokens.SPLASH_GLOW, ThemeTokens.SPLASH_MINIMAL,
                ThemeTokens.SPLASH_PARTICLES, ThemeTokens.SPLASH_MEDIA,
                ThemeTokens.SPLASH_PLUGIN, ThemeTokens.SPLASH_NONE),
                cur.splashStyle, "Splash animation style (hearts|glow|minimal|particles|media|plugin|none)"));
        splash.put("title", strOpt(cur.splashTitle, 32, "Main title rendered on the startup splash screen"));
        splash.put("subtitle", strOpt(cur.splashSubtitle, 48, "Optional subtitle under the splash screen title"));
        splash.put("showDemoTile", boolOpt(cur.showSplashDemoTile, "Show a Splash preview tile in the All Apps grid"));
        splash.put("media", strOpt(cur.splashMedia, 160,
                "Optional relative path to animated GIF, WebP, PNG, or JPG inside themes/ folder"));
        splash.put("mediaScaleType", enumOpt(Arrays.asList(ThemeTokens.SCALE_FIT, ThemeTokens.SCALE_CROP),
                cur.splashMediaScaleType, "Splash media scaling (fit | crop)"));
        splash.put("pluginDex", strOpt(cur.splashPluginDex, 160,
                "Optional .dex/.jar SplashPlugin inside themes/plugins/ (requires allowLocalDexPlugins=true)"));
        splash.put("pluginClass", strOpt(cur.splashPluginClass, 255,
                "Fully-qualified Java class implementing app.mibox.launcher.splash.SplashPlugin"));
        splash.put("pluginSha256", strOpt(cur.splashPluginSha256, 64,
                "Optional 64-hex SHA-256 digest pinning the .dex/.jar plugin"));
        return splash;
    }

    private static JSONObject buildExamples() throws JSONException {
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
        return examples;
    }

    private static JSONObject strOpt(String current, int maxLen, String desc) throws JSONException {
        return new JSONObject().put("type", "string").put("maxLength", maxLen)
                .put("current", current != null ? current : "").put("description", desc);
    }

    private static JSONObject boolOpt(boolean current, String desc) throws JSONException {
        return new JSONObject().put("type", "boolean").put("current", current).put("description", desc);
    }

    private static JSONObject enumOpt(List<String> values, String current, String desc) throws JSONException {
        return new JSONObject().put("type", "string").put("enum", new JSONArray(values))
                .put("current", current).put("description", desc);
    }

    private static JSONObject colorOpt(int argb, String desc) throws JSONException {
        return new JSONObject().put("type", "string").put("format", "#RRGGBB or #AARRGGBB")
                .put("current", ThemeTokens.formatColorHex(argb)).put("description", desc);
    }

    private static JSONObject numOpt(String type, double min, double max, double current, String desc)
            throws JSONException {
        return new JSONObject().put("type", type).put("min", min).put("max", max)
                .put("current", current).put("description", desc);
    }
}
