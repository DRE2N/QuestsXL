package de.erethon.questsxl.content;

import java.util.List;

public record ComponentDescriptor(String type, List<ContentValidator<ComponentNode>> validators) {
    public ComponentDescriptor {
        validators = List.copyOf(validators);
    }

    public static ComponentDescriptor of(String type) {
        return new ComponentDescriptor(type, List.of());
    }
}
