package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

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
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ApiRouterAndMcpTest {

    private LauncherState state;
    private FakeController controller;
    private ApiRouter router;
    private ServerMetrics metrics;

    private static final class FakeController implements LauncherController {
        String lastLaunched = "";
        String lastInstalledUrl = "";
        String lastUninstalled = "";
        String lastToast = "";
        boolean returnedHome = false;
        int pushCount = 0;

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
    public void setUp() {
        LauncherConfig cfg = LauncherConfig.builder().apiToken("secret-lan-token").build();
        state = new LauncherState(cfg, null);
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

        assertEquals(200, router.route(req("GET", "/openapi.json", null, false)).status);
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
                "{\"theme\":\"aurora\",\"showClock\":false}", true)).status);
        assertEquals("aurora", state.getConfig().theme);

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

        HttpResponse notFound = router.route(req("GET", "/api/v1/does-not-exist", null, true));
        assertEquals(404, notFound.status);
        assertEquals("not_found", new JSONObject(notFound.bodyText()).getString("code"));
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

        // Tools list (12 tools)
        JSONObject toolsList = mcpCall("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}");
        JSONArray tools = toolsList.getJSONObject("result").getJSONArray("tools");
        assertEquals(12, tools.length());

        // Exercise key tools
        assertFalse(callTool(4, "list_apps", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(5, "launch_app", new JSONObject().put("packageName", "com.stremio.one")).getBoolean("isError"));
        assertFalse(callTool(6, "install_apk", new JSONObject().put("url", "http://192.168.15.188/a.apk")).getBoolean("isError"));
        assertTrue(callTool(7, "install_apk", new JSONObject().put("url", "http://169.254.169.254/a.apk")).getBoolean("isError"));
        assertFalse(callTool(8, "uninstall_app", new JSONObject().put("packageName", "com.example.foo")).getBoolean("isError"));
        assertFalse(callTool(9, "set_pins", new JSONObject().put("pins", new JSONArray(Collections.singletonList("com.stremio.one")))).getBoolean("isError"));
        assertFalse(callTool(10, "hide_apps", new JSONObject().put("hidden", new JSONArray(Collections.singletonList("com.example.bloat")))).getBoolean("isError"));
        assertFalse(callTool(11, "get_ui_state", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(12, "update_ui_config", new JSONObject().put("theme", "midnight")).getBoolean("isError"));
        assertFalse(callTool(13, "show_tv_notification", new JSONObject().put("message", "Hello TV")).getBoolean("isError"));
        assertFalse(callTool(14, "get_device_status", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(15, "return_home", new JSONObject()).getBoolean("isError"));
        assertFalse(callTool(16, "push_telemetry_now", new JSONObject()).getBoolean("isError"));

        // Resources list & read
        JSONObject resList = mcpCall("{\"jsonrpc\":\"2.0\",\"id\":17,\"method\":\"resources/list\"}");
        assertEquals(3, resList.getJSONObject("result").getJSONArray("resources").length());
        for (String uri : new String[]{"mibox://device/status", "mibox://apps/installed", "mibox://ui/state"}) {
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
