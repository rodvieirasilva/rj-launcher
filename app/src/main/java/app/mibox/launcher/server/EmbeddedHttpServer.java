package app.mibox.launcher.server;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import app.mibox.launcher.core.AppLogger;
import fi.iki.elonen.NanoHTTPD;

/**
 * Embedded LAN HTTP/1.1 & MCP server backed by NanoHTTPD (~55 KB, zero transitive dependencies)
 * with a bounded 4-worker thread pool, strict 256 KB body size cap, and graceful shutdown.
 */
public final class EmbeddedHttpServer {

    private static final String TAG = "EmbeddedHttpServer";
    private static final int SOCKET_TIMEOUT_MS = 10000;
    private static final int WORKER_THREADS = 4;
    private static final int MAX_QUEUE = 16;

    private final String bindHost;
    private final int requestedPort;
    private final ApiRouter router;

    private NanoAdapter nano;
    private BoundedAsyncRunner asyncRunner;

    public EmbeddedHttpServer(String bindHost, int port, ApiRouter router) {
        this.bindHost = bindHost != null ? bindHost : "0.0.0.0";
        this.requestedPort = port;
        this.router = router;
    }

    public synchronized void start() throws IOException {
        if (isRunning()) return;
        asyncRunner = new BoundedAsyncRunner();
        nano = new NanoAdapter(bindHost, requestedPort, router);
        nano.setAsyncRunner(asyncRunner);
        nano.start(SOCKET_TIMEOUT_MS, true);
        AppLogger.info(TAG, "Started NanoHTTPD LAN API/MCP server on " + bindHost + ":" + getBoundPort());
    }

    public int getBoundPort() {
        NanoAdapter cur = nano;
        if (cur != null && cur.getListeningPort() > 0) {
            return cur.getListeningPort();
        }
        return requestedPort;
    }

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

        NanoAdapter(String hostname, int port, ApiRouter router) {
            super(hostname, port);
            this.router = router;
        }

        @Override
        public Response serve(IHTTPSession session) {
            String method = session.getMethod() != null ? session.getMethod().name() : "GET";
            Map<String, String> headers = session.getHeaders() != null
                    ? session.getHeaders() : Collections.<String, String>emptyMap();

            String body;
            try {
                body = readBoundedBody(session, headers);
            } catch (PayloadTooLargeException e) {
                return toNanoResponse(HttpResponse.problem(413, "payload_too_large",
                        "Payload Too Large", e.getMessage()));
            } catch (IllegalArgumentException e) {
                return toNanoResponse(HttpResponse.problem(400, "bad_request",
                        "Bad Request", e.getMessage()));
            } catch (IOException e) {
                return toNanoResponse(HttpResponse.problem(400, "read_error",
                        "Bad Request", "Failed to read request body"));
            }

            Map<String, String> query = flattenQuery(session.getParameters());
            HttpRequest req = new HttpRequest(method, session.getUri(), query, headers, body);
            HttpResponse resp = router.route(req);
            return toNanoResponse(resp);
        }

        private static String readBoundedBody(IHTTPSession session, Map<String, String> headers)
                throws IOException {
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
                if (contentLength < 0 || contentLength > HttpRequest.MAX_BODY_BYTES) {
                    throw new PayloadTooLargeException(
                            "Request body exceeds " + HttpRequest.MAX_BODY_BYTES + " bytes");
                }
                if (contentLength == 0) {
                    return "";
                }
                InputStream in = session.getInputStream();
                byte[] buf = new byte[contentLength];
                int offset = 0;
                while (offset < contentLength) {
                    int n = in.read(buf, offset, contentLength - offset);
                    if (n < 0) {
                        throw new IllegalArgumentException("Incomplete request body");
                    }
                    offset += n;
                }
                return new String(buf, 0, offset, StandardCharsets.UTF_8);
            }

            if (teHeader != null && teHeader.toLowerCase(Locale.US).contains("chunked") && hasBodyMethod) {
                // NanoHTTPD does not decode chunked input streams automatically when bypassing parseBody;
                // reject cleanly so callers send Content-Length.
                throw new IllegalArgumentException("Transfer-Encoding: chunked is not supported; send Content-Length");
            }
            return "";
        }

        private static Map<String, String> flattenQuery(Map<String, List<String>> params) {
            if (params == null || params.isEmpty()) return Collections.emptyMap();
            Map<String, String> flat = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> entry : params.entrySet()) {
                List<String> vals = entry.getValue();
                if (vals != null && !vals.isEmpty()) {
                    flat.put(entry.getKey(), vals.get(0));
                }
            }
            return flat;
        }

        private static Response toNanoResponse(final HttpResponse resp) {
            Response.IStatus status = new Response.IStatus() {
                @Override
                public String getDescription() {
                    return resp.status + " " + HttpResponse.reasonPhrase(resp.status);
                }

                @Override
                public int getRequestStatus() {
                    return resp.status;
                }
            };
            String mime = resp.contentType != null ? resp.contentType : "application/octet-stream";
            Response nanoResp = newFixedLengthResponse(
                    status,
                    mime,
                    new ByteArrayInputStream(resp.body),
                    resp.body.length);
            nanoResp.setKeepAlive(false);
            nanoResp.addHeader("Connection", "close");
            for (Map.Entry<String, String> h : resp.headers.entrySet()) {
                nanoResp.addHeader(h.getKey(), h.getValue());
            }
            return nanoResp;
        }
    }

    private static final class PayloadTooLargeException extends IOException {
        PayloadTooLargeException(String message) {
            super(message);
        }
    }

    private static final class BoundedAsyncRunner implements NanoHTTPD.AsyncRunner {
        private final Set<NanoHTTPD.ClientHandler> running =
                Collections.synchronizedSet(new HashSet<NanoHTTPD.ClientHandler>());
        private final ExecutorService pool = new ThreadPoolExecutor(
                2,
                WORKER_THREADS,
                30L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(MAX_QUEUE),
                r -> {
                    Thread t = new Thread(r, "rj-http-worker");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy());

        @Override
        public void closeAll() {
            synchronized (running) {
                for (NanoHTTPD.ClientHandler handler : new HashSet<>(running)) {
                    handler.close();
                }
            }
        }

        @Override
        public void closed(NanoHTTPD.ClientHandler clientHandler) {
            running.remove(clientHandler);
        }

        @Override
        public void exec(NanoHTTPD.ClientHandler code) {
            running.add(code);
            try {
                pool.execute(code);
            } catch (RuntimeException rejected) {
                running.remove(code);
                code.close();
            }
        }

        void shutdown() {
            closeAll();
            pool.shutdown();
            try {
                if (!pool.awaitTermination(2, TimeUnit.SECONDS)) {
                    pool.shutdownNow();
                }
            } catch (InterruptedException e) {
                pool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }
}
