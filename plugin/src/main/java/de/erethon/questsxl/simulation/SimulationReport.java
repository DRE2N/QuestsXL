package de.erethon.questsxl.simulation;

import java.util.List;

/**
 * All simulated runs of one script.
 *
 * @param assumed  conditions that depend on the world or the player, which were taken as met
 * @param neverRan actions and objectives that did not run in any scenario, without the ones inside of them
 */
public record SimulationReport(List<SimulatedRun> runs, List<Finding> findings, List<String> assumed, List<String> neverRan) {

    public record Finding(String scenario, String path, String message, String hint) {}
}
