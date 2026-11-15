package de.erethon.questsxl.language;

public final class LanguageException extends IllegalArgumentException {
    private final String path;

    public LanguageException(String path, String message) {
        super(message);
        this.path = path;
    }

    public String path() {
        return path;
    }
}
