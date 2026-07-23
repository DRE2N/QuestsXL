package de.erethon.questsxl.content;

public record ContentReference(ContentKind targetKind, String targetId, String source, String path, boolean required) {
}
