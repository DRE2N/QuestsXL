package de.erethon.questsxl.common.script;

import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.Quester;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ExecutionContextIsolationTest {

    @Test
    void invocationVariablesDoNotLeakAcrossConcurrentExecutions() throws Exception {
        QComponent component = new TestComponent();
        CountDownLatch published = new CountDownLatch(2);
        CountDownLatch read = new CountDownLatch(1);
        AtomicReference<String> first = new AtomicReference<>();
        AtomicReference<String> second = new AtomicReference<>();

        Thread left = new Thread(() -> runFrame(component, "left", published, read, first));
        Thread right = new Thread(() -> runFrame(component, "right", published, read, second));
        left.start();
        right.start();
        published.await();
        read.countDown();
        left.join();
        right.join();

        assertEquals("left", first.get());
        assertEquals("right", second.get());
    }

    @Test
    void reboundRecipientContextRestoresOuterContextWithoutLeakingDepth() {
        QComponent component = new TestComponent();
        TestQuester event = new TestQuester("event");
        TestQuester recipient = new TestQuester("recipient");

        try (var ignored = ExecutionContext.frame(event, component)) {
            ExecutionContext.publishVariables(Map.of("event_value", new QVariable("preserved")));

            try (var rebound = ExecutionContext.rebind(recipient, component)) {
                assertEquals("recipient", ExecutionContext.current().resolveString("%quester_name%"));
                assertEquals("preserved", ExecutionContext.current().resolveString("%event_value%"));

                ExecutionContext.push(recipient, component);
                ExecutionContext.pop();
            }

            assertEquals("event", ExecutionContext.current().resolveString("%quester_name%"));
        }

        assertNull(ExecutionContext.current());

        try (var ignored = ExecutionContext.frame(new TestQuester("next"), component)) {
            assertEquals("next", ExecutionContext.current().resolveString("%quester_name%"));
        }
        assertNull(ExecutionContext.current());
    }

    private void runFrame(QComponent component, String value, CountDownLatch published,
                          CountDownLatch read, AtomicReference<String> result) {
        try (var ignored = ExecutionContext.frame(new TestQuester(value), component)) {
            ExecutionContext.publishVariables(Map.of("value", new QVariable(value)));
            published.countDown();
            read.await();
            result.set(ExecutionContext.current().resolveString("%value%"));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private record TestQuester(String getName) implements Quester {
        @Override public Location getLocation() { return null; }
    }

    private static final class TestComponent implements QComponent {
        @Override public String id() { return "test"; }
        @Override public QComponent getParent() { return null; }
        @Override public void setParent(QComponent parent) { }
    }
}
