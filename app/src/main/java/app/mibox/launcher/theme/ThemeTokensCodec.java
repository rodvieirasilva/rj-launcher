package app.mibox.launcher.theme;

import org.json.JSONObject;

import java.util.Locale;

import app.mibox.launcher.core.UrlValidator;

/**
 * Pure-JVM JSON parser & partial override applier for {@link ThemeTokens}.
 */
final class ThemeTokensCodec {

    private ThemeTokensCodec() {}

    static ThemeTokens fromJson(String fallbackId, JSONObject json, ThemeTokens base, String source) {
        if (json == null) throw new IllegalArgumentException("Theme JSON object is required");
        String resolvedId = json.optString("id", fallbackId != null ? fallbackId : "").trim().toLowerCase(Locale.US);
        if (!ThemeTokens.isValidId(resolvedId)) {
            throw new IllegalArgumentException("Invalid theme id (expected lowercase slug): " + resolvedId);
        }
        ThemeTokens parent = base != null ? base : BuiltInThemes.NAVY;
        ThemeTokensBuilder b = parent.toBuilder();
        b.id = resolvedId;
        b.source = source != null ? source : ThemeTokens.SOURCE_FOLDER;
        b.extendsId = json.optString("extends", parent.id).trim().toLowerCase(Locale.US);
        if (json.has("name")) {
            String nm = json.optString("name", "").trim();
            if (!nm.isEmpty()) b.name = nm;
        } else {
            b.name = resolvedId;
        }
        if (json.has("description")) b.description = json.optString("description", "").trim();
        applyTokenSections(b, json);
        return b.build();
    }

    static void applyTokenSections(ThemeTokensBuilder b, JSONObject json) {
        applyColors(b, json.optJSONObject("colors"));
        applyLayout(b, json.optJSONObject("layout"));
        applyBackdrop(b, json.optJSONObject("backdrop"));
        applyBranding(b, json.optJSONObject("branding"));
        applySplash(b, json.optJSONObject("splash"));
    }

    private static void applyColors(ThemeTokensBuilder b, JSONObject colors) {
        if (colors == null) return;
        if (colors.has("bg")) b.bg = hex(colors, "bg");
        if (colors.has("bgMid")) b.bgMid = hex(colors, "bgMid");
        if (colors.has("bgDeep")) b.bgDeep = hex(colors, "bgDeep");
        if (colors.has("surface")) b.surface = hex(colors, "surface");
        if (colors.has("raised")) b.raised = hex(colors, "raised");
        if (colors.has("hair")) b.hair = hex(colors, "hair");
        if (colors.has("ink")) b.ink = hex(colors, "ink");
        if (colors.has("inkDim")) b.inkDim = hex(colors, "inkDim");
        if (colors.has("muted")) b.muted = hex(colors, "muted");
        if (colors.has("accent")) {
            b.accent = hex(colors, "accent");
            if (!colors.has("onFill")) b.onFill = (b.accent & 0x00FFFFFF) | 0x2E000000;
        }
        if (colors.has("ring")) {
            b.ring = hex(colors, "ring");
            if (!colors.has("onEdge")) b.onEdge = (b.ring & 0x00FFFFFF) | 0x80000000;
        }
        if (colors.has("onText")) b.onText = hex(colors, "onText");
        if (colors.has("onFill")) b.onFill = hex(colors, "onFill");
        if (colors.has("onEdge")) b.onEdge = hex(colors, "onEdge");
        if (colors.has("glass")) b.glass = hex(colors, "glass");
        if (colors.has("railStart")) b.railStart = hex(colors, "railStart");
        if (colors.has("railEnd")) b.railEnd = hex(colors, "railEnd");
        if (colors.has("scrim")) b.scrim = hex(colors, "scrim");
        if (colors.has("cardGradientEnd")) b.cardGradientEnd = hex(colors, "cardGradientEnd");
        if (colors.has("brandStart")) b.brandStart = hex(colors, "brandStart");
        if (colors.has("brandEnd")) b.brandEnd = hex(colors, "brandEnd");
        if (colors.has("badgeHeart")) b.badgeHeart = hex(colors, "badgeHeart");
    }

    private static void applyLayout(ThemeTokensBuilder b, JSONObject layout) {
        if (layout == null) return;
        if (layout.has("cardRadiusDp")) b.cardRadiusDp = (float) layout.optDouble("cardRadiusDp", b.cardRadiusDp);
        if (layout.has("heroRadiusDp")) b.heroRadiusDp = (float) layout.optDouble("heroRadiusDp", b.heroRadiusDp);
        if (layout.has("panelRadiusDp")) b.panelRadiusDp = (float) layout.optDouble("panelRadiusDp", b.panelRadiusDp);
        if (layout.has("focusScale")) b.focusScale = (float) layout.optDouble("focusScale", b.focusScale);
        if (layout.has("cardColumns")) b.cardColumns = layout.optInt("cardColumns", b.cardColumns);
    }

    private static void applyBackdrop(ThemeTokensBuilder b, JSONObject backdrop) {
        if (backdrop == null) return;
        if (backdrop.has("style")) {
            String st = backdrop.optString("style", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidBackdropStyle(st)) {
                throw new IllegalArgumentException("Unsupported backdrop.style (ribbon|aurora|minimal|solid): " + st);
            }
            b.backdropStyle = st;
        }
        if (backdrop.has("showHearts")) b.showHearts = backdrop.optBoolean("showHearts", b.showHearts);
        if (backdrop.has("ribbonIntensity")) b.ribbonIntensity = (float) backdrop.optDouble("ribbonIntensity", b.ribbonIntensity);
        if (backdrop.has("watermarkAlpha")) b.watermarkAlpha = (float) backdrop.optDouble("watermarkAlpha", b.watermarkAlpha);
        if (backdrop.has("image")) {
            String img = backdrop.optString("image", "").trim();
            if (!img.isEmpty() && !ThemeAssetValidator.isValidMediaPath(img)) {
                throw new IllegalArgumentException("Invalid backdrop.image path (relative .png/.jpg/.webp/.gif): " + img);
            }
            b.backdropImage = img;
        }
        if (backdrop.has("imageOpacity")) b.backdropImageOpacity = (float) backdrop.optDouble("imageOpacity", b.backdropImageOpacity);
        if (backdrop.has("imageScaleType")) {
            String sc = backdrop.optString("imageScaleType", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.SCALE_CROP.equals(sc) && !ThemeTokens.SCALE_FIT.equals(sc)) {
                throw new IllegalArgumentException("Unsupported backdrop.imageScaleType (crop|fit): " + sc);
            }
            b.backdropImageScaleType = sc;
        }
    }

    private static void applyBranding(ThemeTokensBuilder b, JSONObject branding) {
        if (branding == null) return;
        if (branding.has("headerTitle")) b.headerTitle = branding.optString("headerTitle", "");
        if (branding.has("appsTitle")) b.appsTitle = branding.optString("appsTitle", "All apps");
        if (branding.has("settingsTitle")) b.settingsTitle = branding.optString("settingsTitle", "Launcher Settings");
        if (branding.has("watermarkText")) b.watermarkText = branding.optString("watermarkText", "");
        if (branding.has("badgeIcon")) {
            String icon = branding.optString("badgeIcon", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidBadgeIcon(icon)) {
                throw new IllegalArgumentException("Unsupported branding.badgeIcon (heart|home|grid|none): " + icon);
            }
            b.brandBadgeIcon = icon;
        }
    }

    private static void applySplash(ThemeTokensBuilder b, JSONObject splash) {
        if (splash == null) return;
        if (splash.has("enabled")) b.splashEnabled = splash.optBoolean("enabled", b.splashEnabled);
        if (splash.has("style")) {
            String st = splash.optString("style", "").trim().toLowerCase(Locale.US);
            if (!ThemeTokens.isValidSplashStyle(st)) {
                throw new IllegalArgumentException("Unsupported splash.style: " + st);
            }
            b.splashStyle = st;
        }
        if (splash.has("title")) b.splashTitle = splash.optString("title", "");
        if (splash.has("subtitle")) b.splashSubtitle = splash.optString("subtitle", "");
        if (splash.has("showDemoTile")) b.showSplashDemoTile = splash.optBoolean("showDemoTile", b.showSplashDemoTile);
        if (splash.has("media")) {
            String media = splash.optString("media", "").trim();
            if (!media.isEmpty() && !ThemeAssetValidator.isValidMediaPath(media)) {
                throw new IllegalArgumentException("Invalid splash.media path: " + media);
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
            if (!dex.isEmpty() && !ThemeAssetValidator.isValidPluginPath(dex)) {
                throw new IllegalArgumentException("Invalid splash.pluginDex path: " + dex);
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

    private static int hex(JSONObject o, String key) {
        return ThemeTokensSerializer.parseColorHex(o.optString(key));
    }
}
