package app.mibox.launcher.domain;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;

/**
 * Hexagonal port abstracting Android platform operations so REST and MCP layers stay 100% JVM-testable.
 */
public interface LauncherController {

    final class ActionResult {
        public final boolean ok;
        public final int httpStatus;
        public final String message;
        public final String detail;

        public ActionResult(boolean ok, int httpStatus, String message, String detail) {
            this.ok = ok;
            this.httpStatus = httpStatus;
            this.message = message;
            this.detail = detail != null ? detail : "";
        }

        public static ActionResult ok(String message) {
            return new ActionResult(true, 200, message, "");
        }

        public static ActionResult accepted(String message, String detail) {
            return new ActionResult(true, 202, message, detail);
        }

        public static ActionResult error(int httpStatus, String message) {
            return new ActionResult(false, httpStatus, message, "");
        }
    }

    List<AppSummary> listApps();

    ActionResult launchApp(String packageName, String activityName);

    ActionResult installApk(String url, String expectedSha256);

    ActionResult uninstallApp(String packageName);

    ActionResult showNotification(String title, String message, int durationMs);

    ActionResult returnHome();

    DeviceSnapshot getDeviceSnapshot();

    PermissionStatus getPermissionStatus();

    TelemetryStatus getTelemetryStatus();

    TelemetryStatus pushTelemetryNow();

    UpdateStatus getUpdateStatus();

    UpdateStatus checkForUpdate();

    ActionResult installUpdate(boolean force);

    JSONObject getManagedAppUpdates() throws JSONException;

    JSONObject checkManagedAppUpdates(String packageName) throws JSONException;

    ActionResult installManagedAppUpdate(String packageName, boolean force);

    JSONObject getThemesCatalog() throws JSONException;

    JSONObject getCurrentTheme() throws JSONException;

    JSONObject getThemeSchema() throws JSONException;

    ThemeTokens getTheme(String id);

    ThemeTokens saveCustomTheme(String id, JSONObject definition, boolean activate) throws IOException;

    boolean deleteCustomTheme(String id) throws IOException;

    int reloadThemes();

    JSONObject listThemeAssets(String relDir) throws JSONException;

    ThemeRegistry.AssetFile readThemeAsset(String relPath) throws IOException;

    boolean isThemeAssetDir(String relDir);

    JSONObject saveThemeAsset(String relPath, byte[] bytes, boolean allowLocalDexPlugins)
            throws IOException, JSONException;

    boolean deleteThemeAsset(String relPath) throws IOException;

    String getActiveScreen();

    default String getFocusedControl() { return ""; }

    String readAssetText(String assetPath);
}
