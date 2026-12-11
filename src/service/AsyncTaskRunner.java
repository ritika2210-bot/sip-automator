package service;

import model.UserAccount;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * AsyncTaskRunner — shared thread-pool and background scheduler utility
 * for parallel batch processing and scheduled SIP execution.
 */
public class AsyncTaskRunner {

    public static final int DEFAULT_POOL_SIZE = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors()));

    public record TaskResult<T, R>(T input, R output, String threadName, long durationMs, Throwable error) {
        public boolean isSuccess() { return error == null; }
    }

    private final ExecutorService workerPool;
    private final ScheduledExecutorService scheduler;
    private final List<String> schedulerLogs = new CopyOnWriteArrayList<>();
    private ScheduledFuture<?> activeSchedule;

    public AsyncTaskRunner() {
        this(DEFAULT_POOL_SIZE);
    }

    public AsyncTaskRunner(int poolSize) {
        AtomicInteger workerSeq = new AtomicInteger(1);
        ThreadFactory workerFactory = r -> {
            Thread t = new Thread(r, "sip-worker-" + workerSeq.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        this.workerPool = Executors.newFixedThreadPool(poolSize, workerFactory);

        ThreadFactory schedFactory = r -> {
            Thread t = new Thread(r, "sip-scheduler");
            t.setDaemon(true);
            return t;
        };
        this.scheduler = Executors.newSingleThreadScheduledExecutor(schedFactory);
    }

    /**
     * Execute a task across all items in parallel on the worker pool, preserving input order.
     */
    public <T, R> List<TaskResult<T, R>> runAll(List<T> items, Function<T, R> task) {
        UserAccount callerSession = AuthService.getCurrentSession();
        List<Future<TaskResult<T, R>>> futures = new ArrayList<>(items.size());
        for (T item : items) {
            futures.add(workerPool.submit(() -> {
                long start = System.currentTimeMillis();
                String threadName = Thread.currentThread().getName();
                return AuthService.runWithSession(callerSession, () -> {
                    try {
                        R out = task.apply(item);
                        return new TaskResult<>(item, out, threadName, System.currentTimeMillis() - start, null);
                    } catch (Throwable ex) {
                        return new TaskResult<>(item, null, threadName, System.currentTimeMillis() - start, ex);
                    }
                });
            }));
        }

        List<TaskResult<T, R>> results = new ArrayList<>(items.size());
        for (int i = 0; i < futures.size(); i++) {
            T item = items.get(i);
            try {
                results.add(futures.get(i).get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                results.add(new TaskResult<>(item, null, Thread.currentThread().getName(), 0, e));
            } catch (ExecutionException e) {
                results.add(new TaskResult<>(item, null, Thread.currentThread().getName(), 0, e.getCause()));
            }
        }
        return results;
    }

    /**
     * Start a recurring background task at a fixed interval (in seconds).
     */
    public synchronized boolean startScheduledTask(long intervalSeconds, Runnable job, String label) {
        if (intervalSeconds <= 0) {
            throw new IllegalArgumentException("Interval must be positive.");
        }
        if (activeSchedule != null && !activeSchedule.isDone()) {
            return false;
        }
        UserAccount callerSession = AuthService.getCurrentSession();
        addLog("Scheduler started (" + label + ") every " + intervalSeconds + "s");
        activeSchedule = scheduler.scheduleAtFixedRate(() -> {
            String ts = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            AuthService.runWithSession(callerSession, () -> {
                try {
                    job.run();
                    addLog("[" + ts + "] [" + Thread.currentThread().getName() + "] Completed: " + label);
                } catch (Throwable ex) {
                    addLog("[" + ts + "] [" + Thread.currentThread().getName() + "] Failed: " + ex.getMessage());
                }
                return null;
            });
        }, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
        return true;
    }

    public synchronized boolean stopScheduledTask() {
        if (activeSchedule == null || activeSchedule.isDone()) {
            return false;
        }
        activeSchedule.cancel(false);
        addLog("Scheduler stopped.");
        return true;
    }

    public synchronized boolean isSchedulerRunning() {
        return activeSchedule != null && !activeSchedule.isDone();
    }

    public List<String> getSchedulerLogs() {
        return List.copyOf(schedulerLogs);
    }

    public void addLog(String message) {
        schedulerLogs.add(message);
        if (schedulerLogs.size() > 50) {
            schedulerLogs.remove(0);
        }
    }

    public void shutdown() {
        stopScheduledTask();
        workerPool.shutdown();
        scheduler.shutdown();
        try {
            if (!workerPool.awaitTermination(3, TimeUnit.SECONDS)) {
                workerPool.shutdownNow();
            }
            if (!scheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            workerPool.shutdownNow();
            scheduler.shutdownNow();
        }
    }
}
