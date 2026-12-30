package app.mibox.launcher.config;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import app.mibox.launcher.Pins;
import app.mibox.launcher.domain.LauncherState;
import app.mibox.launcher.domain.TelemetryStatus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class LauncherConfigAndStateTest {

    @Test
    public void configRedactsSecretsInPublicJsonAndRoundTripsStorage() throws Exception {
        LauncherConfig cfg = LauncherConfig.builder()
                .apiPort(8788)
                .apiToken("top-secret-token")
                .otlpEnabled(true)
                .otlpEndpoint("http://192.168.15.188/api/default/v1/metrics")
                .otlpHostHeader("observe.home.arpa")
                .otlpUser("admin@example.com")
                .otlpPassword("super-secret-pass")
                .hostName("mibox4")
                .theme(LauncherConfig.THEME_AURORA)
                .splashDurationMs(4000)
                .build();

        JSONObject pub = cfg.toPublicJson();
        assertTrue(pub.getBoolean("apiAuthEnabled"));
        assertTrue(pub.getBoolean("otlpAuthConfigured"));
        assertFalse(pub.has("apiToken"));
        assertFalse(pub.has("otlpUser"));
        assertFalse(pub.has("otlpPassword"));
        assertFalse(pub.toString().contains("top-secret-token"));
        assertFalse(pub.toString().contains("super-secret-pass"));

        JSONObject stored = cfg.toStorageJson();
        LauncherConfig reloaded = LauncherConfig.fromStorageJson(stored, LauncherConfig.builder().build());
        assertEquals("top-secret-token", reloaded.apiToken);
        assertEquals("admin@example.com", reloaded.otlpUser);
        assertEquals("super-secret-pass", reloaded.otlpPassword);
        assertEquals(LauncherConfig.THEME_AURORA, reloaded.theme);
        assertEquals(4000, reloaded.splashDurationMs);
        assertTrue(reloaded.canPushOtlp());
    }

    @Test
    public void launcherStateManagesPinsHiddenAndValidatedPatches() throws Exception {
        AtomicReference<LauncherConfig> saved = new AtomicReference<>();
        LauncherState state = new LauncherState(LauncherConfig.builder().build(), saved::set);

        state.replacePins(Arrays.asList("app.tiviate", "com.stremio.one", "app.tiviate"));
        assertEquals(Arrays.asList("app.tiviate", "com.stremio.one"), state.getConfig().pinnedPackages);

        state.addPin("org.smarttube.stable", 0);
        assertEquals("org.smarttube.stable", state.getConfig().pinnedPackages.get(0));

        state.removePin("app.tiviate");
        assertEquals(Arrays.asList("org.smarttube.stable", "com.stremio.one"), state.getConfig().pinnedPackages);

        state.replaceHidden(Collections.singletonList("com.xiaomi.bloat"));
        assertEquals(Collections.singletonList("com.xiaomi.bloat"), state.getConfig().hiddenPackages);

        state.toggleHidden("com.xiaomi.bloat");
        assertTrue(state.getConfig().hiddenPackages.isEmpty());
        state.toggleHidden("com.xiaomi.bloat");
        assertEquals(1, state.getConfig().hiddenPackages.size());

        JSONObject patch = new JSONObject()
                .put("theme", "midnight")
                .put("splashEnabled", false)
                .put("splashDurationMs", 2500)
                .put("splashTitle", "Cinema TV")
                .put("splashSubtitle", "Living Room")
                .put("showClock", false)
                .put("headerTitle", "Cinema")
                .put("appsTitle", "My Apps")
                .put("settingsTitle", "TV Settings")
                .put("watermarkText", "")
                .put("shelfScale", 1.1)
                .put("logLevel", "debug")
                .put("otlpEnabled", true)
                .put("otlpEndpoint", "http://192.168.15.188/api/default/v1/metrics")
                .put("otlpHostHeader", "observe.home.arpa")
                .put("otlpIntervalSec", 30)
                .put("hostName", "mibox4-living")
                .put("environment", "homelab")
                .put("pins", new JSONArray(Collections.singletonList("com.stremio.one")));
        state.applyConfigPatch(patch);

        assertNotNull(saved.get());
        assertEquals("midnight", state.getConfig().theme);
        assertFalse(state.getConfig().splashEnabled);
        assertEquals(30, state.getConfig().otlpIntervalSec);
        assertEquals("mibox4-living", state.getConfig().hostName);

        JSONObject uiState = state.toUiStateJson("home", TelemetryStatus.idle(true, "http://x", "mibox4", 30));
        assertEquals("home", uiState.getString("activeScreen"));
        assertTrue(uiState.has("telemetry"));
    }

    @Test
    public void launcherStateRejectsInvalidInputs() throws Exception {
        LauncherState state = new LauncherState(LauncherConfig.builder().build(), null);
        expectIllegalArg(() -> state.addPin("badpkg", null));
        expectIllegalArg(() -> state.replacePins(Collections.singletonList("bad pkg")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"theme\":\"BAD THEME!\"}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"themeOverrides\":{\"colors\":{\"accent\":\"nope\"}}}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"otlpIntervalSec\":5}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"otlpEndpoint\":\"file:///etc/passwd\"}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"shelfScale\":2.5}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"splashDurationMs\":99999}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"autoUpdateCheckIntervalHours\":0}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"autoUpdateRepo\":\"invalid\"}")));
    }

    @Test
    public void changingOtlpEndpointClearsStoredCredentialsAndSyncWorks() throws Exception {
        LauncherConfig initial = LauncherConfig.builder()
                .otlpEndpoint("http://192.168.15.188/api/default/v1/metrics")
                .otlpUser("admin")
                .otlpPassword("secret")
                .build();
        LauncherState state = new LauncherState(initial, null);

        // Changing endpoint without resupplying credentials clears Basic auth to prevent exfiltration
        state.applyConfigPatch(new JSONObject()
                .put("otlpEndpoint", "https://other.example/v1/metrics")
                .put("autoUpdateEnabled", false)
                .put("autoUpdateCheckIntervalHours", 12)
                .put("autoUpdateRepo", "rodvieirasilva/rj-launcher"));
        assertFalse(state.getConfig().hasOtlpCredentials());
        assertFalse(state.getConfig().autoUpdateEnabled);
        assertEquals(12, state.getConfig().autoUpdateCheckIntervalHours);

        // External sync keeps LauncherState aligned with TV UI ConfigStore edits
        LauncherConfig external = state.getConfig().toBuilder().theme(LauncherConfig.THEME_AURORA).build();
        state.syncFromExternal(external);
        assertEquals(LauncherConfig.THEME_AURORA, state.getConfig().theme);
    }

    @Test
    public void pinsResolvesPresetsAndDynamicPackages() {
        Pins.Pin stremio = Pins.forPackage("com.stremio.one");
        assertEquals("Stremio", stremio.label);
        assertEquals("S", stremio.monogram);

        Pins.Pin dynamic = Pins.forPackage("com.netflix.ninja");
        assertEquals("Ninja", dynamic.label);
        assertEquals("NI", dynamic.monogram);
    }

    @Test
    public void operationalLimitsAndTimeoutsAreConfigurableValidatedAndPersisted() throws Exception {
        LauncherState state = new LauncherState(LauncherConfig.builder().build(), null);
        JSONObject patch = new JSONObject()
                .put("apiPort", 9090)
                .put("httpSocketTimeoutMs", 15000)
                .put("httpWorkerThreads", 6)
                .put("httpMaxQueue", 32)
                .put("httpMaxBodyBytes", 512 * 1024)
                .put("apkMaxBytes", 200L * 1024L * 1024L)
                .put("apkConnectTimeoutMs", 12000)
                .put("apkReadTimeoutMs", 45000)
                .put("apkMaxRedirects", 8)
                .put("updateApiBaseUrl", "https://api.github.com")
                .put("updateConnectTimeoutMs", 9000)
                .put("updateReadTimeoutMs", 15000)
                .put("updateMaxRedirects", 4)
                .put("otlpConnectTimeoutMs", 7000)
                .put("otlpReadTimeoutMs", 14000)
                .put("otlpMaxBackoffSec", 600)
                .put("maxAssetUploadBytes", 12 * 1024 * 1024)
                .put("maxPluginUploadBytes", 4 * 1024 * 1024)
                .put("maxApps", 180)
                .put("maxPins", 12)
                .put("maxHidden", 250)
                .put("mediaMaxWidth", 2560)
                .put("mediaMaxHeight", 1440);
        LauncherConfig updated = state.applyConfigPatch(patch);

        assertEquals(9090, updated.apiPort);
        assertEquals(15000, updated.httpSocketTimeoutMs);
        assertEquals(6, updated.httpWorkerThreads);
        assertEquals(32, updated.httpMaxQueue);
        assertEquals(512 * 1024, updated.httpMaxBodyBytes);
        assertEquals(200L * 1024L * 1024L, updated.apkMaxBytes);
        assertEquals(12000, updated.apkConnectTimeoutMs);
        assertEquals(45000, updated.apkReadTimeoutMs);
        assertEquals(8, updated.apkMaxRedirects);
        assertEquals(9000, updated.updateConnectTimeoutMs);
        assertEquals(15000, updated.updateReadTimeoutMs);
        assertEquals(4, updated.updateMaxRedirects);
        assertEquals(7000, updated.otlpConnectTimeoutMs);
        assertEquals(14000, updated.otlpReadTimeoutMs);
        assertEquals(600, updated.otlpMaxBackoffSec);
        assertEquals(12 * 1024 * 1024, updated.maxAssetUploadBytes);
        assertEquals(4 * 1024 * 1024, updated.maxPluginUploadBytes);
        assertEquals(180, updated.maxApps);
        assertEquals(12, updated.maxPins);
        assertEquals(250, updated.maxHidden);
        assertEquals(2560, updated.mediaMaxWidth);
        assertEquals(1440, updated.mediaMaxHeight);

        // Storage round-trip preserves every operational limit
        LauncherConfig reloaded = LauncherConfig.fromStorageJson(
                updated.toStorageJson(), LauncherConfig.builder().build());
        assertEquals(updated.apkMaxBytes, reloaded.apkMaxBytes);
        assertEquals(updated.apkReadTimeoutMs, reloaded.apkReadTimeoutMs);
        assertEquals(updated.httpWorkerThreads, reloaded.httpWorkerThreads);
        assertEquals(updated.maxAssetUploadBytes, reloaded.maxAssetUploadBytes);
        assertEquals(updated.mediaMaxWidth, reloaded.mediaMaxWidth);

        // Config schema exposes current values, bounds, and defaults
        JSONObject schema = state.toConfigSchemaJson();
        assertEquals("PUT /api/v1/ui/config", schema.getString("updateEndpoint"));
        assertTrue(schema.getJSONObject("fields").has("apkMaxBytes"));
        assertTrue(schema.getJSONObject("fields").has("httpWorkerThreads"));
        assertTrue(schema.getJSONObject("fields").has("maxAssetUploadBytes"));

        // Out-of-range operational values fail fast
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"apiPort\":80}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"apkMaxBytes\":100}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"apkMaxRedirects\":99}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"httpWorkerThreads\":0}")));
        expectIllegalArg(() -> state.applyConfigPatch(new JSONObject("{\"updateApiBaseUrl\":\"http://insecure.example\"}")));
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void expectIllegalArg(ThrowingRunnable fn) {
        try {
            fn.run();
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        } catch (Exception other) {
            fail("Expected IllegalArgumentException but got " + other);
        }
    }
}
