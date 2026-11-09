package de.erethon.questsxl.location;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NamedLocationRegistryTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void savesReloadsAndDeletesDeterministically() throws Exception {
        Path file = temporaryDirectory.resolve("locations.yml");
        List<String> changes = new ArrayList<>();
        NamedLocationRegistry registry = new NamedLocationRegistry(file.toFile(), message -> { },
                (id, deleted) -> changes.add(id + ":" + deleted));

        registry.save(location("event.z.center", 20));
        registry.save(location("event.a.center", 10));

        assertEquals(List.of("event.a.center", "event.z.center"),
                registry.getLocations().stream().map(NamedLocation::id).toList());
        assertTrue(Files.readString(file).indexOf("event.a.center")
                < Files.readString(file).indexOf("event.z.center"));

        NamedLocationRegistry reloaded = new NamedLocationRegistry(file.toFile(), message -> { }, null);
        assertEquals(10, reloaded.get("EVENT.A.CENTER").orElseThrow().x());
        assertTrue(reloaded.delete("event.a.center"));
        assertFalse(reloaded.get("event.a.center").isPresent());
        assertEquals(List.of("event.z.center:false", "event.a.center:false"), changes);
    }

    @Test
    void invalidReloadKeepsPreviousWorkingSnapshot() throws Exception {
        Path file = temporaryDirectory.resolve("locations.yml");
        List<String> warnings = new ArrayList<>();
        NamedLocationRegistry registry = new NamedLocationRegistry(file.toFile(), warnings::add, null);
        registry.save(location("event.valid.center", 5));

        Files.writeString(file, """
                locations:
                  - id: invalid id
                    world: Erethon
                    x: 0
                    y: 64
                    z: 0
                """);

        assertFalse(registry.reload());
        assertTrue(registry.get("event.valid.center").isPresent());
        assertEquals(1, warnings.size());
    }

    @Test
    void referencedLocationsExistBeforeCoordinatesAreSet() throws Exception {
        Path file = temporaryDirectory.resolve("locations.yml");
        NamedLocationRegistry registry = new NamedLocationRegistry(file.toFile(), message -> { }, null);

        registry.registerReference("event.unset.center");

        NamedLocationEntry unset = registry.getEntries().getFirst();
        assertEquals("event.unset.center", unset.id());
        assertFalse(unset.isSet());
        assertTrue(registry.get("event.unset.center").isEmpty());
        assertThrows(IllegalStateException.class, () -> registry.resolve("event.unset.center"));
        assertFalse(Files.exists(file), "Derived references must not create fake location content.");

        registry.save(location("event.unset.center", 12));
        assertTrue(registry.getEntries().getFirst().isSet());
        assertEquals(12, registry.resolve("event.unset.center").x());

        assertTrue(registry.delete("event.unset.center"));
        assertFalse(registry.getEntries().getFirst().isSet(),
                "Deleting coordinates must reveal the still-referenced placeholder.");

        registry.clearReferences();
        assertTrue(registry.getEntries().isEmpty());
    }

    private static NamedLocation location(String id, double x) {
        return new NamedLocation(id, "Erethon", x, 64, -2, 90, 0,
                "Test point", "test", 1234);
    }
}
