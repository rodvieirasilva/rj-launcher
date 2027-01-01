package app.mibox.launcher.config;

import org.json.JSONObject;
import org.junit.Test;

import app.mibox.launcher.domain.LauncherState;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ObservabilityConfigTest {

    @Test
    public void observabilityDefaultsAreOffAndResolvedEndpointFallsBackCorrectly() {
        LauncherConfig defaults = LauncherConfig.builder().build();
        assertFalse(defaults.observabilityEnabled);
        assertFalse(defaults.otlpLogsEnabled);
        assertFalse(defaults.canShipOtlpLogs());
        assertEquals(LauncherConfig.DEFAULT_OTLP_LOGS_ENDPOINT, defaults.resolvedOtlpLogsEndpoint());
        assertEquals(LauncherConfig.DEFAULT_OTLP_LOGS_STREAM, defaults.resolvedOtlpLogsStream());

        LauncherConfig derived = LauncherConfig.builder()
                .otlpEndpoint("http://192.168.15.188/api/default/v1/metrics")
                .otlpLogsEndpoint("")
                .build();
        assertEquals("http://192.168.15.188/api/default/v1/logs", derived.resolvedOtlpLogsEndpoint());

        LauncherConfig explicit = derived.toBuilder()
                .otlpLogsEndpoint("http://observe.home.arpa/api/default/v1/logs")
                .build();
        assertEquals("http://observe.home.arpa/api/default/v1/logs", explicit.resolvedOtlpLogsEndpoint());

        LauncherConfig logsOnly = explicit.toBuilder().otlpLogsEnabled(true).observabilityEnabled(false).build();
        assertFalse(logsOnly.canShipOtlpLogs());
        LauncherConfig bothOn = logsOnly.toBuilder().observabilityEnabled(true).build();
        assertTrue(bothOn.canShipOtlpLogs());
        assertFalse(bothOn.toBuilder().otlpLogsEnabled(false).build().canShipOtlpLogs());
    }

    @Test
    public void observabilityConfigIsValidatedPatchedPersistedAndExposedInSchema() throws Exception {
        LauncherState state = new LauncherState(LauncherConfig.builder().build(), null);
        JSONObject patch = new JSONObject()
                .put("observabilityEnabled", true)
                .put("otlpLogsEnabled", true)
                .put("otlpLogsEndpoint", "http://observe.home.arpa/api/default/v1/logs")
                .put("otlpLogsStream", "homelab_logs")
                .put("otlpLogsQueueCapacity", 128)
                .put("otlpLogsBatchSize", 10)
                .put("otlpLogsFlushIntervalMs", 500)
                .put("otlpLogsMaxRetries", 3);
        LauncherConfig updated = state.applyConfigPatch(patch);

        assertTrue(updated.observabilityEnabled);
        assertTrue(updated.otlpLogsEnabled);
        assertEquals("http://observe.home.arpa/api/default/v1/logs", updated.otlpLogsEndpoint);
        assertEquals("homelab_logs", updated.otlpLogsStream);
        assertEquals(128, updated.otlpLogsQueueCapacity);
        assertEquals(10, updated.otlpLogsBatchSize);
        assertEquals(500, updated.otlpLogsFlushIntervalMs);
        assertEquals(3, updated.otlpLogsMaxRetries);
        assertTrue(updated.canShipOtlpLogs());

        JSONObject publicJson = updated.toPublicJson();
        assertTrue(publicJson.getBoolean("observabilityEnabled"));
        assertTrue(publicJson.getBoolean("otlpLogsEnabled"));
        assertEquals("homelab_logs", publicJson.getString("otlpLogsStream"));
        assertFalse(publicJson.has("otlpPassword"));

        LauncherConfig reloaded = LauncherConfig.fromStorageJson(
                updated.toStorageJson(), LauncherConfig.builder().build());
        assertTrue(reloaded.observabilityEnabled);
        assertEquals(128, reloaded.otlpLogsQueueCapacity);
        assertEquals(3, reloaded.otlpLogsMaxRetries);

        JSONObject fields = state.toConfigSchemaJson().getJSONObject("fields");
        assertTrue(fields.has("observabilityEnabled"));
        assertTrue(fields.has("otlpLogsEnabled"));
        assertTrue(fields.has("otlpLogsEndpoint"));
        assertTrue(fields.has("otlpLogsStream"));
        assertTrue(fields.has("otlpLogsQueueCapacity"));
        assertTrue(fields.has("otlpLogsBatchSize"));
        assertTrue(fields.has("otlpLogsFlushIntervalMs"));
        assertTrue(fields.has("otlpLogsMaxRetries"));

        expectIllegalArg(() -> state.applyConfigPatch(
                new JSONObject("{\"otlpLogsEndpoint\":\"file:///etc/passwd\"}")));
        expectIllegalArg(() -> state.applyConfigPatch(
                new JSONObject("{\"otlpLogsStream\":\"bad stream!\"}")));
        expectIllegalArg(() -> state.applyConfigPatch(
                new JSONObject("{\"otlpLogsQueueCapacity\":4}")));
        expectIllegalArg(() -> state.applyConfigPatch(
                new JSONObject("{\"otlpLogsBatchSize\":0}")));
        expectIllegalArg(() -> state.applyConfigPatch(
                new JSONObject("{\"otlpLogsFlushIntervalMs\":50}")));
        expectIllegalArg(() -> state.applyConfigPatch(
                new JSONObject("{\"otlpLogsMaxRetries\":9}")));

        // Empty endpoint resets to dynamic resolution from the metrics endpoint/default
        LauncherConfig reset = state.applyConfigPatch(
                new JSONObject("{\"otlpLogsEndpoint\":\"\"}"));
        assertEquals("", reset.otlpLogsEndpoint);
        assertEquals(LauncherConfig.DEFAULT_OTLP_LOGS_ENDPOINT, reset.resolvedOtlpLogsEndpoint());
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
