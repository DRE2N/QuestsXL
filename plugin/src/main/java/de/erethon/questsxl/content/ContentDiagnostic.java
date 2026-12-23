package de.erethon.questsxl.content;

public record ContentDiagnostic(
        String code,
        DiagnosticSeverity severity,
        String message,
        String hint,
        ContentKind contentType,
        String contentId,
        String source,
        String path,
        Integer line,
        Integer column,
        String componentType,
        String referenceTarget
) {
    public static ContentDiagnostic error(String code, String message, ContentSource source, String path) {
        return new ContentDiagnostic(code, DiagnosticSeverity.ERROR, message, null, source.kind(), source.id(),
                source.path(), path, null, null, null, null);
    }

    public static ContentDiagnostic warning(String code, String message, ContentSource source, String path) {
        return new ContentDiagnostic(code, DiagnosticSeverity.WARNING, message, null, source.kind(), source.id(),
                source.path(), path, null, null, null, null);
    }
}
