package de.erethon.questsxl.runtime;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.erethon.questsxl.common.QComponent;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ComponentStateStore {

    private final Map<QComponent, Map<String, Entry<?>>> states = new IdentityHashMap<>();
    private final JsonObject pendingState = new JsonObject();

    public synchronized <S> S state(QComponent component, RuntimeStateSpec<S> spec, RuntimeStateContext context) {
        Map<String, Entry<?>> componentStates = states.computeIfAbsent(component, ignored -> new LinkedHashMap<>());
        Entry<?> existing = componentStates.get(spec.key());
        if (existing != null) {
            return (S) existing.value;
        }
        S value;
        String storageKey = storageKey(component, spec);
        if (spec.lifetime() == RuntimeStateLifetime.PERSISTED_ACTIVATION && pendingState.has(storageKey)) {
            value = spec.codec().decode(pendingState.remove(storageKey));
        } else if (spec.lifetime() == RuntimeStateLifetime.PERSISTED_ACTIVATION && pendingState.has(spec.key())) {
            value = spec.codec().decode(pendingState.remove(spec.key())); // schema v1 compatibility
        } else {
            value = spec.initializer().apply(context);
        }
        componentStates.put(spec.key(), new Entry<>(spec, value));
        return value;
    }

    public synchronized void hydrate(JsonObject serialized) {
        pendingState.entrySet().clear();
        if (serialized != null) {
            serialized.entrySet().forEach(entry -> pendingState.add(entry.getKey(), entry.getValue()));
        }
    }

    public synchronized JsonObject serializePersisted() {
        JsonObject result = pendingState.deepCopy();
        for (Map.Entry<QComponent, Map<String, Entry<?>>> componentEntry : states.entrySet()) {
            Map<String, Entry<?>> componentStates = componentEntry.getValue();
            for (Entry<?> entry : componentStates.values()) {
                writePersisted(result, componentEntry.getKey(), entry);
            }
        }
        return result;
    }

    private static <S> void writePersisted(JsonObject result, QComponent component, Entry<S> entry) {
        RuntimeStateSpec<S> spec = entry.spec;
        if (spec.lifetime() == RuntimeStateLifetime.PERSISTED_ACTIVATION) {
            JsonElement encoded = spec.codec().encode(entry.value);
            result.add(storageKey(component, spec), encoded);
        }
    }

    private static String storageKey(QComponent component, RuntimeStateSpec<?> spec) {
        return component.componentPath() + "::" + spec.key();
    }

    public synchronized void clear() {
        states.clear();
        pendingState.entrySet().clear();
    }

    private record Entry<S>(RuntimeStateSpec<S> spec, S value) {
    }
}
