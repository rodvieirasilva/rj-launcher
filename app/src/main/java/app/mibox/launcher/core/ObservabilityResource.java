package app.mibox.launcher.core;

/**
 * Immutable resource identity attached to every structured log record and OTLP log resource:
 * service, environment, host, version, git SHA, and release timestamp.
 * Values come from runtime configuration and build metadata, never from per-call literals.
 */
public final class ObservabilityResource {

    public static final String DEFAULT_SERVICE = "rj-super-launcher";
    public static final String DEFAULT_ENVIRONMENT = "homelab";
    public static final String DEFAULT_HOST = "mibox4";
    public static final String DEFAULT_VERSION = "dev";
    public static final String DEFAULT_GIT_SHA = "unknown";
    public static final String DEFAULT_RELEASE_DATETIME = "unknown";

    public final String service;
    public final String environment;
    public final String hostName;
    public final String version;
    public final String gitSha;
    public final String releaseDatetime;

    public ObservabilityResource(
            String service,
            String environment,
            String hostName,
            String version,
            String gitSha,
            String releaseDatetime) {
        this.service = nonEmpty(service, DEFAULT_SERVICE);
        this.environment = nonEmpty(environment, DEFAULT_ENVIRONMENT);
        this.hostName = nonEmpty(hostName, DEFAULT_HOST);
        this.version = nonEmpty(version, DEFAULT_VERSION);
        this.gitSha = nonEmpty(gitSha, DEFAULT_GIT_SHA);
        this.releaseDatetime = nonEmpty(releaseDatetime, DEFAULT_RELEASE_DATETIME);
    }

    public static ObservabilityResource defaults() {
        return new ObservabilityResource(
                DEFAULT_SERVICE, DEFAULT_ENVIRONMENT, DEFAULT_HOST,
                DEFAULT_VERSION, DEFAULT_GIT_SHA, DEFAULT_RELEASE_DATETIME);
    }

    private static String nonEmpty(String value, String fallback) {
        if (value == null) return fallback;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }
}
