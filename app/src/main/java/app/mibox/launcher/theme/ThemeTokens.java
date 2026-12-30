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

    public static String formatColorHex(int argb) {
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha == 0xFF) {
            return String.format(Locale.US, "#%06X", argb & 0x00FFFFFF);
        }
        return String.format(Locale.US, "#%08X", argb);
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

    /** Applies a partial JSON token patch (colors / layout / backdrop) onto this theme without mutating it. */
    public ThemeTokens withOverrides(JSONObject patch) {
        if (patch == null || patch.length() == 0) {
            return this;
        }
        Builder b = this.toBuilder();
        applyTokenSections(b, patch);
        return b.build();
    }

    /** Parses a full or inheriting theme JSON definition against an existing base theme. */
    public static ThemeTokens fromJson(String fallbackId, JSONObject json, ThemeTokens base, String source) {
        if (json == null) {
            throw new IllegalArgumentException("Theme JSON object is required");
        }
        String resolvedId = json.optString("id", fallbackId != null ? fallbackId : "").trim().toLowerCase(Locale.US);
        if (!isValidId(resolvedId)) {
            throw new IllegalArgumentException("Invalid theme id (expected lowercase slug): " + resolvedId);
        }
        ThemeTokens parent = base != null ? base : BuiltInThemes.NAVY;
        Builder b = parent.toBuilder();
        b.id = resolvedId;
        b.source = source != null ? source : SOURCE_FOLDER;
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

    private static void applyTokenSections(Builder b, JSONObject json) {
        JSONObject colors = json.optJSONObject("colors");
        if (colors != null) {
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

        JSONObject layout = json.optJSONObject("layout");
        if (layout != null) {
            if (layout.has("cardRadiusDp")) b.cardRadiusDp = (float) layout.optDouble("cardRadiusDp", b.cardRadiusDp);
            if (layout.has("heroRadiusDp")) b.heroRadiusDp = (float) layout.optDouble("heroRadiusDp", b.heroRadiusDp);
            if (layout.has("panelRadiusDp")) {
                b.panelRadiusDp = (float) layout.optDouble("panelRadiusDp", b.panelRadiusDp);
            }
            if (layout.has("focusScale")) b.focusScale = (float) layout.optDouble("focusScale", b.focusScale);
            if (layout.has("cardColumns")) b.cardColumns = layout.optInt("cardColumns", b.cardColumns);
        }

        JSONObject backdrop = json.optJSONObject("backdrop");
        if (backdrop != null) {
            if (backdrop.has("style")) {
                String st = backdrop.optString("style", "").trim().toLowerCase(Locale.US);
                if (!isValidBackdropStyle(st)) {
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
        }
    }

    public JSONObject toSummaryJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("description", description);
        o.put("source", source);
        if (!extendsId.isEmpty()) o.put("extends", extendsId);
        o.put("accent", formatColorHex(accent));
        o.put("ring", formatColorHex(ring));
        o.put("bg", formatColorHex(bg));
        o.put("backdropStyle", backdropStyle);
        return o;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("description", description);
        o.put("source", source);
        if (!extendsId.isEmpty()) o.put("extends", extendsId);

        JSONObject colors = new JSONObject();
        colors.put("bg", formatColorHex(bg));
        colors.put("bgMid", formatColorHex(bgMid));
        colors.put("bgDeep", formatColorHex(bgDeep));
        colors.put("surface", formatColorHex(surface));
        colors.put("raised", formatColorHex(raised));
        colors.put("hair", formatColorHex(hair));
        colors.put("ink", formatColorHex(ink));
        colors.put("inkDim", formatColorHex(inkDim));
        colors.put("muted", formatColorHex(muted));
        colors.put("accent", formatColorHex(accent));
        colors.put("ring", formatColorHex(ring));
        colors.put("onText", formatColorHex(onText));
        colors.put("onFill", formatColorHex(onFill));
        colors.put("onEdge", formatColorHex(onEdge));
        colors.put("glass", formatColorHex(glass));
        colors.put("railStart", formatColorHex(railStart));
        colors.put("railEnd", formatColorHex(railEnd));
        colors.put("scrim", formatColorHex(scrim));
        colors.put("cardGradientEnd", formatColorHex(cardGradientEnd));
        colors.put("brandStart", formatColorHex(brandStart));
        colors.put("brandEnd", formatColorHex(brandEnd));
        colors.put("badgeHeart", formatColorHex(badgeHeart));
        o.put("colors", colors);

        JSONObject layout = new JSONObject();
        layout.put("cardRadiusDp", cardRadiusDp);
        layout.put("heroRadiusDp", heroRadiusDp);
        layout.put("panelRadiusDp", panelRadiusDp);
        layout.put("focusScale", focusScale);
        layout.put("cardColumns", cardColumns);
        o.put("layout", layout);

        JSONObject backdrop = new JSONObject();
        backdrop.put("style", backdropStyle);
        backdrop.put("showHearts", showHearts);
        backdrop.put("ribbonIntensity", ribbonIntensity);
        backdrop.put("watermarkAlpha", watermarkAlpha);
        o.put("backdrop", backdrop);
        return o;
    }

    private static String normalizeBackdropStyle(String raw) {
        if (raw == null) return BACKDROP_RIBBON;
        String lower = raw.trim().toLowerCase(Locale.US);
        return isValidBackdropStyle(lower) ? lower : BACKDROP_RIBBON;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    public static final class Builder {
        private String id;
        private String name = "";
        private String description = "";
        private String source = SOURCE_BUILTIN;
        private String extendsId = "";

        private int bg = 0xFF080F21;
        private int bgMid = 0xFF0A142B;
        private int bgDeep = 0xFF0C1836;
        private int surface = 0xFF0A142B;
        private int raised = 0xFF101D3B;
        private int hair = 0x17FFFFFF;
        private int ink = 0xFFF5F7FA;
        private int inkDim = 0xFFC4C9D2;
        private int muted = 0xFF8B93A1;
        private int accent = 0xFF7AA2F7;
        private int ring = 0xFF7DCFFF;
        private int onText = 0xFFCFE3FF;
        private int onFill = 0x2E7AA2F7;
        private int onEdge = 0x807DCFFF;
        private int glass = 0x1AFFFFFF;
        private int railStart = 0xEB050A15;
        private int railEnd = 0x99050A15;
        private int scrim = 0xB8040812;
        private int cardGradientEnd = 0xD9050A15;
        private int brandStart = 0xFF9BC6FF;
        private int brandEnd = 0xFF3D5FA8;
        private int badgeHeart = 0xFFFFFFFF;

        private float cardRadiusDp = 12f;
        private float heroRadiusDp = 16f;
        private float panelRadiusDp = 18f;
        private float focusScale = 1.06f;
        private int cardColumns = 6;

        private String backdropStyle = BACKDROP_RIBBON;
        private boolean showHearts = true;
        private float ribbonIntensity = 1.0f;
        private float watermarkAlpha = 0.095f;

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

        public ThemeTokens build() {
            return new ThemeTokens(this);
        }
    }
}
