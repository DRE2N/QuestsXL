package de.erethon.questsxl.content;

import java.util.List;
import java.util.Map;

public record SymbolGraph(Map<ContentKind, Map<String, ContentSymbol>> symbols, List<ContentReference> references) {
    public SymbolGraph {
        symbols = symbols.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey, entry -> Map.copyOf(entry.getValue())));
        references = List.copyOf(references);
    }

    public boolean contains(ContentKind kind, String id) {
        return symbols.getOrDefault(kind, Map.of()).containsKey(id.toLowerCase(java.util.Locale.ROOT));
    }
}
