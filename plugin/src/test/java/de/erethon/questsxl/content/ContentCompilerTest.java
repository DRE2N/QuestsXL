package de.erethon.questsxl.content;

import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ContentCompilerTest {

    @Test
    void normalizesCanonicalOrderAndExpandsTypedTemplates() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var result = compiler.compile(List.of(source(ContentKind.EVENT, "defense", "events/defense.yml", """
                templates:
                  minimum:
                    kind: condition
                    steps:
                      - key: bound
                        type: stage
                        stage: 10
                  wrapped:
                    kind: condition
                    steps:
                      - key: inner
                        type: use_template
                        template: minimum
                  announce:
                    kind: action
                    parameters:
                      amount: number
                    steps:
                      - key: credit
                        type: event_participation
                        amount: "${amount}"
                startConditions:
                  - key: outer
                    type: use_template
                    template: wrapped
                stages:
                  - id: 10
                    onStart:
                      - key: setup
                        type: use_template
                        template: announce
                        arguments:
                          amount: 3
                      - key: warning
                        type: message
                        message: Hello
                  - id: 2
                    objectives:
                      - 'message: message=en=Hello; de=Hallo'
                """)));

        assertTrue(result.valid(), () -> result.diagnostics().toString());
        var yaml = result.snapshot().orElseThrow().documents().getFirst().document();
        assertEquals(List.of("10", "2"), List.copyOf(yaml.getConfigurationSection("stages").getKeys(false)));
        assertEquals(List.of("setup--credit", "warning"), List.copyOf(
                yaml.getConfigurationSection("stages.10.onStart").getKeys(false)));
        assertEquals(3, yaml.getInt("stages.10.onStart.setup--credit.amount"));
        assertEquals(10, yaml.getInt("startConditions.outer--inner--bound.stage"));
        assertEquals("en=Hello; de=Hallo", yaml.getString("stages.2.objectives.@0.message"));
    }

    @Test
    void warnsAboutQuestObjectivesWithoutKey() {
        String yaml = """
                stages:
                  - id: 1
                    objectives:
                      - 'message: Hello'
                      - {key: talk, type: message, message: Hello}
                """;
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var result = compiler.compile(List.of(source(ContentKind.QUEST, "hunt", "quests/hunt.yml", yaml), source(ContentKind.EVENT, "hunt", "events/hunt.yml", yaml)));

        assertTrue(result.valid(), () -> result.diagnostics().toString());
        var found = result.diagnostics().stream().filter(diagnostic -> diagnostic.code().equals("QXL-OBJECTIVE-WITHOUT-KEY")).toList();
        assertEquals(List.of("quests/hunt.yml stages.1.objectives[0] 4"), found.stream().map(d -> d.source() + " " + d.path() + " " + d.line()).toList());
    }

    @Test
    void validatesUnusedDeclarationsAtTheDefinition() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var result = compiler.compile(List.of(source(ContentKind.MACRO, "common", "macros/common.yml", """
                templates:
                  typo:
                    steps:
                      - key: report
                        type: message
                        message: "${missing}"
                  invalid_default:
                    parameters:
                      enabled: {type: boolean, default: "true"}
                    steps: []
                """)));

        assertFalse(result.valid());
        assertEquals(List.of("templates.typo.steps.report.message", "templates.invalid_default.parameters.enabled.default"),
                result.diagnostics().stream().map(ContentDiagnostic::path).toList());
        assertEquals(List.of(6, 9), result.diagnostics().stream().map(ContentDiagnostic::line).toList());
    }

    @Test
    void preservesStructuredArgumentsUntilTheyAreUsedInAComponentSlot() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var result = compiler.compile(List.of(source(ContentKind.EVENT, "defense", "events/defense.yml", """
                templates:
                  wrapper:
                    parameters:
                      actions: list
                    steps:
                      - key: wait
                        type: delay
                        duration: 3
                        actions: "${actions}"
                stages:
                  - id: 0
                    onStart:
                      - key: begin
                        type: use_template
                        template: wrapper
                        arguments:
                          actions:
                            - key: announce
                              type: message
                              message: "001"
                """)));

        assertTrue(result.valid(), () -> result.diagnostics().toString());
        var document = result.snapshot().orElseThrow().documents().getFirst().document();
        assertEquals("001", document.get("stages.0.onStart.begin--wait.actions.announce.message"));
    }

    @Test
    void diagnosesUnknownStageTargetsAtTheirSourceLine() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        var result = compiler.compile(List.of(source(ContentKind.EVENT, "defense", "events/defense.yml", """
                stages:
                  - id: 10
                    onStart:
                      - key: jump
                        type: stage
                        stage: 99
                """)));
        var diagnostic = result.diagnostics().stream()
                .filter(value -> value.code().equals("QXL-UNKNOWN-STAGE-TARGET")).findFirst().orElseThrow();
        assertEquals("stages.10.onStart.jump.stage", diagnostic.path());
        assertEquals(6, diagnostic.line());
    }

    @Test
    void linksReferencesIndependentlyOfSourceOrder() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        ContentSource quest = source(ContentKind.QUEST, "quest", "quests/quest.yml", """
                stages:
                  0:
                    event: later_event
                """);
        ContentSource event = source(ContentKind.EVENT, "later_event", "events/later_event.yml", """
                stages:
                  10: {}
                """);

        ContentCompilation result = compiler.compile(List.of(quest, event));

        assertTrue(result.valid(), () -> result.diagnostics().toString());
        assertTrue(result.snapshot().orElseThrow().symbolGraph().contains(ContentKind.EVENT, "later_event"));
    }

    @Test
    void reportsStableDuplicateAndMissingReferenceDiagnostics() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        ContentSource first = source(ContentKind.QUEST, "Same", "quests/a.yml", "stages: {0: {event: missing}}\n");
        ContentSource second = source(ContentKind.QUEST, "same", "quests/b.yml", "stages: {1: {}}\n");

        ContentCompilation result = compiler.compile(List.of(first, second));

        assertFalse(result.valid());
        assertTrue(result.diagnostics().stream().anyMatch(d -> d.code().equals("QXL-DUPLICATE-ID")));
        assertTrue(result.diagnostics().stream().anyMatch(d -> d.code().equals("QXL-UNRESOLVED-REFERENCE")
                && d.path().equals("stages.0.event")));
        assertTrue(result.snapshot().isPresent(), "Semantic errors should retain a loadable candidate snapshot");
    }

    @Test
    void validatesEventLifecycleSlots() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("message", List.of()));
        var compiler = new ContentCompiler(registry);

        ContentCompilation result = compiler.compile(List.of(source(ContentKind.EVENT, "event", "events/event.yml", """
                startConditions:
                  invalid_condition: {}
                onUpdate:
                  invalid_update: {}
                onFinish:
                  message: {}
                onFail:
                  invalid_failure: {}
                stages:
                  0: {}
                """)));

        assertEquals(List.of("startConditions.invalid_condition", "onUpdate.invalid_update", "onFail.invalid_failure"),
                result.diagnostics().stream().filter(d -> d.code().equals("QXL-UNKNOWN-COMPONENT"))
                        .map(ContentDiagnostic::path).toList());
    }

    @Test
    void extensionComponentsOwnTheirValidation() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("extension", List.of((node, context, diagnostics) ->
                diagnostics.accept(new ContentDiagnostic("EXT-001", DiagnosticSeverity.WARNING, "extension warning",
                        null, node.source().kind(), node.source().id(), node.source().path(), node.path(),
                        null, null, node.type(), null)))));
        var compiler = new ContentCompiler(registry);

        ContentCompilation result = compiler.compile(List.of(source(ContentKind.QUEST, "quest", "quests/quest.yml", """
                stages:
                  0:
                    onStart:
                      extension: {}
                """)));

        assertTrue(result.valid());
        assertTrue(result.diagnostics().stream().anyMatch(d -> d.code().equals("EXT-001")));
    }

    @Test
    void validatesComponentsInsideNamedListGroups() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("remove_mob", List.of()));
        var compiler = new ContentCompiler(registry);

        ContentCompilation result = compiler.compile(List.of(source(ContentKind.EVENT, "watchtower",
                "events/watchtower.yml", """
                        stages:
                          2:
                            onFinish:
                              cleanup:
                                - 'remove_mob: mobs=bandit; radius=120'
                        """)));

        assertTrue(result.valid(), () -> result.diagnostics().toString());
        assertTrue(result.diagnostics().stream()
                .noneMatch(diagnostic -> "cleanup".equals(diagnostic.componentType())));
    }

    @Test
    void componentOwnedValidatorResolvesCompactBlockCollectionReferences() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("show_ibc", List.of(
                ComponentValidators.requiredSymbol("ibc", ContentKind.BLOCK_COLLECTION,
                        "Collection", "QXL-UNKNOWN-BLOCK-COLLECTION"))));
        var compiler = new ContentCompiler(registry);
        ContentSource interaction = source(ContentKind.INTERACTION, "ruins", "interactions/ruins.yml", """
                onStart:
                  - 'show_ibc: ibc=dwarvenruins'
                """);

        ContentCompilation missing = compiler.compile(List.of(interaction));
        assertFalse(missing.valid());
        ContentDiagnostic diagnostic = missing.diagnostics().stream()
                .filter(value -> value.code().equals("QXL-UNKNOWN-BLOCK-COLLECTION"))
                .findFirst().orElseThrow();
        assertEquals("Collection dwarvenruins does not exist.", diagnostic.message());
        assertEquals("onStart[0].ibc", diagnostic.path());

        ContentCompilation resolved = compiler.compile(List.of(interaction,
                source(ContentKind.BLOCK_COLLECTION, "dwarvenruins", "blocks/dwarvenruins.yml", "world: Erethon\n")));
        assertTrue(resolved.valid(), () -> resolved.diagnostics().toString());
    }

    @Test
    void regionReferencesAreCheckedOnlyWithTheRegionFile() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("enter_region", List.of(
                ComponentValidators.regionReference("region"))));
        var compiler = new ContentCompiler(registry);
        ContentSource interaction = source(ContentKind.INTERACTION, "gate", "interactions/gate.yml", """
                onStart:
                  - 'enter_region: region=Greel'
                """);

        ContentCompilation unknown = compiler.compile(List.of(interaction));
        assertTrue(unknown.valid(), () -> unknown.diagnostics().toString());

        ContentCompilation missing = compiler.compile(List.of(interaction,
                source(ContentKind.REGION, "regions", "regions.yml", "arvisburg:\n  world: Erethon\n")));
        ContentDiagnostic diagnostic = missing.diagnostics().stream()
                .filter(value -> value.code().equals("QXL-UNKNOWN-REGION"))
                .findFirst().orElseThrow();
        assertEquals("onStart[0].region", diagnostic.path());

        ContentCompilation resolved = compiler.compile(List.of(interaction,
                source(ContentKind.REGION, "regions", "regions.yml", "greel:\n  world: Erethon\n")));
        assertTrue(resolved.valid(), () -> resolved.diagnostics().toString());
    }

    @Test
    void componentMetadataProvidesRequiredNumericAndEnumChecks() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("metadata_probe",
                ComponentValidationIntrospector.validators(MetadataProbe.class)));
        ContentCompilation result = new ContentCompiler(registry).compile(List.of(source(ContentKind.QUEST,
                "probe", "quests/probe.yml", """
                        stages:
                          0:
                            onStart:
                              missing_amount:
                                type: metadata_probe
                                mode: unknown
                              bad_amount:
                                type: metadata_probe
                                amount: nope
                                mode: fast
                        """)));

        assertFalse(result.valid());
        assertTrue(result.diagnostics().stream().anyMatch(value -> value.code().equals("QXL-MISSING-PARAMETER")
                && value.path().equals("stages.0.onStart.missing_amount.amount")));
        assertTrue(result.diagnostics().stream().anyMatch(value -> value.code().equals("QXL-INVALID-NUMBER")
                && value.path().equals("stages.0.onStart.bad_amount.amount")));
        assertTrue(result.diagnostics().stream().anyMatch(value -> value.code().equals("QXL-INVALID-ENUM")
                && value.path().equals("stages.0.onStart.missing_amount.mode")));
    }

    @Test
    void incidentRecipesMayLeaveNumbersToTheRegion() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("metadata_probe",
                ComponentValidationIntrospector.validators(MetadataProbe.class)));
        ContentCompiler compiler = new ContentCompiler(registry);
        String yaml = """
                onStart:
                  known: {type: metadata_probe, amount: "{{level}}", mode: fast}
                  typo: {type: metadata_probe, amount: "{{levle}}", mode: fast}
                """;

        List<String> incidents = invalidNumbers(compiler.compile(List.of(source(ContentKind.INCIDENTS, "incidents", "incidents.yml", yaml))));
        assertEquals(1, incidents.size(), incidents.toString());
        assertTrue(incidents.getFirst().contains("typo"));
        assertEquals(2, invalidNumbers(compiler.compile(List.of(source(ContentKind.EVENT, "event", "events/event.yml", yaml)))).size());
    }

    private static List<String> invalidNumbers(ContentCompilation compilation) {
        return compilation.diagnostics().stream().filter(value -> value.code().equals("QXL-INVALID-NUMBER")).map(ContentDiagnostic::path).toList();
    }

    @Test
    void interchangeableRequiredParametersProduceOneUsefulDiagnostic() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        List<List<String>> groups = List.of(List.of("mob", "id"));
        registry.registerComponent(new ComponentDescriptor("spawn_mob",
                ComponentValidationIntrospector.validators(AliasedParameterProbe.class, groups)));
        ContentCompiler compiler = new ContentCompiler(registry);

        ContentCompilation missing = compiler.compile(List.of(source(ContentKind.EVENT, "missing",
                "events/missing.yml", "stages: {0: {}}\nonStart: {spawn: {type: spawn_mob}}\n")));
        List<ContentDiagnostic> missingParameterDiagnostics = missing.diagnostics().stream()
                .filter(value -> value.code().startsWith("QXL-MISSING-PARAMETER"))
                .toList();
        assertEquals(1, missingParameterDiagnostics.size());
        assertEquals("Missing required parameter for 'spawn_mob': set 'mob' or 'id'.",
                missingParameterDiagnostics.getFirst().message());

        ContentCompilation modern = compiler.compile(List.of(source(ContentKind.EVENT, "modern",
                "events/modern.yml", "stages: {0: {}}\nonStart: {spawn: {type: spawn_mob, mob: bandit}}\n")));
        ContentCompilation legacy = compiler.compile(List.of(source(ContentKind.EVENT, "legacy",
                "events/legacy.yml", "stages: {0: {}}\nonStart: {spawn: {type: spawn_mob, id: bandit}}\n")));
        assertTrue(modern.valid(), () -> modern.diagnostics().toString());
        assertTrue(legacy.valid(), () -> legacy.diagnostics().toString());
    }

    @Test
    void namedLocationReferenceSatisfiesLocationShapeValidation() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("location_probe",
                ComponentValidationIntrospector.validators(LocationProbe.class)));
        ContentCompilation result = new ContentCompiler(registry).compile(List.of(source(ContentKind.EVENT,
                "named", "events/named.yml", """
                        stages:
                          0:
                            onStart:
                              place:
                                type: location_probe
                                location:
                                  ref: event.named.center
                        """)));

        assertTrue(result.valid(), () -> result.diagnostics().toString());
        assertTrue(result.diagnostics().stream().noneMatch(value -> value.code().equals("QXL-INVALID-LOCATION")));
    }

    @Test
    void symbolReferencesAcceptYamlListsAndValidateEachEntry() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("complete_event", List.of(
                ComponentValidators.requiredSymbol("event", ContentKind.EVENT, "Event",
                        "QXL-UNRESOLVED-COMPONENT-REFERENCE"))));
        ContentSource quest = source(ContentKind.QUEST, "periodic", "quests/periodic.yml", """
                stages:
                  0: {}
                objectives:
                  complete:
                    type: complete_event
                    event:
                      - first_event
                      - second_event
                """);

        ContentCompilation valid = new ContentCompiler(registry).compile(List.of(quest,
                source(ContentKind.EVENT, "first_event", "events/first.yml", "stages: {0: {}}\n"),
                source(ContentKind.EVENT, "second_event", "events/second.yml", "stages: {0: {}}\n")));
        assertTrue(valid.valid(), () -> valid.diagnostics().toString());

        ContentCompilation missing = new ContentCompiler(registry).compile(List.of(quest,
                source(ContentKind.EVENT, "first_event", "events/first.yml", "stages: {0: {}}\n")));
        ContentDiagnostic diagnostic = missing.diagnostics().stream()
                .filter(value -> value.code().equals("QXL-UNRESOLVED-COMPONENT-REFERENCE"))
                .findFirst().orElseThrow();
        assertEquals("Event second_event does not exist.", diagnostic.message());
        assertEquals("objectives.complete.event[1]", diagnostic.path());
    }

    @Test
    void mirrorsDialogueLoadShapeAndStageLinkErrors() {
        ContentCompilation result = new ContentCompiler(new ContentValidatorRegistry()).compile(List.of(source(
                ContentKind.DIALOGUE, "broken", "dialogues/broken.yml", """
                        stages:
                          0:
                            id: greeting
                            messages: []
                            options:
                              - 'text=en=Continue|next=missing'
                          1:
                            messages:
                              - 'en=Hello'
                        """)));

        assertFalse(result.valid());
        assertTrue(result.diagnostics().stream().anyMatch(value ->
                value.code().equals("QXL-DIALOGUE-STAGE-MISSING-MESSAGES")));
        assertTrue(result.diagnostics().stream().anyMatch(value ->
                value.code().equals("QXL-DIALOGUE-STAGE-MISSING-ID")));
        assertTrue(result.diagnostics().stream().anyMatch(value ->
                value.code().equals("QXL-DIALOGUE-INVALID-NEXT-STAGE")));
    }

    @Test
    void failedReloadKeepsPreviousSnapshot() {
        AtomicContentRepository repository = new AtomicContentRepository(new ContentCompiler(new ContentValidatorRegistry()));
        repository.reload(List.of(source(ContentKind.QUEST, "good", "quests/good.yml", "stages: {0: {}}\n")));

        ContentCompilation failed = repository.reload(List.of(source(ContentKind.QUEST, "bad", "quests/bad.yml", "stages: [\n")));

        assertFalse(failed.valid());
        assertEquals("good", repository.active().orElseThrow().documents().getFirst().source().id());
    }

    @Test
    void semanticErrorsDoNotReplaceAtomicEditorSnapshot() {
        ContentValidatorRegistry registry = new ContentValidatorRegistry();
        registry.registerComponent(new ComponentDescriptor("known", List.of()));
        AtomicContentRepository repository = new AtomicContentRepository(new ContentCompiler(registry));
        repository.reload(List.of(source(ContentKind.QUEST, "good", "quests/good.yml", "stages: {0: {}}\n")));

        ContentCompilation invalid = repository.reload(List.of(source(ContentKind.QUEST, "bad", "quests/bad.yml", """
                stages:
                  0:
                    onStart:
                      missing: {}
                """)));

        assertFalse(invalid.valid());
        assertTrue(invalid.snapshot().isPresent());
        assertEquals("good", repository.active().orElseThrow().documents().getFirst().source().id());
    }

    @Test
    void validatesExplorationLinksDuplicatesCyclesAndLocations() {
        var compiler = new ContentCompiler(new ContentValidatorRegistry());
        ContentSource sets = source(ContentKind.EXPLORATION_SET, "sets", "explorationSets/explorationSets.yml", """
                sets:
                  - root
                  - child parentSet=root
                """);
        ContentSource explorables = source(ContentKind.EXPLORABLE, "explorables", "explorables/explorables.yml", """
                pointsOfInterest:
                  - tower parentSet=child;location.x=1;location.y=64;location.z=2
                lootChests: []
                """);

        ContentCompilation valid = compiler.compile(List.of(explorables, sets));
        assertTrue(valid.valid(), () -> valid.diagnostics().toString());
        assertTrue(valid.snapshot().orElseThrow().symbolGraph().contains(ContentKind.EXPLORATION_SET, "child"));
        assertTrue(valid.snapshot().orElseThrow().symbolGraph().contains(ContentKind.EXPLORABLE, "tower"));

        ContentCompilation invalid = compiler.compile(List.of(
                source(ContentKind.EXPLORATION_SET, "sets", "sets.yml", "sets: ['a parentSet=b', 'b parentSet=a']\n"),
                source(ContentKind.EXPLORABLE, "explorables", "explorables.yml",
                        "pointsOfInterest: ['same parentSet=missing;location.x=nope;location.y=0;location.z=0']\nlootChests: ['same parentSet=a;location.x=0;location.y=0;location.z=0']\n")));
        assertFalse(invalid.valid());
        assertTrue(invalid.diagnostics().stream().anyMatch(d -> d.code().equals("QXL-EXPLORATION-SET-CYCLE")));
        assertTrue(invalid.diagnostics().stream().anyMatch(d -> d.code().equals("QXL-DUPLICATE-EXPLORABLE")));
        assertTrue(invalid.diagnostics().stream().anyMatch(d -> d.code().equals("QXL-UNKNOWN-EXPLORATION-PARENT")));
        assertTrue(invalid.diagnostics().stream().anyMatch(d -> d.code().equals("QXL-INVALID-EXPLORABLE-LOCATION")));
    }

    private static ContentSource source(ContentKind kind, String id, String path, String yaml) {
        return new ContentSource(kind, id, path, yaml);
    }

    private static final class MetadataProbe {
        @QParamDoc(name = "amount", required = true)
        private int amount;
        @QParamDoc(name = "mode")
        private ProbeMode mode;
    }

    private static final class AliasedParameterProbe {
        @QParamDoc(name = "mob", description = "Mob ID", required = true)
        String mob;
    }

    private static final class LocationProbe {
        @QParamDoc(name = "location")
        private QLocation location;
    }

    private enum ProbeMode { FAST, SLOW }
}
