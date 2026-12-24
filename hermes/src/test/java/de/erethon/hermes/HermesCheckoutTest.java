package de.erethon.hermes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HermesCheckoutTest {

    private static final String MOB = "Aether/creatures/Orc.yml";

    @TempDir
    Path folder;
    private HermesCheckout checkout;

    @BeforeEach
    void setUp() throws IOException {
        checkout = new HermesCheckout(folder.resolve("plugins"), folder.resolve("checkout"));
        Files.createDirectories(checkout.live(MOB).getParent());
        Files.writeString(checkout.live(MOB), "health: 10");
        checkout.checkout(MOB);
    }

    @Test
    void onlyEditedCopiesAreReady() throws IOException {
        assertEquals(List.of(MOB), checkout.list());
        assertEquals(HermesCheckout.State.UNCHANGED, checkout.state(MOB));
        Files.writeString(checkout.copy(MOB), "health: 20");
        assertEquals(HermesCheckout.State.READY, checkout.state(MOB));
    }

    @Test
    void changesOfOthersAreAConflict() throws IOException {
        Files.writeString(checkout.copy(MOB), "health: 20");
        Files.writeString(checkout.live(MOB), "health: 15");
        assertEquals(HermesCheckout.State.CONFLICT, checkout.state(MOB));
    }

    @Test
    void newFilesConflictWithOnesCreatedMeanwhile() throws IOException {
        String path = "Aether/creatures/New.yml";
        checkout.checkout(path);
        Files.writeString(checkout.copy(path), "health: 5");
        assertEquals(HermesCheckout.State.READY, checkout.state(path));
        Files.writeString(checkout.live(path), "health: 1");
        assertEquals(HermesCheckout.State.CONFLICT, checkout.state(path));
    }

    @Test
    void pathsStayInThePluginsFolder() {
        assertThrows(IllegalArgumentException.class, () -> checkout.live("../server.properties"));
        assertThrows(IllegalArgumentException.class, () -> checkout.copy("Aether/../../x.yml"));
    }
}
