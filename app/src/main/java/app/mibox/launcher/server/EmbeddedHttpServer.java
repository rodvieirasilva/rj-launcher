package app.mibox.launcher.server;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.mibox.launcher.config.LauncherConfig;
import app.mibox.launcher.core.AppLogger;
import fi.iki.elonen.NanoHTTPD;

/**
 * Embedded LAN HTTP/1.1 & MCP server backed by NanoHTTPD (~55 KB, zero transitive dependencies)
 * with configurable worker pool ({@link BoundedHttpExecutor}), socket timeout, and live per-request body caps.
 */
public final class EmbeddedHttpServer {

    public interface ConfigSupplier {
        LauncherConfig get();
    }

    private static final String TAG = "EmbeddedHttpServer";

    private final String bindHost;
    private final int requestedPort;
    private final ApiRouter router;
    private final ConfigSupplier configSupplier;
    private final int socketTimeoutMs;
    private final int workerThreads;
    private final int maxQueue;

    private NanoAdapter nano;
    private BoundedHttpExecutor asyncRunner;

    public EmbeddedHttpServer(String bindHost, int port, ApiRouter router) {
        this(bindHost, port, router, () -> LauncherConfig.builder().apiPort(port).build());
    }

    public EmbeddedHttpServer(String bindHost, int port, ApiRouter router, ConfigSupplier configSupplier) {
        this.bindHost = bindHost != null ? bindHost : "0.0.0.0";
        this.requestedPort = port;
        this.router = router;
        this.configSupplier = configSupplier != null
                ? configSupplier
                : () -> LauncherConfig.builder().apiPort(port).build();
        LauncherConfig initial = this.configSupplier.get();
        this.socketTimeoutMs = initial.httpSocketTimeoutMs;
        this.workerThreads = initial.httpWorkerThreads;
        this.maxQueue = initial.httpMaxQueue;
    }

    public synchronized void start() throws IOException {
        if (isRunning()) return;
        asyncRunner = new BoundedHttpExecutor(workerThreads, maxQueue);
        nano = new NanoAdapter(bindHost, requestedPort, router, configSupplier);
        nano.setAsyncRunner(asyncRunner);
        nano.start(socketTimeoutMs, true);
        AppLogger.info(TAG, "Started NanoHTTPD LAN API/MCP server on " + bindHost + ":" + getBoundPort()
                + " workers=" + workerThreads + " queue=" + maxQueue + " timeoutMs=" + socketTimeoutMs);
    }

    public int getBoundPort() {
        NanoAdapter cur = nano;
        return cur != null && cur.getListeningPort() > 0 ? cur.getListeningPort() : requestedPort;
    }

    public int getSocketTimeoutMs() { return socketTimeoutMs; }
    public int getWorkerThreads() { return workerThreads; }
    public int getMaxQueue() { return maxQueue; }

    public boolean isRunning() {
        NanoAdapter cur = nano;
        return cur != null && cur.isAlive();
    }

    public synchronized void stop() {
        if (nano != null) {
            nano.stop();
            nano = null;
        }
        if (asyncRunner != null) {
            asyncRunner.shutdown();
            asyncRunner = null;
        }
        AppLogger.info(TAG, "Stopped NanoHTTPD LAN API/MCP server");
    }

    private static final class NanoAdapter extends NanoHTTPD {
        private final ApiRouter router;
        private final ConfigSupplier configSupplier;

        NanoAdapter(String hostname, int port, ApiRouter router, ConfigSupplier configSupplier) {
            super(hostname, port);
            this.router = router;
            this.configSupplier = configSupplier;
        }

        @Override
        public Response serve(IHTTPSession session) {
            String method = session.getMethod() != null ? session.getMethod().name() : "GET";
            String uri = session.getUri() != null ? session.getUri() : "/";
            Map<String, String> headers = session.getHeaders() != null
                    ? session.getHeaders() : Collections.<String, String>emptyMap();

            LauncherConfig liveCfg = configSupplier.get();
            boolean isAssetUpload = "PUT".equalsIgnoreCase(method) && uri.startsWith("/api/v1/themes/assets/");
            int maxBodyBytes = isAssetUpload ? liveCfg.maxAssetUploadBytes : liveCfg.httpMaxBodyBytes;

            byte[] rawBody;
            try {
                rawBody = readBoundedBodyBytes(session, headers, maxBodyBytes);
            } catch (PayloadTooLargeException e) {
                return toNanoResponse(HttpResponse.problem(413, "payload_too_large", "Payload Too Large", e.getMessage()));
            } catch (IllegalArgumentException e) {
                return toNanoResponse(HttpResponse.problem(400, "bad_request", "Bad Request", e.getMessage()));
            } catch (IOException e) {
                return toNanoResponse(HttpResponse.problem(400, "read_error", "Bad Request", "Failed to read request body"));
            }

            Map<String, String> query = flattenQuery(session.getParameters());
            HttpRequest req = new HttpRequest(method, uri, query, headers, rawBody, !isAssetUpload);
            return toNanoResponse(router.route(req));
        }

        private static byte[] readBoundedBodyBytes(
                IHTTPSession session, Map<String, String> headers, int maxBodyBytes) throws IOException {
            String clHeader = headers.get("content-length");
            String teHeader = headers.get("transfer-encoding");
            boolean hasBodyMethod = session.getMethod() == Method.POST
                    || session.getMethod() == Method.PUT
                    || session.getMethod() == Method.PATCH
                    || session.getMethod() == Method.DELETE;

            if (clHeader != null) {
                int contentLength;
                try {
                    contentLength = Integer.parseInt(clHeader.trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Invalid Content-Length header");
                }
                if (contentLength < 0 || contentLength > maxBodyBytes) {
                    throw new PayloadTooLargeException("Request body exceeds " + maxBodyBytes + " bytes");
                }
                if (contentLength == 0) return new byte[0];
                InputStream in = session.getInputStream();
                byte[] buf = new byte[contentLength];
                int offset = 0;
                while (offset < contentLength) {
                    int n = in.read(buf, offset, contentLength - offset);
                    if (n < 0) throw new IllegalArgumentException("Incomplete request body");
                    offset += n;
                }
                return buf;
            }
            if (teHeader != null && teHeader.toLowerCase(Locale.US).contains("chunked") && hasBodyMethod) {
                throw new IllegalArgumentException("Transfer-Encoding: chunked is not supported; send Content-Length");
            }
            return new byte[0];
        }

        private static Map<String, String> flattenQuery(Map<String, List<String>> params) {
            if (params == null || params.isEmpty()) return Collections.emptyMap();
            Map<String, String> flat = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> entry : params.entrySet()) {
                List<String> vals = entry.getValue();
                if (vals != null && !vals.isEmpty()) flat.put(entry.getKey(), vals.get(0));
            }
            return flat;
        }

        private static Response toNanoResponse(final HttpResponse resp) {
            Response.IStatus status = new Response.IStatus() {
                @Override public String getDescription() { return resp.status + " " + HttpResponse.reasonPhrase(resp.status); }
                @Override public int getRequestStatus() { return resp.status; }
            };
            String mime = resp.contentType != null ? resp.contentType : "application/octet-stream";
            Response nanoResp = newFixedLengthResponse(
                    status, mime, new ByteArrayInputStream(resp.body), resp.body.length);
            nanoResp.setKeepAlive(false);
            nanoResp.addHeader("Connection", "close");
            for (Map.Entry<String, String> h : resp.headers.entrySet()) {
                nanoResp.addHeader(h.getKey(), h.getValue());
            }
            return nanoResp;
        }
    }

    private static final class PayloadTooLargeException extends IOException {
        PayloadTooLargeException(String message) { super(message); }
    }
}
