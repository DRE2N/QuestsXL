package de.erethon.questsxl.content;

import java.util.List;

public record ComponentDescriptor(String type, String category, List<String> contexts,
                                  List<ContentValidator<ComponentNode>> validators) {
    public ComponentDescriptor {
        contexts = List.copyOf(contexts);
        validators = List.copyOf(validators);
    }

    public ComponentDescriptor(String type, List<ContentValidator<ComponentNode>> validators) {
        this(type, "", List.of(), validators);
    }

    public static ComponentDescriptor of(String type) {
        return new ComponentDescriptor(type, List.of());
    }
}
