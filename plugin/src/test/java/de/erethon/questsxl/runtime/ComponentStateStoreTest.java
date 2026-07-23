package de.erethon.questsxl.runtime;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import de.erethon.questsxl.common.QComponent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ComponentStateStoreTest {

    @Test
    void componentOwnedStateIsIsolatedAndRestoredByItsCodec() {
        ExtensionComponent component = new ExtensionComponent();
        ComponentStateStore first = new ComponentStateStore();
        Counter firstState = first.state(component, component.spec(), new RuntimeStateContext(null, new RuntimeScope()));
        firstState.value = 42;

        ComponentStateStore second = new ComponentStateStore();
        Counter secondState = second.state(component, component.spec(), new RuntimeStateContext(null, new RuntimeScope()));
        assertEquals(0, secondState.value);

        ComponentStateStore restored = new ComponentStateStore();
        restored.hydrate(first.serializePersisted());
        Counter restoredState = restored.state(component, component.spec(), new RuntimeStateContext(null, new RuntimeScope()));
        assertEquals(42, restoredState.value);
        assertNotSame(firstState, restoredState);
    }

    private static final class ExtensionComponent implements QComponent {
        private final RuntimeStateSpec<Counter> state = RuntimeStateSpec.persisted("extension", ignored -> new Counter(),
                new RuntimeStateCodec<>() {
                    @Override public JsonElement encode(Counter value) { return new JsonPrimitive(value.value); }
                    @Override public Counter decode(JsonElement value) {
                        Counter counter = new Counter();
                        counter.value = value.getAsInt();
                        return counter;
                    }
                });

        RuntimeStateSpec<Counter> spec() { return state; }
        @Override public java.util.Optional<RuntimeStateSpec<Counter>> runtimeStateSpec() { return java.util.Optional.of(state); }
        @Override public QComponent getParent() { return null; }
        @Override public void setParent(QComponent parent) { }
        @Override public String id() { return "extension"; }
    }

    private static final class Counter {
        private int value;
    }
}
