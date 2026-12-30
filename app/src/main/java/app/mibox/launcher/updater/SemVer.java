package app.mibox.launcher.updater;

/**
 * Pure-JVM Semantic Versioning parser and comparator (supports optional leading 'v',
 * numeric major.minor.patch, pre-release precedence, and ignored +build metadata).
 */
public final class SemVer implements Comparable<SemVer> {

    public final int major;
    public final int minor;
    public final int patch;
    public final String preRelease;

    private SemVer(int major, int minor, int patch, String preRelease) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.preRelease = preRelease != null ? preRelease : "";
    }

    public static SemVer parse(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        if (s.charAt(0) == 'v' || s.charAt(0) == 'V') {
            s = s.substring(1);
        }
        int plus = s.indexOf('+');
        if (plus >= 0) {
            s = s.substring(0, plus);
        }
        String pre = "";
        int dash = s.indexOf('-');
        if (dash >= 0) {
            pre = s.substring(dash + 1);
            s = s.substring(0, dash);
        }
        String[] parts = s.split("\\.");
        if (parts.length < 2 || parts.length > 3) {
            return null;
        }
        try {
            int maj = Integer.parseInt(parts[0]);
            int min = Integer.parseInt(parts[1]);
            int pat = parts.length == 3 ? Integer.parseInt(parts[2]) : 0;
            if (maj < 0 || min < 0 || pat < 0) return null;
            return new SemVer(maj, min, pat, pre);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static boolean isNewer(String candidateVersion, String currentVersion) {
        SemVer cand = parse(candidateVersion);
        SemVer cur = parse(currentVersion);
        return cand != null && cur != null && cand.compareTo(cur) > 0;
    }

    public String normalized() {
        String base = major + "." + minor + "." + patch;
        return preRelease.isEmpty() ? base : base + "-" + preRelease;
    }

    @Override
    public int compareTo(SemVer o) {
        if (this.major != o.major) return Integer.compare(this.major, o.major);
        if (this.minor != o.minor) return Integer.compare(this.minor, o.minor);
        if (this.patch != o.patch) return Integer.compare(this.patch, o.patch);
        boolean thisPre = !this.preRelease.isEmpty();
        boolean otherPre = !o.preRelease.isEmpty();
        if (!thisPre && !otherPre) return 0;
        if (!thisPre) return 1;  // 2.0.0 > 2.0.0-rc1
        if (!otherPre) return -1;
        return comparePreRelease(this.preRelease, o.preRelease);
    }

    private static int comparePreRelease(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int len = Math.min(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int cmp = compareSegment(pa[i], pb[i]);
            if (cmp != 0) return cmp;
        }
        return Integer.compare(pa.length, pb.length);
    }

    private static int compareSegment(String a, String b) {
        boolean aNum = isDigits(a);
        boolean bNum = isDigits(b);
        if (aNum && bNum) {
            try {
                return Long.compare(Long.parseLong(a), Long.parseLong(b));
            } catch (NumberFormatException ignored) {
                return a.compareTo(b);
            }
        }
        if (aNum) return -1;
        if (bNum) return 1;
        return a.compareTo(b);
    }

    private static boolean isDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return true;
    }
}
