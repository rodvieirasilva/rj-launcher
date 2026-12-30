package app.mibox.launcher.domain;

import java.util.List;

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

    TelemetryStatus getTelemetryStatus();

    TelemetryStatus pushTelemetryNow();

    String getActiveScreen();

    String readAssetText(String assetPath);
}
