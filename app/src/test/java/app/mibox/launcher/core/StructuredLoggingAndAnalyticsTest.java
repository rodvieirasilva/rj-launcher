package app.mibox.launcher.core;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.mibox.launcher.config.LauncherConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class StructuredLoggingAndAnalyticsTest {

    @After
    public void tearDown() {
        AppLogger.clearMdc();
        AppLogger.setLevel(AppLogger.Level.INFO);
        AppLogger.setSink(null);
        AppLogger.setRecordSink(null);
        AppLogger.setResource(ObservabilityResource.defaults());
    }

    @Test
    public void loggerProducesFullJsonRecordAndNeverCrashesOnBadSinks() throws Exception {
        AppLogger.setResource(new ObservabilityResource(
                "rj-super-launcher", "homelab", "mibox4-living",
                "2.1.0", "abc1234", "2027-01-01T00:00:00Z"));
        AppLogger.setLevel(AppLogger.Level.DEBUG);

        final List<JSONObject> records = new ArrayList<>();
        final List<String> lines = new ArrayList<>();
        AppLogger.setRecordSink((level, tag, record, line, error) -> records.add(record));
        AppLogger.setSink((level, tag, line, error) -> lines.add(line));

        AppLogger.putMdc(AppLogger.MDC_REQUEST_ID, "req-1");
        AppLogger.putMdc(AppLogger.MDC_TRACE_ID, "0123456789abcdef0123456789abcdef");
        AppLogger.putMdc(AppLogger.MDC_SPAN_ID, "0123456789abcdef");
        AppLogger.putMdc(AppLogger.MDC_USER_ID, "anon-user");

        AppLogger.info("Unit", "line one\nline two");
        AppLogger.event("app.launch", "App launched", new JSONObject()
                .put("package_name", "com.stremio.one")
                .put("source", "ui")
                .put("success", true)
                .put("password", "never-print-me"));
        AppLogger.error("Unit", "boom", new IllegalArgumentException("bad Bearer tok123"));

        assertEquals(3, records.size());
        assertEquals(3, lines.size());
        for (String line : lines) {
            assertFalse("log line must not contain raw newlines", line.contains("\n"));
            assertNotNull(new JSONObject(line));
        }
        JSONObject info = records.get(0);
        assertEquals("info", info.getString("level"));
        assertEquals("rj-super-launcher", info.getString("service"));
        assertEquals("homelab", info.getString("env"));
        assertEquals("mibox4-living", info.getString("host"));
        assertEquals("2.1.0", info.getString("version"));
        assertEquals("abc1234", info.getString("git_sha"));
        assertEquals("2027-01-01T00:00:00Z", info.getString("release_datetime"));
        assertEquals("req-1", info.getString("request_id"));
        assertEquals("anon-user", info.getString("user_id"));
        assertEquals("Unit", info.getString("logger"));
        assertTrue(info.getString("message").contains("line one line two"));
        assertTrue(info.getString("timestamp").matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z"));

        JSONObject event = records.get(1);
        assertEquals("app.launch", event.getString("event"));
        assertEquals("com.stremio.one", event.getString("package_name"));
        assertEquals("ui", event.getString("source"));
        assertTrue(event.getBoolean("success"));
        assertTrue(event.getString("password").contains("[REDACTED]"));
        assertFalse(event.toString().contains("never-print-me"));

        JSONObject error = records.get(2);
        assertEquals("error", error.getString("level"));
        JSONObject ex = error.getJSONObject("exception");
        assertEquals("java.lang.IllegalArgumentException", ex.getString("type"));
        assertEquals("bad Bearer [REDACTED]", ex.getString("message"));
        assertTrue(ex.getString("stacktrace").contains("IllegalArgumentException"));
        assertFalse(error.toString().contains("tok123"));

        // A throwing sink must never propagate to the app
        AppLogger.setSink((level, tag, line, err) -> {
            throw new RuntimeException("sink exploded");
        });
        AppLogger.setRecordSink((level, tag, record, line, err) -> {
            throw new RuntimeException("record sink exploded");
        });
        AppLogger.info("Unit", "still safe");

        // Legacy formatLine helpers still render valid JSON
        assertNotNull(new JSONObject(AppLogger.formatLine(AppLogger.Level.INFO, "Unit", "hello")));
        assertNotNull(new JSONObject(AppLogger.formatLine(
                AppLogger.Level.ERROR, "Unit", "hello", new RuntimeException("x"))));
    }

    @Test
    public void analyticsEventsCoverThemeFavoritesSettingsAndAppLaunch() throws Exception {
        final List<String> lines = new ArrayList<>();
        AppLogger.setLevel(AppLogger.Level.INFO);
        AppLogger.setSink((level, tag, line, error) -> lines.add(line));

        LauncherConfig before = LauncherConfig.builder()
                .theme("navy")
                .pinnedPackages(Arrays.asList("com.a", "com.b"))
                .showClock(true)
                .build();
        LauncherConfig after = before.toBuilder()
                .theme("aurora")
                .pinnedPackages(Arrays.asList("com.a", "com.c"))
                .showClock(false)
                .build();

        assertEquals("pins,showClock,theme", AnalyticsEvents.changedKeys(before, after));
        assertEquals("", AnalyticsEvents.changedKeys(null, after));
        assertEquals("", AnalyticsEvents.changedKeys(before, null));

        AnalyticsEvents.trackConfigChange(before, after);
        AnalyticsEvents.trackConfigChange(null, after);

        AnalyticsEvents.trackAppLaunch("com.stremio.one", "api", true, 200);
        AnalyticsEvents.trackAppLaunch("com.bad.app", "api", false, 404);

        List<JSONObject> records = new ArrayList<>();
        for (String line : lines) records.add(new JSONObject(line));
        List<String> events = new ArrayList<>();
        for (JSONObject rec : records) {
            events.add(rec.optString("event"));
        }
        assertEquals(Arrays.asList("theme.change", "favorite.pin", "favorite.unpin", "settings.change",
                "app.launch", "app.launch"), events);

        JSONObject theme = records.get(0);
        assertEquals("aurora", theme.getString("theme"));
        assertEquals("navy", theme.getString("previous_theme"));
        assertEquals(AnalyticsEvents.sessionId(), theme.getString("session_id"));

        JSONObject pin = records.get(1);
        assertEquals("com.c", pin.getString("package_name"));
        assertEquals(2, pin.getInt("total_pins"));

        JSONObject unpin = records.get(2);
        assertEquals("com.b", unpin.getString("package_name"));

        JSONObject settings = records.get(3);
        assertEquals("pins,showClock,theme", settings.getString("changed_keys"));
        assertFalse(settings.toString().contains("com.a"));

        JSONObject launchOk = records.get(4);
        assertEquals("com.stremio.one", launchOk.getString("package_name"));
        assertEquals("api", launchOk.getString("source"));
        assertTrue(launchOk.getBoolean("success"));
        assertEquals(200, launchOk.getInt("http_status"));

        JSONObject launchFail = records.get(5);
        assertFalse(launchFail.getBoolean("success"));
        assertEquals(404, launchFail.getInt("http_status"));

        // Reorder-only pin change
        lines.clear();
        LauncherConfig reordered = after.toBuilder()
                .pinnedPackages(Arrays.asList("com.c", "com.a"))
                .build();
        AnalyticsEvents.trackConfigChange(after, reordered);
        JSONObject reorder = new JSONObject(lines.get(0));
        assertEquals("favorite.reorder", reorder.getString("event"));
        assertEquals(2, reorder.getInt("total_pins"));
    }

    @Test
    public void observabilityResourceNormalizesDefaults() {
        ObservabilityResource res = new ObservabilityResource(" ", null, "", "", null, " ");
        assertEquals(ObservabilityResource.DEFAULT_SERVICE, res.service);
        assertEquals(ObservabilityResource.DEFAULT_ENVIRONMENT, res.environment);
        assertEquals(ObservabilityResource.DEFAULT_HOST, res.hostName);
        assertEquals(ObservabilityResource.DEFAULT_VERSION, res.version);
        assertEquals(ObservabilityResource.DEFAULT_GIT_SHA, res.gitSha);
        assertEquals(ObservabilityResource.DEFAULT_RELEASE_DATETIME, res.releaseDatetime);
        assertEquals("rj-super-launcher", ObservabilityResource.defaults().service);
    }
}
