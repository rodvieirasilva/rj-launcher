package app.mibox.launcher.server;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.List;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.PermissionStatus;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.installer.ApkDownloader;
import app.mibox.launcher.theme.BuiltInThemes;
import app.mibox.launcher.theme.ThemeTokens;
import fi.iki.elonen.NanoHTTPD;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class EmbeddedHttpServerAndDownloaderE2ETest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private EmbeddedHttpServer server;

    @After
    public void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    public void embeddedHttpServerServesRealTcpRequestsAndMcp() throws Exception {
        LauncherState state = new LauncherState(LauncherConfig.builder().build(), null);
        BuildMetadata meta = new BuildMetadata("2.0.0", 2, "abc1234", "2026-12-30T10:00:00Z", "https://example.com");
        ApiRouter router = new ApiRouter(state, stubController(), meta, new ServerMetrics(), "2026-12-30T10:00:00Z");

        server = new EmbeddedHttpServer("127.0.0.1", 0, router);
        server.start();
        assertTrue(server.isRunning());
        int port = server.getBoundPort();

        String healthBody = httpGet("http://127.0.0.1:" + port + "/healthz?check=1");
        assertEquals("ok", new JSONObject(healthBody).getString("status"));

        String mcpResp = httpPost("http://127.0.0.1:" + port + "/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
        assertEquals(McpHandler.PROTOCOL_VERSION,
                new JSONObject(mcpResp).getJSONObject("result").getString("protocolVersion"));

        server.stop();
        assertFalse(server.isRunning());
    }

    @Test
    public void apkDownloaderVerifiesZipHeaderAndSha256AndCleansUpFailures() throws Exception {
        byte[] fakeApk = new byte[]{'P', 'K', 0x03, 0x04, 0x14, 0x00, 0x08, 0x00, 0x01, 0x02};
        String expectedSha = sha256Hex(fakeApk);

        NanoHTTPD fileServer = new NanoHTTPD("127.0.0.1", 0) {
            @Override
            public Response serve(IHTTPSession session) {
                byte[] payload = session.getUri().contains("html")
                        ? "<html>not an apk</html>".getBytes(StandardCharsets.UTF_8)
                        : fakeApk;
                return newFixedLengthResponse(Response.Status.OK, "application/octet-stream",
                        new ByteArrayInputStream(payload), payload.length);
            }
        };
        fileServer.start(3000, true);
        try {
            int port = fileServer.getListeningPort();
            ApkDownloader downloader = new ApkDownloader(1024, true);

            // 1. Valid APK + matching SHA-256
            ApkDownloader.DownloadResult ok = downloader.download(
                    "http://127.0.0.1:" + port + "/valid.apk", expectedSha, tmp.getRoot());
            assertEquals(fakeApk.length, ok.sizeBytes);
            assertEquals(expectedSha, ok.sha256);
            assertTrue(ok.file.exists());
            assertTrue(ok.file.delete());

            // 2. SHA-256 mismatch cleans up temp file
            try {
                downloader.download("http://127.0.0.1:" + port + "/valid.apk",
                        "0000000000000000000000000000000000000000000000000000000000000000", tmp.getRoot());
                fail("Expected SHA-256 mismatch");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("SHA-256 mismatch"));
            }

            // 3. Non-ZIP payload rejected
            try {
                downloader.download("http://127.0.0.1:" + port + "/html.apk", "", tmp.getRoot());
                fail("Expected invalid ZIP error");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("not a valid APK"));
            }

            assertEquals(0, tmp.getRoot().listFiles().length);
        } finally {
            fileServer.stop();
        }
    }

    private static String httpGet(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        assertEquals(200, c.getResponseCode());
        return readAll(c.getInputStream());
    }

    private static String httpPost(String url, String json) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        c.setRequestProperty("Content-Type", "application/json");
        try (OutputStream os = c.getOutputStream()) {
            os.write(json.getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(200, c.getResponseCode());
        return readAll(c.getInputStream());
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String sha256Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static LauncherController stubController() {
        return new LauncherController() {
            @Override public List<AppSummary> listApps() { return Collections.emptyList(); }
            @Override public ActionResult launchApp(String p, String a) { return ActionResult.ok("ok"); }
            @Override public ActionResult installApk(String u, String s) { return ActionResult.accepted("ok", ""); }
            @Override public ActionResult uninstallApp(String p) { return ActionResult.accepted("ok", ""); }
            @Override public ActionResult showNotification(String t, String m, int d) { return ActionResult.ok("ok"); }
            @Override public ActionResult returnHome() { return ActionResult.ok("ok"); }
            @Override public DeviceSnapshot getDeviceSnapshot() { return DeviceSnapshot.builder().build(); }
            @Override public PermissionStatus getPermissionStatus() { return new PermissionStatus(Collections.emptyList()); }
            @Override public TelemetryStatus getTelemetryStatus() { return TelemetryStatus.idle(true, "", "mibox4", 60); }
            @Override public TelemetryStatus pushTelemetryNow() { return getTelemetryStatus(); }
            @Override public UpdateStatus getUpdateStatus() {
                return UpdateStatus.idle(true, false, "rodvieirasilva/rj-launcher", "2.0.0");
            }
            @Override public UpdateStatus checkForUpdate() { return getUpdateStatus(); }
            @Override public ActionResult installUpdate(boolean force) { return ActionResult.ok("up to date"); }
            @Override public JSONObject getManagedAppUpdates() { return new JSONObject(); }
            @Override public JSONObject checkManagedAppUpdates(String pkg) { return new JSONObject(); }
            @Override public ActionResult installManagedAppUpdate(String pkg, boolean force) { return ActionResult.ok("ok"); }
            @Override public JSONObject getThemesCatalog() { return new JSONObject(); }
            @Override public JSONObject getCurrentTheme() { return new JSONObject(); }
            @Override public JSONObject getThemeSchema() { return new JSONObject(); }
            @Override public ThemeTokens getTheme(String id) { return BuiltInThemes.byId(id); }
            @Override public ThemeTokens saveCustomTheme(String id, JSONObject def, boolean activate) {
                return BuiltInThemes.NAVY;
            }
            @Override public boolean deleteCustomTheme(String id) { return false; }
            @Override public int reloadThemes() { return 0; }
            @Override public JSONObject listThemeAssets(String relDir) { return new JSONObject(); }
            @Override public app.mibox.launcher.theme.ThemeRegistry.AssetFile readThemeAsset(String relPath) { return null; }
            @Override public boolean isThemeAssetDir(String relDir) { return false; }
            @Override public JSONObject saveThemeAsset(String relPath, byte[] bytes, boolean allow) { return new JSONObject(); }
            @Override public boolean deleteThemeAsset(String relPath) { return false; }
            @Override public String getActiveScreen() { return "home"; }
            @Override public String readAssetText(String path) { return "{}"; }
        };
    }
}
