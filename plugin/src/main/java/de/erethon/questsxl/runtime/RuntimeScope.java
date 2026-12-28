package de.erethon.questsxl.runtime;

import de.erethon.questsxl.QuestsXL;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;

public final class RuntimeScope implements AutoCloseable {

    private final List<BukkitTask> tasks = new ArrayList<>();
    private final List<Runnable> cleanups = new ArrayList<>();
    private boolean closed;

    public synchronized BukkitTask later(Runnable runnable, long delayTicks) {
        ensureOpen();
        BukkitTask task = QuestsXL.get().getServer().getScheduler().runTaskLater(QuestsXL.get(), runnable, delayTicks);
        tasks.add(task);
        return task;
    }

    public synchronized BukkitTask repeating(Runnable runnable, long delayTicks, long periodTicks) {
        ensureOpen();
        BukkitTask task = QuestsXL.get().getServer().getScheduler().runTaskTimer(QuestsXL.get(), runnable, delayTicks, periodTicks);
        tasks.add(task);
        return task;
    }

    /** Runs once when the scope ends. */
    public synchronized void onClose(Runnable cleanup) {
        ensureOpen();
        cleanups.add(cleanup);
    }

    public synchronized int queuedTasks() {
        if (closed || tasks.isEmpty()) return 0;
        var scheduler = QuestsXL.get().getServer().getScheduler();
        return (int) tasks.stream().filter(task -> scheduler.isQueued(task.getTaskId())
                || scheduler.isCurrentlyRunning(task.getTaskId())).count();
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Runtime scope is already closed");
        }
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        tasks.forEach(task -> {
            if (!task.isCancelled()) task.cancel();
        });
        tasks.clear();
        List<Runnable> closing = List.copyOf(cleanups);
        cleanups.clear();
        closing.forEach(Runnable::run);
    }
}
