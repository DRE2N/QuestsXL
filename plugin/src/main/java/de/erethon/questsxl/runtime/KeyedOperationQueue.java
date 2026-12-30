package de.erethon.questsxl.runtime;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/** Orders operations for one identity without serializing unrelated identities. */
public final class KeyedOperationQueue<K> {

    private final Executor executor;
    private final Map<K, CompletableFuture<Void>> tails = new HashMap<>();

    public KeyedOperationQueue(Executor executor) {
        this.executor = executor;
    }

    public CompletableFuture<Void> enqueue(K key, Runnable operation) {
        return enqueue(key, () -> {
            operation.run();
            return null;
        });
    }

    public <T> CompletableFuture<T> enqueue(K key, Supplier<T> operation) {
        CompletableFuture<T> result;
        CompletableFuture<Void> next;
        synchronized (tails) {
            CompletableFuture<Void> previous = tails.getOrDefault(key, CompletableFuture.completedFuture(null));
            result = previous.handle((ignored, failure) -> null).thenApplyAsync(ignored -> operation.get(), executor);
            next = result.handle((ignored, failure) -> null);
            tails.put(key, next);
        }
        CompletableFuture<Void> completed = next;
        next.whenComplete((ignored, failure) -> {
            synchronized (tails) {
                tails.remove(key, completed);
            }
        });
        return result;
    }

    public <T> CompletableFuture<T> afterPending(K key, Supplier<T> operation) {
        CompletableFuture<Void> tail;
        synchronized (tails) {
            tail = tails.getOrDefault(key, CompletableFuture.completedFuture(null));
        }
        return tail.handle((ignored, failure) -> null).thenApplyAsync(ignored -> operation.get(), executor);
    }

    /**
     * Blocks until every operation queued so far has run.
     * @return false if some were still pending when the time was up
     */
    public boolean awaitPending(Duration timeout) {
        CompletableFuture<?>[] pending;
        synchronized (tails) {
            pending = tails.values().toArray(CompletableFuture[]::new);
        }
        try {
            CompletableFuture.allOf(pending).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (TimeoutException | ExecutionException exception) {
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
