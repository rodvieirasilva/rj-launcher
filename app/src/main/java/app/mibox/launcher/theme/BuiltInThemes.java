package app.mibox.launcher.theme;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Curated built-in Design System themes tuned for 1080p living-room TVs.
 * Only the RJ Navy theme carries the signature R♥J branding and romantic heart splash;
 * every other theme uses its own clean titles, badge icon, and themed splash screen.
 */
public final class BuiltInThemes {

    public static final ThemeTokens NAVY = ThemeTokens.builder("navy")
            .name("RJ Navy")
            .description("Signature deep cobalt navy with luminous sky-blue ribbon, R♥J branding and heart splash")
            .bg(0xFF080F21, 0xFF0A142B, 0xFF0C1836)
            .surfaces(0xFF0A142B, 0xFF101D3B)
            .accents(0xFF7AA2F7, 0xFF7DCFFF, 0xFFCFE3FF, 0x2E7AA2F7, 0x807DCFFF)
            .chrome(0xEB050A15, 0x99050A15, 0xB8040812, 0xD9050A15)
            .brand(0xFF9BC6FF, 0xFF3D5FA8, 0xFFFFFFFF)
            .backdrop(ThemeTokens.BACKDROP_RIBBON, true, 1.0f, 0.095f)
            .branding("R♥J", "All apps", "RJ Super Launcher Settings", "R♥J", ThemeTokens.BADGE_HEART)
            .splash(true, ThemeTokens.SPLASH_HEARTS, "R♥J", "", true)
            .build();

    public static final ThemeTokens MIDNIGHT = ThemeTokens.builder("midnight")
            .name("Midnight Slate")
            .description("Obsidian slate with lavender-violet glow and clean cinema focus")
            .bg(0xFF0B0E14, 0xFF111622, 0xFF161D2C)
            .surfaces(0xFF131824, 0xFF1B2233)
            .accents(0xFF9D7CD8, 0xFFBB9AF7, 0xFFE2D4FF, 0x2E9D7CD8, 0x80BB9AF7)
            .chrome(0xEB080A10, 0x99080A10, 0xC407090F, 0xD9080A10)
            .brand(0xFFD0BCFF, 0xFF5B3F9E, 0xFFFFFFFF)
            .backdrop(ThemeTokens.BACKDROP_RIBBON, false, 0.85f, 0.0f)
            .branding("Midnight", "All apps", "Launcher Settings", "", ThemeTokens.BADGE_HOME)
            .splash(true, ThemeTokens.SPLASH_GLOW, "Midnight", "Android TV", false)
            .build();

    public static final ThemeTokens AURORA = ThemeTokens.builder("aurora")
            .name("Aurora Teal")
            .description("Deep arctic teal with luminous cyan-mint aurora wave")
            .bg(0xFF06161B, 0xFF092028, 0xFF0C2A35)
            .surfaces(0xFF0B222A, 0xFF12323D)
            .accents(0xFF2AC3DE, 0xFF73DACA, 0xFFC8F7EE, 0x2E2AC3DE, 0x8073DACA)
            .chrome(0xEB041014, 0x99041014, 0xB8030D11, 0xD9041014)
            .brand(0xFF73DACA, 0xFF196E82, 0xFFFFFFFF)
            .backdrop(ThemeTokens.BACKDROP_AURORA, false, 1.05f, 0.0f)
            .branding("Aurora", "All apps", "Launcher Settings", "", ThemeTokens.BADGE_HOME)
            .splash(true, ThemeTokens.SPLASH_GLOW, "Aurora", "", false)
            .build();

    public static final ThemeTokens TOKYO_NIGHT = ThemeTokens.builder("tokyo-night")
            .name("Tokyo Night")
            .description("Tokyo Night Storm palette with electric blue and magenta highlights")
            .bg(0xFF1A1B26, 0xFF1F2335, 0xFF24283B)
            .surfaces(0xFF1F2335, 0xFF292E42)
            .textColors(0xFFC0CAF5, 0xFFA9B1D6, 0xFF737AA2)
            .accents(0xFF7AA2F7, 0xFFBB9AF7, 0xFFE0E8FF, 0x337AA2F7, 0x88BB9AF7)
            .chrome(0xEB15161E, 0x9915161E, 0xC012131A, 0xDE15161E)
            .brand(0xFF7DCFFF, 0xFF7AA2F7, 0xFFFFFFFF)
            .radii(14f, 18f, 20f)
            .backdrop(ThemeTokens.BACKDROP_AURORA, false, 0.95f, 0.0f)
            .branding("Tokyo Night", "Apps", "Launcher Settings", "", ThemeTokens.BADGE_GRID)
            .splash(true, ThemeTokens.SPLASH_GLOW, "Tokyo Night", "", false)
            .build();

    public static final ThemeTokens CATPPUCCIN = ThemeTokens.builder("catppuccin")
            .name("Catppuccin Mocha")
            .description("Soothing Catppuccin Mocha pastels with sapphire and mauve accents")
            .bg(0xFF1E1E2E, 0xFF181825, 0xFF11111B)
            .surfaces(0xFF24273A, 0xFF313244)
            .textColors(0xFFCDD6F4, 0xFFBAC2DE, 0xFF9399B2)
            .accents(0xFFCBA6F7, 0xFF89B4FA, 0xFFF5E0DC, 0x33CBA6F7, 0x8889B4FA)
            .chrome(0xEB11111B, 0x9911111B, 0xC211111B, 0xDE11111B)
            .brand(0xFFF5C2E7, 0xFF89B4FA, 0xFF1E1E2E)
            .radii(16f, 20f, 22f)
            .backdrop(ThemeTokens.BACKDROP_RIBBON, false, 0.85f, 0.0f)
            .branding("Mocha", "All apps", "Launcher Settings", "", ThemeTokens.BADGE_HOME)
            .splash(true, ThemeTokens.SPLASH_MINIMAL, "Mocha", "", false)
            .build();

    public static final ThemeTokens EMERALD = ThemeTokens.builder("emerald")
            .name("Emerald Forest")
            .description("Deep pine dark mode with crisp emerald and mint focus rings")
            .bg(0xFF061510, 0xFF092018, 0xFF0C2A20)
            .surfaces(0xFF0B221A, 0xFF123227)
            .accents(0xFF10B981, 0xFF6EE7B7, 0xFFD1FAE5, 0x2E10B981, 0x806EE7B7)
            .chrome(0xEB040E0B, 0x99040E0B, 0xBD030B08, 0xD9040E0B)
            .brand(0xFF6EE7B7, 0xFF047857, 0xFFFFFFFF)
            .backdrop(ThemeTokens.BACKDROP_AURORA, false, 0.9f, 0.0f)
            .branding("Emerald", "All apps", "Launcher Settings", "", ThemeTokens.BADGE_HOME)
            .splash(true, ThemeTokens.SPLASH_GLOW, "Emerald", "", false)
            .build();

    public static final ThemeTokens CRIMSON = ThemeTokens.builder("crimson")
            .name("Crimson Velvet")
            .description("Warm velvet charcoal with rose-crimson ribbon accents")
            .bg(0xFF160A10, 0xFF1F0E17, 0xFF28121E)
            .surfaces(0xFF201019, 0xFF2E1724)
            .accents(0xFFF43F5E, 0xFFFB7185, 0xFFFFE4E6, 0x33F43F5E, 0x88FB7185)
            .chrome(0xEB10070B, 0x9910070B, 0xC40E060A, 0xDE10070B)
            .brand(0xFFFDA4AF, 0xFFBE123C, 0xFFFFFFFF)
            .backdrop(ThemeTokens.BACKDROP_RIBBON, false, 1.0f, 0.0f)
            .branding("Crimson", "All apps", "Launcher Settings", "", ThemeTokens.BADGE_HOME)
            .splash(true, ThemeTokens.SPLASH_GLOW, "Crimson", "", false)
            .build();

    public static final ThemeTokens OLED = ThemeTokens.builder("oled")
            .name("Pure OLED")
            .description("True black zero-glow OLED surface with high-contrast ice focus ring and zero splash")
            .bg(0xFF000000, 0xFF030508, 0xFF05080F)
            .surfaces(0xFF0A0C10, 0xFF141820)
            .accents(0xFF60A5FA, 0xFFE2E8F0, 0xFFFFFFFF, 0x26FFFFFF, 0x99E2E8F0)
            .chrome(0xF2000000, 0xB8000000, 0xD4000000, 0xE6000000)
            .brand(0xFFE2E8F0, 0xFF3B82F6, 0xFF000000)
            .radii(10f, 14f, 16f)
            .backdrop(ThemeTokens.BACKDROP_MINIMAL, false, 0.35f, 0.0f)
            .branding("TV", "Apps", "Settings", "", ThemeTokens.BADGE_NONE)
            .splash(false, ThemeTokens.SPLASH_NONE, "", "", false)
            .build();

    private static final Map<String, ThemeTokens> ALL_MAP;

    static {
        Map<String, ThemeTokens> m = new LinkedHashMap<>();
        for (ThemeTokens t : new ThemeTokens[]{
                NAVY, MIDNIGHT, AURORA, TOKYO_NIGHT, CATPPUCCIN, EMERALD, CRIMSON, OLED}) {
            m.put(t.id, t);
        }
        ALL_MAP = Collections.unmodifiableMap(m);
    }

    private BuiltInThemes() {}

    public static Map<String, ThemeTokens> all() {
        return ALL_MAP;
    }

    public static ThemeTokens byId(String id) {
        if (id == null) return null;
        return ALL_MAP.get(id.trim());
    }
}
