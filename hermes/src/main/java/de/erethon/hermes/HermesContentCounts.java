package de.erethon.hermes;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Number of entries per content type for the overview. Counting walks thousands of files,
 * so readers always get the last known number while an outdated one is recounted in the background.
 */
class HermesContentCounts {

    private static final long MAX_AGE_NANOS = 10_000_000_000L;

    @FunctionalInterface
    interface Counter {
        int count(HermesContentType type) throws IOException;
    }

    private final List<HermesContentType> types;
    private final Counter counter;
    private final Executor executor;
    private final Map<HermesContentType, Integer> counts = new ConcurrentHashMap<>();
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private volatile long refreshedAt;
    private volatile boolean refreshed;

    HermesContentCounts(Collection<HermesContentType> types, Counter counter, Executor executor) {
        this.types = List.copyOf(types);
        this.counter = counter;
        this.executor = executor;
    }

    /** The last known number, or empty while the type has not been counted yet. */
    OptionalInt get(HermesContentType type) {
        Integer count = counts.get(type);
        return count == null ? OptionalInt.empty() : OptionalInt.of(count);
    }

    /** Records an exact number that a caller has just determined anyway. */
    void set(HermesContentType type, int count) {
        if (types.contains(type)) {
            counts.put(type, count);
        }
    }

    void refreshIfOutdated() {
        if (refreshed && System.nanoTime() - refreshedAt < MAX_AGE_NANOS || !refreshing.compareAndSet(false, true)) {
            return;
        }
        try {
            executor.execute(this::refresh);
        } catch (RuntimeException e) {
            refreshing.set(false);
            throw e;
        }
    }

    private void refresh() {
        try {
            for (HermesContentType type : types) {
                try {
                    counts.put(type, counter.count(type));
                } catch (IOException | RuntimeException e) {
                    // The owning plugin is missing or its folder is unreadable, which the content list treats as empty too.
                    counts.put(type, 0);
                }
            }
            refreshedAt = System.nanoTime();
            refreshed = true;
        } finally {
            refreshing.set(false);
        }
    }
}
