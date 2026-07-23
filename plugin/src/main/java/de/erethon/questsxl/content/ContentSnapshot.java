package de.erethon.questsxl.content;

import java.util.List;

public record ContentSnapshot(List<CompiledContent> documents, SymbolGraph symbolGraph) {
    public ContentSnapshot {
        documents = List.copyOf(documents);
    }
}
