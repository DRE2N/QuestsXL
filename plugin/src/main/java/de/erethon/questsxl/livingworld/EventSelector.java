package de.erethon.questsxl.livingworld;

import java.util.Locale;
import java.util.Set;

/**
 * Picks events by what they are instead of by a list of names, so that new ones count without anybody adding them.
 *
 * @param kind     null if nothing is selected
 * @param excluded ids of events and incidents that never count, in lower case
 */
public record EventSelector(Kind kind, Set<String> excluded) {

    public enum Kind {
        /** Every public event and incident. */
        WORLD_EVENTS,
        /** Public events at a fixed place. */
        FIXED_EVENTS,
        INCIDENTS;

        public static Kind byName(String name) {
            try {
                return valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("select must be world_events, fixed_events or incidents, not '" + name + "'.");
            }
        }
    }

    /** What an event is there for. */
    public enum Purpose {
        WORLD, TRAINING, TEST;

        public static Purpose byName(String name) {
            try {
                return name == null || name.isBlank() ? WORLD : valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("purpose must be world, training or test, not '" + name + "'.");
            }
        }
    }

    /** @param id the id of the event, or of the recipe for an incident */
    public boolean matches(String id, Purpose purpose, boolean incident) {
        return purpose == Purpose.WORLD && !excluded.contains(id.toLowerCase(Locale.ROOT)) && switch (kind) {
            case WORLD_EVENTS -> true;
            case FIXED_EVENTS -> !incident;
            case INCIDENTS -> incident;
        };
    }
}
