package app.mibox.launcher.config;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.mibox.launcher.theme.ThemeTokens;

/**
 * Immutable runtime configuration for RJ Super Launcher:
 * embedded LAN API/MCP server, OpenObserve OTLP hostmetrics reporter, and UI/shelf preferences.
 */
public final class LauncherConfig {

    public static final String THEME_NAVY = "navy";
    public static final String THEME_MIDNIGHT = "midnight";
    public static final String THEME_AURORA = "aurora";
    public static final List<String> VALID_THEMES = Collections.unmodifiableList(
            Arrays.asList(THEME_NAVY, THEME_MIDNIGHT, THEME_AURORA));

    public static final List<String> DEFAULT_PINS = Collections.unmodifiableList(
            Arrays.asList("com.stremio.one", "org.smarttube.stable", "app.tiviate"));

    public static final String DEFAULT_UPDATE_REPO = "rodvieirasilva/rj-launcher";

    public final int apiPort;
    public final String apiToken;
    public final boolean apiEnabled;

    public final boolean otlpEnabled;
    public final String otlpEndpoint;
    public final String otlpHostHeader;
    public final String otlpUser;
    public final String otlpPassword;
    public final String hostName;
    public final String environment;
    public final int otlpIntervalSec;

    public final boolean autoUpdateEnabled;
    public final boolean autoUpdateAutoInstall;
    public final String autoUpdateRepo;
    public final int autoUpdateCheckIntervalHours;

    public final String theme;
    public final String themeOverridesJson;
    public final boolean splashEnabled;
    public final int splashDurationMs;
    public final boolean showClock;
    public final String watermarkText;
    public final float shelfScale;
    public final String logLevel;

    public final List<String> pinnedPackages;
    public final List<String> hiddenPackages;
    public final List<ManagedAppSpec> managedApps;

    private LauncherConfig(Builder b) {
        this.apiPort = clamp(b.apiPort, 1024, 65535);
        this.apiToken = nonNull(b.apiToken);
        this.apiEnabled = b.apiEnabled;

        this.otlpEnabled = b.otlpEnabled;
        this.otlpEndpoint = nonNull(b.otlpEndpoint);
        this.otlpHostHeader = nonNull(b.otlpHostHeader);
        this.otlpUser = nonNull(b.otlpUser);
        this.otlpPassword = nonNull(b.otlpPassword);
        this.hostName = b.hostName == null || b.hostName.trim().isEmpty() ? "mibox4" : b.hostName.trim();
        this.environment = b.environment == null || b.environment.trim().isEmpty() ? "homelab" : b.environment.trim();
        this.otlpIntervalSec = clamp(b.otlpIntervalSec, 15, 3600);

        this.autoUpdateEnabled = b.autoUpdateEnabled;
        this.autoUpdateAutoInstall = b.autoUpdateAutoInstall;
        this.autoUpdateRepo = b.autoUpdateRepo == null || b.autoUpdateRepo.trim().isEmpty()
                ? DEFAULT_UPDATE_REPO : b.autoUpdateRepo.trim();
        this.autoUpdateCheckIntervalHours = clamp(b.autoUpdateCheckIntervalHours, 1, 168);

        String normalizedTheme = b.theme != null ? b.theme.trim().toLowerCase(Locale.US) : THEME_NAVY;
        this.theme = ThemeTokens.isValidId(normalizedTheme) ? normalizedTheme : THEME_NAVY;
        this.themeOverridesJson = nonNull(b.themeOverridesJson);
        this.splashEnabled = b.splashEnabled;
        this.splashDurationMs = clamp(b.splashDurationMs, 0, 30000);
        this.showClock = b.showClock;
        this.watermarkText = b.watermarkText == null ? "R♥J" : b.watermarkText.trim();
        this.shelfScale = Math.max(0.8f, Math.min(1.25f, b.shelfScale));
        this.logLevel = b.logLevel == null || b.logLevel.trim().isEmpty() ? "info" : b.logLevel.trim();

        this.pinnedPackages = Collections.unmodifiableList(new ArrayList<>(b.pinnedPackages));
        this.hiddenPackages = Collections.unmodifiableList(new ArrayList<>(b.hiddenPackages));
        this.managedApps = Collections.unmodifiableList(new ArrayList<>(b.managedApps));
    }

    public static Builder builder() {
        return new Builder();
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    public boolean hasApiAuth() {
        return !apiToken.isEmpty();
    }

    public boolean hasOtlpCredentials() {
        return !otlpUser.isEmpty() && !otlpPassword.isEmpty();
    }

    public boolean canPushOtlp() {
        return otlpEnabled && !otlpEndpoint.isEmpty();
    }

    public JSONObject parsedThemeOverrides() {
        if (themeOverridesJson.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(themeOverridesJson);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** Public/redacted view safe to expose over REST API and MCP (never contains passwords or tokens). */
    public JSONObject toPublicJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("apiEnabled", apiEnabled);
        o.put("apiPort", apiPort);
        o.put("apiAuthEnabled", hasApiAuth());

        o.put("otlpEnabled", otlpEnabled);
        o.put("otlpEndpoint", otlpEndpoint);
        o.put("otlpHostHeader", otlpHostHeader);
        o.put("otlpAuthConfigured", hasOtlpCredentials());
        o.put("hostName", hostName);
        o.put("environment", environment);
        o.put("otlpIntervalSec", otlpIntervalSec);

        o.put("autoUpdateEnabled", autoUpdateEnabled);
        o.put("autoUpdateAutoInstall", autoUpdateAutoInstall);
        o.put("autoUpdateRepo", autoUpdateRepo);
        o.put("autoUpdateCheckIntervalHours", autoUpdateCheckIntervalHours);

        o.put("theme", theme);
        o.put("themeOverrides", parsedThemeOverrides());
        o.put("splashEnabled", splashEnabled);
        o.put("splashDurationMs", splashDurationMs);
        o.put("showClock", showClock);
        o.put("watermarkText", watermarkText);
        o.put("shelfScale", shelfScale);
        o.put("logLevel", logLevel);

        o.put("pins", new JSONArray(pinnedPackages));
        o.put("hidden", new JSONArray(hiddenPackages));
        JSONArray managed = new JSONArray();
        for (ManagedAppSpec spec : managedApps) {
            managed.put(spec.toJson());
        }
        o.put("managedApps", managed);
        return o;
    }

    /** Full serialization for local app-private persistence only. */
    public JSONObject toStorageJson() throws JSONException {
        JSONObject o = toPublicJson();
        o.put("apiToken", apiToken);
        o.put("otlpUser", otlpUser);
        o.put("otlpPassword", otlpPassword);
        return o;
    }

    public static LauncherConfig fromStorageJson(JSONObject o, LauncherConfig defaults) {
        if (o == null) return defaults;
        Builder b = defaults.toBuilder();
        if (o.has("apiEnabled")) b.apiEnabled(o.optBoolean("apiEnabled", defaults.apiEnabled));
        if (o.has("apiPort")) b.apiPort(o.optInt("apiPort", defaults.apiPort));
        if (o.has("apiToken")) b.apiToken(o.optString("apiToken", defaults.apiToken));
        if (o.has("otlpEnabled")) b.otlpEnabled(o.optBoolean("otlpEnabled", defaults.otlpEnabled));
        if (o.has("otlpEndpoint")) b.otlpEndpoint(o.optString("otlpEndpoint", defaults.otlpEndpoint));
        if (o.has("otlpHostHeader")) b.otlpHostHeader(o.optString("otlpHostHeader", defaults.otlpHostHeader));
        if (o.has("otlpUser")) b.otlpUser(o.optString("otlpUser", defaults.otlpUser));
        if (o.has("otlpPassword")) b.otlpPassword(o.optString("otlpPassword", defaults.otlpPassword));
        if (o.has("hostName")) b.hostName(o.optString("hostName", defaults.hostName));
        if (o.has("environment")) b.environment(o.optString("environment", defaults.environment));
        if (o.has("otlpIntervalSec")) b.otlpIntervalSec(o.optInt("otlpIntervalSec", defaults.otlpIntervalSec));
        if (o.has("autoUpdateEnabled")) {
            b.autoUpdateEnabled(o.optBoolean("autoUpdateEnabled", defaults.autoUpdateEnabled));
        }
        if (o.has("autoUpdateAutoInstall")) {
            b.autoUpdateAutoInstall(o.optBoolean("autoUpdateAutoInstall", defaults.autoUpdateAutoInstall));
        }
        if (o.has("autoUpdateRepo")) {
            b.autoUpdateRepo(o.optString("autoUpdateRepo", defaults.autoUpdateRepo));
        }
        if (o.has("autoUpdateCheckIntervalHours")) {
            b.autoUpdateCheckIntervalHours(
                    o.optInt("autoUpdateCheckIntervalHours", defaults.autoUpdateCheckIntervalHours));
        }
        if (o.has("theme")) b.theme(o.optString("theme", defaults.theme));
        if (o.has("themeOverrides")) {
            JSONObject ov = o.optJSONObject("themeOverrides");
            b.themeOverridesJson(ov != null && ov.length() > 0 ? ov.toString() : "");
        }
        if (o.has("splashEnabled")) b.splashEnabled(o.optBoolean("splashEnabled", defaults.splashEnabled));
        if (o.has("splashDurationMs")) b.splashDurationMs(o.optInt("splashDurationMs", defaults.splashDurationMs));
        if (o.has("showClock")) b.showClock(o.optBoolean("showClock", defaults.showClock));
        if (o.has("watermarkText")) b.watermarkText(o.optString("watermarkText", defaults.watermarkText));
        if (o.has("shelfScale")) b.shelfScale((float) o.optDouble("shelfScale", defaults.shelfScale));
        if (o.has("logLevel")) b.logLevel(o.optString("logLevel", defaults.logLevel));
        if (o.has("pins")) b.pinnedPackages(readStringList(o.optJSONArray("pins")));
        if (o.has("hidden")) b.hiddenPackages(readStringList(o.optJSONArray("hidden")));
        if (o.has("managedApps")) b.managedApps(readManagedApps(o.optJSONArray("managedApps")));
        return b.build();
    }

    private static List<ManagedAppSpec> readManagedApps(JSONArray arr) {
        List<ManagedAppSpec> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            try {
                list.add(ManagedAppSpec.fromJson(obj));
            } catch (IllegalArgumentException ignored) {
                // skip corrupt saved entry
            }
        }
        return list;
    }

    private static List<String> readStringList(JSONArray arr) {
        List<String> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, "").trim();
            if (!v.isEmpty() && !list.contains(v)) {
                list.add(v);
            }
        }
        return list;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String nonNull(String s) {
        return s == null ? "" : s.trim();
    }

    public static final class Builder {
        private int apiPort = 8788;
        private String apiToken = "";
        private boolean apiEnabled = true;

        private boolean otlpEnabled = true;
        private String otlpEndpoint = "";
        private String otlpHostHeader = "observe.home.arpa";
        private String otlpUser = "";
        private String otlpPassword = "";
        private String hostName = "mibox4";
        private String environment = "homelab";
        private int otlpIntervalSec = 60;

        private boolean autoUpdateEnabled = true;
        private boolean autoUpdateAutoInstall = false;
        private String autoUpdateRepo = DEFAULT_UPDATE_REPO;
        private int autoUpdateCheckIntervalHours = 6;

        private String theme = THEME_NAVY;
        private String themeOverridesJson = "";
        private boolean splashEnabled = true;
        private int splashDurationMs = 10000;
        private boolean showClock = true;
        private String watermarkText = "R♥J";
        private float shelfScale = 1.0f;
        private String logLevel = "info";

        private List<String> pinnedPackages = new ArrayList<>(DEFAULT_PINS);
        private List<String> hiddenPackages = new ArrayList<>();
        private List<ManagedAppSpec> managedApps = new ArrayList<>();

        public Builder() {}

        private Builder(LauncherConfig src) {
            this.apiPort = src.apiPort;
            this.apiToken = src.apiToken;
            this.apiEnabled = src.apiEnabled;
            this.otlpEnabled = src.otlpEnabled;
            this.otlpEndpoint = src.otlpEndpoint;
            this.otlpHostHeader = src.otlpHostHeader;
            this.otlpUser = src.otlpUser;
            this.otlpPassword = src.otlpPassword;
            this.hostName = src.hostName;
            this.environment = src.environment;
            this.otlpIntervalSec = src.otlpIntervalSec;
            this.autoUpdateEnabled = src.autoUpdateEnabled;
            this.autoUpdateAutoInstall = src.autoUpdateAutoInstall;
            this.autoUpdateRepo = src.autoUpdateRepo;
            this.autoUpdateCheckIntervalHours = src.autoUpdateCheckIntervalHours;
            this.theme = src.theme;
            this.themeOverridesJson = src.themeOverridesJson;
            this.splashEnabled = src.splashEnabled;
            this.splashDurationMs = src.splashDurationMs;
            this.showClock = src.showClock;
            this.watermarkText = src.watermarkText;
            this.shelfScale = src.shelfScale;
            this.logLevel = src.logLevel;
            this.pinnedPackages = new ArrayList<>(src.pinnedPackages);
            this.hiddenPackages = new ArrayList<>(src.hiddenPackages);
            this.managedApps = new ArrayList<>(src.managedApps);
        }

        public Builder apiPort(int v) { this.apiPort = v; return this; }
        public Builder apiToken(String v) { this.apiToken = v; return this; }
        public Builder apiEnabled(boolean v) { this.apiEnabled = v; return this; }
        public Builder otlpEnabled(boolean v) { this.otlpEnabled = v; return this; }
        public Builder otlpEndpoint(String v) { this.otlpEndpoint = v; return this; }
        public Builder otlpHostHeader(String v) { this.otlpHostHeader = v; return this; }
        public Builder otlpUser(String v) { this.otlpUser = v; return this; }
        public Builder otlpPassword(String v) { this.otlpPassword = v; return this; }
        public Builder hostName(String v) { this.hostName = v; return this; }
        public Builder environment(String v) { this.environment = v; return this; }
        public Builder otlpIntervalSec(int v) { this.otlpIntervalSec = v; return this; }
        public Builder autoUpdateEnabled(boolean v) { this.autoUpdateEnabled = v; return this; }
        public Builder autoUpdateAutoInstall(boolean v) { this.autoUpdateAutoInstall = v; return this; }
        public Builder autoUpdateRepo(String v) { this.autoUpdateRepo = v; return this; }
        public Builder autoUpdateCheckIntervalHours(int v) { this.autoUpdateCheckIntervalHours = v; return this; }
        public Builder theme(String v) { this.theme = v; return this; }
        public Builder themeOverridesJson(String v) { this.themeOverridesJson = v; return this; }
        public Builder splashEnabled(boolean v) { this.splashEnabled = v; return this; }
        public Builder splashDurationMs(int v) { this.splashDurationMs = v; return this; }
        public Builder showClock(boolean v) { this.showClock = v; return this; }
        public Builder watermarkText(String v) { this.watermarkText = v; return this; }
        public Builder shelfScale(float v) { this.shelfScale = v; return this; }
        public Builder logLevel(String v) { this.logLevel = v; return this; }
        public Builder pinnedPackages(List<String> v) {
            this.pinnedPackages = v != null ? new ArrayList<>(v) : new ArrayList<String>();
            return this;
        }
        public Builder hiddenPackages(List<String> v) {
            this.hiddenPackages = v != null ? new ArrayList<>(v) : new ArrayList<String>();
            return this;
        }
        public Builder managedApps(List<ManagedAppSpec> v) {
            this.managedApps = v != null ? new ArrayList<>(v) : new ArrayList<ManagedAppSpec>();
            return this;
        }

        public LauncherConfig build() {
            return new LauncherConfig(this);
        }
    }
}
