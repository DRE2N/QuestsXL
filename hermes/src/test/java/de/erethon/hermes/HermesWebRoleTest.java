package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class HermesWebRoleTest {

    @Test
    void accountsWithoutAKnownRoleDoNotGetIn() {
        for (String value : new String[]{null, "", " ", "PLAYER", "NONE"}) {
            assertFalse(HermesWebRole.fromDatabase(value).canView());
        }
        assertEquals(HermesWebRole.EDITOR, HermesWebRole.fromDatabase(" editor "));
    }
}
