package app.mibox.launcher.theme;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

import app.mibox.launcher.core.UrlValidator;

/**
 * Pure-JVM JSON codec and hex color parser/formatter for {@link ThemeTokens}.
 */
final class ThemeTokensCodec {

    private ThemeTokensCodec() {}

    static int parseColorHex(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("Color value cannot be null");
        }
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() == 6) {
            try {
                return (int) (0xFF000000L | Long.parseLong(s, 16));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid hex color: " + raw);
            }
        }
        if (s.length() == 8) {
            try {
                return (int) Long.parseLong(s, 16);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid hex color: " + raw);
            }
        }
        throw new IllegalArgumentException("Color must be #RRGGBB or #AARRGGBB: " + raw);
    }

    static String formatColorHex(int argb) {
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha == 0xFF) {
            return String.format(Locale.US, "#%06X", argb & 0x00FFFFFF);
        }
        return String.format(Locale.US, "#%08X", argb);
    }

    static ThemeTokens fromJson(String fallbackId, JSONObject json, ThemeTokens base, String source) {
        if (json == null) {
            throw new IllegalArgumentException("Theme JSON object is required");
        }
        String resolvedId = json.optString("id", fallbackId != null ? fallbackId : "").trim().toLowerCase(Locale.US);
        if (!ThemeTokens.isValidId(resolvedId)) {
            throw new IllegalArgumentException("Invalid theme id (expected lowercase slug): " + resolvedId);
        }
        ThemeTokens parent = base != null ? base : BuiltInThemes.NAVY;
        ThemeTokens.Builder b = parent.toBuilder();
        b.id = resolvedId;
        b.source = source != null ? source : ThemeTokens.SOURCE_FOLDER;
        b.extendsId = json.optString("extends", parent.id).trim().toLowerCase(Locale.US);
        if (json.has("name")) {
            String nm = json.optString("name", "").trim();
            if (!nm.isEmpty()) b.name = nm;
        } else {
            b.name = resolvedId;
        }
        if (json.has("description")) {
            b.description = json.optString("description", "").trim();
        }
        applyTokenSections(b, json);
        return b.build();
    }

    static void applyTokenSections(ThemeTokens.Builder b, JSONObject json) {
        applyColors(b, json.optJSONObject("colors"));
        applyLayout(b, json.optJSONObject("layout"));
        applyBackdrop(b, json.optJSONObject("backdrop"));
        applyBranding(b, json.optJSONObject("branding"));
        applySplash(b, json.optJSONObject("splash"));
    }

    private static void applyColors(ThemeTokens.Builder b, JSONObject colors) {
        if (colors == null) return;
        if (colors.has("bg")) b.bg = parseColorHex(colors.optString("bg"));
        if (colors.has("bgMid")) b.bgMid = parseColorHex(colors.optString("bgMid"));
        if (colors.has("bgDeep")) b.bgDeep = parseColorHex(colors.optString("bgDeep"));
        if (colors.has("surface")) b.surface = parseColorHex(colors.optString("surface"));
        if (colors.has("raised")) b.raised = parseColorHex(colors.optString("raised"));
        if (colors.has("hair")) b.hair = parseColorHex(colors.optString("hair"));
        if (colors.has("ink")) b.ink = parseColorHex(colors.optString("ink"));
        if (colors.has("inkDim")) b.inkDim = parseColorHex(colors.optString("inkDim"));
        if (colors.has("muted")) b.muted = parseColorHex(colors.optString("muted"));
        if (colors.has("accent")) {
            b.accent = parseColorHex(colors.optString("accent"));
            if (!colors.has("onFill")) {
                b.onFill = (b.accent & 0x00FFFFFF) | 0x2E000000;
            }
        }
        if (colors.has("ring")) {
            b.ring = parseColorHex(colors.optString("ring"));
            if (!colors.has("onEdge")) {
                b.onEdge = (b.ring & 0x00FFFFFF) | 0x80000000;
            }
        }
        if (colors.has("onText")) b.onText = parseColorHex(colors.optString("onText"));
        if (colors.has("onFill")) b.onFill = parseColorHex(colors.optString("onFill"));
        if (colors.has("onEdge")) b.onEdge = parseColorHex(colors.optString("onEdge"));
        if (colors.has("glass")) b.glass = parseColorHex(colors.optString("glass"));
        if (colors.has("railStart")) b.railStart = parseColorHex(colors.optString("railStart"));
        if (colors.has("railEnd")) b.railEnd = parseColorHex(colors.optString("railEnd"));
        if (colors.has("scrim")) b.scrim = parseColorHex(colors.optString("scrim"));
        if (colors.has("cardGradientEnd")) b.cardGradientEnd = parseColorHex(colors.optString("cardGradientEnd"));
        if (colors.has("brandStart")) b.brandStart = parseColorHex(colors.optString("brandStart"));
        if (colors.has("brandEnd")) b.brandEnd = parseColorHex(colors.optString("brandEnd"));
        if (colors.has("badgeHeart")) b.badgeHeart = parseColorHex(colors.optString("badgeHeart"));
    }

    private static void applyLayout(ThemeTokens.Builder b, JSONObject layout) {
        if (layout == null) return;
        if (layout.has("cardRadiusDp")) b.cardRadiusDp = (float) layout.optDouble("cardRadiusDp", b.cardRadiusDp);
        if (layout.has("heroRadiusDp")) b.heroRadiusDp = (float) layout.optDouble("heroRadiusDp", b.heroRadiusDp);
        if (layout.has("panelRadiusDp")) b.panelRadiusDp = (float) layout.optDouble("panelRadiusDp", b.panelRadiusDp);
        if (layout.has("focusScale")) b.focusScale = (float) layout.optDouble("focusScale", b.focusScale);
        if (layout.has("cardColumns")) b.cardColumns = layout.optInt("cardColumns", b.cardColumns);
    }

    private static void applyBackdrop(ThemeTokens.Builder b, JSONObject backdrop) {
        if (backdrop == null) return;
        if (backdrop.has("style")) {
            String st = backdrop.optString("style", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidBackdropStyle(st)) {
                throw new IllegalArgumentException(
                        "Unsupported backdrop.style (expected ribbon|aurora|minimal|solid): " + st);
            }
            b.backdropStyle = st;
        }
        if (backdrop.has("showHearts")) b.showHearts = backdrop.optBoolean("showHearts", b.showHearts);
        if (backdrop.has("ribbonIntensity")) {
            b.ribbonIntensity = (float) backdrop.optDouble("ribbonIntensity", b.ribbonIntensity);
        }
        if (backdrop.has("watermarkAlpha")) {
            b.watermarkAlpha = (float) backdrop.optDouble("watermarkAlpha", b.watermarkAlpha);
        }
        if (backdrop.has("image")) {
            String img = backdrop.optString("image", "").trim();
            if (!img.isEmpty() && !ThemeAssetStore.isValidMediaPath(img)) {
                throw new IllegalArgumentException(
                        "Invalid backdrop.image path (relative .png/.jpg/.webp/.gif only): " + img);
            }
            b.backdropImage = img;
        }
        if (backdrop.has("imageOpacity")) {
            b.backdropImageOpacity = (float) backdrop.optDouble("imageOpacity", b.backdropImageOpacity);
        }
        if (backdrop.has("imageScaleType")) {
            String sc = backdrop.optString("imageScaleType", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.SCALE_CROP.equals(sc) && !ThemeTokens.SCALE_FIT.equals(sc)) {
                throw new IllegalArgumentException("Unsupported backdrop.imageScaleType (crop|fit): " + sc);
            }
            b.backdropImageScaleType = sc;
        }
    }

    private static void applyBranding(ThemeTokens.Builder b, JSONObject branding) {
        if (branding == null) return;
        if (branding.has("headerTitle")) b.headerTitle = branding.optString("headerTitle", "");
        if (branding.has("appsTitle")) b.appsTitle = branding.optString("appsTitle", "All apps");
        if (branding.has("settingsTitle")) b.settingsTitle = branding.optString("settingsTitle", "Launcher Settings");
        if (branding.has("watermarkText")) b.watermarkText = branding.optString("watermarkText", "");
        if (branding.has("badgeIcon")) {
            String icon = branding.optString("badgeIcon", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidBadgeIcon(icon)) {
                throw new IllegalArgumentException(
                        "Unsupported branding.badgeIcon (expected heart|home|grid|none): " + icon);
            }
            b.brandBadgeIcon = icon;
        }
    }

    private static void applySplash(ThemeTokens.Builder b, JSONObject splash) {
        if (splash == null) return;
        if (splash.has("enabled")) b.splashEnabled = splash.optBoolean("enabled", b.splashEnabled);
        if (splash.has("style")) {
            String st = splash.optString("style", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidSplashStyle(st)) {
                throw new IllegalArgumentException(
                        "Unsupported splash.style (hearts|glow|minimal|particles|media|plugin|none): " + st);
            }
            b.splashStyle = st;
        }
        if (splash.has("title")) b.splashTitle = splash.optString("title", "");
        if (splash.has("subtitle")) b.splashSubtitle = splash.optString("subtitle", "");
        if (splash.has("showDemoTile")) b.showSplashDemoTile = splash.optBoolean("showDemoTile", b.showSplashDemoTile);
        if (splash.has("media")) {
            String media = splash.optString("media", "").trim();
            if (!media.isEmpty() && !ThemeAssetStore.isValidMediaPath(media)) {
                throw new IllegalArgumentException(
                        "Invalid splash.media path (relative .gif/.webp/.png/.jpg only): " + media);
            }
            b.splashMedia = media;
        }
        if (splash.has("mediaScaleType")) {
            String sc = splash.optString("mediaScaleType", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.SCALE_CROP.equals(sc) && !ThemeTokens.SCALE_FIT.equals(sc)) {
                throw new IllegalArgumentException("Unsupported splash.mediaScaleType (crop|fit): " + sc);
            }
            b.splashMediaScaleType = sc;
        }
        if (splash.has("pluginDex")) {
            String dex = splash.optString("pluginDex", "").trim();
            if (!dex.isEmpty() && !ThemeAssetStore.isValidPluginPath(dex)) {
                throw new IllegalArgumentException(
                        "Invalid splash.pluginDex path (relative .dex/.jar inside themes/ only): " + dex);
            }
            b.splashPluginDex = dex;
        }
        if (splash.has("pluginClass")) {
            String cls = splash.optString("pluginClass", "").trim();
            if (!cls.isEmpty() && !UrlValidator.isValidPackageName(cls)) {
                throw new IllegalArgumentException("Invalid splash.pluginClass FQCN: " + cls);
            }
            b.splashPluginClass = cls;
        }
        if (splash.has("pluginSha256")) {
            String sha = splash.optString("pluginSha256", "").trim();
            if (!sha.isEmpty() && !UrlValidator.isValidSha256(sha)) {
                throw new IllegalArgumentException("splash.pluginSha256 must be 64 hex characters");
            }
            b.splashPluginSha256 = sha.toLowerCase(Locale.US);
        }
    }

    static JSONObject toSummaryJson(ThemeTokens t) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", t.id);
        o.put("name", t.name);
        o.put("description", t.description);
        o.put("source", t.source);
        if (!t.extendsId.isEmpty()) o.put("extends", t.extendsId);
        o.put("accent", formatColorHex(t.accent));
        o.put("ring", formatColorHex(t.ring));
        o.put("bg", formatColorHex(t.bg));
        o.put("backdropStyle", t.backdropStyle);
        return o;
    }

    static JSONObject toJson(ThemeTokens t) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", t.id);
        o.put("name", t.name);
        o.put("description", t.description);
        o.put("source", t.source);
        if (!t.extendsId.isEmpty()) o.put("extends", t.extendsId);

        JSONObject colors = new JSONObject();
        colors.put("bg", formatColorHex(t.bg));
        colors.put("bgMid", formatColorHex(t.bgMid));
        colors.put("bgDeep", formatColorHex(t.bgDeep));
        colors.put("surface", formatColorHex(t.surface));
        colors.put("raised", formatColorHex(t.raised));
        colors.put("hair", formatColorHex(t.hair));
        colors.put("ink", formatColorHex(t.ink));
        colors.put("inkDim", formatColorHex(t.inkDim));
        colors.put("muted", formatColorHex(t.muted));
        colors.put("accent", formatColorHex(t.accent));
        colors.put("ring", formatColorHex(t.ring));
        colors.put("onText", formatColorHex(t.onText));
        colors.put("onFill", formatColorHex(t.onFill));
        colors.put("onEdge", formatColorHex(t.onEdge));
        colors.put("glass", formatColorHex(t.glass));
        colors.put("railStart", formatColorHex(t.railStart));
        colors.put("railEnd", formatColorHex(t.railEnd));
        colors.put("scrim", formatColorHex(t.scrim));
        colors.put("cardGradientEnd", formatColorHex(t.cardGradientEnd));
        colors.put("brandStart", formatColorHex(t.brandStart));
        colors.put("brandEnd", formatColorHex(t.brandEnd));
        colors.put("badgeHeart", formatColorHex(t.badgeHeart));
        o.put("colors", colors);

        JSONObject layout = new JSONObject();
        layout.put("cardRadiusDp", t.cardRadiusDp);
        layout.put("heroRadiusDp", t.heroRadiusDp);
        layout.put("panelRadiusDp", t.panelRadiusDp);
        layout.put("focusScale", t.focusScale);
        layout.put("cardColumns", t.cardColumns);
        o.put("layout", layout);

        JSONObject backdrop = new JSONObject();
        backdrop.put("style", t.backdropStyle);
        backdrop.put("showHearts", t.showHearts);
        backdrop.put("ribbonIntensity", t.ribbonIntensity);
        backdrop.put("watermarkAlpha", t.watermarkAlpha);
        backdrop.put("image", t.backdropImage);
        backdrop.put("imageOpacity", t.backdropImageOpacity);
        backdrop.put("imageScaleType", t.backdropImageScaleType);
        o.put("backdrop", backdrop);

        JSONObject branding = new JSONObject();
        branding.put("headerTitle", t.headerTitle);
        branding.put("appsTitle", t.appsTitle);
        branding.put("settingsTitle", t.settingsTitle);
        branding.put("watermarkText", t.watermarkText);
        branding.put("badgeIcon", t.brandBadgeIcon);
        o.put("branding", branding);

        JSONObject splash = new JSONObject();
        splash.put("enabled", t.splashEnabled);
        splash.put("style", t.splashStyle);
        splash.put("title", t.splashTitle);
        splash.put("subtitle", t.splashSubtitle);
        splash.put("showDemoTile", t.showSplashDemoTile);
        splash.put("media", t.splashMedia);
        splash.put("mediaScaleType", t.splashMediaScaleType);
        splash.put("pluginDex", t.splashPluginDex);
        splash.put("pluginClass", t.splashPluginClass);
        splash.put("pluginSha256", t.splashPluginSha256);
        o.put("splash", splash);
        return o;
    }
}
