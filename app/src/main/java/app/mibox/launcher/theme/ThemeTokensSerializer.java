package app.mibox.launcher.theme;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Pure-JVM JSON serializer and hex color parser/formatter for {@link ThemeTokens}.
 */
final class ThemeTokensSerializer {

    private ThemeTokensSerializer() {}

    static int parseColorHex(String raw) {
        if (raw == null) throw new IllegalArgumentException("Color value cannot be null");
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
        if (alpha == 0xFF) return String.format(Locale.US, "#%06X", argb & 0x00FFFFFF);
        return String.format(Locale.US, "#%08X", argb);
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
