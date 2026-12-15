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
        new Pin("Stremio", "S", 0xFF1B1035,
            new String[]{"com.stremio.one"},
            new String[]{"Stremio"},
            new String[]{}),
        new Pin("Tiviate", "TV", 0xFF10243A,
            new String[]{"app.tiviate"},
            new String[]{"Tiviate"},
            new String[]{}),
        new Pin("VLC", "V", 0xFF2A1A0F,
            new String[]{"org.videolan.vlc"},
            new String[]{"VLC"},
            new String[]{}),
        new Pin("LocalSend", "LS", 0xFF1C2A1E,
            new String[]{"org.localsend.localsend_app"},
            new String[]{"LocalSend"},
            new String[]{}),
        new Pin("Downloader", "DL", 0xFF241018,
            new String[]{"com.esaba.downloader"},
            new String[]{"Downloader"},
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
