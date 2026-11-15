package de.erethon.questsxl.common.doc;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Extension catalogs that a component can reference through QParamDoc.catalog. */
public final class AuthoringAssets {
    private static final Map<String, Supplier<List<Option>>> SOURCES = new ConcurrentHashMap<>();

    private AuthoringAssets() {}

    public static void register(String source, Supplier<List<Option>> options) {
        if (!source.matches("[A-Za-z0-9_.-]+")) throw new IllegalArgumentException("Invalid authoring catalog ID.");
        SOURCES.put(source, Objects.requireNonNull(options));
    }

    public static void unregister(String source) {
        SOURCES.remove(source);
    }

    public static Map<String, Supplier<List<Option>>> sources() {
        return Map.copyOf(SOURCES);
    }

    public record Option(String id, String label) {}
}
