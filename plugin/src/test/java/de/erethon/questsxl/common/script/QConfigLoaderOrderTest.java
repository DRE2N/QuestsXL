package de.erethon.questsxl.common.script;

import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.QRegistry;
import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QConfigLoaderOrderTest {

    @Test
    void preservesAuthoredListOrderAndUsesRegisteredFactories() {
        QRegistry<TestComponent> registry = new QRegistry<>();
        registry.register("first", () -> new TestComponent("first"));
        registry.register("second", () -> new TestComponent("second"));
        MemoryConfiguration yaml = new MemoryConfiguration();
        yaml.set("actions", List.of("first:", "second:", "first:"));

        var loaded = QConfigLoader.load(new TestComponent("parent"), "actions", yaml, registry, "test.yml");

        assertEquals(List.of("first", "second", "first"), loaded.stream().map(QComponent::id).toList());
    }

    @Test
    void loadsNamedListGroupsWithoutTreatingTheGroupNameAsAComponent() {
        QRegistry<TestComponent> registry = new QRegistry<>();
        registry.register("first", () -> new TestComponent("first"));
        registry.register("second", () -> new TestComponent("second"));
        MemoryConfiguration yaml = new MemoryConfiguration();
        var actions = yaml.createSection("actions");
        actions.set("cleanup", List.of("second:", "first:"));

        var loaded = QConfigLoader.load(new TestComponent("parent"), "actions", yaml, registry, "test.yml");

        assertEquals(List.of("second", "first"), loaded.stream().map(QComponent::id).toList());
        assertEquals(List.of("actions.cleanup[0]", "actions.cleanup[1]"),
                loaded.stream().map(QComponent::componentPath).toList());
    }

    private static final class TestComponent implements QComponent {
        private final String id;
        private QComponent parent;
        private String componentPath;
        private TestComponent(String id) { this.id = id; }
        @Override public QComponent getParent() { return parent; }
        @Override public void setParent(QComponent parent) { this.parent = parent; }
        @Override public String id() { return id; }
        @Override public String componentPath() { return componentPath == null ? id : componentPath; }
        @Override public void setComponentPath(String path) { componentPath = path; }
    }
}
