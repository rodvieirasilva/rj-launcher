package app.mibox.launcher.theme;

/**
 * Fluent builder for immutable {@link ThemeTokens} instances.
 */
public final class ThemeTokensBuilder {

    String id;
    String name = "";
    String description = "";
    String source = ThemeTokens.SOURCE_BUILTIN;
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

    String backdropStyle = ThemeTokens.BACKDROP_RIBBON;
    boolean showHearts = false;
    float ribbonIntensity = 1.0f;
    float watermarkAlpha = 0.095f;
    String backdropImage = "";
    float backdropImageOpacity = 0.45f;
    String backdropImageScaleType = ThemeTokens.SCALE_CROP;

    String headerTitle = "";
    String appsTitle = "All apps";
    String settingsTitle = "Launcher Settings";
    String watermarkText = "";
    String brandBadgeIcon = ThemeTokens.BADGE_NONE;

    boolean splashEnabled = true;
    String splashStyle = ThemeTokens.SPLASH_GLOW;
    String splashTitle = "";
    String splashSubtitle = "";
    boolean showSplashDemoTile = false;
    String splashMedia = "";
    String splashMediaScaleType = ThemeTokens.SCALE_FIT;
    String splashPluginDex = "";
    String splashPluginClass = "";
    String splashPluginSha256 = "";

    ThemeTokensBuilder(String id) {
        this.id = id;
    }

    ThemeTokensBuilder(ThemeTokens src) {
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

    public ThemeTokensBuilder name(String v) { this.name = v; return this; }
    public ThemeTokensBuilder description(String v) { this.description = v; return this; }
    public ThemeTokensBuilder source(String v) { this.source = v; return this; }
    public ThemeTokensBuilder extendsId(String v) { this.extendsId = v; return this; }
    public ThemeTokensBuilder bg(int v, int mid, int deep) { this.bg = v; this.bgMid = mid; this.bgDeep = deep; return this; }
    public ThemeTokensBuilder surfaces(int surface, int raised) { this.surface = surface; this.raised = raised; return this; }
    public ThemeTokensBuilder textColors(int ink, int inkDim, int muted) {
        this.ink = ink; this.inkDim = inkDim; this.muted = muted; return this;
    }
    public ThemeTokensBuilder accents(int accent, int ring, int onText, int onFill, int onEdge) {
        this.accent = accent; this.ring = ring; this.onText = onText; this.onFill = onFill; this.onEdge = onEdge;
        return this;
    }
    public ThemeTokensBuilder chrome(int railStart, int railEnd, int scrim, int cardGradientEnd) {
        this.railStart = railStart; this.railEnd = railEnd; this.scrim = scrim;
        this.cardGradientEnd = cardGradientEnd;
        return this;
    }
    public ThemeTokensBuilder brand(int start, int end, int heart) {
        this.brandStart = start; this.brandEnd = end; this.badgeHeart = heart; return this;
    }
    public ThemeTokensBuilder radii(float card, float hero, float panel) {
        this.cardRadiusDp = card; this.heroRadiusDp = hero; this.panelRadiusDp = panel; return this;
    }
    public ThemeTokensBuilder focusScale(float v) { this.focusScale = v; return this; }
    public ThemeTokensBuilder cardColumns(int v) { this.cardColumns = v; return this; }
    public ThemeTokensBuilder backdrop(String style, boolean showHearts, float intensity, float wmAlpha) {
        this.backdropStyle = style; this.showHearts = showHearts;
        this.ribbonIntensity = intensity; this.watermarkAlpha = wmAlpha;
        return this;
    }
    public ThemeTokensBuilder branding(
            String headerTitle, String appsTitle, String settingsTitle, String watermarkText, String badgeIcon) {
        this.headerTitle = headerTitle;
        this.appsTitle = appsTitle;
        this.settingsTitle = settingsTitle;
        this.watermarkText = watermarkText;
        this.brandBadgeIcon = badgeIcon;
        return this;
    }
    public ThemeTokensBuilder splash(
            boolean enabled, String style, String title, String subtitle, boolean showDemoTile) {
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
