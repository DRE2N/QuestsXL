package de.erethon.questsxl.simulation;

import java.util.List;

/**
 * How the players behave in a simulated run.
 *
 * @param players the players taking part, all of them stay at the event
 * @param active  whether they work on the objectives
 * @param losing  whether the mobs that must stay alive are killed one after the other
 */
public record Scenario(String id, int players, boolean active, boolean losing) {

    public static final Scenario TOGETHER = new Scenario("together", 3, true, false);
    public static final Scenario ALONE = new Scenario("alone", 1, true, false);
    public static final Scenario LOSING = new Scenario("losing", 3, true, true);
    public static final Scenario IDLE = new Scenario("idle", 3, false, false);

    static List<Scenario> event(int players) {
        return List.of(TOGETHER.with(players), ALONE, LOSING.with(players), IDLE.with(players));
    }

    private Scenario with(int count) {
        return new Scenario(id, count, active, losing);
    }

    static final List<Scenario> QUEST = List.of(ALONE);
}
