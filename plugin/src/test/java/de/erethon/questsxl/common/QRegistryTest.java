package de.erethon.questsxl.common;

import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.content.ContentCompilation;
import de.erethon.questsxl.content.ContentCompiler;
import de.erethon.questsxl.content.ContentKind;
import de.erethon.questsxl.content.ContentSource;
import de.erethon.questsxl.content.ComponentValidationContributor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QRegistryTest {

    @Test
    void brokenFactoryIsReportedAndDoesNotPreventFollowingRegistrations() {
        List<String> failures = new ArrayList<>();
        QRegistry<TestComponent> registry = new QRegistry<>((id, failure) ->
                failures.add(id + ":" + failure.getMessage()));

        registry.register("broken", () -> { throw new IllegalStateException("constructor failed"); });
        registry.register("working", TestComponent::new);

        assertFalse(registry.isValid("broken"));
        assertTrue(registry.isValid("working"));
        assertNotNull(registry.get("working"));
        assertEquals(List.of("broken:constructor failed"), failures);
    }

    @Test
    void brokenDiagnosticSinkCannotEscalateComponentFailure() {
        QRegistry<TestComponent> registry = new QRegistry<>((id, failure) -> {
            throw new IllegalStateException("diagnostic sink failed");
        });

        registry.register("broken", () -> { throw new IllegalStateException("constructor failed"); });

        assertFalse(registry.isValid("broken"));
    }

    @Test
    void registrationPublishesMetadataValidatorsForHermesCompiler() {
        QRegistry<MetadataComponent> registry = new QRegistry<>();
        registry.register("registry_metadata_probe", MetadataComponent::new);

        ContentCompilation compilation = new ContentCompiler().compile(List.of(new ContentSource(ContentKind.QUEST,
                "probe", "quests/probe.yml", """
                        stages:
                          0:
                            onStart:
                              probe:
                                type: registry_metadata_probe
                        """)));

        assertFalse(compilation.valid());
        assertTrue(compilation.diagnostics().stream().anyMatch(diagnostic ->
                diagnostic.code().equals("QXL-MISSING-PARAMETER")
                        && diagnostic.path().equals("stages.0.onStart.probe.value")));
    }

    @Test
    void registrationLetsComponentsReplaceIndividualRequirementsWithAliases() {
        QRegistry<AliasedMetadataComponent> registry = new QRegistry<>();
        registry.register("registry_alias_probe", AliasedMetadataComponent::new);

        ContentCompilation legacy = new ContentCompiler().compile(List.of(new ContentSource(ContentKind.QUEST,
                "probe", "quests/probe.yml", """
                        stages:
                          0:
                            onStart:
                              probe:
                                type: registry_alias_probe
                                id: legacy_value
                        """)));

        assertTrue(legacy.valid(), () -> legacy.diagnostics().toString());
    }

    private static final class TestComponent implements QComponent {
        private QComponent parent;
        @Override public QComponent getParent() { return parent; }
        @Override public void setParent(QComponent parent) { this.parent = parent; }
        @Override public String id() { return "test"; }
    }

    private static final class MetadataComponent implements QComponent {
        @QParamDoc(name = "value", required = true)
        private String value;
        private QComponent parent;
        @Override public QComponent getParent() { return parent; }
        @Override public void setParent(QComponent parent) { this.parent = parent; }
        @Override public String id() { return "metadata"; }
    }


    private static final class AliasedMetadataComponent implements QComponent, ComponentValidationContributor {
        @QParamDoc(name = "mob", required = true)
        private String mob;
        private QComponent parent;
        @Override public List<List<String>> requiredParameterGroups() { return List.of(List.of("mob", "id")); }
        @Override public QComponent getParent() { return parent; }
        @Override public void setParent(QComponent parent) { this.parent = parent; }
        @Override public String id() { return "alias_metadata"; }
    }
}
