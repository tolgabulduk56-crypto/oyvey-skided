package dev.ultimatechess.core.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Owns one engine and runs jobs on it, one after the other, on a dedicated daemon thread. The engine
 * process is started lazily and shut down after a period of inactivity, so nothing runs in the
 * background while no chess is being played.
 */
public final class EngineService implements AutoCloseable {
    /** User-tunable engine settings, read every time an engine starts. */
    public record Settings(Path customExecutable, Path extractDirectory, boolean allowNative, int threads, int hashMegabytes) {
    }

    /** A queued or running job that can be cancelled. */
    public static final class Job<T> {
        private final CompletableFuture<T> future = new CompletableFuture<>();
        private final EngineService service;
        private volatile boolean cancelled;

        private Job(EngineService service) {
            this.service = service;
        }

        public CompletableFuture<T> future() {
            return future;
        }

        public boolean isCancelled() {
            return cancelled;
        }

        /** Stops the job; the future completes exceptionally with a CancellationException. */
        public void cancel() {
            cancelled = true;
            service.stopIfRunning(this);
            future.completeExceptionally(new CancellationException());
        }
    }

    private static final long IDLE_SHUTDOWN_SECONDS = 90;

    private final Supplier<Settings> settings;
    private final ExecutorService worker;
    private final ScheduledExecutorService idleTimer;
    private final AtomicReference<Job<?>> running = new AtomicReference<>();
    private volatile ChessEngine engine;
    private volatile String lastProblem;
    private volatile boolean nativeFailed;
    private ScheduledFuture<?> idleTask;

    public EngineService(String threadName, Supplier<Settings> settings) {
        this.settings = settings;
        this.worker = Executors.newSingleThreadExecutor(r -> daemon(r, threadName));
        this.idleTimer = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, threadName + " idle timer"));
    }

    private static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    }

    /** Runs arbitrary engine work; {@code task} may perform several searches. */
    public <T> Job<T> submit(Function<ChessEngine, T> task) {
        Job<T> job = new Job<>(this);
        try {
            worker.execute(() -> run(job, task));
        } catch (RejectedExecutionException e) {
            job.future.completeExceptionally(new EngineException("The engine has been closed"));
        }
        return job;
    }

    public Job<SearchResult> search(SearchRequest request, Consumer<SearchResult> progress) {
        return submit(e -> e.search(request, progress));
    }

    private <T> void run(Job<T> job, Function<ChessEngine, T> task) {
        if (job.cancelled) {
            return;
        }
        cancelIdleShutdown();
        running.set(job);
        try {
            T value;
            try {
                value = task.apply(acquire());
            } catch (EngineException e) {
                if (job.cancelled) {
                    return;
                }
                // The native engine died: remember why, switch to the built-in engine and retry once.
                lastProblem = e.getMessage();
                nativeFailed = true;
                discard();
                value = task.apply(acquire());
            }
            job.future.complete(value);
        } catch (Throwable t) {
            job.future.completeExceptionally(t);
        } finally {
            running.compareAndSet(job, null);
            scheduleIdleShutdown();
        }
    }

    private void stopIfRunning(Job<?> job) {
        ChessEngine e = engine;
        if (running.get() == job && e != null) {
            e.stop();
        }
    }

    private ChessEngine acquire() {
        ChessEngine current = engine;
        if (current != null && current.isUsable()) {
            return current;
        }
        discard();
        Settings s = settings.get();
        ChessEngine created = null;
        if (s.allowNative() && !nativeFailed) {
            created = startNative(s);
        }
        engine = created != null ? created : new JavaEngine();
        return engine;
    }

    private ChessEngine startNative(Settings s) {
        if (s.customExecutable() != null) {
            if (Files.isRegularFile(s.customExecutable())) {
                try {
                    return new UciEngine(s.customExecutable(), s.threads(), s.hashMegabytes());
                } catch (EngineException e) {
                    lastProblem = "Custom engine: " + e.getMessage();
                }
            } else {
                lastProblem = "Custom engine not found: " + s.customExecutable();
            }
        }
        try {
            return new UciEngine(NativeStockfish.extract(s.extractDirectory()), s.threads(), s.hashMegabytes());
        } catch (EngineException e) {
            lastProblem = e.getMessage();
            nativeFailed = true;
            return null;
        }
    }

    private void discard() {
        ChessEngine old = engine;
        engine = null;
        if (old != null) {
            old.close();
        }
    }

    private synchronized void cancelIdleShutdown() {
        if (idleTask != null) {
            idleTask.cancel(false);
            idleTask = null;
        }
    }

    private synchronized void scheduleIdleShutdown() {
        cancelIdleShutdown();
        try {
            idleTask = idleTimer.schedule(this::discardLater, IDLE_SHUTDOWN_SECONDS, TimeUnit.SECONDS);
        } catch (RejectedExecutionException e) {
            discard(); // closed while the last job was finishing
        }
    }

    private void discardLater() {
        try {
            worker.execute(this::discard);
        } catch (RejectedExecutionException e) {
            // Closed in the meantime, and closing stops the engine as well.
        }
    }

    /** Restarts the engine with fresh settings the next time it is needed. */
    public void reset() {
        nativeFailed = false;
        lastProblem = null;
        discardLater();
    }

    /** Name of the running engine, or null when none is loaded right now. */
    public String engineName() {
        ChessEngine e = engine;
        return e == null ? null : e.name();
    }

    /** Why the preferred engine is not in use, or null when everything is fine. */
    public String lastProblem() {
        return lastProblem;
    }

    public boolean isBusy() {
        return running.get() != null;
    }

    @Override
    public void close() {
        Job<?> job = running.get();
        if (job != null) {
            job.cancel();
        }
        worker.shutdown();
        idleTimer.shutdownNow();
        ChessEngine e = engine;
        if (e != null) {
            e.close();
        }
    }
}
