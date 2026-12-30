package app.mibox.launcher;

import java.util.List;
import java.util.Locale;

/**
 * Default featured pin presets and dynamic pin matching helpers.
 * Runtime pins are stored in {@link app.mibox.launcher.config.LauncherConfig}
 * and can be customized live via REST API, MCP, or TV remote long-press.
 */
public final class Pins {

    public static final class Pin {
        public final String label;
        public final String monogram;
        public final int tint;
        public final String[] packages;
        public final String[] labelEquals;
        public final String[] labelContains;

        public Pin(String label, String monogram, int tint,
                   String[] packages, String[] labelEquals, String[] labelContains) {
            this.label = label;
            this.monogram = monogram;
            this.tint = tint;
            this.packages = packages;
            this.labelEquals = labelEquals;
            this.labelContains = labelContains;
        }
    }

    public static final Pin[] ALL = {
            new Pin("Stremio", "S", 0xFF1B1035,
                    new String[]{"com.stremio.one"},
                    new String[]{"Stremio"},
                    new String[]{}),
            new Pin("SmartTube", "ST", 0xFF2B1517,
                    new String[]{"org.smarttube.stable", "org.smarttube.beta"},
                    new String[]{"SmartTube"},
                    new String[]{}),
            new Pin("Tiviate", "TV", 0xFF10243A,
                    new String[]{"app.tiviate"},
                    new String[]{"Tiviate"},
                    new String[]{}),
    };

    public static Pin presetForPackage(String packageName) {
        if (packageName == null) return null;
        for (Pin pin : ALL) {
            for (String p : pin.packages) {
                if (p.equals(packageName)) return pin;
            }
        }
        return null;
    }

    public static Pin forPackage(String packageName) {
        Pin preset = presetForPackage(packageName);
        if (preset != null) return preset;
        String tail = packageName != null && packageName.contains(".")
                ? packageName.substring(packageName.lastIndexOf('.') + 1)
                : (packageName != null ? packageName : "App");
        String label = tail.isEmpty() ? "App"
                : Character.toUpperCase(tail.charAt(0)) + tail.substring(1);
        String mono = label.length() >= 2
                ? label.substring(0, 2).toUpperCase(Locale.US)
                : label.toUpperCase(Locale.US);
        return new Pin(label, mono, 0xFF14223D,
                new String[]{packageName != null ? packageName : ""},
                new String[]{},
                new String[]{});
    }

    public static AppEntry match(Pin pin, List<AppEntry> all) {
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
            String needle = l.toLowerCase(Locale.US);
            for (AppEntry e : all) {
                if (e.label.toLowerCase(Locale.US).contains(needle)) return e;
            }
        }
        return null;
    }

    private Pins() {}
}
