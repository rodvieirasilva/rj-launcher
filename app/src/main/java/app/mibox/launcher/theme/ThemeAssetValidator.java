package app.mibox.launcher.theme;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure-JVM path, magic-header, size, MIME, and canonical-directory guards for {@link ThemeAssetStore}.
 */
final class ThemeAssetValidator {

    private static final int MAX_THEME_FILE_BYTES = 64 * 1024;
    private static final Pattern SAFE_REL_PATH =
            Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}(?:/[A-Za-z0-9][A-Za-z0-9._-]{0,63}){0,2}$");
    private static final Pattern SAFE_DIR_PATH =
            Pattern.compile("^[A-Za-z0-9_-]{1,64}(?:/[A-Za-z0-9_-]{1,64}){0,2}$");

    private ThemeAssetValidator() {}

    static boolean isSafeRelPath(String raw) {
        return raw != null && SAFE_REL_PATH.matcher(raw).matches() && !raw.contains("..") && !raw.contains("//");
    }

    static boolean isValidDirPath(String relDir) {
        if (relDir == null) return true;
        String trimmed = normalizeRelDir(relDir);
        if (trimmed.isEmpty()) return true;
        return SAFE_DIR_PATH.matcher(trimmed).matches() && !trimmed.contains("..") && !trimmed.contains("//");
    }

    static String normalizeRelDir(String relDir) {
        if (relDir == null) return "";
        String t = relDir.trim();
        while (t.startsWith("/")) t = t.substring(1);
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        return t;
    }

    static boolean isValidMediaPath(String relPath) {
        if (relPath == null) return false;
        String trimmed = relPath.trim();
        if (!isSafeRelPath(trimmed)) return false;
        String lower = trimmed.toLowerCase(Locale.US);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".webp") || lower.endsWith(".gif");
    }

    static boolean isValidPluginPath(String relPath) {
        if (relPath == null) return false;
        String trimmed = relPath.trim();
        if (!isSafeRelPath(trimmed)) return false;
        String lower = trimmed.toLowerCase(Locale.US);
        return lower.endsWith(".dex") || lower.endsWith(".jar");
    }

    static boolean isValidThemeJsonPath(String relPath) {
        if (relPath == null) return false;
        String trimmed = relPath.trim();
        return isSafeRelPath(trimmed) && trimmed.toLowerCase(Locale.US).endsWith(".json");
    }

    static boolean isValidThemeFilePath(String relPath) {
        return isValidMediaPath(relPath) || isValidPluginPath(relPath) || isValidThemeJsonPath(relPath);
    }

    static String detectContentType(String relPath) {
        if (relPath == null) return "application/octet-stream";
        String lower = relPath.toLowerCase(Locale.US);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }

    static void validatePayload(
            String clean, byte[] bytes, boolean isMedia, boolean isPlugin, int maxAssetBytes, int maxPluginBytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("File body is empty");
        }
        if (isMedia) {
            if (bytes.length < 12) throw new IllegalArgumentException("Media asset body is too small");
            if (bytes.length > maxAssetBytes) {
                throw new IllegalArgumentException("Media asset exceeds max size (" + maxAssetBytes + " bytes)");
            }
            if (!hasValidImageOrGifHeader(bytes)) {
                throw new IllegalArgumentException("Uploaded bytes do not match PNG, JPEG, GIF, or WebP magic header");
            }
        } else if (isPlugin) {
            if (bytes.length < 8) throw new IllegalArgumentException("Plugin binary is too small");
            if (bytes.length > maxPluginBytes) {
                throw new IllegalArgumentException("Plugin binary exceeds max size (" + maxPluginBytes + " bytes)");
            }
            if (!hasValidDexOrJarHeader(bytes, clean)) {
                throw new IllegalArgumentException("Uploaded bytes do not match DEX (dex\\n) or JAR (PK) magic header");
            }
        } else {
            if (bytes.length > MAX_THEME_FILE_BYTES) {
                throw new IllegalArgumentException("JSON file exceeds max size (" + MAX_THEME_FILE_BYTES + " bytes)");
            }
            try {
                new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            } catch (JSONException e) {
                throw new IllegalArgumentException("Invalid JSON file: " + e.getMessage());
            }
        }
    }

    static boolean isInsideDirectory(File baseDir, File candidate) {
        try {
            String baseCanon = baseDir.getCanonicalPath();
            String candCanon = candidate.getCanonicalPath();
            return candCanon.equals(baseCanon) || candCanon.startsWith(baseCanon + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    static String sha256Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "";
        }
    }

    private static boolean hasValidImageOrGifHeader(byte[] b) {
        if (b.length < 12) return false;
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return true;
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return true;
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return true;
        }
        return b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static boolean hasValidDexOrJarHeader(byte[] b, String relPath) {
        if (b.length < 4) return false;
        String lower = relPath.toLowerCase(Locale.US);
        if (lower.endsWith(".dex")) return b[0] == 'd' && b[1] == 'e' && b[2] == 'x' && b[3] == '\n';
        if (lower.endsWith(".jar")) return b[0] == 'P' && b[1] == 'K' && b[2] == 0x03 && b[3] == 0x04;
        return false;
    }
}
