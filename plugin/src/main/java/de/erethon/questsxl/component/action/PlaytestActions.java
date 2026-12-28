package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.livingworld.QEvent;

import java.util.Set;

/** Playtests only run what is gone afterwards. Everything else, also what other plugins add, is written down instead. */
final class PlaytestActions {
    private static final Set<String> HARMLESS = Set.of("message", "title", "objective_display", "display_marker", "play_animation", "play_cutscene", "play_dialogue",
            "play_sound", "place_scenery", "delay", "repeat", "run_as", "stage", "event_participation", "score", "hide_ibc", "show_ibc", "reset_ibc", "teleport", "velocity",
            "track_location", "set_tracked_event", "travel_look", "scaled_level", "dummy", "spawn_mob", "remove_mob", "hide_mob", "show_mob", "walk_mob", "spawner");

    private PlaytestActions() {}

    static String name(QAction action) {
        return QRegistries.ACTIONS.getId(action.getClass());
    }

    /** An event may end itself, but nothing else that is running. */
    static boolean isHarmless(QAction action, QEvent event) {
        if (action instanceof StopEventAction stop) return event.getId().equals(stop.eventId);
        if (action instanceof AddEventParticipationAction credit && credit.id != null) return event.getId().equals(credit.id);
        return HARMLESS.contains(name(action));
    }
}
