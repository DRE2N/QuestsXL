package de.erethon.questsxl.content;

public enum ContentKind {
    QUEST, EVENT, DIALOGUE, INTERACTION, MACRO, BLOCK_COLLECTION, EXPLORABLE, EXPLORATION_SET, NAMED_LOCATION, REGION, INCIDENTS, INCIDENT_PATTERNS, EVENT_CHAINS, PARTICIPATION_PROFILES, OTHER;

    public static ContentKind fromDirectory(String directory) {
        return switch (directory.toLowerCase(java.util.Locale.ROOT)) {
            case "quests" -> QUEST;
            case "events" -> EVENT;
            case "dialogues" -> DIALOGUE;
            case "interactions" -> INTERACTION;
            case "macros" -> MACRO;
            case "blocks" -> BLOCK_COLLECTION;
            case "explorables" -> EXPLORABLE;
            case "explorationsets", "exploration_sets" -> EXPLORATION_SET;
            default -> OTHER;
        };
    }
}
