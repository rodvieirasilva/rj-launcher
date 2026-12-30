package app.mibox.launcher.server;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import app.mibox.launcher.core.AppLogger;

/**
 * Ultra-lightweight pure-Java embedded HTTP/1.1 server built on ServerSocket
 * with a small bounded thread pool, explicit read timeouts, and graceful shutdown.
 */
public final class EmbeddedHttpServer {

    private static final String TAG = "EmbeddedHttpServer";
    private static final int SOCKET_TIMEOUT_MS = 10000;
    private static final int WORKER_THREADS = 4;
    private static final int MAX_QUEUE = 16;

    private final String bindHost;
    private final int requestedPort;
    private final ApiRouter router;

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private ExecutorService workers;
    private volatile boolean running;

    public EmbeddedHttpServer(String bindHost, int port, ApiRouter router) {
        this.bindHost = bindHost != null ? bindHost : "0.0.0.0";
        this.requestedPort = port;
        this.router = router;
    }

    public synchronized void start() throws IOException {
        if (running) return;
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(bindHost, requestedPort), 32);

        workers = new ThreadPoolExecutor(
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

        running = true;
        acceptThread = new Thread(this::acceptLoop, "rj-http-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        AppLogger.info(TAG, "Started LAN HTTP/MCP server on " + bindHost + ":" + getBoundPort());
    }

    public int getBoundPort() {
        return serverSocket != null ? serverSocket.getLocalPort() : requestedPort;
    }

    public boolean isRunning() {
        return running && serverSocket != null && !serverSocket.isClosed();
    }

    public synchronized void stop() {
        if (!running && serverSocket == null) return;
        running = false;
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
                // closing on shutdown
            }
            serverSocket = null;
        }
        if (workers != null) {
            workers.shutdown();
            try {
                if (!workers.awaitTermination(2, TimeUnit.SECONDS)) {
                    workers.shutdownNow();
                }
            } catch (InterruptedException e) {
                workers.shutdownNow();
                Thread.currentThread().interrupt();
            }
            workers = null;
        }
        AppLogger.info(TAG, "Stopped LAN HTTP/MCP server");
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket client = serverSocket.accept();
                try {
                    workers.execute(() -> handleClient(client));
                } catch (RuntimeException rejected) {
                    sendQuickError(client, HttpResponse.problem(503, "server_busy",
                            "Service Unavailable", "Server is busy; retry shortly"));
                }
            } catch (IOException e) {
                if (running) {
                    AppLogger.warn(TAG, "Accept error: " + e.getMessage());
                }
            }
        }
    }

    private void handleClient(Socket client) {
        try {
            client.setSoTimeout(SOCKET_TIMEOUT_MS);
            InputStream in = client.getInputStream();
            OutputStream out = client.getOutputStream();
            HttpRequest req;
            try {
                req = HttpRequest.parse(in);
            } catch (HttpRequest.PayloadTooLargeException e) {
                HttpResponse.problem(413, "payload_too_large", "Payload Too Large", e.getMessage()).writeTo(out);
                return;
            } catch (IllegalArgumentException e) {
                HttpResponse.problem(400, "bad_request", "Bad Request", e.getMessage()).writeTo(out);
                return;
            }
            if (req == null) return;
            HttpResponse resp = router.route(req);
            resp.writeTo(out);
        } catch (SocketTimeoutException ignored) {
            // client stalled
        } catch (IOException ignored) {
            // connection reset
        } finally {
            try {
                client.close();
            } catch (IOException ignored) {
                // ignored
            }
        }
    }

    private static void sendQuickError(Socket client, HttpResponse resp) {
        try {
            resp.writeTo(client.getOutputStream());
        } catch (IOException ignored) {
            // best effort
        } finally {
            try {
                client.close();
            } catch (IOException ignored) {
                // ignored
            }
        }
    }
}
