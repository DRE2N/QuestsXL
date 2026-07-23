package de.erethon.questsxl.content;

import java.util.function.Consumer;

@FunctionalInterface
public interface ContentValidator<T> {
    void validate(T content, ValidationContext context, Consumer<ContentDiagnostic> diagnostics);
}
