package de.erethon.questsxl.livingworld.respawn;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TravelSettingsTest {

    @Test
    void feeGrowsWithTheDistanceUpToTheHighestFee() {
        TravelSettings settings = new TravelSettings(true, 10, 1, 60, 3);

        assertEquals(10, settings.fee(0));
        assertEquals(11, settings.fee(83));
        assertEquals(39, settings.fee(2888));
        assertEquals(60, settings.fee(5000));
        assertEquals(60, settings.fee(7901));
        assertEquals(0, new TravelSettings(true, 10, 1, 0, 3).fee(2888));
    }
}
