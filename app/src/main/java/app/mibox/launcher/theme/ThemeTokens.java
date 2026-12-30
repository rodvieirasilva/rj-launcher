package app.mibox.launcher.theme;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Immutable Design System token contract for RJ Super Launcher themes.
 * Builders live in {@link ThemeTokensBuilder}; JSON parsing/serialization live in
 * {@link ThemeTokensCodec} and {@link ThemeTokensSerializer}.
 */
public final class ThemeTokens {

    public static final String SOURCE_BUILTIN = "builtin";
    public static final String SOURCE_FOLDER = "folder";

    public static final String BACKDROP_RIBBON = "ribbon";
    public static final String BACKDROP_AURORA = "aurora";
    public static final String BACKDROP_MINIMAL = "minimal";
    public static final String BACKDROP_SOLID = "solid";

    public static final String SPLASH_HEARTS = "hearts";
    public static final String SPLASH_GLOW = "glow";
    public static final String SPLASH_MINIMAL = "minimal";
    public static final String SPLASH_PARTICLES = "particles";
    public static final String SPLASH_MEDIA = "media";
    public static final String SPLASH_PLUGIN = "plugin";
    public static final String SPLASH_NONE = "none";

    public static final String SCALE_CROP = "crop";
    public static final String SCALE_FIT = "fit";

    public static final String BADGE_HEART = "heart";
    public static final String BADGE_HOME = "home";
    public static final String BADGE_GRID = "grid";
    public static final String BADGE_NONE = "none";

    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,31}$");

    public final String id, name, description, source, extendsId;
    public final int bg, bgMid, bgDeep, surface, raised, hair;
    public final int ink, inkDim, muted, accent, ring;
    public final int onText, onFill, onEdge, glass;
    public final int railStart, railEnd, scrim, cardGradientEnd;
    public final int brandStart, brandEnd, badgeHeart;

    public final float cardRadiusDp, heroRadiusDp, panelRadiusDp, focusScale;
    public final int cardColumns;

    public final String backdropStyle, backdropImage, backdropImageScaleType;
    public final boolean showHearts;
    public final float ribbonIntensity, watermarkAlpha, backdropImageOpacity;

    public final String headerTitle, appsTitle, settingsTitle, watermarkText, brandBadgeIcon;

    public final boolean splashEnabled, showSplashDemoTile;
    public final String splashStyle, splashTitle, splashSubtitle;
    public final String splashMedia, splashMediaScaleType;
    public final String splashPluginDex, splashPluginClass, splashPluginSha256;

    ThemeTokens(ThemeTokensBuilder b) {
        this.id = b.id;
        this.name = b.name != null && !b.name.trim().isEmpty() ? b.name.trim() : b.id;
        this.description = b.description != null ? b.description.trim() : "";
        this.source = b.source != null ? b.source : SOURCE_BUILTIN;
        this.extendsId = b.extendsId != null ? b.extendsId.trim() : "";

        this.bg = b.bg;
        this.bgMid = b.bgMid;
        this.bgDeep = b.bgDeep;
        this.surface = b.surface;
        this.raised = b.raised;
        this.hair = b.hair;
        this.ink = b.ink;
        this.inkDim = b.inkDim;
        this.muted = b.muted;
        this.accent = b.accent;
        this.ring = b.ring;
        this.onText = b.onText;
        this.onFill = b.onFill;
        this.onEdge = b.onEdge;
        this.glass = b.glass;
        this.railStart = b.railStart;
        this.railEnd = b.railEnd;
        this.scrim = b.scrim;
        this.cardGradientEnd = b.cardGradientEnd;
        this.brandStart = b.brandStart;
        this.brandEnd = b.brandEnd;
        this.badgeHeart = b.badgeHeart;

        this.cardRadiusDp = clamp(b.cardRadiusDp, 0f, 28f);
        this.heroRadiusDp = clamp(b.heroRadiusDp, 0f, 32f);
        this.panelRadiusDp = clamp(b.panelRadiusDp, 0f, 32f);
        this.focusScale = clamp(b.focusScale, 1.0f, 1.14f);
        this.cardColumns = Math.max(4, Math.min(8, b.cardColumns));

        this.backdropStyle = normalizeBackdropStyle(b.backdropStyle);
        this.showHearts = b.showHearts;
        this.ribbonIntensity = clamp(b.ribbonIntensity, 0f, 1.5f);
        this.watermarkAlpha = clamp(b.watermarkAlpha, 0f, 0.4f);
        this.backdropImage = trimMax(b.backdropImage, 160);
        this.backdropImageOpacity = clamp(b.backdropImageOpacity, 0f, 1.0f);
        this.backdropImageScaleType = SCALE_FIT.equals(b.backdropImageScaleType) ? SCALE_FIT : SCALE_CROP;

        this.headerTitle = trimMax(b.headerTitle, 32);
        this.appsTitle = b.appsTitle == null || b.appsTitle.trim().isEmpty() ? "All apps" : trimMax(b.appsTitle, 32);
        this.settingsTitle = b.settingsTitle == null || b.settingsTitle.trim().isEmpty()
                ? "Launcher Settings" : trimMax(b.settingsTitle, 40);
        this.watermarkText = trimMax(b.watermarkText, 32);
        this.brandBadgeIcon = normalizeBadgeIcon(b.brandBadgeIcon);

        this.splashEnabled = b.splashEnabled;
        this.splashStyle = normalizeSplashStyle(b.splashStyle);
        this.splashTitle = trimMax(b.splashTitle, 32);
        this.splashSubtitle = trimMax(b.splashSubtitle, 48);
        this.showSplashDemoTile = b.showSplashDemoTile;
        this.splashMedia = trimMax(b.splashMedia, 160);
        this.splashMediaScaleType = SCALE_CROP.equals(b.splashMediaScaleType) ? SCALE_CROP : SCALE_FIT;
        this.splashPluginDex = trimMax(b.splashPluginDex, 160);
        this.splashPluginClass = trimMax(b.splashPluginClass, 255);
        this.splashPluginSha256 = trimMax(b.splashPluginSha256, 64).toLowerCase(Locale.US);
    }

    public static boolean isValidSplashStyle(String style) {
        return SPLASH_HEARTS.equals(style) || SPLASH_GLOW.equals(style)
                || SPLASH_MINIMAL.equals(style) || SPLASH_PARTICLES.equals(style)
                || SPLASH_MEDIA.equals(style) || SPLASH_PLUGIN.equals(style)
                || SPLASH_NONE.equals(style);
    }

    public static boolean isValidBadgeIcon(String icon) {
        return BADGE_HEART.equals(icon) || BADGE_HOME.equals(icon)
                || BADGE_GRID.equals(icon) || BADGE_NONE.equals(icon);
    }

    public static boolean isValidId(String id) {
        return id != null && ID_PATTERN.matcher(id.trim()).matches();
    }

    public static boolean isValidBackdropStyle(String style) {
        return BACKDROP_RIBBON.equals(style) || BACKDROP_AURORA.equals(style)
                || BACKDROP_MINIMAL.equals(style) || BACKDROP_SOLID.equals(style);
    }

    public static int parseColorHex(String raw) { return ThemeTokensSerializer.parseColorHex(raw); }
    public static String formatColorHex(int argb) { return ThemeTokensSerializer.formatColorHex(argb); }

    public ThemeTokensBuilder toBuilder() { return new ThemeTokensBuilder(this); }

    public static ThemeTokensBuilder builder(String id) {
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Invalid theme id (use lowercase a-z, 0-9, -, _): " + id);
        }
        return new ThemeTokensBuilder(id.trim());
    }

    public ThemeTokens withOverrides(JSONObject patch) {
        if (patch == null || patch.length() == 0) return this;
        ThemeTokensBuilder b = this.toBuilder();
        ThemeTokensCodec.applyTokenSections(b, patch);
        return b.build();
    }

    public static ThemeTokens fromJson(String fallbackId, JSONObject json, ThemeTokens base, String source) {
        return ThemeTokensCodec.fromJson(fallbackId, json, base, source);
    }

    public JSONObject toSummaryJson() throws JSONException { return ThemeTokensSerializer.toSummaryJson(this); }
    public JSONObject toJson() throws JSONException { return ThemeTokensSerializer.toJson(this); }

    private static String normalizeBackdropStyle(String raw) {
        if (raw == null) return BACKDROP_RIBBON;
        String lower = raw.trim().toLowerCase(Locale.US);
        return isValidBackdropStyle(lower) ? lower : BACKDROP_RIBBON;
    }

    private static String normalizeSplashStyle(String raw) {
        if (raw == null) return SPLASH_GLOW;
        String lower = raw.trim().toLowerCase(Locale.US);
        return isValidSplashStyle(lower) ? lower : SPLASH_GLOW;
    }

    private static String normalizeBadgeIcon(String raw) {
        if (raw == null) return BADGE_NONE;
        String lower = raw.trim().toLowerCase(Locale.US);
        return isValidBadgeIcon(lower) ? lower : BADGE_NONE;
    }

    private static String trimMax(String raw, int maxLen) {
        if (raw == null) return "";
        String t = raw.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
