package de.erethon.questsxl.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ContentValidatorRegistry {
    private static final ContentValidatorRegistry GLOBAL = new ContentValidatorRegistry();
    private final Map<String, ComponentDescriptor> components = new LinkedHashMap<>();
    private final Map<ContentKind, List<ContentValidator<CompiledContent>>> contentValidators = new LinkedHashMap<>();

    public static ContentValidatorRegistry global() {
        return GLOBAL;
    }

    public void registerComponent(ComponentDescriptor descriptor) {
        components.put(descriptor.type().toLowerCase(java.util.Locale.ROOT), descriptor);
    }

    public void registerContent(ContentKind kind, ContentValidator<CompiledContent> validator) {
        contentValidators.computeIfAbsent(kind, ignored -> new ArrayList<>()).add(validator);
    }

    public ComponentDescriptor component(String type) {
        return components.get(type.toLowerCase(java.util.Locale.ROOT));
    }

    public List<ContentValidator<CompiledContent>> validators(ContentKind kind) {
        return List.copyOf(contentValidators.getOrDefault(kind, List.of()));
    }

    public boolean hasComponents() {
        return !components.isEmpty();
    }
}
