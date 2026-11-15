package de.erethon.hermes;

import de.erethon.questsxl.content.ContentCompilation;
import de.erethon.questsxl.content.ContentDiagnostic;
import de.erethon.questsxl.content.DiagnosticSeverity;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

record QxlOverlay(ContentCompilation compilation, List<ContentDiagnostic> dependentErrors) {
    static List<ContentDiagnostic> newDependentErrors(ContentCompilation baseline, ContentCompilation candidate,
                                                       Set<String> editedSources) {
        Set<DiagnosticKey> existing = baseline.diagnostics().stream()
                .filter(diagnostic -> diagnostic.severity() == DiagnosticSeverity.ERROR)
                .map(DiagnosticKey::of)
                .collect(Collectors.toSet());
        return candidate.diagnostics().stream()
                .filter(diagnostic -> diagnostic.severity() == DiagnosticSeverity.ERROR)
                .filter(diagnostic -> !editedSources.contains(diagnostic.source()))
                .filter(diagnostic -> !existing.contains(DiagnosticKey.of(diagnostic)))
                .toList();
    }

    private record DiagnosticKey(String source, String path, String code, String message) {
        static DiagnosticKey of(ContentDiagnostic diagnostic) {
            return new DiagnosticKey(diagnostic.source(), diagnostic.path(), diagnostic.code(), diagnostic.message());
        }
    }
}
