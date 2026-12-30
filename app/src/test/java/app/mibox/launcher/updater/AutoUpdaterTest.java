package app.mibox.launcher.updater;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.config.ManagedAppSpec;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.UpdateStatus;
import fi.iki.elonen.NanoHTTPD;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AutoUpdaterTest {

    private static final String SAMPLE_SHA =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    public void semVerParsesAndComparesVersionsProperly() {
        assertTrue(SemVer.isNewer("v2.1.0", "2.0.0"));
        assertTrue(SemVer.isNewer("2.10.0", "2.2.0"));
        assertTrue(SemVer.isNewer("2.0.0", "2.0.0-rc.1"));
        assertTrue(SemVer.isNewer("2.0.0-beta.2", "2.0.0-beta.1"));
        assertFalse(SemVer.isNewer("v2.0.0", "2.0.0"));
        assertFalse(SemVer.isNewer("1.9.9", "2.0.0"));
        assertFalse(SemVer.isNewer("invalid", "2.0.0"));

        SemVer parsed = SemVer.parse("V3.4.5+build.42");
        assertNotNull(parsed);
        assertEquals("3.4.5", parsed.normalized());
        assertNull(SemVer.parse(""));
        assertNull(SemVer.parse("not-a-ver"));
        assertNull(SemVer.parse("-1.0.0"));
    }

    @Test
    public void githubReleaseParserExtractsAssetsChecksumsAndValidatesSlugs() throws Exception {
        assertTrue(GitHubReleaseParser.isValidRepoSlug("rodvieirasilva/rj-launcher"));
        assertFalse(GitHubReleaseParser.isValidRepoSlug("invalid"));
        assertFalse(GitHubReleaseParser.isValidRepoSlug("owner/../evil"));
        assertFalse(GitHubReleaseParser.isValidRepoSlug("https://github.com/a/b"));

        JSONObject rel = new JSONObject()
                .put("tag_name", "v2.2.0")
                .put("draft", false)
                .put("prerelease", false)
                .put("html_url", "https://github.com/rodvieirasilva/rj-launcher/releases/tag/v2.2.0")
                .put("body", "Added auto-update support")
                .put("assets", new JSONArray()
                        .put(new JSONObject()
                                .put("name", "rj-super-launcher.apk")
                                .put("size", 1500000L)
                                .put("browser_download_url", "https://github.com/rodvieirasilva/rj-launcher/releases/download/v2.2.0/rj-super-launcher.apk"))
                        .put(new JSONObject()
                                .put("name", "rj-super-launcher.apk.sha256")
                                .put("size", 88L)
                                .put("browser_download_url", "https://github.com/rodvieirasilva/rj-launcher/releases/download/v2.2.0/rj-super-launcher.apk.sha256")));

        GitHubReleaseParser.ReleaseInfo info = GitHubReleaseParser.parseRelease(rel);
        assertEquals("v2.2.0", info.tagName);
        assertEquals("2.2.0", info.version);
        assertEquals("rj-super-launcher.apk", info.apkName);
        assertEquals(1500000L, info.apkSizeBytes);
        assertTrue(info.sha256AssetUrl.endsWith(".sha256"));

        assertEquals(SAMPLE_SHA, GitHubReleaseParser.parseSha256Text(SAMPLE_SHA + "  rj-super-launcher.apk\n"));
        assertEquals(SAMPLE_SHA, GitHubReleaseParser.parseSha256Text("# comment\n" + SAMPLE_SHA.toUpperCase()));
        assertEquals("", GitHubReleaseParser.parseSha256Text("not-a-checksum"));
    }

    @Test
    public void updateCheckerFetchesReleaseAndChecksumOverHttpWithRedirects() throws Exception {
        final AtomicReference<String> baseRef = new AtomicReference<>("");
        NanoHTTPD mockGh = new NanoHTTPD("127.0.0.1", 0) {
            @Override
            public Response serve(IHTTPSession session) {
                String path = session.getUri();
                String base = baseRef.get();
                if (path.endsWith("/releases/latest")) {
                    try {
                        JSONObject rel = new JSONObject()
                                .put("tag_name", "v2.1.0")
                                .put("draft", false)
                                .put("prerelease", false)
                                .put("html_url", "https://github.com/rodvieirasilva/rj-launcher/releases/tag/v2.1.0")
                                .put("body", "Auto-update release")
                                .put("assets", new JSONArray()
                                        .put(new JSONObject()
                                                .put("name", "rj-super-launcher.apk")
                                                .put("size", 1540000L)
                                                .put("browser_download_url", base + "/dl/rj-super-launcher.apk"))
                                        .put(new JSONObject()
                                                .put("name", "rj-super-launcher.apk.sha256")
                                                .put("size", 90L)
                                                .put("browser_download_url", base + "/dl/rj-super-launcher.apk.sha256")));
                        return newFixedLengthResponse(Response.Status.OK, "application/json", rel.toString());
                    } catch (JSONException e) {
                        return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", e.getMessage());
                    }
                }
                if ("/dl/rj-super-launcher.apk.sha256".equals(path)) {
                    Response r = newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "");
                    r.addHeader("Location", base + "/cdn/sha256");
                    return r;
                }
                if ("/cdn/sha256".equals(path)) {
                    return newFixedLengthResponse(Response.Status.OK, "text/plain",
                            SAMPLE_SHA + "  rj-super-launcher.apk\n");
                }
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "missing");
            }
        };
        mockGh.start(3000, true);
        try {
            String base = "http://127.0.0.1:" + mockGh.getListeningPort();
            baseRef.set(base);

            UpdateChecker checker = new UpdateChecker(base, "RJSuperLauncher/2.0.0", true);
            UpdateStatus status = checker.check("rodvieirasilva/rj-launcher", "2.0.0", true, false);
            assertTrue(status.lastError, status.lastError.isEmpty());
            assertTrue(status.updateAvailable);
            assertEquals("2.1.0", status.latestVersion);
            assertEquals("v2.1.0", status.tagName);
            assertEquals(SAMPLE_SHA, status.sha256);
            assertEquals(base + "/dl/rj-super-launcher.apk", status.apkUrl);
            assertTrue(status.toJson().getBoolean("updateAvailable"));

            // When already on 2.1.0, updateAvailable is false
            UpdateStatus same = checker.check("rodvieirasilva/rj-launcher", "2.1.0", true, false);
            assertFalse(same.updateAvailable);

            // Invalid repo slug fails fast without network
            UpdateStatus badSlug = checker.check("bad slug", "2.0.0", true, false);
            assertFalse(badSlug.lastError.isEmpty());

            // Non-loopback checker rejects HTTP base URL
            UpdateChecker strict = new UpdateChecker("http://example.com", "RJSuperLauncher/2.0.0", false);
            UpdateStatus httpBlocked = strict.check("rodvieirasilva/rj-launcher", "2.0.0", true, false);
            assertTrue(httpBlocked.lastError.contains("HTTPS"));
        } finally {
            mockGh.stop();
        }
    }

    @Test
    public void autoUpdateManagerCoordinatesCheckNotifyAndInstallSafely() {
        LauncherConfig cfg = LauncherConfig.builder()
                .autoUpdateEnabled(true)
                .autoUpdateAutoInstall(false)
                .autoUpdateRepo("rodvieirasilva/rj-launcher")
                .build();

        UpdateStatus newerStatus = new UpdateStatus(
                true, false, "rodvieirasilva/rj-launcher", "2.0.0", "2.1.0", "v2.1.0",
                true, "https://github.com/rodvieirasilva/rj-launcher/releases/download/v2.1.0/rj-super-launcher.apk",
                SAMPLE_SHA, 1500000L, "https://github.com/rodvieirasilva/rj-launcher/releases/tag/v2.1.0",
                "Release notes", System.currentTimeMillis(), false, "");

        AtomicInteger notifyCount = new AtomicInteger();
        AtomicInteger installCount = new AtomicInteger();
        AtomicBoolean foreground = new AtomicBoolean(true);
        AtomicReference<Runnable> pendingOnDone = new AtomicReference<>();

        AutoUpdateManager mgr = new AutoUpdateManager(
                cfg,
                "2.0.0",
                (repo, cur, en, auto) -> newerStatus,
                (url, sha, onDone) -> {
                    installCount.incrementAndGet();
                    pendingOnDone.set(onDone);
                },
                new AutoUpdateManager.Listener() {
                    @Override
                    public void onUpdateAvailable(UpdateStatus status) {
                        notifyCount.incrementAndGet();
                    }

                    @Override
                    public boolean isForeground() {
                        return foreground.get();
                    }
                });

        // First check notifies once; second check for same version does not spam
        assertTrue(mgr.checkNow().updateAvailable);
        assertEquals(1, notifyCount.get());
        mgr.checkNow();
        assertEquals(1, notifyCount.get());

        // Trigger install: accepted, prevents duplicate concurrent install, resets on completion
        LauncherController.ActionResult r1 = mgr.installLatest(false);
        assertTrue(r1.ok);
        assertEquals(202, r1.httpStatus);
        assertEquals(1, installCount.get());
        assertTrue(mgr.getStatus().installing);

        LauncherController.ActionResult r2 = mgr.installLatest(false);
        assertEquals(202, r2.httpStatus);
        assertEquals(1, installCount.get());

        pendingOnDone.get().run();
        assertFalse(mgr.getStatus().installing);

        // Enabling autoInstall triggers automatic install when foregrounded
        mgr.updateConfig(cfg.toBuilder().autoUpdateAutoInstall(true).build());
        mgr.checkNow();
        assertEquals(2, installCount.get());

        mgr.stop();
    }

    @Test
    public void managedAppsUpdaterChecksAndInstallsConfiguredGitHubApps() throws Exception {
        ManagedAppSpec rjFiles = new ManagedAppSpec(
                "app.rjfiles", "rodvieirasilva/rj-files", "rj-files.apk", "SHA256SUMS.txt", true, false);
        LauncherConfig cfg = LauncherConfig.builder()
                .managedApps(java.util.Collections.singletonList(rjFiles))
                .build();

        // Multi-file SHA256SUMS.txt + multi-APK asset selection
        JSONObject rel = new JSONObject()
                .put("tag_name", "v1.3.0")
                .put("html_url", "https://github.com/rodvieirasilva/rj-files/releases/tag/v1.3.0")
                .put("assets", new JSONArray()
                        .put(new JSONObject().put("name", "other-arm64.apk")
                                .put("browser_download_url", "https://github.com/x/y/other-arm64.apk"))
                        .put(new JSONObject().put("name", "rj-files.apk")
                                .put("browser_download_url", "https://github.com/rodvieirasilva/rj-files/releases/download/v1.3.0/rj-files.apk"))
                        .put(new JSONObject().put("name", "SHA256SUMS.txt")
                                .put("browser_download_url", "https://github.com/rodvieirasilva/rj-files/releases/download/v1.3.0/SHA256SUMS.txt")));
        GitHubReleaseParser.ReleaseInfo parsed = GitHubReleaseParser.parseRelease(rel, "rj-files.apk", "SHA256SUMS.txt");
        assertEquals("rj-files.apk", parsed.apkName);
        assertTrue(parsed.sha256AssetUrl.endsWith("SHA256SUMS.txt"));
        assertEquals(SAMPLE_SHA, GitHubReleaseParser.parseSha256ForFile(
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa  other.apk\n"
                        + SAMPLE_SHA + "  rj-files.apk\n",
                "rj-files.apk"));

        AtomicInteger installs = new AtomicInteger();
        AtomicInteger notifies = new AtomicInteger();
        ManagedAppsUpdater updater = new ManagedAppsUpdater(
                cfg,
                pkg -> "1.2.0",
                (repo, cur, en, auto, pat, sum) -> new UpdateStatus(
                        en, auto, repo, cur, "1.3.0", "v1.3.0", true,
                        "https://github.com/rodvieirasilva/rj-files/releases/download/v1.3.0/rj-files.apk",
                        SAMPLE_SHA, 1200000L, "https://github.com/rodvieirasilva/rj-files/releases/tag/v1.3.0",
                        "", System.currentTimeMillis(), false, ""),
                (url, sha, onDone) -> {
                    installs.incrementAndGet();
                    onDone.run();
                },
                new ManagedAppsUpdater.Listener() {
                    @Override
                    public void onAppUpdateAvailable(String packageName, UpdateStatus status) {
                        notifies.incrementAndGet();
                    }

                    @Override
                    public boolean isForeground() {
                        return true;
                    }
                });

        JSONObject snap = updater.checkNow("");
        assertEquals(1, snap.getInt("count"));
        assertEquals(1, snap.getInt("updatesAvailable"));
        assertEquals(1, notifies.get());

        LauncherController.ActionResult res = updater.installUpdate("app.rjfiles", false);
        assertTrue(res.ok);
        assertEquals(202, res.httpStatus);
        assertEquals(1, installs.get());
        updater.stop();
    }
}
