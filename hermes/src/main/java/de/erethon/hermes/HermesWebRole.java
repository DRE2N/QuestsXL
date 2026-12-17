package de.erethon.hermes;

public enum HermesWebRole {
    NONE,
    VIEWER,
    /** Community author: may read content and submit events or dialogues for review, but not publish. */
    AUTHOR,
    EDITOR,
    ADMIN;

    public boolean canView() {
        return this == VIEWER || this == AUTHOR || this == EDITOR || this == ADMIN;
    }

    public boolean canSubmit() {
        return this == AUTHOR || this == EDITOR || this == ADMIN;
    }

    public boolean canEdit() {
        return this == EDITOR || this == ADMIN;
    }

    public boolean canAdmin() {
        return this == ADMIN;
    }

    public static HermesWebRole fromDatabase(String value) {
        if (value == null || value.isBlank()) {
            return EDITOR;
        }
        try {
            return HermesWebRole.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return EDITOR;
        }
    }
}
