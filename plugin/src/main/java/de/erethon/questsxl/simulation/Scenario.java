package de.erethon.questsxl.simulation;

import java.util.List;

/**
 * How the players behave in a simulated run.
 *
 * @param players the players taking part
 * @param active  whether they work on the objectives
 * @param losing  whether the mobs that must stay alive are killed one after the other
 * @param guest   what one more player does differently from the others, null if there is none
 */
public record Scenario(String id, int players, boolean active, boolean losing, Guest guest) {

    public enum Guest {
        /** Keeps the others alive, but never hits anything. */
        HEALER,
        /** Only watches. */
        BYSTANDER,
        /** Comes when half of the run is over. */
        LATE,
        /** Loses the connection for a while. */
        DISCONNECTED,
        /** Is so strong that nobody else gets a hit in. */
        VETERAN
    }

    public Scenario(String id, int players, boolean active, boolean losing) {
        this(id, players, active, losing, null);
    }

    public static final Scenario TOGETHER = new Scenario("together", 3, true, false);
    public static final Scenario ALONE = new Scenario("alone", 1, true, false);
    public static final Scenario LOSING = new Scenario("losing", 3, true, true);
    public static final Scenario IDLE = new Scenario("idle", 3, false, false);

    static List<Scenario> event(int players) {
        return List.of(TOGETHER.with(players), ALONE, LOSING.with(players), IDLE.with(players));
    }

    private Scenario with(int count) {
        return new Scenario(id, count, active, losing, guest);
    }

    static final List<Scenario> QUEST = List.of(ALONE);
}
