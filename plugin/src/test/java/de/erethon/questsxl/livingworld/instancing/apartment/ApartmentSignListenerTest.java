package de.erethon.questsxl.livingworld.instancing.apartment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApartmentSignListenerTest {

    @Test
    void rentTimeUsesTheLargestFullUnit() {
        assertEquals("5 Min.", ApartmentSignListener.formatDuration(5));
        assertEquals("90 Min.", ApartmentSignListener.formatDuration(90));
        assertEquals("12 Std.", ApartmentSignListener.formatDuration(720));
        assertEquals("1 Tag", ApartmentSignListener.formatDuration(1440));
        assertEquals("7 Tage", ApartmentSignListener.formatDuration(10080));
    }
}
