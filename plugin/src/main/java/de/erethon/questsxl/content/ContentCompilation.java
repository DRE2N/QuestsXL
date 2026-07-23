package de.erethon.questsxl.content;

import java.util.List;
import java.util.Optional;

public record ContentCompilation(Optional<ContentSnapshot> snapshot, List<ContentDiagnostic> diagnostics) {
    public ContentCompilation {
        diagnostics = List.copyOf(diagnostics);
    }

    public boolean valid() {
        return diagnostics.stream().noneMatch(diagnostic -> diagnostic.severity() == DiagnosticSeverity.ERROR);
    }
}
