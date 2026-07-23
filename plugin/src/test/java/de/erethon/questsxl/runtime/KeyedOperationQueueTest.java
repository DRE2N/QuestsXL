package de.erethon.questsxl.runtime;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
