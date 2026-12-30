package app.mibox.launcher.theme;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Immutable Design System token contract for RJ Super Launcher themes.
 * Supports full semantic color tokens, shape/layout metrics, and backdrop rendering options,
 * plus inheritance ({@code extends}) and partial live overrides via JSON.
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

    public final String id;
    public final String name;
    public final String description;
    public final String source;
    public final String extendsId;

    // Color tokens (ARGB)
    public final int bg;
    public final int bgMid;
    public final int bgDeep;
    public final int surface;
    public final int raised;
    public final int hair;
    public final int ink;
    public final int inkDim;
    public final int muted;
    public final int accent;
    public final int ring;
    public final int onText;
    public final int onFill;
    public final int onEdge;
    public final int glass;
    public final int railStart;
    public final int railEnd;
    public final int scrim;
    public final int cardGradientEnd;
    public final int brandStart;
    public final int brandEnd;
    public final int badgeHeart;

    // Layout & shape tokens
    public final float cardRadiusDp;
    public final float heroRadiusDp;
    public final float panelRadiusDp;
    public final float focusScale;
    public final int cardColumns;

    // Backdrop tokens
    public final String backdropStyle;
    public final boolean showHearts;
    public final float ribbonIntensity;
    public final float watermarkAlpha;
    public final String backdropImage;
    public final float backdropImageOpacity;
    public final String backdropImageScaleType;

    // Branding & titles tokens
    public final String headerTitle;
    public final String appsTitle;
    public final String settingsTitle;
    public final String watermarkText;
    public final String brandBadgeIcon;

    // Splash screen tokens
    public final boolean splashEnabled;
    public final String splashStyle;
    public final String splashTitle;
    public final String splashSubtitle;
    public final boolean showSplashDemoTile;
    public final String splashMedia;
    public final String splashMediaScaleType;
    public final String splashPluginDex;
    public final String splashPluginClass;
    public final String splashPluginSha256;

    private ThemeTokens(Builder b) {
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
        return SPLASH_HEARTS.equals(style)
                || SPLASH_GLOW.equals(style)
                || SPLASH_MINIMAL.equals(style)
                || SPLASH_PARTICLES.equals(style)
                || SPLASH_MEDIA.equals(style)
                || SPLASH_PLUGIN.equals(style)
                || SPLASH_NONE.equals(style);
    }

    public static boolean isValidBadgeIcon(String icon) {
        return BADGE_HEART.equals(icon)
                || BADGE_HOME.equals(icon)
                || BADGE_GRID.equals(icon)
                || BADGE_NONE.equals(icon);
    }

    public static boolean isValidId(String id) {
        return id != null && ID_PATTERN.matcher(id.trim()).matches();
    }

    public static boolean isValidBackdropStyle(String style) {
        return BACKDROP_RIBBON.equals(style)
                || BACKDROP_AURORA.equals(style)
                || BACKDROP_MINIMAL.equals(style)
                || BACKDROP_SOLID.equals(style);
    }

    public static int parseColorHex(String raw) {
        return ThemeTokensCodec.parseColorHex(raw);
    }

    public static String formatColorHex(int argb) {
        return ThemeTokensCodec.formatColorHex(argb);
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    public static Builder builder(String id) {
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Invalid theme id (use lowercase a-z, 0-9, -, _): " + id);
        }
        return new Builder(id.trim());
    }

    /** Applies a partial JSON token patch (colors / layout / backdrop / branding / splash) without mutating this theme. */
    public ThemeTokens withOverrides(JSONObject patch) {
        if (patch == null || patch.length() == 0) {
            return this;
        }
        Builder b = this.toBuilder();
        ThemeTokensCodec.applyTokenSections(b, patch);
        return b.build();
    }

    /** Parses a full or inheriting theme JSON definition against an existing base theme. */
    public static ThemeTokens fromJson(String fallbackId, JSONObject json, ThemeTokens base, String source) {
        return ThemeTokensCodec.fromJson(fallbackId, json, base, source);
    }

    public JSONObject toSummaryJson() throws JSONException {
        return ThemeTokensCodec.toSummaryJson(this);
    }

    public JSONObject toJson() throws JSONException {
        return ThemeTokensCodec.toJson(this);
    }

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

    public static final class Builder {
        String id;
        String name = "";
        String description = "";
        String source = SOURCE_BUILTIN;
        String extendsId = "";

        int bg = 0xFF080F21;
        int bgMid = 0xFF0A142B;
        int bgDeep = 0xFF0C1836;
        int surface = 0xFF0A142B;
        int raised = 0xFF101D3B;
        int hair = 0x17FFFFFF;
        int ink = 0xFFF5F7FA;
        int inkDim = 0xFFC4C9D2;
        int muted = 0xFF8B93A1;
        int accent = 0xFF7AA2F7;
        int ring = 0xFF7DCFFF;
        int onText = 0xFFCFE3FF;
        int onFill = 0x2E7AA2F7;
        int onEdge = 0x807DCFFF;
        int glass = 0x1AFFFFFF;
        int railStart = 0xEB050A15;
        int railEnd = 0x99050A15;
        int scrim = 0xB8040812;
        int cardGradientEnd = 0xD9050A15;
        int brandStart = 0xFF9BC6FF;
        int brandEnd = 0xFF3D5FA8;
        int badgeHeart = 0xFFFFFFFF;

        float cardRadiusDp = 12f;
        float heroRadiusDp = 16f;
        float panelRadiusDp = 18f;
        float focusScale = 1.06f;
        int cardColumns = 6;

        String backdropStyle = BACKDROP_RIBBON;
        boolean showHearts = false;
        float ribbonIntensity = 1.0f;
        float watermarkAlpha = 0.095f;
        String backdropImage = "";
        float backdropImageOpacity = 0.45f;
        String backdropImageScaleType = SCALE_CROP;

        String headerTitle = "";
        String appsTitle = "All apps";
        String settingsTitle = "Launcher Settings";
        String watermarkText = "";
        String brandBadgeIcon = BADGE_NONE;

        boolean splashEnabled = true;
        String splashStyle = SPLASH_GLOW;
        String splashTitle = "";
        String splashSubtitle = "";
        boolean showSplashDemoTile = false;
        String splashMedia = "";
        String splashMediaScaleType = SCALE_FIT;
        String splashPluginDex = "";
        String splashPluginClass = "";
        String splashPluginSha256 = "";

        private Builder(String id) {
            this.id = id;
        }

        private Builder(ThemeTokens src) {
            this.id = src.id;
            this.name = src.name;
            this.description = src.description;
            this.source = src.source;
            this.extendsId = src.extendsId;
            this.bg = src.bg;
            this.bgMid = src.bgMid;
            this.bgDeep = src.bgDeep;
            this.surface = src.surface;
            this.raised = src.raised;
            this.hair = src.hair;
            this.ink = src.ink;
            this.inkDim = src.inkDim;
            this.muted = src.muted;
            this.accent = src.accent;
            this.ring = src.ring;
            this.onText = src.onText;
            this.onFill = src.onFill;
            this.onEdge = src.onEdge;
            this.glass = src.glass;
            this.railStart = src.railStart;
            this.railEnd = src.railEnd;
            this.scrim = src.scrim;
            this.cardGradientEnd = src.cardGradientEnd;
            this.brandStart = src.brandStart;
            this.brandEnd = src.brandEnd;
            this.badgeHeart = src.badgeHeart;
            this.cardRadiusDp = src.cardRadiusDp;
            this.heroRadiusDp = src.heroRadiusDp;
            this.panelRadiusDp = src.panelRadiusDp;
            this.focusScale = src.focusScale;
            this.cardColumns = src.cardColumns;
            this.backdropStyle = src.backdropStyle;
            this.showHearts = src.showHearts;
            this.ribbonIntensity = src.ribbonIntensity;
            this.watermarkAlpha = src.watermarkAlpha;
            this.backdropImage = src.backdropImage;
            this.backdropImageOpacity = src.backdropImageOpacity;
            this.backdropImageScaleType = src.backdropImageScaleType;
            this.headerTitle = src.headerTitle;
            this.appsTitle = src.appsTitle;
            this.settingsTitle = src.settingsTitle;
            this.watermarkText = src.watermarkText;
            this.brandBadgeIcon = src.brandBadgeIcon;
            this.splashEnabled = src.splashEnabled;
            this.splashStyle = src.splashStyle;
            this.splashTitle = src.splashTitle;
            this.splashSubtitle = src.splashSubtitle;
            this.showSplashDemoTile = src.showSplashDemoTile;
            this.splashMedia = src.splashMedia;
            this.splashMediaScaleType = src.splashMediaScaleType;
            this.splashPluginDex = src.splashPluginDex;
            this.splashPluginClass = src.splashPluginClass;
            this.splashPluginSha256 = src.splashPluginSha256;
        }

        public Builder name(String v) { this.name = v; return this; }
        public Builder description(String v) { this.description = v; return this; }
        public Builder source(String v) { this.source = v; return this; }
        public Builder extendsId(String v) { this.extendsId = v; return this; }
        public Builder bg(int v, int mid, int deep) { this.bg = v; this.bgMid = mid; this.bgDeep = deep; return this; }
        public Builder surfaces(int surface, int raised) { this.surface = surface; this.raised = raised; return this; }
        public Builder textColors(int ink, int inkDim, int muted) {
            this.ink = ink; this.inkDim = inkDim; this.muted = muted; return this;
        }
        public Builder accents(int accent, int ring, int onText, int onFill, int onEdge) {
            this.accent = accent; this.ring = ring; this.onText = onText; this.onFill = onFill; this.onEdge = onEdge;
            return this;
        }
        public Builder chrome(int railStart, int railEnd, int scrim, int cardGradientEnd) {
            this.railStart = railStart; this.railEnd = railEnd; this.scrim = scrim;
            this.cardGradientEnd = cardGradientEnd;
            return this;
        }
        public Builder brand(int start, int end, int heart) {
            this.brandStart = start; this.brandEnd = end; this.badgeHeart = heart; return this;
        }
        public Builder radii(float card, float hero, float panel) {
            this.cardRadiusDp = card; this.heroRadiusDp = hero; this.panelRadiusDp = panel; return this;
        }
        public Builder focusScale(float v) { this.focusScale = v; return this; }
        public Builder cardColumns(int v) { this.cardColumns = v; return this; }
        public Builder backdrop(String style, boolean showHearts, float intensity, float wmAlpha) {
            this.backdropStyle = style; this.showHearts = showHearts;
            this.ribbonIntensity = intensity; this.watermarkAlpha = wmAlpha;
            return this;
        }
        public Builder branding(String headerTitle, String appsTitle, String settingsTitle,
                                String watermarkText, String badgeIcon) {
            this.headerTitle = headerTitle;
            this.appsTitle = appsTitle;
            this.settingsTitle = settingsTitle;
            this.watermarkText = watermarkText;
            this.brandBadgeIcon = badgeIcon;
            return this;
        }
        public Builder splash(boolean enabled, String style, String title, String subtitle, boolean showDemoTile) {
            this.splashEnabled = enabled;
            this.splashStyle = style;
            this.splashTitle = title;
            this.splashSubtitle = subtitle;
            this.showSplashDemoTile = showDemoTile;
            return this;
        }

        public ThemeTokens build() {
            return new ThemeTokens(this);
        }
    }
}
