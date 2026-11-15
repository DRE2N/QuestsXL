package de.erethon.questsxl.common;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import de.erethon.questsxl.content.ComponentDescriptor;
import de.erethon.questsxl.content.ContentValidatorRegistry;
import de.erethon.questsxl.content.ComponentValidationContributor;

public class QRegistry<T extends QComponent> {

    private final Map<String, Supplier<T>> entries = new LinkedHashMap<>();
    private final Map<Class<? extends T>, String> reverseLookup = new LinkedHashMap<>();
    private final BiConsumer<String, Throwable> registrationFailureHandler;

    public QRegistry() {
        this((id, failure) -> { });
    }

    public QRegistry(BiConsumer<String, Throwable> registrationFailureHandler) {
        this.registrationFailureHandler = Objects.requireNonNull(registrationFailureHandler,
                "registrationFailureHandler");
    }

    public void register(String id, Supplier<T> entry) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(entry, "entry");
        try {
            T sample = Objects.requireNonNull(entry.get(), "Component factory returned null");
            ComponentValidationContributor contributor = sample instanceof ComponentValidationContributor value
                    ? value : null;
            java.util.List<java.util.List<String>> requiredParameterGroups = contributor == null
                    ? java.util.List.of() : contributor.requiredParameterGroups();
            java.util.List<de.erethon.questsxl.content.ContentValidator<de.erethon.questsxl.content.ComponentNode>> validators =
                    new java.util.ArrayList<>(de.erethon.questsxl.content.ComponentValidationIntrospector
                            .validators(sample.getClass(), requiredParameterGroups));
            if (contributor != null) {
                validators.addAll(contributor.contentValidators());
            }
            String category = sample instanceof de.erethon.questsxl.component.action.QAction ? "action"
                    : sample instanceof de.erethon.questsxl.component.condition.QCondition ? "condition"
                    : sample instanceof de.erethon.questsxl.component.objective.QObjective<?> ? "objective" : "";
            var documentation = sample.getClass().getAnnotation(de.erethon.questsxl.common.doc.QLoadableDoc.class);
            ComponentDescriptor descriptor = new ComponentDescriptor(id, category,
                    documentation == null ? java.util.List.of() : java.util.List.of(documentation.contexts()), validators);
            ContentValidatorRegistry.global().registerComponent(descriptor);

            Supplier<T> previousFactory = entries.put(id, entry);
            if (previousFactory != null) {
                reverseLookup.entrySet().removeIf(reverse -> reverse.getValue().equals(id));
            }
            reverseLookup.put((Class<? extends T>) sample.getClass(), id);
        } catch (Throwable failure) {
            rethrowIfFatal(failure);
            entries.remove(id);
            reverseLookup.entrySet().removeIf(reverse -> reverse.getValue().equals(id));
            try {
                registrationFailureHandler.accept(id, failure);
            } catch (Throwable reportingFailure) {
                rethrowIfFatal(reportingFailure);
                // A diagnostic sink must never turn an isolated component failure
                // back into a plugin-wide startup failure.
            }
        }
    }

    private static void rethrowIfFatal(Throwable failure) {
        if (failure instanceof Error error
                && !(failure instanceof LinkageError)
                && !(failure instanceof AssertionError)) {
            throw error;
        }
    }

    public T get(String id) {
        Supplier<T> supplier = entries.get(id);
        if (supplier != null) {
            return supplier.get();
        }
        return null;
    }

    public void unregister(String id) {
        T entry = get(id);
        if (entry != null) {
            reverseLookup.remove(entry.getClass());
        }
        entries.remove(id);
    }

    public boolean isValid(String id) {
        return entries.containsKey(id);
    }

    public int size() {
        return entries.size();
    }

    public String getId(Class<? extends T> clazz) {
        return reverseLookup.get(clazz);
    }

    public Map<String, Supplier<T>> getEntries() {
        return entries;
    }
}
