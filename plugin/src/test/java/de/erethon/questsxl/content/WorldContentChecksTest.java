package de.erethon.questsxl.content;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorldContentChecksTest {
    @Test
    void reportsUnreachableChainStepsAndImpossibleSpawnBudgets() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var first = new ContentSource(ContentKind.EVENT, "first", "events/first.yml", """
                stages:
                  - id: 0
                    validateSpawnBudget: true
                    onStart:
                      - key: spawn
                        type: spawn_mob
                        mob: wolf
                        amount: 1
                    objectives:
                      - key: kill
                        type: kill_mob
                        mobs: [wolf]
                        goal: 2
                """);
        var orphan = new ContentSource(ContentKind.EVENT, "orphan", "events/orphan.yml", "stages: [{id: 0}]");
        var chain = new ContentSource(ContentKind.EVENT_CHAINS, "eventChains", "eventChains.yml", """
                test_chain:
                  entry: first
                  steps:
                    first: {success: reset, failure: reset}
                    orphan: {success: reset, failure: reset}
                """);
        var result = compiler.compile(List.of(first, orphan, chain));
        assertEquals(List.of("QXL-SPAWN-BUDGET", "QXL-EVENT-CHAIN"),
                result.diagnostics().stream().map(ContentDiagnostic::code).toList());
    }

    @Test
    void validatesAnAutomaticIncidentWithCanonicalStagesAndACapturedSite() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var locations = new ContentSource(ContentKind.NAMED_LOCATION, "locations", "locations.yml", """
                locations:
                  - {id: incident.road.center, world: Erethon, x: 1, y: 4, z: 8}
                """);
        var incidents = new ContentSource(ContentKind.INCIDENTS, "incidents", "incidents.yml", """
                recipes:
                  road_watch:
                    automatic: true
                    slots:
                      center: {tags: [road]}
                    event:
                      stages:
                        - id: 0
                          objectives:
                            - key: check
                              type: block_interact
                              location: {incidentSite: center}
                """);
        var result = compiler.compile(List.of(locations, incidents));
        assertEquals(List.of(), result.diagnostics());
    }
}
