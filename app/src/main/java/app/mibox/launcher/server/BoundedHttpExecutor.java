package app.mibox.launcher.server;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import fi.iki.elonen.NanoHTTPD;

/**
 * Bounded thread-pool {@link NanoHTTPD.AsyncRunner} preventing unbounded connection threads on Mi Box 4.
 */
final class BoundedHttpExecutor implements NanoHTTPD.AsyncRunner {

    private final Set<NanoHTTPD.ClientHandler> running =
            Collections.synchronizedSet(new HashSet<NanoHTTPD.ClientHandler>());
    private final ExecutorService pool;

    BoundedHttpExecutor(int workerThreads, int maxQueue) {
        int maxWorkers = Math.max(1, workerThreads);
        int coreWorkers = Math.min(2, maxWorkers);
        int queueCap = Math.max(4, maxQueue);
        this.pool = new ThreadPoolExecutor(
                coreWorkers,
                maxWorkers,
                30L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(queueCap),
                r -> {
                    Thread t = new Thread(r, "rj-http-worker");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }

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
