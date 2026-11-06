package app.mibox.launcher;

import java.util.List;

/**
 * The fixed tiles of the Featured row, in order. All other apps live in the Apps section of the rail.
 *
 * To change a tile, edit the arrays below. Matching order: exact package name, then exact label,
 * then label substring. Find package names on the box with:
 *   adb shell pm list packages | grep -i -E "youtube|thmanyah"
 */
final class Pins {

    static final class Pin {
        final String label;
        final String monogram;
        final int tint;
        final String[] packages;
        final String[] labelEquals;
        final String[] labelContains;

        Pin(String label, String monogram, int tint,
            String[] packages, String[] labelEquals, String[] labelContains) {
            this.label = label;
            this.monogram = monogram;
            this.tint = tint;
            this.packages = packages;
            this.labelEquals = labelEquals;
            this.labelContains = labelContains;
        }
    }

    static final Pin[] ALL = {
        new Pin("YouTube", "YT", 0xFF2B1517,
            new String[]{"com.google.android.youtube.tv"},
            new String[]{"YouTube"},
            new String[]{}),
        // Package names taken from public Play Store listings; verify on your box.
        new Pin("ثمانية", "ث", 0xFF2A2112,
            new String[]{"com.thmanyah.shasha.tv", "com.thmanyah.shasha"},
            new String[]{"ثمانية", "Thmanyah"},
            new String[]{}),
        new Pin("YouTube Music", "YM", 0xFF1A1F2E,
            new String[]{"com.google.android.youtube.tvmusic"},
            new String[]{"YouTube Music"},
            new String[]{}),
        new Pin("SHAHID", "SH", 0xFF0F2A24,
            new String[]{"net.mbc.shahidTV"},
            new String[]{"SHAHID", "Shahid"},
            new String[]{}),
        new Pin("Netflix", "N", 0xFF2B1517,
            new String[]{"com.netflix.ninja"},
            new String[]{"Netflix"},
            new String[]{}),
    };

    static AppEntry match(Pin pin, List<AppEntry> all) {
        for (String p : pin.packages) {
            for (AppEntry e : all) {
                if (e.pkg.equals(p)) return e;
            }
        }
        for (String l : pin.labelEquals) {
            for (AppEntry e : all) {
                if (e.label.equalsIgnoreCase(l)) return e;
            }
        }
        for (String l : pin.labelContains) {
            String needle = l.toLowerCase();
            for (AppEntry e : all) {
                if (e.label.toLowerCase().contains(needle)) return e;
            }
        }
        return null;
    }

    private Pins() {}
}
