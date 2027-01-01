package app.mibox.launcher.config;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import app.mibox.launcher.BuildConfig;
import app.mibox.launcher.core.AnalyticsEvents;
import app.mibox.launcher.core.AppLogger;
import app.mibox.launcher.core.ObservabilityResource;

/**
 * Persists {@link LauncherConfig} atomically in app-private storage (excluded from Android Auto Backup)
 * and broadcasts updates to live listeners (MainActivity, OtlpReporter, EmbeddedHttpServer).
 */
public final class ConfigStore {

    public interface Listener {
        void onConfigChanged(LauncherConfig updated);
    }

    private static final String TAG = "ConfigStore";
    private static final String PREFS = "rj_super_launcher_cfg";
    private static final String KEY_JSON = "config_json_v1";
    private static final String OVERRIDE_FILE = "super-launcher-config.json";

    private static volatile ConfigStore instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile LauncherConfig current;

    private ConfigStore(Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.current = loadInitial();
    }

    public static ConfigStore getInstance(Context context) {
        if (instance == null) {
            synchronized (ConfigStore.class) {
                if (instance == null) {
                    instance = new ConfigStore(context);
                }
            }
        }
        return instance;
    }

    public static LauncherConfig buildTimeDefaults() {
        return LauncherConfig.builder()
                .apiPort(BuildConfig.DEFAULT_API_PORT)
                .otlpEndpoint(BuildConfig.DEFAULT_OTLP_ENDPOINT)
                .otlpHostHeader(BuildConfig.DEFAULT_OTLP_HOST_HEADER)
                .hostName(BuildConfig.DEFAULT_OTLP_HOST_NAME)
                .environment(BuildConfig.DEFAULT_OBSERVABILITY_ENV)
                .otlpEnabled(!BuildConfig.DEFAULT_OTLP_ENDPOINT.isEmpty())
                .observabilityEnabled(BuildConfig.DEFAULT_OBSERVABILITY_ENABLED)
                .otlpLogsEnabled(BuildConfig.DEFAULT_OTLP_LOGS_ENABLED)
                .otlpLogsEndpoint(BuildConfig.DEFAULT_OTLP_LOGS_ENDPOINT)
                .otlpLogsStream(BuildConfig.DEFAULT_OTLP_LOGS_STREAM)
                .build();
    }

    private static void applyLoggerConfig(LauncherConfig config) {
        AppLogger.setLevel(AppLogger.Level.parse(config.logLevel, AppLogger.Level.INFO));
        AppLogger.setResource(new ObservabilityResource(
                BuildConfig.DEFAULT_OBSERVABILITY_SERVICE,
                config.environment,
                config.hostName,
                BuildConfig.DEFAULT_OBSERVABILITY_VERSION,
                BuildConfig.DEFAULT_OBSERVABILITY_GIT_SHA,
                BuildConfig.DEFAULT_OBSERVABILITY_RELEASE_DATETIME));
    }

    public LauncherConfig get() {
        return current;
    }

    public synchronized void save(LauncherConfig config) {
        if (config == null) return;
        LauncherConfig previous = this.current;
        this.current = config;
        applyLoggerConfig(config);
        try {
            String raw = config.toStorageJson().toString();
            prefs.edit().putString(KEY_JSON, raw).apply();
            writeAtomicFile(new File(appContext.getFilesDir(), OVERRIDE_FILE), raw);
        } catch (JSONException | IOException e) {
            AppLogger.error(TAG, "Failed to persist launcher config", e);
        }
        for (Listener l : listeners) {
            try {
                l.onConfigChanged(config);
            } catch (RuntimeException e) {
                AppLogger.error(TAG, "Config listener threw", e);
            }
        }
        AnalyticsEvents.trackConfigChange(previous, config);
    }

    public void addListener(Listener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private LauncherConfig loadInitial() {
        LauncherConfig defaults = buildTimeDefaults();
        applyLoggerConfig(defaults);
        String raw = prefs.getString(KEY_JSON, null);
        if (raw == null) {
            raw = readFileIfExists(new File(appContext.getFilesDir(), OVERRIDE_FILE));
        }
        if (raw == null || raw.trim().isEmpty()) {
            return defaults;
        }
        try {
            LauncherConfig loaded = LauncherConfig.fromStorageJson(new JSONObject(raw), defaults);
            applyLoggerConfig(loaded);
            return loaded;
        } catch (JSONException e) {
            AppLogger.warn(TAG, "Corrupt saved config; falling back to defaults");
            return defaults;
        }
    }

    private static void writeAtomicFile(File target, String content) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        }
        if (!tmp.renameTo(target)) {
            if (target.exists() && target.delete() && tmp.renameTo(target)) {
                return;
            }
            throw new IOException("Atomic rename failed for " + target.getName());
        }
    }

    private static String readFileIfExists(File file) {
        if (!file.exists() || !file.isFile() || file.length() > 128 * 1024) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buf = new byte[(int) file.length()];
            int read = 0;
            while (read < buf.length) {
                int n = fis.read(buf, read, buf.length - read);
                if (n < 0) break;
                read += n;
            }
            return new String(buf, 0, read, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
