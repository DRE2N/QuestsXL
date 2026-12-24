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
                result.diagnostics().stream().filter(found -> found.severity() == DiagnosticSeverity.ERROR)
                        .map(ContentDiagnostic::code).toList());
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

    @Test
    void reportsPlaceholderOutOfBoundsAndOutOfRangeCoordinates() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var event = new ContentSource(ContentKind.EVENT, "broken_start", "events/broken_start.yml", """
                startLocation:
                  world: Erethon
                  x: 1000
                  y: 1000
                  z: 1000
                range: 32
                stages:
                  - id: 0
                    objectives:
                      - key: far_block
                        type: block_interact
                        location: {x: 9999, y: 1, z: 9999}
                      - key: high_block
                        type: block_interact
                        location: {x: 1010, y: 1024, z: 1010}
                      - key: mountain
                        type: block_interact
                        location: {x: 1010, y: 658, z: 1010}
                """);
        var farObjective = new ContentSource(ContentKind.EVENT, "far_event", "events/far_event.yml", """
                startLocation:
                  world: Erethon
                  x: 4200
                  y: 64
                  z: -3300
                range: 32
                stages:
                  - id: 0
                    objectives:
                      - key: return_far
                        type: location
                        location: {x: 4800, y: 64, z: -3300}
                """);
        var result = compiler.compile(List.of(event, farObjective));
        assertEquals(List.of(
                        "QXL-PLACEHOLDER-COORDINATES",
                        "QXL-PLACEHOLDER-COORDINATES",
                        "QXL-INVALID-COORDINATES",
                        "QXL-LOCATION-OUT-OF-RANGE"),
                result.diagnostics().stream().map(ContentDiagnostic::code).toList());
    }

    @Test
    void reportsUnresolvedListEventReferencesAndMissingPeriodicPoolQuests() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var quest = new ContentSource(ContentKind.QUEST, "CompleteWorldEvents", "quests/DailyQuests/CompleteWorldEvents.yml", """
                stages:
                  - id: 0
                    objectives:
                      - key: complete_event
                        type: complete_event
                        event:
                          - Existing_Event
                          - Missing_Event
                """);
        var existingEvent = new ContentSource(ContentKind.EVENT, "Existing_Event", "events/Existing_Event.yml",
                "stages: [{id: 0}]");
        var periodic = new ContentSource(ContentKind.QUEST, "periodicQuests", "periodicQuests.yml", """
                daily:
                  questPool:
                    - CompleteWorldEvents
                    - MissingDailyQuest
                chronicle:
                  enabled: true
                  markScore: chronicle_marks
                """);
        var result = compiler.compile(List.of(quest, existingEvent, periodic));
        var unresolved = result.diagnostics().stream()
                .filter(d -> d.code().equals("QXL-UNRESOLVED-REFERENCE"))
                .map(ContentDiagnostic::referenceTarget)
                .toList();
        assertEquals(List.of("Missing_Event", "MissingDailyQuest"), unresolved);
    }
}
