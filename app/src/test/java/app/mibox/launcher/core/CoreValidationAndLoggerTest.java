package app.mibox.launcher.core;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CoreValidationAndLoggerTest {

    @After
    public void tearDown() {
        AppLogger.clearMdc();
        AppLogger.setLevel(AppLogger.Level.INFO);
        AppLogger.setSink(null);
        AppLogger.setRecordSink(null);
        AppLogger.setResource(ObservabilityResource.defaults());
    }

    @Test
    public void urlValidatorAcceptsLanAndHttpsApkUrls() {
        UrlValidator.Result lan = UrlValidator.validateApkUrl("http://192.168.15.188:8080/apks/stremio.apk");
        assertTrue(lan.valid);
        assertEquals("http://192.168.15.188:8080/apks/stremio.apk", lan.normalizedUrl);

        UrlValidator.Result https = UrlValidator.validateApkUrl("https://github.com/org/repo/releases/download/v1/app.apk");
        assertTrue(https.valid);
    }

    @Test
    public void urlValidatorRejectsUnsafeSchemesSsrfAndTraversal() throws Exception {
        assertFalse(UrlValidator.validateApkUrl("").valid);
        assertFalse(UrlValidator.validateApkUrl("file:///etc/passwd").valid);
        assertFalse(UrlValidator.validateApkUrl("javascript:alert(1)").valid);
        assertFalse(UrlValidator.validateApkUrl("http://user:pass@192.168.15.188/app.apk").valid);
        assertFalse(UrlValidator.validateApkUrl("http://169.254.169.254/latest/meta-data").valid);
        assertFalse(UrlValidator.validateApkUrl("http://metadata.google.internal/computeMetadata").valid);
        assertFalse(UrlValidator.validateApkUrl("http://127.0.0.1:8788/app.apk").valid);
        assertFalse(UrlValidator.validateApkUrl("http://localhost/app.apk").valid);
        assertFalse(UrlValidator.validateApkUrl("http://192.168.15.188/apks/../secret.apk").valid);
        assertFalse(UrlValidator.validateApkUrl("http://192.168.15.188/%2e%2e/secret.apk").valid);
        assertFalse(UrlValidator.validateApkUrl("http://192.168.15.188/a\nb.apk").valid);
        assertFalse(UrlValidator.validateApkUrl("http://2130706433/app.apk").valid);
        assertFalse(UrlValidator.validateApkUrl("http://[::ffff:127.0.0.1]/app.apk").valid);
        assertTrue(UrlValidator.isBlockedResolvedAddress(java.net.InetAddress.getByName("127.0.0.1"), false));
        assertFalse(UrlValidator.isBlockedResolvedAddress(java.net.InetAddress.getByName("127.0.0.1"), true));

        assertTrue(UrlValidator.validateApkUrl("http://127.0.0.1:9999/test.apk", true).valid);
    }

    @Test
    public void validatesPackageNamesAndSha256() {
        assertTrue(UrlValidator.isValidPackageName("com.stremio.one"));
        assertTrue(UrlValidator.isValidPackageName("org.smarttube.stable"));
        assertFalse(UrlValidator.isValidPackageName("singleword"));
        assertFalse(UrlValidator.isValidPackageName("com.bad;rm -rf /"));
        assertFalse(UrlValidator.isValidPackageName(null));

        assertTrue(UrlValidator.isValidSha256(
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"));
        assertFalse(UrlValidator.isValidSha256("short"));
        assertFalse(UrlValidator.isValidSha256("zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"));
    }

    @Test
    public void loggerRedactsSecretsAndTracksMdc() throws Exception {
        final List<String> captured = new ArrayList<>();
        AppLogger.setLevel(AppLogger.Level.DEBUG);
        AppLogger.setSink((level, tag, line, error) -> captured.add(line));

        AppLogger.putMdc(AppLogger.MDC_REQUEST_ID, "req-42");
        AppLogger.putMdc(AppLogger.MDC_ROUTE, "/api/v1/ui/config");
        assertEquals("req-42", AppLogger.snapshotMdc().get(AppLogger.MDC_REQUEST_ID));

        AppLogger.info("Test", "auth=Bearer supersecret123 password=my-pass Basic dXNlcjpwYXNz");
        AppLogger.debug("Test", "debug trace");
        AppLogger.warn("Test", "warning");
        AppLogger.error("Test", "boom", new RuntimeException("fail"));

        assertEquals(4, captured.size());
        String first = captured.get(0);
        JSONObject rec = new JSONObject(first);
        assertEquals("info", rec.getString("level"));
        assertEquals("Test", rec.getString("logger"));
        assertEquals("req-42", rec.getString("request_id"));
        assertEquals("/api/v1/ui/config", rec.getString("endpoint"));
        assertEquals("rj-super-launcher", rec.getString("service"));
        assertEquals("homelab", rec.getString("env"));
        assertEquals("mibox4", rec.getString("host"));
        assertTrue(rec.getString("timestamp").endsWith("Z"));
        assertTrue(rec.has("version"));
        assertTrue(rec.has("git_sha"));
        assertTrue(rec.has("release_datetime"));
        String msg = rec.getString("message");
        assertTrue(msg.contains("Bearer [REDACTED]"));
        assertTrue(msg.contains("Basic [REDACTED]"));
        assertTrue(msg.contains("password=[REDACTED]"));
        assertFalse(first.contains("supersecret123"));
        assertFalse(first.contains("my-pass"));

        JSONObject err = new JSONObject(captured.get(3));
        assertEquals("error", err.getString("level"));
        JSONObject ex = err.getJSONObject("exception");
        assertEquals("java.lang.RuntimeException", ex.getString("type"));
        assertEquals("fail", ex.getString("message"));
        assertTrue(ex.getString("stacktrace").contains("RuntimeException"));

        AppLogger.setLevel(AppLogger.Level.SILENT);
        AppLogger.error("Test", "should be dropped", null);
        assertEquals(4, captured.size());

        AppLogger.clearMdc();
        assertTrue(AppLogger.snapshotMdc().isEmpty());
        assertEquals(AppLogger.Level.WARN, AppLogger.Level.parse("warn", AppLogger.Level.INFO));
        assertEquals(AppLogger.Level.INFO, AppLogger.Level.parse("bogus", AppLogger.Level.INFO));
    }

    @Test
    public void buildMetadataFormatsUrlsAndJson() throws Exception {
        BuildMetadata meta = new BuildMetadata(
                "2.0.0", 2, "abc1234", "2026-12-30T12:00:00Z", "https://github.com/rodvieirasilva/rj-launcher");
        assertEquals("https://github.com/rodvieirasilva/rj-launcher/commit/abc1234", meta.releaseUrl());
        assertEquals("v2.0.0 (abc1234) • 2026-12-30T12:00:00Z", meta.compactLabel());
        JSONObject j = meta.toJson();
        assertEquals("2.0.0", j.getString("version"));
        assertEquals(2, j.getInt("versionCode"));

        BuildMetadata tagMeta = new BuildMetadata("2.0.0", 2, "unknown", "2026-12-30T12:00:00Z",
                "https://github.com/rodvieirasilva/rj-launcher/");
        assertEquals("https://github.com/rodvieirasilva/rj-launcher/releases/tag/v2.0.0", tagMeta.releaseUrl());
    }
}
