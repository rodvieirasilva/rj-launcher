package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.updater.AutoUpdateManager;
import app.mibox.launcher.updater.UpdateChecker;
import fi.iki.elonen.NanoHTTPD;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Full-stack end-to-end tests exercising real NanoHTTPD TCP sockets across:
 * - EmbeddedHttpServer + ApiRouter + auto-generated OpenAPI 3.1 + McpHandler + AuthGuard
 * - Full REST & MCP state mutations, auth, Origin/CSRF guards, RFC 9457 errors, and metrics
 * - Device-folder Theme Engine CRUD + live hot-reload over REST & MCP
 * - Two-server GitHub Releases auto-update flow (UpdateChecker + AutoUpdateManager + ApkDownloader)
 */
public class FullStackLauncherE2ETest {

    private static final String TOKEN = "e2e-lan-bearer-token";

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private EmbeddedHttpServer launcherServer;
    private AutoUpdateManager updateManager;
    private NanoHTTPD mockGitHubServer;

    @After
    public void tearDown() {
        if (updateManager != null) updateManager.stop();
        if (launcherServer != null) launcherServer.stop();
        if (mockGitHubServer != null) mockGitHubServer.stop();
    }

    @Test
    public void fullRestMcpThemesOpenApiSecurityAndTwoServerAutoUpdateE2E() throws Exception {
        final byte[] fakeApkBytes = new byte[]{
                'P', 'K', 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x08, 0x00,
                'R', 'J', '-', 'S', 'U', 'P', 'E', 'R', '-', '2', '.', '1'
        };
        final String expectedSha = sha256Hex(fakeApkBytes);
        final AtomicReference<String> ghBaseRef = new AtomicReference<>("");

        // Server A: Mock GitHub Releases API + CDN redirects powered by NanoHTTPD
        mockGitHubServer = new NanoHTTPD("127.0.0.1", 0) {
            @Override
            public Response serve(IHTTPSession session) {
                String path = session.getUri();
                String ghBase = ghBaseRef.get();
                if (path.endsWith("/releases/latest")) {
                    try {
                        JSONObject rel = new JSONObject()
                                .put("tag_name", "v2.1.0")
                                .put("draft", false)
                                .put("prerelease", false)
                                .put("html_url", "https://github.com/rodvieirasilva/rj-launcher/releases/tag/v2.1.0")
                                .put("body", "E2E release")
                                .put("assets", new JSONArray()
                                        .put(new JSONObject()
                                                .put("name", "rj-super-launcher.apk")
                                                .put("size", fakeApkBytes.length)
                                                .put("browser_download_url", ghBase + "/download/rj-super-launcher.apk"))
                                        .put(new JSONObject()
                                                .put("name", "rj-super-launcher.apk.sha256")
                                                .put("size", 88L)
                                                .put("browser_download_url", ghBase + "/download/rj-super-launcher.apk.sha256")));
                        return newFixedLengthResponse(Response.Status.OK, "application/json", rel.toString());
                    } catch (JSONException e) {
                        return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", e.getMessage());
                    }
                }
                if ("/download/rj-super-launcher.apk.sha256".equals(path)) {
                    Response r = newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "");
                    r.addHeader("Location", ghBase + "/cdn/sha256");
                    return r;
                }
                if ("/cdn/sha256".equals(path)) {
                    return newFixedLengthResponse(Response.Status.OK, "text/plain",
                            expectedSha + "  rj-super-launcher.apk\n");
                }
                if ("/download/rj-super-launcher.apk".equals(path)) {
                    Response r = newFixedLengthResponse(Response.Status.REDIRECT, "application/octet-stream", "");
                    r.addHeader("Location", ghBase + "/cdn/apk");
                    return r;
                }
                if ("/cdn/apk".equals(path)) {
                    return newFixedLengthResponse(Response.Status.OK, "application/vnd.android.package-archive",
                            new ByteArrayInputStream(fakeApkBytes), fakeApkBytes.length);
                }
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found");
            }
        };
        mockGitHubServer.start(3000, true);
        String ghBase = "http://127.0.0.1:" + mockGitHubServer.getListeningPort();
        ghBaseRef.set(ghBase);

        // Real pure-JVM state + ThemeRegistry (device folder) + AutoUpdateManager + ApkDownloader
        File themeDir = tmp.newFolder("device-themes");
        File apkCacheDir = tmp.newFolder("apk-cache");
        ThemeRegistry themeRegistry = new ThemeRegistry(Collections.singletonList(themeDir));
        AtomicInteger hotReloadCount = new AtomicInteger();
        themeRegistry.addListener(hotReloadCount::incrementAndGet);

        LauncherConfig initialCfg = LauncherConfig.builder()
                .apiToken(TOKEN)
                .otlpEndpoint("http://192.168.15.188/api/default/v1/metrics")
                .otlpUser("admin")
                .otlpPassword("secret-pass")
                .autoUpdateEnabled(true)
                .autoUpdateRepo("rodvieirasilva/rj-launcher")
                .build();
        AtomicReference<LauncherConfig> persisted = new AtomicReference<>(initialCfg);
        LauncherState state = new LauncherState(initialCfg, persisted::set);

        CountDownLatch downloadVerifiedLatch = new CountDownLatch(1);
        AtomicReference<ApkDownloader.DownloadResult> verifiedDownload = new AtomicReference<>();
        AtomicReference<String> lastToast = new AtomicReference<>("");
        AtomicInteger toastCount = new AtomicInteger();

        UpdateChecker checker = new UpdateChecker(ghBase, "RJSuperLauncher/2.0.0", true);
        ApkDownloader downloader = new ApkDownloader(1024 * 1024, true, false, "RJSuperLauncher/2.0.0");

        updateManager = new AutoUpdateManager(
                initialCfg,
                "2.0.0",
                checker::check,
                (apkUrl, sha256, onDone) -> {
                    Thread worker = new Thread(() -> {
                        try {
                            ApkDownloader.DownloadResult dl = downloader.download(apkUrl, sha256, apkCacheDir);
                            verifiedDownload.set(dl);
                            if (dl.file.exists()) {
                                //noinspection ResultOfMethodCallIgnored
                                dl.file.delete();
                            }
                            downloadVerifiedLatch.countDown();
                        } catch (IOException ignored) {
                            // assertion checks verifiedDownload
                        } finally {
                            onDone.run();
                        }
                    });
                    worker.setDaemon(true);
                    worker.start();
                },
                new AutoUpdateManager.Listener() {
                    @Override
                    public void onUpdateAvailable(UpdateStatus status) {
                        toastCount.incrementAndGet();
                        lastToast.set("Update " + status.tagName);
                    }

                    @Override
                    public boolean isForeground() {
                        return true;
                    }
                });

        LauncherController controller = new E2EController(state, themeRegistry, updateManager, lastToast);
        ServerMetrics metrics = new ServerMetrics();
        BuildMetadata build = new BuildMetadata(
                "2.0.0", 2, "abc1234", "2026-12-30T11:00:00Z", "https://github.com/rodvieirasilva/rj-launcher");
        ApiRouter router = new ApiRouter(state, controller, build, metrics, "2026-12-30T11:00:00Z");

        // Server B: Real NanoHTTPD EmbeddedHttpServer backed by live state::getConfig
        launcherServer = new EmbeddedHttpServer("127.0.0.1", 0, router, state::getConfig);
        launcherServer.start();
        int boundPort = launcherServer.getBoundPort();
        String base = "http://127.0.0.1:" + boundPort;

        // 1. Public endpoints + auto-generated OpenAPI 3.1 contract + X-Request-Id sanitization
        HttpResult health = request("GET", base + "/healthz", null, null, "e2e-req-1", null);
        assertEquals(200, health.status);
        assertEquals("e2e-req-1", health.requestId);
        assertEquals("ok", new JSONObject(health.body).getString("status"));

        HttpResult badReqId = request("GET", base + "/version", null, null, "bad id=injected", null);
        assertEquals(200, badReqId.status);
        assertNotEquals("bad id=injected", badReqId.requestId);

        HttpResult openApi = request("GET", base + "/openapi.json", null, null, null, null);
        assertEquals(200, openApi.status);
        JSONObject spec = new JSONObject(openApi.body);
        assertEquals("3.1.0", spec.getString("openapi"));
        assertTrue(spec.getJSONObject("paths").has("/api/v1/themes/{id}"));
        assertTrue(spec.getJSONObject("paths").has("/api/v1/themes/schema"));
        assertTrue(spec.getJSONObject("paths").has("/api/v1/themes/assets"));
        assertTrue(spec.getJSONObject("paths").has("/api/v1/themes/assets/{path}"));
        assertTrue(spec.getJSONObject("paths").has("/api/v1/apps/updates/check"));
        assertTrue(spec.getJSONObject("paths").has("/api/v1/update/install"));

        // 2. Auth, Origin, CORS simple-request Content-Type, chunked, oversized body, and RFC 9457 guards
        assertEquals(401, request("GET", base + "/api/v1/ui/state", null, null, null, null).status);
        assertEquals(403, rawHttpStatus(boundPort,
                "POST /api/v1/ui/home HTTP/1.1\r\n"
                        + "Host: 127.0.0.1\r\n"
                        + "Authorization: Bearer " + TOKEN + "\r\n"
                        + "Origin: https://evil-attacker.example\r\n"
                        + "Content-Type: application/json\r\n"
                        + "Content-Length: 2\r\n\r\n{}"));
        assertEquals(400, rawHttpStatus(boundPort,
                "POST /api/v1/ui/home HTTP/1.1\r\n"
                        + "Host: 127.0.0.1\r\n"
                        + "Authorization: Bearer " + TOKEN + "\r\n"
                        + "Transfer-Encoding: chunked\r\n\r\n0\r\n\r\n"));
        assertEquals(413, rawHttpStatus(boundPort,
                "POST /api/v1/ui/home HTTP/1.1\r\n"
                        + "Host: 127.0.0.1\r\n"
                        + "Content-Length: 9999999\r\n\r\n"));
        assertEquals(415, request("POST", base + "/api/v1/apps/launch",
                "{\"packageName\":\"com.stremio.one\"}", TOKEN, null, "text/plain").status);

        HttpResult badJson = request("PUT", base + "/api/v1/ui/config", "{not-json", TOKEN, null, "application/json");
        assertEquals(400, badJson.status);
        assertEquals("invalid_json", new JSONObject(badJson.body).getString("code"));

        // 3. Full REST state mutation + live operational config + OTLP credential exfiltration guard
        HttpResult cfgSchemaResp = request("GET", base + "/api/v1/ui/config/schema", null, TOKEN, null, null);
        assertEquals(200, cfgSchemaResp.status);
        assertTrue(new JSONObject(cfgSchemaResp.body).getJSONObject("fields").has("apkMaxBytes"));

        HttpResult cfgResp = request("PUT", base + "/api/v1/ui/config",
                "{\"theme\":\"tokyo-night\",\"apkMaxBytes\":209715200,\"apkReadTimeoutMs\":45000,"
                        + "\"httpMaxBodyBytes\":524288,\"otlpEndpoint\":\"https://other.homelab.local/metrics\"}",
                TOKEN, null, "application/json");
        assertEquals(200, cfgResp.status);
        assertEquals("tokyo-night", persisted.get().theme);
        assertEquals(209715200L, persisted.get().apkMaxBytes);
        assertEquals(524288, persisted.get().httpMaxBodyBytes);
        assertFalse(persisted.get().hasOtlpCredentials());

        // 4. Device-folder Theme Engine + Hot Reload E2E (drop file -> REST reload -> MCP set_theme -> upsert -> delete)
        File folderTheme = new File(themeDir, "living-room.json");
        try (FileOutputStream fos = new FileOutputStream(folderTheme)) {
            fos.write(("{\"id\":\"living-room\",\"name\":\"Living Room\",\"extends\":\"navy\","
                    + "\"colors\":{\"accent\":\"#FF8800\",\"ring\":\"#FFD166\"},"
                    + "\"backdrop\":{\"style\":\"aurora\",\"showHearts\":false}}")
                    .getBytes(StandardCharsets.UTF_8));
        }
        HttpResult reloadResp = request("POST", base + "/api/v1/themes/reload", "{}", TOKEN, null, "application/json");
        assertEquals(200, reloadResp.status);
        assertEquals(1, new JSONObject(reloadResp.body).getInt("reloadedCustomCount"));
        assertTrue(hotReloadCount.get() >= 1);

        HttpResult mcpSetTheme = request("POST", base + "/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"set_theme\",\"arguments\":{\"theme\":\"living-room\","
                        + "\"themeOverrides\":{\"layout\":{\"cardRadiusDp\":18}}}}}",
                TOKEN, null, "application/json");
        assertEquals(200, mcpSetTheme.status);
        assertFalse(new JSONObject(mcpSetTheme.body).getJSONObject("result").getBoolean("isError"));
        assertEquals("living-room", persisted.get().theme);

        HttpResult themesCat = request("GET", base + "/api/v1/themes", null, TOKEN, null, null);
        assertEquals(200, themesCat.status);
        JSONObject resolved = new JSONObject(themesCat.body).getJSONObject("resolved");
        assertEquals("#FF8800", resolved.getJSONObject("colors").getString("accent"));
        assertEquals(18.0, resolved.getJSONObject("layout").getDouble("cardRadiusDp"), 0.01);

        // 4b. Full HTTP file upload, download, folder listing & opt-in .dex plugin over real NanoHTTPD TCP socket
        byte[] fakePng = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };
        byte[] fakeGif = new byte[]{
                'G', 'I', 'F', '8', '9', 'a', 0x01, 0x00, 0x01, 0x00, 0x00, 0x00
        };
        byte[] fakeDex = new byte[]{'d', 'e', 'x', '\n', '0', '3', '5', 0, 1, 2, 3, 4};

        HttpResult upBg = requestBytes("PUT", base + "/api/v1/themes/assets/wallpapers/bg.png",
                fakePng, TOKEN, "image/png");
        assertEquals(200, upBg.status);
        HttpResult upGif = requestBytes("PUT", base + "/api/v1/themes/assets/splash/intro.gif",
                fakeGif, TOKEN, "image/gif");
        assertEquals(200, upGif.status);
        // .dex blocked with 403 while allowLocalDexPlugins is false
        assertEquals(403, requestBytes("PUT", base + "/api/v1/themes/assets/plugins/starfield.dex",
                fakeDex, TOKEN, "application/octet-stream").status);

        // Opt in over HTTP and upload .dex without USB/ADB
        assertEquals(200, request("PUT", base + "/api/v1/ui/config",
                "{\"allowLocalDexPlugins\":true}", TOKEN, null, "application/json").status);
        HttpResult upDex = requestBytes("PUT", base + "/api/v1/themes/assets/plugins/starfield.dex",
                fakeDex, TOKEN, "application/octet-stream");
        assertEquals(200, upDex.status);
        assertEquals(sha256Hex(fakeDex), new JSONObject(upDex.body).getString("sha256"));

        // Download raw bytes back from TV over HTTP
        byte[] downloadedPng = downloadRawBytes(base + "/api/v1/themes/assets/wallpapers/bg.png", TOKEN);
        assertEquals(fakePng.length, downloadedPng.length);
        assertEquals(sha256Hex(fakePng), sha256Hex(downloadedPng));

        // Browse root & subfolders over HTTP (?dir= and path)
        HttpResult assetsRoot = request("GET", base + "/api/v1/themes/assets", null, TOKEN, null, null);
        assertEquals(200, assetsRoot.status);
        assertTrue(new JSONObject(assetsRoot.body).getJSONArray("entries").length() >= 3);

        HttpResult wallpapersDir = request("GET", base + "/api/v1/themes/assets?dir=wallpapers", null, TOKEN, null, null);
        assertEquals(200, wallpapersDir.status);
        assertEquals(1, new JSONObject(wallpapersDir.body).getInt("count"));
        assertEquals("wallpapers/bg.png", new JSONObject(wallpapersDir.body)
                .getJSONArray("entries").getJSONObject(0).getString("path"));

        HttpResult pluginsDir = request("GET", base + "/api/v1/themes/assets/plugins", null, TOKEN, null, null);
        assertEquals(200, pluginsDir.status);
        assertEquals(1, new JSONObject(pluginsDir.body).getInt("count"));

        String patchPayload = "{\"backdrop\":{\"image\":\"wallpapers/bg.png\",\"imageOpacity\":0.4},"
                + "\"splash\":{\"style\":\"media\",\"media\":\"splash/intro.gif\"}}";
        assertEquals(200, rawHttpStatus(boundPort,
                "PATCH /api/v1/themes/current HTTP/1.1\r\n"
                        + "Host: 127.0.0.1\r\n"
                        + "Authorization: Bearer " + TOKEN + "\r\n"
                        + "Content-Type: application/json\r\n"
                        + "Content-Length: " + patchPayload.length() + "\r\n\r\n"
                        + patchPayload));
        HttpResult mediaPatch = request("POST", base + "/api/v1/themes/current/edit",
                patchPayload, TOKEN, null, "application/json");
        assertEquals(200, mediaPatch.status);
        JSONObject mediaResolved = new JSONObject(mediaPatch.body).getJSONObject("resolved");
        assertEquals("wallpapers/bg.png", mediaResolved.getJSONObject("backdrop").getString("image"));
        assertEquals("media", mediaResolved.getJSONObject("splash").getString("style"));
        assertEquals("splash/intro.gif", mediaResolved.getJSONObject("splash").getString("media"));

        HttpResult delBg = request("DELETE", base + "/api/v1/themes/assets/wallpapers/bg.png",
                null, TOKEN, null, null);
        assertEquals(200, delBg.status);

        // 5. Two-server Auto-Update E2E (REST check -> MCP resource read -> MCP install -> verified APK download)
        HttpResult checkResp = request("POST", base + "/api/v1/update/check", "{}", TOKEN, null, "application/json");
        assertEquals(200, checkResp.status);
        JSONObject checkJson = new JSONObject(checkResp.body);
        assertTrue(checkJson.getBoolean("updateAvailable"));
        assertEquals("v2.1.0", checkJson.getString("tagName"));
        assertEquals(expectedSha, checkJson.getString("sha256"));
        assertEquals(1, toastCount.get());

        HttpResult mcpInstall = request("POST", base + "/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":11,\"method\":\"tools/call\","
                        + "\"params\":{\"name\":\"install_update\",\"arguments\":{\"force\":false}}}",
                TOKEN, null, "application/json");
        assertEquals(200, mcpInstall.status);
        assertFalse(new JSONObject(mcpInstall.body).getJSONObject("result").getBoolean("isError"));

        assertTrue("APK download did not complete in time", downloadVerifiedLatch.await(5, TimeUnit.SECONDS));
        assertNotNull(verifiedDownload.get());
        assertEquals(expectedSha, verifiedDownload.get().sha256);
        assertEquals(fakeApkBytes.length, verifiedDownload.get().sizeBytes);
        assertEquals(0, apkCacheDir.listFiles().length);

        // 6. Prometheus & StatLite metrics exclude self-scrapes
        long beforeScrape = metrics.requestsTotal();
        HttpResult prom = request("GET", base + "/metrics", null, null, null, null);
        assertEquals(200, prom.status);
        assertTrue(prom.body.contains("rj_launcher_http_requests_total " + beforeScrape));
        HttpResult statlite = request("GET", base + "/statlite/metrics", null, null, null, null);
        assertEquals(200, statlite.status);
        assertEquals("statlite-metrics/v1", new JSONObject(statlite.body).getString("schema"));
        assertEquals(beforeScrape, metrics.requestsTotal());
    }

    private static final class HttpResult {
        final int status;
        final String body;
        final String requestId;

        HttpResult(int status, String body, String requestId) {
            this.status = status;
            this.body = body;
            this.requestId = requestId;
        }
    }

    private static int rawHttpStatus(int port, String rawRequest) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(3000);
            OutputStream out = socket.getOutputStream();
            out.write(rawRequest.getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            String resp = readAll(socket.getInputStream());
            String firstLine = resp.split("\r\n", 2)[0];
            String[] parts = firstLine.split(" ");
            return parts.length >= 2 ? Integer.parseInt(parts[1]) : -1;
        }
    }

    private static HttpResult request(
            String method,
            String url,
            String body,
            String token,
            String requestId,
            String contentType) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(3000);
        conn.setReadTimeout(3000);
        if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
        if (requestId != null) conn.setRequestProperty("X-Request-Id", requestId);
        if (contentType != null) conn.setRequestProperty("Content-Type", contentType);
        if (body != null) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
        }
        int code = conn.getResponseCode();
        InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String respBody = stream != null ? readAll(stream) : "";
        String respReqId = conn.getHeaderField("X-Request-Id");
        conn.disconnect();
        return new HttpResult(code, respBody, respReqId);
    }

    private static HttpResult requestBytes(
            String method,
            String url,
            byte[] body,
            String token,
            String contentType) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(3000);
        conn.setReadTimeout(3000);
        if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
        if (contentType != null) conn.setRequestProperty("Content-Type", contentType);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(body.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body);
            }
        }
        int code = conn.getResponseCode();
        InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String respBody = stream != null ? readAll(stream) : "";
        String respReqId = conn.getHeaderField("X-Request-Id");
        conn.disconnect();
        return new HttpResult(code, respBody, respReqId);
    }

    private static byte[] downloadRawBytes(String url, String token) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(3000);
        conn.setReadTimeout(3000);
        if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
        int code = conn.getResponseCode();
        assertEquals(200, code);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = conn.getInputStream()) {
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        } finally {
            conn.disconnect();
        }
        return out.toByteArray();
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

    private static final class E2EController implements LauncherController {
        private final LauncherState state;
        private final ThemeRegistry themes;
        private final AutoUpdateManager updater;
        private final AtomicReference<String> lastToast;

        E2EController(
                LauncherState state,
                ThemeRegistry themes,
                AutoUpdateManager updater,
                AtomicReference<String> lastToast) {
            this.state = state;
            this.themes = themes;
            this.updater = updater;
            this.lastToast = lastToast;
        }

        @Override public List<AppSummary> listApps() {
            return Collections.singletonList(
                    new AppSummary("com.stremio.one", "Stremio", ".Main", "1.6", 16, true, false, true));
        }
        @Override public ActionResult launchApp(String p, String a) { return ActionResult.ok("launched " + p); }
        @Override public ActionResult installApk(String u, String s) { return ActionResult.accepted("ok", ""); }
        @Override public ActionResult uninstallApp(String p) { return ActionResult.accepted("ok", ""); }
        @Override public ActionResult showNotification(String t, String m, int d) {
            lastToast.set(t + ":" + m);
            return ActionResult.ok("shown");
        }
        @Override public ActionResult returnHome() { return ActionResult.ok("home"); }
        @Override public DeviceSnapshot getDeviceSnapshot() {
            return DeviceSnapshot.builder().hostName("mibox4").memory(2000L, 1000L, 1000L).build();
        }
        @Override public PermissionStatus getPermissionStatus() {
            return new PermissionStatus(Collections.singletonList(
                    new PermissionStatus.Item(PermissionStatus.ID_INSTALL_UNKNOWN_APPS,
                            "Install Unknown Apps", "Required", true, true, "Settings")));
        }
        @Override public TelemetryStatus getTelemetryStatus() { return TelemetryStatus.idle(true, "", "mibox4", 60); }
        @Override public TelemetryStatus pushTelemetryNow() { return getTelemetryStatus(); }
        @Override public UpdateStatus getUpdateStatus() { return updater.getStatus(); }
        @Override public UpdateStatus checkForUpdate() { return updater.checkNow(); }
        @Override public ActionResult installUpdate(boolean force) { return updater.installLatest(force); }
        @Override public JSONObject getManagedAppUpdates() throws JSONException {
            return new JSONObject().put("count", 0).put("updatesAvailable", 0).put("apps", new JSONArray());
        }
        @Override public JSONObject checkManagedAppUpdates(String pkg) throws JSONException {
            return getManagedAppUpdates();
        }
        @Override public ActionResult installManagedAppUpdate(String pkg, boolean force) {
            return ActionResult.accepted("ok", "");
        }
        @Override public JSONObject getThemesCatalog() throws JSONException {
            return themes.toCatalogJson(state.getConfig().theme, state.getConfig().parsedThemeOverrides());
        }
        @Override public JSONObject getCurrentTheme() throws JSONException {
            return themes.toCurrentThemeJson(state.getConfig().theme, state.getConfig().parsedThemeOverrides());
        }
        @Override public JSONObject getThemeSchema() throws JSONException {
            return themes.toAiThemeSchemaJson(state.getConfig().theme, state.getConfig().parsedThemeOverrides());
        }
        @Override public ThemeTokens getTheme(String id) { return themes.getTheme(id); }
        @Override public ThemeTokens saveCustomTheme(String id, JSONObject def, boolean activate) throws IOException {
            return themes.saveCustomTheme(id, def);
        }
        @Override public boolean deleteCustomTheme(String id) throws IOException {
            return themes.deleteCustomTheme(id);
        }
        @Override public int reloadThemes() { return themes.reloadFromDisk(); }
        @Override public JSONObject listThemeAssets(String relDir) throws JSONException {
            return themes.listFolderJson(relDir, state.getConfig().allowLocalDexPlugins);
        }
        @Override public ThemeRegistry.AssetFile readThemeAsset(String relPath) throws IOException {
            return themes.readThemeFile(relPath);
        }
        @Override public boolean isThemeAssetDir(String relDir) {
            return themes.isExistingDirectory(relDir);
        }
        @Override public JSONObject saveThemeAsset(String relPath, byte[] bytes, boolean allowLocalDexPlugins)
                throws IOException, JSONException {
            ThemeRegistry.AssetSaveResult saved = themes.saveThemeFile(relPath, bytes, allowLocalDexPlugins);
            return new JSONObject()
                    .put("ok", true)
                    .put("path", saved.path)
                    .put("bytes", saved.bytes)
                    .put("sha256", saved.sha256)
                    .put("contentType", saved.contentType);
        }
        @Override public boolean deleteThemeAsset(String relPath) throws IOException {
            return themes.deleteThemeFile(relPath);
        }
        @Override public String getActiveScreen() { return "home"; }
        @Override public String readAssetText(String path) { return "# RJ Super Launcher\n"; }
    }
}
