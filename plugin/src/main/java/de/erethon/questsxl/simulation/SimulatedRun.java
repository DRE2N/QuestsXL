package de.erethon.questsxl.simulation;

import java.util.List;

/**
 * What happened in one simulated run.
 *
 * @param stage          the last stage, null if the run never started
 * @param endedBy        the component that ended the run or kept it from starting, empty if it did not end
 * @param waiting        the objectives that were still open if the run did not end
 * @param guardedSpawned how many mobs the players had to protect
 * @param guardedLost    how many of them died
 */
public record SimulatedRun(Scenario scenario, Outcome outcome, double seconds, String stage, String endedBy, List<Entry> entries,
                           List<Waiting> waiting, List<Participant> participants, int guardedSpawned, int guardedLost) {

    public enum Outcome {
        COMPLETED, FAILED,
        /** Nothing can happen any more, but the run is not over. */
        STUCK,
        /** Still going on after the simulated time. */
        RUNNING,
        NOT_STARTED
    }

    public enum Kind { STAGE, STEP, SKIPPED, SPAWN, DEATH, PROGRESS, DONE, CREDIT, SCORE, REWARD, END, ERROR }

    /** @param path the component in the normalized document, empty for the script as a whole */
    public record Entry(double seconds, Kind kind, String path, String detail) {}

    /** @param reason why nobody can work on it, empty if somebody could */
    public record Waiting(String path, int progress, int goal, String reason) {}

    /** @param level 0 if only the game knows it
     *  @param certain whether the script itself decides how many there are */
    public record Kill(String mob, int level, int count, boolean certain) {}

    /**
     * @param tiers the reward tiers this player was given
     * @param kills the mobs this player helped to kill
     */
    public record Participant(String name, Scenario.Guest guest, int participation, List<Integer> tiers, List<Kill> kills) {}
}
