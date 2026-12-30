package de.erethon.questsxl.runtime;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyedOperationQueueTest {

    @Test
    void ordersWritesAndFollowingReadForSameIdentity() {
        var executor = Executors.newFixedThreadPool(4);
        try {
            KeyedOperationQueue<String> queue = new KeyedOperationQueue<>(executor);
            List<String> operations = java.util.Collections.synchronizedList(new ArrayList<>());

            queue.enqueue("character", () -> operations.add("save"));
            queue.enqueue("character", () -> operations.add("delete"));
            List<String> observed = queue.afterPending("character", () -> List.copyOf(operations)).join();

            assertEquals(List.of("save", "delete"), observed);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void returnsValuesWithoutBreakingPerKeyOrdering() {
        var executor = Executors.newFixedThreadPool(2);
        try {
            KeyedOperationQueue<String> queue = new KeyedOperationQueue<>(executor);
            List<String> operations = java.util.Collections.synchronizedList(new ArrayList<>());

            queue.enqueue("periodic", () -> operations.add("first"));
            String value = queue.enqueue("periodic", () -> {
                operations.add("second");
                return "loaded";
            }).join();

            assertEquals("loaded", value);
            assertEquals(List.of("first", "second"), operations);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void waitsForPendingOperationsOfAllIdentities() {
        var executor = Executors.newFixedThreadPool(2);
        try {
            KeyedOperationQueue<String> queue = new KeyedOperationQueue<>(executor);
            List<String> operations = java.util.Collections.synchronizedList(new ArrayList<>());
            for (int i = 0; i < 20; i++) {
                String key = "character" + i % 4;
                queue.enqueue(key, () -> {
                    sleep(5);
                    operations.add(key);
                });
            }
            queue.enqueue("broken", () -> { throw new IllegalStateException("not saved"); });

            assertTrue(queue.awaitPending(Duration.ofSeconds(10)));
            assertEquals(20, operations.size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void stopsWaitingWhenTheTimeIsUp() {
        var executor = Executors.newFixedThreadPool(1);
        try {
            KeyedOperationQueue<String> queue = new KeyedOperationQueue<>(executor);
            queue.enqueue("character", () -> sleep(5000));

            assertFalse(queue.awaitPending(Duration.ofMillis(50)));
        } finally {
            executor.shutdownNow();
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
