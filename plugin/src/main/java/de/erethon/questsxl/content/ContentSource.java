package de.erethon.questsxl.content;

import java.util.Objects;

public record ContentSource(ContentKind kind, String id, String path, String yaml) {
    public ContentSource {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(yaml, "yaml");
    }
}
