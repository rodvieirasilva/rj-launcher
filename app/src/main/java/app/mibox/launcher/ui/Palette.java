package app.mibox.launcher.ui;

import app.mibox.launcher.config.LauncherConfig;

/** Semantic color tokens for RJ Super Launcher themes (RJ Navy, Midnight Slate, Aurora Teal). */
public final class Palette {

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

    private Palette(
            String name,
            int bg,
            int bgMid,
            int bgDeep,
            int surface,
            int raised,
            int accent,
            int ring,
            int onText,
            int onFill,
            int onEdge) {
        this.name = name;
        this.bg = bg;
        this.bgMid = bgMid;
        this.bgDeep = bgDeep;
        this.surface = surface;
        this.raised = raised;
        this.hair = 0x17FFFFFF;
        this.ink = 0xFFF5F7FA;
        this.inkDim = 0xFFC4C9D2;
        this.muted = 0xFF8B93A1;
        this.accent = accent;
        this.ring = ring;
        this.onText = onText;
        this.onFill = onFill;
        this.onEdge = onEdge;
        this.glass = 0x1AFFFFFF;
    }

    public static final Palette NAVY = new Palette(
            LauncherConfig.THEME_NAVY,
            0xFF080F21, 0xFF0A142B, 0xFF0C1836,
            0xFF0A142B, 0xFF101D3B,
            0xFF7AA2F7, 0xFF7DCFFF,
            0xFFCFE3FF, 0x2E7AA2F7, 0x807DCFFF);

    public static final Palette MIDNIGHT = new Palette(
            LauncherConfig.THEME_MIDNIGHT,
            0xFF0B0E14, 0xFF111622, 0xFF161D2C,
            0xFF131824, 0xFF1B2233,
            0xFF9D7CD8, 0xFFBB9AF7,
            0xFFE2D4FF, 0x2E9D7CD8, 0x80BB9AF7);

    public static final Palette AURORA = new Palette(
            LauncherConfig.THEME_AURORA,
            0xFF06161B, 0xFF092028, 0xFF0C2A35,
            0xFF0B222A, 0xFF12323D,
            0xFF2AC3DE, 0xFF73DACA,
            0xFFC8F7EE, 0x2E2AC3DE, 0x8073DACA);

    public static Palette forTheme(String theme) {
        if (LauncherConfig.THEME_MIDNIGHT.equals(theme)) return MIDNIGHT;
        if (LauncherConfig.THEME_AURORA.equals(theme)) return AURORA;
        return NAVY;
    }
}
