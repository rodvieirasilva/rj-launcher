package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.AppSummary;
import app.mibox.launcher.domain.DeviceSnapshot;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.PermissionStatus;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;
import app.mibox.launcher.domain.UpdateStatus;
import app.mibox.launcher.theme.ThemeRegistry;
import app.mibox.launcher.theme.ThemeTokens;
import app.mibox.launcher.updater.ManagedAppsUpdater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ApiRouterAndMcpTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private LauncherState state;
    private ThemeRegistry themes;
    private ManagedAppsUpdater managedUpdater;
    private FakeController controller;
    private ApiRouter router;
    private ServerMetrics metrics;

    private final class FakeController implements LauncherController {
        String lastLaunched = "";
        String lastInstalledUrl = "";
        String lastUninstalled = "";
        String lastToast = "";
        boolean returnedHome = false;
        int pushCount = 0;
        int updateChecks = 0;
        boolean updateInstallForced = false;

        @Override
        public List<AppSummary> listApps() {
            return Arrays.asList(
                    new AppSummary("com.stremio.one", "Stremio", ".Main", "1.6.12", 1612, true, false, true),
                    new AppSummary("org.smarttube.stable", "SmartTube", ".TV", "24.1", 241, true, false, true));
        }

        @Override
        public ActionResult launchApp(String packageName, String activityName) {
            lastLaunched = packageName;
            return ActionResult.ok("Launched " + packageName);
        }

        @Override
        public ActionResult installApk(String url, String expectedSha256) {
            lastInstalledUrl = url;
            return ActionResult.accepted("Install started", "Confirm on TV");
        }

        @Override
        public ActionResult uninstallApp(String packageName) {
            lastUninstalled = packageName;
            return ActionResult.accepted("Uninstall requested", "");
        }

        @Override
        public ActionResult showNotification(String title, String message, int durationMs) {
            lastToast = title + ":" + message;
            return ActionResult.ok("Displayed");
        }

        @Override
        public ActionResult returnHome() {
            returnedHome = true;
            return ActionResult.ok("Home");
        }

        @Override
        public DeviceSnapshot getDeviceSnapshot() {
            return DeviceSnapshot.builder()
                    .hostName("mibox4")
                    .memory(2_000_000_000L, 1_100_000_000L, 900_000_000L)
                    .filesystem("/data", "/dev/block/userdata", "ext4", 5_000_000_000L, 4_000_000_000L, 1_000_000_000L)
                    .installedAppCount(2)
                    .build();
        }

        @Override
        public PermissionStatus getPermissionStatus() {
            return new PermissionStatus(Arrays.asList(
                    new PermissionStatus.Item(PermissionStatus.ID_INSTALL_UNKNOWN_APPS,
                            "Install Unknown Apps", "Required for self-updates", true, true, "Settings"),
                    new PermissionStatus.Item(PermissionStatus.ID_DEFAULT_HOME,
                            "Default Home Launcher", "Required for Home button", false, true, "Home Settings"),
                    new PermissionStatus.Item(PermissionStatus.ID_BATTERY_OPTIMIZATION,
                            "Battery Optimization", "Recommended for LAN API", false, false, "Battery")));
        }

        @Override
        public TelemetryStatus getTelemetryStatus() {
            return new TelemetryStatus(true, "http://192.168.15.188/api/default/v1/metrics", "mibox4", 60,
                    1767090000000L, true, 200, pushCount, 0, 0, "");
        }

        @Override
        public TelemetryStatus pushTelemetryNow() {
            pushCount++;
            return getTelemetryStatus();
        }

        @Override
        public UpdateStatus getUpdateStatus() {
            return new UpdateStatus(true, false, "rodvieirasilva/rj-launcher", "2.0.0", "2.1.0", "v2.1.0",
                    true, "https://github.com/rodvieirasilva/rj-launcher/releases/download/v2.1.0/rj-super-launcher.apk",
                    "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 1500000L,
                    "https://github.com/rodvieirasilva/rj-launcher/releases/tag/v2.1.0",
                    "Release notes", 1767090000000L, false, "");
        }

        @Override
        public UpdateStatus checkForUpdate() {
            updateChecks++;
            return getUpdateStatus();
        }

        @Override
        public ActionResult installUpdate(boolean force) {
            updateInstallForced = force;
            return ActionResult.accepted("Downloading verified self-update v2.1.0", "Confirm on TV");
        }

        @Override
        public JSONObject getManagedAppUpdates() throws JSONException {
            return managedUpdater.getSnapshotJson();
        }

        @Override
        public JSONObject checkManagedAppUpdates(String packageName) throws JSONException {
            return managedUpdater.checkNow(packageName);
        }

        @Override
        public ActionResult installManagedAppUpdate(String packageName, boolean force) {
            return managedUpdater.installUpdate(packageName, force);
        }

        @Override
        public JSONObject getThemesCatalog() throws JSONException {
            return themes.toCatalogJson(state.getConfig().theme, state.getConfig().parsedThemeOverrides());
        }

        @Override
        public JSONObject getCurrentTheme() throws JSONException {
            return themes.toCurrentThemeJson(state.getConfig().theme, state.getConfig().parsedThemeOverrides());
        }

        @Override
        public JSONObject getThemeSchema() throws JSONException {
            return themes.toAiThemeSchemaJson(state.getConfig().theme, state.getConfig().parsedThemeOverrides());
        }

        @Override
        public ThemeTokens getTheme(String id) {
            return themes.getTheme(id);
        }

        @Override
        public ThemeTokens saveCustomTheme(String id, JSONObject def, boolean activate) throws IOException {
            return themes.saveCustomTheme(id, def);
        }

        @Override
        public boolean deleteCustomTheme(String id) throws IOException {
            return themes.deleteCustomTheme(id);
        }

        @Override
        public int reloadThemes() {
            return themes.reloadFromDisk();
        }

        @Override
        public JSONObject listThemeAssets(String relDir) throws JSONException {
            return themes.listFolderJson(relDir, state.getConfig().allowLocalDexPlugins);
        }

        @Override
        public ThemeRegistry.AssetFile readThemeAsset(String relPath) throws IOException {
            return themes.readThemeFile(relPath);
        }

        @Override
        public boolean isThemeAssetDir(String relDir) {
            return themes.isExistingDirectory(relDir);
        }

        @Override
        public JSONObject saveThemeAsset(String relPath, byte[] bytes, boolean allowLocalDexPlugins)
                throws IOException, JSONException {
            ThemeRegistry.AssetSaveResult saved = themes.saveThemeFile(relPath, bytes, allowLocalDexPlugins);
            return new JSONObject()
                    .put("ok", true)
                    .put("path", saved.path)
                    .put("bytes", saved.bytes)
                    .put("sha256", saved.sha256)
                    .put("contentType", saved.contentType)
                    .put("downloadUrl", "/api/v1/themes/assets/" + saved.path)
                    .put("assets", new JSONArray(themes.listAssetFiles()));
        }

        @Override
        public boolean deleteThemeAsset(String relPath) throws IOException {
            return themes.deleteThemeFile(relPath);
        }

        @Override
        public String getActiveScreen() {
            return "home";
        }

        @Override
        public String readAssetText(String assetPath) {
            if ("openapi.json".equals(assetPath)) return "{\"openapi\":\"3.1.0\"}";
            if ("llms.txt".equals(assetPath)) return "# RJ Super Launcher\n";
            return "";
        }
    }

    @Before
    public void setUp() throws Exception {
        LauncherConfig cfg = LauncherConfig.builder().apiToken("secret-lan-token").build();
        state = new LauncherState(cfg, updated -> {
            if (managedUpdater != null) managedUpdater.updateConfig(updated);
        });
        themes = new ThemeRegistry(Collections.singletonList(tmp.newFolder("themes")));
        managedUpdater = new ManagedAppsUpdater(
                cfg,
                pkg -> "1.0.0",
                (repo, cur, en, auto, pat, sum) -> new UpdateStatus(
                        en, auto, repo, cur, "1.2.0", "v1.2.0", true,
                        "https://github.com/" + repo + "/releases/download/v1.2.0/app.apk",
                        "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                        1000000L, "https://github.com/" + repo + "/releases/tag/v1.2.0",
                        "", 1767090000000L, false, ""),
                (url, sha, onDone) -> onDone.run(),
                null);
        controller = new FakeController();
        metrics = new ServerMetrics();
        BuildMetadata build = new BuildMetadata(
                "2.0.0", 2, "deadbee", "2026-12-30T10:00:00Z", "https://github.com/rodvieirasilva/rj-launcher");
        router = new ApiRouter(state, controller, build, metrics, "2026-12-30T10:00:00Z");
    }

    @Test
    public void publicEndpointsWorkWithoutAuthAndExcludeMetricsSelfCounting() throws Exception {
        assertEquals(200, router.route(req("GET", "/healthz", null, false)).status);
        assertEquals(200, router.route(req("GET", "/readyz", null, false)).status);
        HttpResponse ver = router.route(req("GET", "/version", null, false));
        assertEquals(200, ver.status);
        assertEquals("deadbee", new JSONObject(ver.bodyText()).getString("gitSha"));
        assertTrue(ver.headers.containsKey("X-Request-Id"));
        assertTrue(AppLogger.snapshotMdc().isEmpty());

        assertEquals(3, metrics.requestsTotal());
        HttpResponse prom = router.route(req("GET", "/metrics", null, false));
        assertEquals(200, prom.status);
        assertTrue(prom.bodyText().contains("rj_launcher_http_requests_total 3"));
        assertEquals(200, router.route(req("GET", "/statlite/metrics", null, false)).status);
        assertEquals(3, metrics.requestsTotal()); // metrics scrapes excluded from counter

        HttpResponse openApiResp = router.route(req("GET", "/openapi.json", null, false));
        assertEquals(200, openApiResp.status);
        JSONObject spec = new JSONObject(openApiResp.bodyText());
        assertEquals("3.1.0", spec.getString("openapi"));
        assertTrue(spec.getJSONObject("components").getJSONObject("securitySchemes").has("bearerAuth"));
        for (OpenApiGenerator.EndpointSpec ep : router.getEndpointSpecs()) {
            assertTrue("Missing path in auto-generated OpenAPI: " + ep.pathTemplate,
                    spec.getJSONObject("paths").has(ep.pathTemplate));
        }
        assertEquals(200, router.route(req("GET", "/llms.txt", null, false)).status);
    }

    @Test
    public void restApiEnforcesAuthAndHandlesAllAppAndUiOperations() throws Exception {
        assertEquals(401, router.route(req("GET", "/api/v1/apps", null, false)).status);

        HttpResponse device = router.route(req("GET", "/api/v1/device", null, true));
        assertEquals(200, device.status);
        assertEquals("mibox4", new JSONObject(device.bodyText()).getString("hostName"));

        HttpResponse apps = router.route(req("GET", "/api/v1/apps", null, true));
        assertEquals(200, apps.status);
        assertEquals(2, new JSONObject(apps.bodyText()).getInt("count"));

        HttpResponse launch = router.route(req("POST", "/api/v1/apps/launch", "{\"packageName\":\"com.stremio.one\"}", true));
        assertEquals(200, launch.status);
        assertEquals("com.stremio.one", controller.lastLaunched);

        HttpResponse install = router.route(req("POST", "/api/v1/apps/install",
                "{\"url\":\"http://192.168.15.188/apks/app.apk\"}", true));
        assertEquals(202, install.status);
        assertEquals("http://192.168.15.188/apks/app.apk", controller.lastInstalledUrl);

        HttpResponse badInstall = router.route(req("POST", "/api/v1/apps/install",
                "{\"url\":\"file:///etc/passwd\"}", true));
        assertEquals(400, badInstall.status);

        HttpResponse uninstall = router.route(req("POST", "/api/v1/apps/uninstall",
                "{\"packageName\":\"com.example.old\"}", true));
        assertEquals(202, uninstall.status);
        assertEquals("com.example.old", controller.lastUninstalled);

        assertEquals(200, router.route(req("GET", "/api/v1/ui/state", null, true)).status);
        assertEquals(200, router.route(req("PUT", "/api/v1/ui/pins",
                "{\"pins\":[\"app.tiviate\",\"com.stremio.one\"]}", true)).status);
        assertEquals(200, router.route(req("POST", "/api/v1/ui/pins/add",
                "{\"packageName\":\"org.smarttube.stable\",\"index\":0}", true)).status);
        assertEquals("org.smarttube.stable", state.getConfig().pinnedPackages.get(0));
        assertEquals(200, router.route(req("DELETE", "/api/v1/ui/pins/app.tiviate", null, true)).status);
        assertFalse(state.getConfig().pinnedPackages.contains("app.tiviate"));

        assertEquals(200, router.route(req("PUT", "/api/v1/ui/hidden",
                "{\"hidden\":[\"com.xiaomi.bloat\"]}", true)).status);
        assertEquals(200, router.route(req("PUT", "/api/v1/ui/config",
                "{\"theme\":\"aurora\",\"showClock\":false,\"apkMaxBytes\":209715200,\"apkReadTimeoutMs\":45000}", true)).status);
        assertEquals("aurora", state.getConfig().theme);
        assertEquals(209715200L, state.getConfig().apkMaxBytes);
        assertEquals(200, router.route(req("GET", "/api/v1/ui/config", null, true)).status);
        HttpResponse cfgSchema = router.route(req("GET", "/api/v1/ui/config/schema", null, true));
        assertEquals(200, cfgSchema.status);
        assertTrue(new JSONObject(cfgSchema.bodyText()).getJSONObject("fields").has("apkMaxBytes"));

        assertEquals(200, router.route(req("POST", "/api/v1/ui/toast",
                "{\"title\":\"Homelab\",\"message\":\"Backup OK\"}", true)).status);
        assertEquals("Homelab:Backup OK", controller.lastToast);
        assertEquals(200, router.route(req("POST", "/api/v1/ui/overlay",
                "{\"message\":\"Overlay ping\"}", true)).status);

        assertEquals(200, router.route(req("POST", "/api/v1/ui/home", "{}", true)).status);
        assertTrue(controller.returnedHome);

        HttpResponse push = router.route(req("POST", "/api/v1/telemetry/push", "{}", true));
        assertEquals(200, push.status);
        assertEquals(1, new JSONObject(push.bodyText()).getLong("totalPushes"));

        HttpResponse updStatus = router.route(req("GET", "/api/v1/update/status", null, true));
        assertEquals(200, updStatus.status);
        assertTrue(new JSONObject(updStatus.bodyText()).getBoolean("updateAvailable"));

        HttpResponse updCheck = router.route(req("POST", "/api/v1/update/check", "{}", true));
        assertEquals(200, updCheck.status);
        assertEquals(1, controller.updateChecks);

        HttpResponse updInstall = router.route(req("POST", "/api/v1/update/install", "{\"force\":true}", true));
        assertEquals(202, updInstall.status);
        assertTrue(controller.updateInstallForced);

        // Theme Engine REST CRUD + folder hot reload
        HttpResponse themesList = router.route(req("GET", "/api/v1/themes", null, true));
        assertEquals(200, themesList.status);
        assertEquals(8, new JSONObject(themesList.bodyText()).getInt("count"));

        HttpResponse schemaResp = router.route(req("GET", "/api/v1/themes/schema", null, true));
        assertEquals(200, schemaResp.status);
        assertTrue(new JSONObject(schemaResp.bodyText()).getJSONObject("options").has("colors"));

        HttpResponse editLive = router.route(req("PATCH", "/api/v1/themes/current",
                "{\"colors\":{\"accent\":\"#FF5588\"},\"backdrop\":{\"showHearts\":false}}", true));
        assertEquals(200, editLive.status);
        assertEquals("#FF5588", new JSONObject(editLive.bodyText())
                .getJSONObject("resolved").getJSONObject("colors").getString("accent"));

        HttpResponse editSaveAs = router.route(req("POST", "/api/v1/themes/current/edit",
                "{\"saveAs\":\"ai-warm\",\"name\":\"AI Warm\",\"layout\":{\"cardRadiusDp\":20}}", true));
        assertEquals(200, editSaveAs.status);
        assertEquals("ai-warm", state.getConfig().theme);
        assertEquals(200, router.route(req("GET", "/api/v1/themes/current", null, true)).status);

        // Managed GitHub App Updates REST CRUD + check + install
        HttpResponse cfgApps = router.route(req("PUT", "/api/v1/apps/updates/config",
                "{\"managedApps\":[{\"packageName\":\"app.rjfiles\",\"repo\":\"rodvieirasilva/rj-files\",\"assetPattern\":\"rj-files.apk\"}]}",
                true));
        assertEquals(200, cfgApps.status);
        assertEquals(1, new JSONObject(cfgApps.bodyText()).getInt("count"));
        HttpResponse chkApps = router.route(req("POST", "/api/v1/apps/updates/check", "{}", true));
        assertEquals(200, chkApps.status);
        assertEquals(1, new JSONObject(chkApps.bodyText()).getInt("updatesAvailable"));
        HttpResponse instApp = router.route(req("POST", "/api/v1/apps/updates/install",
                "{\"packageName\":\"app.rjfiles\"}", true));
        assertEquals(202, instApp.status);
        assertEquals(200, router.route(req("GET", "/api/v1/apps/updates", null, true)).status);

        HttpResponse savedTheme = router.route(req("PUT", "/api/v1/themes/neon-blue",
                "{\"name\":\"Neon Blue\",\"extends\":\"tokyo-night\",\"colors\":{\"accent\":\"#00E5FF\"},\"activate\":true}",
                true));
        assertEquals(200, savedTheme.status);
        assertEquals("neon-blue", state.getConfig().theme);
        assertEquals(200, router.route(req("GET", "/api/v1/themes/neon-blue", null, true)).status);
        assertEquals(200, router.route(req("POST", "/api/v1/themes/reload", "{}", true)).status);
        assertEquals(200, router.route(req("DELETE", "/api/v1/themes/neon-blue", null, true)).status);
        assertEquals("navy", state.getConfig().theme);

        // Theme file manager: upload/download/folder-browse/delete + opt-in .dex upload
        byte[] pngBytes = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };
        byte[] dexBytes = new byte[]{'d', 'e', 'x', '\n', '0', '3', '5', 0, 1, 2, 3, 4};
        Map<String, String> pngHeaders = new HashMap<>();
        pngHeaders.put("Authorization", "Bearer secret-lan-token");
        pngHeaders.put("Content-Type", "image/png");
        HttpResponse upPng = router.route(new HttpRequest(
                "PUT", "/api/v1/themes/assets/wallpapers/bg.png", null, pngHeaders, pngBytes, false));
        assertEquals(200, upPng.status);
        assertEquals(64, new JSONObject(upPng.bodyText()).getString("sha256").length());

        // Download raw file back
        HttpResponse dlPng = router.route(req("GET", "/api/v1/themes/assets/wallpapers/bg.png", null, true));
        assertEquals(200, dlPng.status);
        assertEquals("image/png", dlPng.contentType);
        assertEquals(pngBytes.length, dlPng.body.length);

        // List folder via ?dir= and via path segment
        HttpResponse listDirQuery = router.route(new HttpRequest(
                "GET", "/api/v1/themes/assets", Collections.singletonMap("dir", "wallpapers"), pngHeaders, ""));
        assertEquals(200, listDirQuery.status);
        assertEquals(1, new JSONObject(listDirQuery.bodyText()).getInt("count"));
        HttpResponse listDirPath = router.route(req("GET", "/api/v1/themes/assets/wallpapers", null, true));
        assertEquals(200, listDirPath.status);
        assertEquals("wallpapers", new JSONObject(listDirPath.bodyText()).getString("dir"));

        // .dex upload blocked with 403 until allowLocalDexPlugins=true
        assertFalse(state.getConfig().allowLocalDexPlugins);
        assertEquals(403, router.route(new HttpRequest(
                "PUT", "/api/v1/themes/assets/plugins/starfield.dex", null, pngHeaders, dexBytes, false)).status);
        assertEquals(200, router.route(req("PUT", "/api/v1/ui/config",
                "{\"allowLocalDexPlugins\":true}", true)).status);
        assertTrue(state.getConfig().allowLocalDexPlugins);
        assertEquals(200, router.route(new HttpRequest(
                "PUT", "/api/v1/themes/assets/plugins/starfield.dex", null, pngHeaders, dexBytes, false)).status);
        assertEquals(200, router.route(req("GET", "/api/v1/themes/assets/plugins/starfield.dex", null, true)).status);
        assertEquals(200, router.route(req("DELETE", "/api/v1/themes/assets/plugins/starfield.dex", null, true)).status);

        assertEquals(200, router.route(req("DELETE", "/api/v1/themes/assets/wallpapers/bg.png", null, true)).status);
        assertEquals(404, router.route(req("DELETE", "/api/v1/themes/assets/wallpapers/bg.png", null, true)).status);

        // Cross-origin & CORS simple-request CSRF guards on REST API
        Map<String, String> evilRestHeaders = new HashMap<>();
        evilRestHeaders.put("Authorization", "Bearer secret-lan-token");
        evilRestHeaders.put("Origin", "https://evil.example");
        assertEquals(403, router.route(new HttpRequest("POST", "/api/v1/apps/launch", evilRestHeaders,
                "{\"packageName\":\"com.stremio.one\"}")).status);

        Map<String, String> textPlainHeaders = new HashMap<>();
        textPlainHeaders.put("Authorization", "Bearer secret-lan-token");
        textPlainHeaders.put("Content-Type", "text/plain");
        assertEquals(415, router.route(new HttpRequest("POST", "/api/v1/apps/launch", textPlainHeaders,
                "{\"packageName\":\"com.stremio.one\"}")).status);

        HttpResponse notFound = router.route(req("GET", "/api/v1/does-not-exist", null, true));
        assertEquals(404, notFound.status);
        assertEquals("not_found", new JSONObject(notFound.bodyText()).getString("code"));
    }

    @Test
    public void accessLogIncludesMdcBeforeClearing() throws Exception {
        final java.util.List<String> logs = new java.util.ArrayList<>();
        AppLogger.setLevel(AppLogger.Level.DEBUG);
        AppLogger.setSink((level, tag, line, error) -> logs.add(line));
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("X-Request-Id", "trace-99");
            headers.put("X-Session-Id", "sess-7");
            headers.put("traceparent", "00-0123456789abcdef0123456789abcdef-0123456789abcdef-01");
            HttpResponse resp = router.route(new HttpRequest("GET", "/healthz", headers, ""));
            assertEquals(200, resp.status);
            assertEquals("trace-99", resp.headers.get("X-Request-Id"));
            assertEquals("00-0123456789abcdef0123456789abcdef-0123456789abcdef-01",
                    resp.headers.get("traceparent"));
            assertTrue(AppLogger.snapshotMdc().isEmpty());
            assertFalse(logs.isEmpty());
            String access = logs.get(logs.size() - 1);
            org.json.JSONObject rec = new org.json.JSONObject(access);
            assertEquals("trace-99", rec.getString("request_id"));
            assertEquals("/healthz", rec.getString("endpoint"));
            assertEquals("GET", rec.getString("http_method"));
            assertEquals(200, rec.getInt("http_status"));
            assertEquals("api.request", rec.getString("event"));
            assertEquals("0123456789abcdef0123456789abcdef", rec.getString("trace_id"));
            assertEquals("0123456789abcdef", rec.getString("span_id"));
            assertEquals("sess-7", rec.getString("session_id"));
            assertTrue(rec.has("duration_ms"));
        } finally {
            AppLogger.setSink(null);
            AppLogger.setLevel(AppLogger.Level.INFO);
        }
    }

    @Test
    public void mcpServerImplementsJsonRpcProtocolToolsAndResources() throws Exception {
        // Initialize
        JSONObject init = mcpCall("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
        assertEquals(McpHandler.PROTOCOL_VERSION, init.getJSONObject("result").getString("protocolVersion"));

        // Notification returns 204
        HttpResponse notif = router.route(req("POST", "/mcp",
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}", true));
        assertEquals(204, notif.status);

        // Ping
        JSONObject ping = mcpCall("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}");
        assertTrue(ping.has("result"));

        // Tools list (28 tools)
        JSONObject toolsList = mcpCall("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}");
        JSONArray tools = toolsList.getJSONObject("result").getJSONArray("tools");
        assertEquals(29, tools.length());

        // Exercise key tools
        assertFalse(callTool(4, "list_apps", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(5, "launch_app", new JSONObject().put("packageName", "com.stremio.one")).getBoolean("isError"));
        assertFalse(callTool(6, "install_apk", new JSONObject().put("url", "http://192.168.15.188/a.apk")).getBoolean("isError"));
        assertTrue(callTool(7, "install_apk", new JSONObject().put("url", "http://169.254.169.254/a.apk")).getBoolean("isError"));
        assertFalse(callTool(8, "uninstall_app", new JSONObject().put("packageName", "com.example.foo")).getBoolean("isError"));
        assertFalse(callTool(9, "set_pins", new JSONObject().put("pins", new JSONArray(Collections.singletonList("com.stremio.one")))).getBoolean("isError"));
        assertFalse(callTool(10, "hide_apps", new JSONObject().put("hidden", new JSONArray(Collections.singletonList("com.example.bloat")))).getBoolean("isError"));
        assertFalse(callTool(11, "get_ui_state", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(35, "get_config_schema", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(12, "update_ui_config", new JSONObject().put("theme", "midnight")).getBoolean("isError"));
        assertFalse(callTool(13, "show_tv_notification", new JSONObject().put("message", "Hello TV")).getBoolean("isError"));
        assertFalse(callTool(14, "get_device_status", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(15, "return_home", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(16, "push_telemetry_now", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(20, "check_for_update", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(21, "install_update", new JSONObject().put("force", false)).getBoolean("isError"));
        assertFalse(callTool(22, "list_themes", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(23, "set_theme", new JSONObject()
                .put("theme", "catppuccin")
                .put("themeOverrides", new JSONObject().put("backdrop", new JSONObject().put("showHearts", false))))
                .getBoolean("isError"));
        assertFalse(callTool(24, "upsert_custom_theme", new JSONObject()
                .put("id", "mcp-cyber")
                .put("name", "MCP Cyber")
                .put("extends", "oled")
                .put("colors", new JSONObject().put("accent", "#FF00AA"))
                .put("activate", true)).getBoolean("isError"));
        assertFalse(callTool(25, "reload_themes", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(26, "delete_custom_theme", new JSONObject().put("id", "mcp-cyber")).getBoolean("isError"));
        assertFalse(callTool(27, "get_theme_schema", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(28, "edit_current_theme", new JSONObject()
                .put("colors", new JSONObject().put("ring", "#FFD166"))).getBoolean("isError"));
        assertFalse(callTool(29, "configure_managed_app_updates", new JSONObject().put("managedApps",
                new JSONArray().put(new JSONObject()
                        .put("packageName", "app.rjfiles")
                        .put("repo", "rodvieirasilva/rj-files")))).getBoolean("isError"));
        assertFalse(callTool(30, "list_managed_app_updates", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(31, "check_managed_app_updates", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(32, "install_managed_app_update",
                new JSONObject().put("packageName", "app.rjfiles")).getBoolean("isError"));
        assertFalse(callTool(33, "list_theme_assets", new JSONObject().put("dir", "")).getBoolean("isError"));
        assertTrue(callTool(34, "delete_theme_asset", new JSONObject().put("path", "wallpapers/missing.png")).getBoolean("isError"));
        JSONObject permTool = callTool(35, "get_permissions_status", new JSONObject());
        assertFalse(permTool.getBoolean("isError"));
        assertEquals(3, permTool.getJSONObject("structuredContent").getInt("totalCount"));
        assertEquals(1, permTool.getJSONObject("structuredContent").getInt("grantedCount"));
        assertEquals(1, permTool.getJSONObject("structuredContent").getInt("missingRequiredCount"));
        assertFalse(permTool.getJSONObject("structuredContent").getBoolean("allGranted"));
        assertFalse(permTool.getJSONObject("structuredContent").getBoolean("allRequiredGranted"));

        // REST permissions endpoint
        HttpResponse permResp = router.route(req("GET", "/api/v1/device/permissions", "", true));
        assertEquals(200, permResp.status);
        JSONObject permJson = new JSONObject(permResp.bodyText());
        assertEquals(3, permJson.getJSONArray("permissions").length());

        // Resources list & read
        JSONObject resList = mcpCall("{\"jsonrpc\":\"2.0\",\"id\":17,\"method\":\"resources/list\"}");
        assertEquals(9, resList.getJSONObject("result").getJSONArray("resources").length());
        for (String uri : new String[]{
                "mibox://device/status", "mibox://device/permissions", "mibox://apps/installed", "mibox://ui/state", "mibox://ui/config/schema",
                "mibox://update/status", "mibox://themes", "mibox://themes/schema", "mibox://apps/updates"}) {
            JSONObject read = mcpCall(new JSONObject()
                    .put("jsonrpc", "2.0").put("id", 18).put("method", "resources/read")
                    .put("params", new JSONObject().put("uri", uri)).toString());
            assertEquals(uri, read.getJSONObject("result").getJSONArray("contents").getJSONObject(0).getString("uri"));
        }

        // Error handling & DNS rebinding protection
        JSONObject unknownMethod = mcpCall("{\"jsonrpc\":\"2.0\",\"id\":19,\"method\":\"no/such\"}");
        assertEquals(-32601, unknownMethod.getJSONObject("error").getInt("code"));

        JSONObject badJson = mcpCall("{not json");
        assertEquals(-32700, badJson.getJSONObject("error").getInt("code"));

        Map<String, String> evilHeaders = new HashMap<>();
        evilHeaders.put("Authorization", "Bearer secret-lan-token");
        evilHeaders.put("Origin", "https://evil-attacker.example");
        HttpResponse blocked = router.route(new HttpRequest("POST", "/mcp", evilHeaders, "{}"));
        assertEquals(403, blocked.status);
    }

    private JSONObject mcpCall(String body) throws Exception {
        HttpResponse resp = router.route(req("POST", "/mcp", body, true));
        assertEquals(200, resp.status);
        return new JSONObject(resp.bodyText());
    }

    private JSONObject callTool(int id, String name, JSONObject args) throws Exception {
        JSONObject rpc = new JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", id)
                .put("method", "tools/call")
                .put("params", new JSONObject().put("name", name).put("arguments", args));
        return mcpCall(rpc.toString()).getJSONObject("result");
    }

    private static HttpRequest req(String method, String path, String body, boolean auth) {
        Map<String, String> headers = new HashMap<>();
        if (auth) headers.put("Authorization", "Bearer secret-lan-token");
        return new HttpRequest(method, path, headers, body);
    }
}
