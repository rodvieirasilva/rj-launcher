package app.mibox.launcher.ui;

import app.mibox.launcher.theme.BuiltInThemes;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * UI-layer design-token facade backed by {@link ThemeTokens}.
 */
public final class Palette {

    public final ThemeTokens tokens;
    public final String name;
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

    public final float cardRadiusDp;
    public final float heroRadiusDp;
    public final float panelRadiusDp;
    public final float focusScale;
    public final int cardColumns;
    public final String backdropStyle;
    public final boolean showHearts;
    public final float ribbonIntensity;
    public final float watermarkAlpha;
    public final String backdropImage;
    public final float backdropImageOpacity;
    public final String backdropImageScaleType;

    public final String headerTitle;
    public final String appsTitle;
    public final String settingsTitle;
    public final String watermarkText;
    public final String brandBadgeIcon;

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

    public static final Palette NAVY = new Palette(BuiltInThemes.NAVY);

    private Palette(ThemeTokens t) {
        ThemeTokens src = t != null ? t : BuiltInThemes.NAVY;
        this.tokens = src;
        this.name = src.id;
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

    public static Palette fromTokens(ThemeTokens tokens) {
        return tokens != null ? new Palette(tokens) : NAVY;
    }

    public static Palette forTheme(String theme) {
        ThemeTokens t = BuiltInThemes.byId(theme);
        return t != null ? new Palette(t) : NAVY;
    }
}
